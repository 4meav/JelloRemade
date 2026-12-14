//! Everything the Screenshots screen does off the UI thread: scan the folders, decode and downscale
//! thumbnails (cached on disk), decode one image for the viewer. Results come back over a channel and a
//! [`Waker`] makes the window loop look at it. In snapshot mode there are no threads: jobs run inline
//! when they are requested, so a snapshot is deterministic.
use image::imageops::{self, FilterType};
use jello_core::{Paths, Profile, Screenshot, ScreenshotIndex};
use jello_ui::Waker;
use std::collections::{HashMap, HashSet};
use std::path::{Path, PathBuf};
use std::sync::mpsc::{Receiver, Sender, channel};
use std::sync::{Arc, Condvar, Mutex};

/// Longest side of a cached thumbnail, in pixels (the grid tiles are about 150 x 92 logical px).
pub const THUMB_SIDE: u32 = 320;
/// Longest side of the image decoded for the viewer.
pub const FULL_SIDE: u32 = 2048;

/// What the in-game screenshot manager remembers about one shot (`<profile>/sigma5/screenshots.json`).
#[derive(Clone, Debug, Default)]
pub struct ClientInfo {
    pub favourite: bool,
    pub upload: Option<Upload>,
}

/// An upload the client made. The delete token is deliberately not read: the launcher never removes uploads.
#[derive(Clone, Debug)]
pub struct Upload {
    pub host: String,
    pub url: String,
    /// Unix ms.
    pub at: i64,
}

pub struct Scan {
    pub shots: Vec<Screenshot>,
    /// (profile id, file name) -> state from the client.
    pub client: HashMap<(String, String), ClientInfo>,
}

pub enum Msg {
    Scan(Scan),
    Thumb { key: String, rgba: Vec<u8>, w: u32, h: u32 },
    ThumbFailed { key: String },
    Full { path: PathBuf, rgba: Vec<u8>, w: u32, h: u32 },
    FullFailed { path: PathBuf },
}

#[derive(Clone)]
pub struct ThumbJob {
    pub key: String,
    pub path: PathBuf,
}

struct ScanJob {
    paths: Paths,
    profiles: Vec<Profile>,
}

#[derive(Default)]
struct Queue {
    thumbs: Vec<ThumbJob>,
    in_flight: HashSet<String>,
    full: Option<PathBuf>,
    scan: Option<ScanJob>,
    stop: bool,
}

struct Shared {
    q: Mutex<Queue>,
    cv: Condvar,
    tx: Mutex<Sender<Msg>>,
    waker: Mutex<Option<Waker>>,
    cache: PathBuf,
}

pub struct Loader {
    shared: Arc<Shared>,
    pub rx: Receiver<Msg>,
    inline: bool,
    last_wanted: Vec<String>,
}

/// Cache key of a thumbnail: path, size and modified time, so an edited file gets a new one.
pub fn thumb_key(s: &Screenshot) -> String {
    format!("{}|{}|{}", s.path.display(), s.size_bytes, s.modified_secs)
}

fn fnv(s: &str) -> u64 {
    let mut h = 0xcbf2_9ce4_8422_2325u64;
    for b in s.bytes() {
        h ^= b as u64;
        h = h.wrapping_mul(0x0100_0000_01b3);
    }
    h
}

impl Loader {
    /// `cache`: folder for the thumbnail PNGs. `inline`: no threads (snapshots).
    pub fn new(cache: PathBuf, inline: bool) -> Loader {
        let (tx, rx) = channel();
        let shared = Arc::new(Shared { q: Mutex::new(Queue::default()), cv: Condvar::new(), tx: Mutex::new(tx), waker: Mutex::new(None), cache });
        if !inline {
            for _ in 0..2 {
                let s = shared.clone();
                std::thread::spawn(move || worker(s));
            }
        }
        Loader { shared, rx, inline, last_wanted: Vec::new() }
    }

    pub fn set_waker(&self, w: Waker) {
        *self.shared.waker.lock().unwrap() = Some(w);
    }

    /// Look at the folders again (background). Only the latest request is kept.
    pub fn scan(&self, paths: &Paths, profiles: &[Profile]) {
        let job = ScanJob { paths: paths.clone(), profiles: profiles.to_vec() };
        if self.inline {
            self.shared.send(do_scan(&job));
        } else {
            self.shared.q.lock().unwrap().scan = Some(job);
            self.shared.cv.notify_all();
        }
    }

    /// The thumbnails the screen needs right now, most important first. Replaces the queue: what scrolled
    /// out of sight is dropped, what a worker already has is left alone.
    pub fn want_thumbs(&mut self, jobs: Vec<ThumbJob>) {
        let keys: Vec<String> = jobs.iter().map(|j| j.key.clone()).collect();
        if keys == self.last_wanted {
            return;
        }
        self.last_wanted = keys;
        if self.inline {
            for j in jobs {
                self.shared.send(do_thumb(&self.shared.cache, &j));
            }
            return;
        }
        let mut guard = self.shared.q.lock().unwrap();
        let Queue { thumbs, in_flight, .. } = &mut *guard;
        *thumbs = jobs.into_iter().filter(|j| !in_flight.contains(&j.key)).collect();
        drop(guard);
        self.shared.cv.notify_all();
    }

