//! Everything the Screenshots screen does off the UI thread: scan the folders, decode and downscale
//! thumbnails (cached on disk), decode one image for the viewer. Results come back over a channel and a
//! [`Waker`] makes the window loop look at it. In snapshot mode there are no threads: jobs run inline
//! when they are requested, so a snapshot is deterministic.
use image::imageops::{self, FilterType};
use jello_core::{OLD_JELLO_DIR, Paths, Profile, Screenshot, ScreenshotIndex};
use jello_ui::Waker;
use std::collections::{HashMap, HashSet};
use std::path::{Path, PathBuf};
use std::sync::mpsc::{Receiver, Sender, channel};
use std::sync::{Arc, Condvar, Mutex};

/// Longest side of a cached thumbnail, in pixels (the grid tiles are about 150 x 92 logical px).
pub const THUMB_SIDE: u32 = 320;
/// Longest side of the image decoded for the viewer.
pub const FULL_SIDE: u32 = 2048;

/// What the in-game screenshot manager remembers about one shot (`<profile>/jello/screenshots.json`).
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

/// One replay, clip, project or video from Jello Studio's index (`<game dir>/jello/studio/media.json`).
#[derive(Clone, Debug)]
pub struct StudioItem {
    pub profile_id: String,
    pub profile_name: String,
    /// Studio's key: the path relative to `jello/studio`, or absolute for a video saved elsewhere.
    pub id: String,
    /// "replay", "clip", "project" or "export".
    pub kind: String,
    pub title: String,
    pub file: PathBuf,
    pub poster: Option<PathBuf>,
    pub created_ms: i64,
    pub duration_ms: u64,
    pub size: u64,
    pub width: u32,
    pub height: u32,
    pub fps: u32,
    pub server: String,
    pub tags: Vec<String>,
    pub favourite: bool,
    /// The project an export was made from (its Studio project id).
    pub project: Option<String>,
}

pub struct Scan {
    pub studio: Vec<StudioItem>,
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
        for (name, info) in read_client_state(&j.paths.jello_dir_for(p)) {
            client.insert((p.id.clone(), name), info);
        }
    }
    let studio = j.profiles.iter().flat_map(|p| read_studio_index(&j.paths, p)).collect();
    Msg::Scan(Scan { studio, shots, client })
}

/// The index Studio rewrites whenever it looks at its library. Entries whose file is gone (binned
/// since) are left out, as is anything that is not one of Studio's kinds of file. Studio is in `jello/` on every
/// version; the old Replay module's recordings are in Jello's folder ([`Paths::jello_dir_for`]).
pub fn read_studio_index(paths: &Paths, profile: &Profile) -> Vec<StudioItem> {
    let root = paths.profile_dir(&profile.id).join("jello").join("studio");
    let replays = paths.jello_dir_for(profile).join("replays");
    let index = root.join("media.json");
    if std::fs::metadata(&index).map_or(true, |m| m.len() > 16 << 20) {
        return Vec::new();
    }
    let Ok(text) = std::fs::read_to_string(&index) else { return Vec::new() };
    let Ok(v) = serde_json::from_str::<serde_json::Value>(text.trim_start_matches('\u{feff}')) else { return Vec::new() };
    let Some(items) = v.get("items").and_then(|i| i.as_array()) else { return Vec::new() };
    items
        .iter()
        .filter_map(|o| {
            let text = |k: &str| o.get(k).and_then(|x| x.as_str()).unwrap_or_default().to_string();
            let number = |k: &str| o.get(k).and_then(|x| x.as_u64()).unwrap_or(0);
            let (id, kind) = (text("id"), text("kind"));
            if !matches!(kind.as_str(), "replay" | "clip" | "project" | "export") {
                return None;
            }
            let file = studio_path(&root, &replays, &text("file"))?;
            if !studio_file(&file) || !file.exists() {
                return None;
            }
            // posters are PNGs inside Studio's own folder
            let poster = Some(text("poster"))
                .filter(|p| !p.is_empty() && !p.contains("..") && !Path::new(p).is_absolute() && p.ends_with(".png"))
                .map(|p| root.join(p))
                .filter(|p| p.is_file());
            Some(StudioItem {
                profile_id: profile.id.clone(),
                profile_name: profile.name.clone(),
                title: text("title"),
                server: text("server"),
                created_ms: o.get("createdAt").and_then(|x| x.as_i64()).unwrap_or(0),
                duration_ms: number("durationMs"),
                size: number("sizeBytes"),
                width: number("width") as u32,
                height: number("height") as u32,
                fps: number("fps") as u32,
                tags: o.get("tags").and_then(|t| t.as_array()).map(|a| a.iter().filter_map(|t| t.as_str()).map(String::from).take(16).collect()).unwrap_or_default(),
                favourite: o.get("favourite").and_then(|x| x.as_bool()).unwrap_or(false),
                project: o.get("project").and_then(|x| x.as_str()).filter(|s| !s.is_empty()).map(String::from),
                id,
                kind,
                file,
                poster,
            })
        })
        .collect()
}