    /// Decode this file for the viewer (`None` drops a request that has not started).
    pub fn want_full(&self, path: Option<PathBuf>) {
        if self.inline {
            if let Some(p) = path {
                self.shared.send(do_full(&p));
            }
            return;
        }
        self.shared.q.lock().unwrap().full = path;
        self.shared.cv.notify_all();
    }
}

impl Drop for Loader {
    fn drop(&mut self) {
        self.shared.q.lock().unwrap().stop = true;
        self.shared.cv.notify_all();
    }
}

impl Shared {
    fn send(&self, m: Msg) {
        let _ = self.tx.lock().unwrap().send(m);
        if let Some(w) = self.waker.lock().unwrap().as_ref() {
            w.wake();
        }
    }
}

enum Job {
    Full(PathBuf),
    Scan(ScanJob),
    Thumb(ThumbJob),
}

fn worker(s: Arc<Shared>) {
    loop {
        let job = {
            let mut q = s.q.lock().unwrap();
            loop {
                if q.stop {
                    return;
                }
                if let Some(p) = q.full.take() {
                    break Job::Full(p);
                }
                if let Some(j) = q.scan.take() {
                    break Job::Scan(j);
                }
                if !q.thumbs.is_empty() {
                    let j = q.thumbs.remove(0);
                    q.in_flight.insert(j.key.clone());
                    break Job::Thumb(j);
                }
                q = s.cv.wait(q).unwrap();
            }
        };
        match job {
            Job::Full(p) => s.send(do_full(&p)),
            Job::Scan(j) => s.send(do_scan(&j)),
            Job::Thumb(j) => {
                let m = do_thumb(&s.cache, &j);
                s.q.lock().unwrap().in_flight.remove(&j.key);
                s.send(m);
            }
        }
    }
}

fn open(path: &Path) -> Option<image::RgbaImage> {
    let img = image::ImageReader::open(path).ok()?.with_guessed_format().ok()?.decode().ok()?;
    Some(img.to_rgba8())
}

fn shrink(img: image::RgbaImage, side: u32, filter: FilterType) -> image::RgbaImage {
    let (w, h) = img.dimensions();
    if w.max(h) <= side {
        return img;
    }
    let k = side as f32 / w.max(h) as f32;
    imageops::resize(&img, ((w as f32 * k).round() as u32).max(1), ((h as f32 * k).round() as u32).max(1), filter)
}

fn do_thumb(cache: &Path, j: &ThumbJob) -> Msg {
    let file = cache.join(format!("{:016x}.png", fnv(&j.key)));
    if let Some(img) = open(&file) {
        let (w, h) = img.dimensions();
        return Msg::Thumb { key: j.key.clone(), rgba: img.into_raw(), w, h };
    }
    let Some(src) = open(&j.path) else { return Msg::ThumbFailed { key: j.key.clone() } };
    // a cheap box filter is plenty at this size
    let img = shrink(src, THUMB_SIDE, FilterType::Triangle);
    let _ = std::fs::create_dir_all(cache);
    let tmp = file.with_extension("tmp");
    if img.save_with_format(&tmp, image::ImageFormat::Png).is_ok() {
        let _ = std::fs::rename(&tmp, &file);
    }
    let (w, h) = img.dimensions();
    Msg::Thumb { key: j.key.clone(), rgba: img.into_raw(), w, h }
}

fn do_full(path: &Path) -> Msg {
    match open(path) {
        Some(src) => {
            let img = shrink(src, FULL_SIDE, FilterType::Triangle);
            let (w, h) = img.dimensions();
            Msg::Full { path: path.to_path_buf(), rgba: img.into_raw(), w, h }
        }
        None => Msg::FullFailed { path: path.to_path_buf() },
    }
}

fn do_scan(j: &ScanJob) -> Msg {
    let shots = ScreenshotIndex::scan(&j.paths, &j.profiles);
    let mut client = HashMap::new();
    for p in &j.profiles {
        for (name, info) in read_client_state(&j.paths.profile_dir(&p.id)) {
            client.insert((p.id.clone(), name), info);
        }
    }
    Msg::Scan(Scan { shots, client })
}

/// Read `<game dir>/sigma5/screenshots.json` as written by the client's `ShotLibrary`:
/// `{"favourites": [file names], "uploads": {file name: {host, url, deleteToken, at}}, "worlds": {...}}`.
/// Read-only, tolerant: anything missing or oddly typed is skipped.
pub fn read_client_state(game_dir: &Path) -> HashMap<String, ClientInfo> {
    let mut out: HashMap<String, ClientInfo> = HashMap::new();
    let Ok(text) = std::fs::read_to_string(game_dir.join("sigma5").join("screenshots.json")) else { return out };
    let Ok(v) = serde_json::from_str::<serde_json::Value>(text.trim_start_matches('\u{feff}')) else { return out };
    if let Some(list) = v.get("favourites").and_then(|f| f.as_array()) {
        for n in list.iter().filter_map(|n| n.as_str()) {
            out.entry(n.to_string()).or_default().favourite = true;
        }
    }
    if let Some(map) = v.get("uploads").and_then(|u| u.as_object()) {
        for (name, u) in map {
            let (Some(host), Some(url)) = (u.get("host").and_then(|h| h.as_str()), u.get("url").and_then(|h| h.as_str())) else { continue };
            let at = u.get("at").and_then(|a| a.as_i64()).unwrap_or(0);
            out.entry(name.clone()).or_default().upload = Some(Upload { host: host.to_string(), url: url.to_string(), at });
        }
    }
    out
}