/// A path from the index. Relative ones stay inside `root`, except the recordings of the old Replay
/// module, which Studio lists from `replays` (a path relative to Studio's folder, by either of Jello's folder
/// names). Rebuilt from its parts, so it has the
/// separators Explorer expects.
fn studio_path(root: &Path, replays: &Path, id: &str) -> Option<PathBuf> {
    if id.is_empty() {
        return None;
    }
    let p = Path::new(id);
    if p.is_absolute() {
        return Some(p.components().collect());
    }
    let plain = |p: &Path| p.components().all(|c| matches!(c, std::path::Component::Normal(_)));
    let before = format!("../../{OLD_JELLO_DIR}/replays/");
    if let Some(name) = id.strip_prefix("../replays/").or_else(|| id.strip_prefix(before.as_str())) {
        let old = !name.contains(['/', '\\']) && name.ends_with(".sreplay") && plain(Path::new(name));
        return old.then(|| replays.join(name));
    }
    plain(p).then(|| root.join(p.components().collect::<PathBuf>()))
}

/// The kinds of file Studio lists: replays, projects, videos and folders of frames.
pub fn studio_file(p: &Path) -> bool {
    let name = p.file_name().map(|n| n.to_string_lossy().to_ascii_lowercase()).unwrap_or_default();
    [".sreplay", ".json", ".mp4", ".mov", ".webm", ".mkv", "-frames"].iter().any(|e| name.ends_with(e))
}

/// Read `screenshots.json` in Jello's folder as written by the client's `ShotLibrary`:
/// `{"favourites": [file names], "uploads": {file name: {host, url, deleteToken, at}}, "worlds": {...}}`.
/// Read-only, tolerant: anything missing or oddly typed is skipped.
pub fn read_client_state(jello: &Path) -> HashMap<String, ClientInfo> {
    let mut out: HashMap<String, ClientInfo> = HashMap::new();
    let Ok(text) = std::fs::read_to_string(jello.join("screenshots.json")) else { return out };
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

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn index_paths_stay_where_studio_keeps_things() {
        let root = Path::new("game").join("jello").join("studio");
        let replays = Path::new("game").join("jello").join("replays");
        assert_eq!(studio_path(&root, &replays, "exports/a.mp4"), Some(root.join("exports").join("a.mp4")));
        let old = replays.join("a.sreplay");
        assert_eq!(studio_path(&root, &replays, "../replays/a.sreplay").as_ref(), Some(&old));
        assert_eq!(studio_path(&root, &replays, &format!("../../{OLD_JELLO_DIR}/replays/a.sreplay")), Some(old));
        for bad in ["", "../a.mp4", "exports/../../a.mp4", "../config.json", "../../jello/config.json", "../replays/../config.json", "../replays/sub/a.sreplay"] {
            assert_eq!(studio_path(&root, &replays, bad), None, "{bad}");
        }
    }
}
