//! Media: every profile's screenshots and Jello Studio's clips, replays and videos, together, newest
//! first. A day-grouped grid, a side panel for the selected one, a full-size viewer for screenshots
//! (arrows and Esc), and Move to Bin (with a confirm). Screenshots come from each profile's folder;
//! Studio's things from the `media.json` index it writes. Stars set here are the launcher's own
//! (`media-favourites.json`); the game's files are only read, and the launcher never uploads anything.
//! Decoding, downscaling and the thumbnail cache live in `shotload` (off the UI thread).
use crate::launcher::{self, Launcher, Screen};
use crate::shell::{self, Wall};
use crate::shotload::{Loader, Msg, Scan, ThumbJob, Upload, studio_file, thumb_key};
use crate::timefmt;
use jello_core::i18n::fmt;
use jello_core::{Paths, Screenshot, ScreenshotIndex, t};
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets::{self, ButtonKind};
use jello_ui::{Align, Color, Ease, Icon, Id, Image, Key, Rect, TextStyle, Ui, platform};
use std::collections::{HashMap, HashSet};
use std::path::PathBuf;
use std::time::{Duration, Instant};

const WHITE: Color = Color::WHITE;
/// Thumbnails kept on the GPU; the least recently drawn go first.
const KEEP_THUMBS: usize = 320;
const RESCAN: Duration = Duration::from_secs(5);

#[derive(Clone, Copy, PartialEq, Eq)]
enum MediaKind {
    Shot,
    Clip,
    Replay,
    Project,
    Export,
}

impl MediaKind {
    fn badge(self) -> &'static str {
        match self {
            MediaKind::Shot => t!("media.badge.shot"),
            MediaKind::Clip => t!("media.badge.clip"),
            MediaKind::Replay => t!("media.badge.replay"),
            MediaKind::Project => t!("media.badge.project"),
            MediaKind::Export => t!("media.badge.export"),
        }
    }
}

/// What a tile shows.
#[derive(Clone)]
enum Art {
    /// A file the loader decodes, under this key.
    File(String, PathBuf),
    /// Mock data only: a crop of the wallpaper.
    Wallpaper([f32; 4], Color),
    None,
}

#[derive(Clone)]
struct Item {
    /// Stable across rescans, without absolute paths where it can be.
    uid: String,
    kind: MediaKind,
    profile_id: String,
    profile_name: String,
    title: String,
    /// Where it was: a server, or the profile.
    place: String,
    path: PathBuf,
    created_ms: i64,
    size: u64,
    width: u32,
    height: u32,
    fps: u32,
    duration_ms: u64,
    tags: Vec<String>,
    /// Starred in the game.
    game_fav: bool,
    upload: Option<Upload>,
    shot: Option<Screenshot>,
    studio_id: Option<String>,
    project: Option<String>,
    art: Art,
}

enum Thumb {
    Ready { img: Image, last: u64 },
    Failed,
}

struct MediaIcons {
    star: Icon,
    star_line: Icon,
    up: Icon,
    close: Icon,
    left: Icon,
    right: Icon,
    play: Icon,
    folder: Icon,
    image: Icon,
    film: Icon,
    link: Icon,
}

pub struct MediaState {
    loader: Loader,
    icons: MediaIcons,
    items: Vec<Item>,
    /// Stars set here, over the game's.
    stars: HashMap<String, bool>,
    stars_file: PathBuf,
    /// `JELLO_NETWORK_MOCK`: the boards' list instead of this PC's files.
    mock: bool,
    /// Look at the folders again at the next frame.
    pub dirty: bool,
    scanning: bool,
    loaded: bool,
    last_scan: Option<Instant>,
    tab: usize,
    oldest_first: bool,
    sel: Option<String>,
    viewer: bool,
    viewer_t0: f32,
    confirm: bool,
    confirm_t0: f32,
    /// The Share menu is open.
    share: bool,
    error: Option<String>,
    thumbs: HashMap<String, Thumb>,
    /// The decoded (downscaled) image of the selected screenshot: (file, image).
    full: Option<(PathBuf, Image)>,
    full_req: Option<PathBuf>,
    full_failed: Option<PathBuf>,
    frame: u64,
    /// UI time when "Copy" was pressed, for its "Copied" label.
    copied: Option<(f32, bool)>,
}

impl MediaState {
    pub fn new(paths: &Paths, snapshot: bool) -> MediaState {
        let line = |d: &str| Icon::stroke(24.0, 1.9, &[d]);
        let star = "M12 2.5l2.9 6 6.6.9-4.8 4.6 1.2 6.5L12 17.4l-5.9 3.1 1.2-6.5L2.5 9.4l6.6-.9z";
        let icons = MediaIcons {
            star: Icon::fill(24.0, &[star]),
            star_line: line(star),
            up: Icon::stroke(24.0, 2.2, &["M12 15V3M8 7l4-4 4 4M5 12v7h14v-7"]),
            close: Icon::stroke(24.0, 2.2, &["M6 6l12 12M18 6L6 18"]),
            left: Icon::stroke(24.0, 2.4, &["M15 5l-7 7 7 7"]),
            right: Icon::stroke(24.0, 2.4, &["M9 5l7 7-7 7"]),
            play: Icon::fill(24.0, &["M8 5v14l11-7z"]),
            folder: line("M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"),
            image: line("M4 5h16v14H4zM4 16l5-5 4 4 3-3 4 4M9 9.5a.5.5 0 1 0 0 .01"),
            film: line("M4 4h16v16H4zM8 4v16M16 4v16M4 9h4M4 15h4M16 9h4M16 15h4"),
            link: line("M10 14a4 4 0 0 0 5.66 0l3-3a4 4 0 0 0-5.66-5.66l-1 1M14 10a4 4 0 0 0-5.66 0l-3 3a4 4 0 0 0 5.66 5.66l1-1"),
        };
        let stars_file = paths.root().join("media-favourites.json");
        let stars = std::fs::read(&stars_file).ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or_default();
        MediaState {
            loader: Loader::new(paths.root().join("cache").join("thumbnails"), snapshot),
            icons,
            items: Vec::new(),
            stars,
            stars_file,
            mock: std::env::var("JELLO_NETWORK_MOCK").is_ok_and(|v| !v.is_empty() && v != "0"),
            dirty: true,
            scanning: false,
            loaded: false,
            last_scan: None,
            tab: 0,
            oldest_first: false,
            sel: None,
            viewer: false,
            viewer_t0: -10.0,
            confirm: false,
            confirm_t0: -10.0,
            share: false,
            error: None,
            thumbs: HashMap::new(),
            full: None,
            full_req: None,
            full_failed: None,
            frame: 0,
            copied: None,
        }
    }

    pub fn is_mock(&self) -> bool {
        self.mock
    }

    pub fn set_waker(&self, w: jello_ui::Waker) {
        self.loader.set_waker(w);
    }

    /// Opening the screen: no viewer or menu, rescan.
    pub fn enter(&mut self) {
        self.dirty = true;
        self.viewer = false;
        self.confirm = false;
        self.share = false;
        self.error = None;
    }

    fn starred(&self, i: &Item) -> bool {
        self.stars.get(&i.uid).copied().unwrap_or(i.game_fav)
    }

    fn in_tab(&self, i: &Item, tab: usize) -> bool {
        match tab {
            1 => i.kind == MediaKind::Shot,
            2 => i.kind != MediaKind::Shot,
            3 => self.starred(i),
            _ => true,
        }
    }

    fn visible(&self) -> Vec<usize> {
        let mut v: Vec<usize> = (0..self.items.len()).filter(|&i| self.in_tab(&self.items[i], self.tab)).collect();
        v.sort_by_key(|&i| if self.oldest_first { self.items[i].created_ms } else { -self.items[i].created_ms });
        v
    }

    /// The Studio project an export was made from, as the id Studio opens it by, while it is still listed.
    /// Studio marks both with the same `project` value.
    fn project_of(&self, item: &Item) -> Option<String> {
        item.project.as_ref()?;
        if self.mock {
            return item.project.clone();
        }
        let same = |i: &&Item| i.kind == MediaKind::Project && i.profile_id == item.profile_id && i.project == item.project;
        self.items.iter().find(same).and_then(|i| i.studio_id.clone())
    }

    fn toggle_star(&mut self, uid: &str) {
        let Some(i) = self.items.iter().find(|i| i.uid == uid) else { return };
        let on = !self.starred(i);
        self.stars.insert(uid.to_string(), on);
        if self.mock {
            return;
        }
        let tmp = self.stars_file.with_extension("tmp");
        let saved = serde_json::to_vec_pretty(&self.stars).ok().is_some_and(|b| std::fs::write(&tmp, b).is_ok() && std::fs::rename(&tmp, &self.stars_file).is_ok());
        if !saved {
            eprintln!("could not save media-favourites.json");
        }
    }
}

/// Screenshots and Studio's things in one list.
fn gather(scan: Scan, paths: &Paths) -> Vec<Item> {
    let root = paths.root();
    let uid = |p: &std::path::Path| p.strip_prefix(root).unwrap_or(p).to_string_lossy().replace('\\', "/");
    let mut out = Vec::new();
    for s in scan.shots {
        let info = scan.client.get(&(s.profile_id.clone(), s.file_name.clone()));
        out.push(Item {
            uid: uid(&s.path),
            kind: MediaKind::Shot,
            profile_id: s.profile_id.clone(),
            profile_name: s.profile_name.clone(),
            title: s.file_name.rsplit_once('.').map_or(s.file_name.clone(), |(stem, _)| stem.to_string()),
            place: s.profile_name.clone(),
            path: s.path.clone(),
            created_ms: s.modified_secs * 1000,
            size: s.size_bytes,
            width: s.width.unwrap_or(0),
            height: s.height.unwrap_or(0),
            fps: 0,
            duration_ms: 0,
            tags: Vec::new(),
            game_fav: info.is_some_and(|c| c.favourite),
            upload: info.and_then(|c| c.upload.clone()),
            art: Art::File(thumb_key(&s), s.path.clone()),
            shot: Some(s),
            studio_id: None,
            project: None,
        });
    }
    let mut seen = HashSet::new();
    for s in scan.studio {
        // two profiles may export into one folder
        if !seen.insert(s.file.clone()) {
            continue;
        }
        let kind = match s.kind.as_str() {
            "clip" => MediaKind::Clip,
            "replay" => MediaKind::Replay,
            "project" => MediaKind::Project,
            _ => MediaKind::Export,
        };
        let stem = s.file.file_stem().map(|n| n.to_string_lossy().into_owned()).unwrap_or_default();
        out.push(Item {
            uid: uid(&s.file),
            kind,
            profile_id: s.profile_id,
            place: if s.server.is_empty() { s.profile_name.clone() } else { s.server },
            profile_name: s.profile_name,
            title: if s.title.is_empty() { stem } else { s.title },
            art: s.poster.map_or(Art::None, |p| Art::File(format!("{}|{}", p.display(), s.created_ms), p)),
            path: s.file,
            created_ms: s.created_ms,
            size: s.size,
            width: s.width,
            height: s.height,
            fps: s.fps,
            duration_ms: s.duration_ms,
            tags: s.tags,
            game_fav: s.favourite,
            upload: None,
            shot: None,
            studio_id: Some(s.id),
            project: s.project,
        });
    }
    out
}

/// The boards' Media list: nine named items and enough older ones for 47 (31 screenshots, 16 clips).
fn mock_items(now: i64) -> Vec<Item> {
    use MediaKind::{Clip, Export, Shot};
    let plain = Color::WHITE;
    let dusk = Color::rgba(255, 190, 160, 1.0);
    let night = Color::rgba(90, 100, 150, 1.0);
    #[allow(clippy::too_many_arguments)]
    let item = |n: usize, title: &str, kind: MediaKind, days: i64, h: i64, m: i64, secs: u64, place: &str, star: bool, tint: Color| {
        let zoom = [1.0, 0.72, 0.86][n % 3];
        let (w, hh) = (0.5 * zoom, zoom);
        let u = ((n * 17 % 100) as f32 / 100.0) * (1.0 - w);
        let v = (1.0 - hh) * ((n % 4) as f32 / 3.0);
        let export = kind == Export;
        Item {
            uid: format!("mock/{n}"),
            kind,
            profile_id: "default".into(),
            profile_name: "Survival world".into(),
            title: title.into(),
            place: place.into(),
            path: PathBuf::new(),
            created_ms: timefmt::days_ago_at(now, days, h, m),
            size: match kind {
                Shot => 2 << 20,
                Export => 186 << 20,
                _ => 112 << 20,
            },
            width: if export { 3840 } else { 1920 },
            height: if export { 2160 } else { 1080 },
            fps: if export { 60 } else { 0 },
            duration_ms: secs * 1000,
            tags: if export { vec!["cinematic".into(), "music".into(), "atlas".into()] } else { Vec::new() },
            game_fav: star,
            upload: (title == "Dusk glide").then(|| Upload { host: "example".into(), url: "https://example.com/dusk-glide".into(), at: 0 }),
            shot: None,
            studio_id: (kind != Shot).then(|| format!("clips/{n}.sreplay")),
            project: export.then(|| "mock".into()),
            art: Art::Wallpaper([u, v, u + w, v + hh], tint),
        }
    };
    let mut out = vec![
        item(1, "Cherry plateau flyover", Export, 0, 12, 8, 34, "Studio export", false, dusk),
        item(2, "Pixel Peaks, sunset", Shot, 0, 11, 41, 0, "Pixel Peaks", true, plain),
        item(3, "Dab on the plateau", Clip, 0, 11, 36, 12, "Pixel Peaks", false, plain),
        item(4, "Valley at dusk", Shot, 1, 18, 22, 0, "Survival world", false, dusk),
        item(5, "Dusk glide", Clip, 1, 18, 10, 19, "Survival world", false, dusk),
        item(6, "Wardrobe fit check", Shot, 1, 16, 3, 0, "Survival world", true, plain),
        item(7, "Route home", Shot, 3, 21, 30, 0, "Survival world", false, night),
        item(8, "Atlas waypoints", Shot, 3, 20, 12, 0, "Survival world", false, plain),
        item(9, "Night market walk", Clip, 3, 19, 47, 21, "Night Market RP", false, plain),
    ];
    for k in 0..38usize {
        let kind = if k % 3 == 2 && k < 36 { Clip } else { Shot };
        let n = 10 + k;
        out.push(item(n, "Older capture", kind, 5 + (k as i64) / 3, 20 - (k as i64) % 3, 15, if kind == Shot { 0 } else { 18 }, "Survival world", k % 13 == 4, plain));
    }
    out
}

fn gigabytes(bytes: u64) -> String {
    match bytes {
        0..1_048_576 => t!("unit.kb", n = fmt::int(bytes.div_ceil(1024) as i64)),
        1_048_576..1_073_741_824 => t!("unit.mb", n = fmt::int((bytes >> 20) as i64)),
        _ => t!("unit.gb", n = fmt::dec(bytes as f64 / (1u64 << 30) as f64, 1)),
    }
}

fn length(ms: u64) -> String {
    let s = ms / 1000;
    if s >= 3600 { format!("{}:{:02}:{:02}", s / 3600, s / 60 % 60, s % 60) } else { format!("{}:{:02}", s / 60, s % 60) }
}

fn mute(ui: &mut Ui) {
    ui.input.mouse_inside = false;
    ui.input.down = false;
    ui.input.pressed = false;
    ui.input.released = false;
    ui.input.double_click = false;
    ui.input.wheel = 0.0;
    ui.input.keys.clear();
    ui.input.text.clear();
}

/// uv rect that crops an image of aspect `ia` to fill a box of aspect `ba` (CSS `background-size: cover`).
fn cover_uv(ia: f32, ba: f32) -> [f32; 4] {
    if ia > ba {
        let f = ba / ia;
        [(1.0 - f) / 2.0, 0.0, (1.0 + f) / 2.0, 1.0]
    } else {
        let f = ia / ba;
        [0.0, (1.0 - f) / 2.0, 1.0, (1.0 + f) / 2.0]
    }
}

/// The largest rect of aspect `a` inside `area`, centred.
fn fit(area: Rect, a: f32) -> Rect {
    let (w, h) = if area.w / area.h > a { (area.h * a, area.h) } else { (area.w, area.w / a) };
    area.centered(w, h)
}

enum Row {
    Head(f32, String, usize),
    Tiles(f32, usize, usize),
}

fn layout(vis: &[usize], items: &[Item], now: i64, cols: usize, tile_h: f32) -> (Vec<Row>, f32) {
    let mut rows = Vec::new();
    let mut y = 0.0;
    let mut i = 0;
    let mut day = i64::MIN;
    while i < vis.len() {
        let ms = items[vis[i]].created_ms;
        let d = timefmt::day_number(ms);
        if d != day {
            day = d;
            let count = vis.iter().filter(|&&k| timefmt::day_number(items[k].created_ms) == d).count();
            rows.push(Row::Head(y, timefmt::day_heading(ms, now), count));
            y += 25.0;
        }
        let mut n = 0;
        while n < cols && i + n < vis.len() && timefmt::day_number(items[vis[i + n]].created_ms) == d {
            n += 1;
        }
        rows.push(Row::Tiles(y, i, n));
        y += tile_h + 44.0 + 14.0;
        i += n;
    }
    (rows, y)
}

/// A round dark chip with an icon on a picture.
fn chip_icon(ui: &mut Ui, r: Rect, icon: &Icon, size: f32, color: Color) {
    ui.rect(r, &BoxStyle::solid(Color::rgba(10, 18, 32, 0.72)).radius(r.h * 0.5));
    ui.icon(icon, r, size, color);
}

/// The "From Studio" / "Screenshot" / "Clip" pill in a picture's corner.
fn kind_badge(ui: &mut Ui, icon: &Icon, x: f32, y: f32, label: &str) {
    let ts = TextStyle::new(11.0, WHITE).weight(600);
    let w = ui.measure(label, &ts).ceil() + 30.0;
    let r = Rect::new(x, y, w, 22.0);
    ui.rect(r, &BoxStyle::solid(Color::rgba(10, 18, 32, 0.72)).radius(11.0));
    ui.icon(icon, Rect::new(r.x + 8.0, r.y, 12.0, r.h), 12.0, WHITE);
    ui.text(Rect::new(r.x + 23.0, r.y, w - 23.0, r.h), label, &ts);
}

fn duration_pill(ui: &mut Ui, picture: Rect, ms: u64) {
    if ms == 0 {
        return;
    }
    let text = length(ms);
    let ts = TextStyle::new(11.0, WHITE).weight(600);
    let w = ui.measure(&text, &ts).ceil() + 14.0;
    let r = Rect::new(picture.right() - 8.0 - w, picture.bottom() - 8.0 - 20.0, w, 20.0);
    ui.rect(r, &BoxStyle::solid(Color::rgba(10, 18, 32, 0.72)).radius(10.0));
    ui.text(r, &text, &ts.align(Align::Center));
}

fn play_circle(ui: &mut Ui, icon: &Icon, picture: Rect, d: f32) {
    let r = picture.centered(d, d);
    ui.rect(r, &BoxStyle::solid(Color::white(0.92)).radius(d * 0.5).shadow(3.0, 12.0, Color::black(0.3)));
    ui.icon(icon, r.translate(d * 0.03, 0.0), d * 0.48, Color::hex(0x1d1d1f));
}

/// Draw an item's picture, or a quiet placeholder until it has one.
fn picture(ui: &mut Ui, thumbs: &mut HashMap<String, Thumb>, layers: &[Image; 3], frame: u64, art: &Art, r: Rect, radius: f32) {
    match art {
        Art::Wallpaper(uv, tint) => {
            for layer in layers {
                ui.image(*layer, r, *uv, *tint, radius);
            }
        }
        Art::File(key, _) => match thumbs.get_mut(key) {
            Some(Thumb::Ready { img, last }) => {
                *last = frame;
                let ia = img.w / img.h;
                ui.image(*img, r, cover_uv(ia, r.w / r.h), WHITE, radius);
            }
            Some(Thumb::Failed) => {
                ui.rect(r, &BoxStyle::solid(Color::white(0.10)).radius(radius));
                ui.text(r, t!("media.no_preview"), &TextStyle::new(11.0, Color::white(0.6)).align(Align::Center));
            }
            None => ui.rect(r, &BoxStyle::solid(Color::white(0.10)).radius(radius)),
        },
        Art::None => ui.rect(r, &BoxStyle::gradient(150.0, Color::rgba(61, 120, 190, 0.45), Color::rgba(20, 40, 70, 0.55)).radius(radius)),
    }
}

/// Remove stale GPU images beyond [`KEEP_THUMBS`], oldest-drawn first.
fn evict(st: &mut MediaState, ui: &mut Ui) {
    let ready = st.thumbs.values().filter(|t| matches!(t, Thumb::Ready { .. })).count();
    if ready <= KEEP_THUMBS {
        return;
    }
    let mut order: Vec<(u64, String)> = st
        .thumbs
        .iter()
        .filter_map(|(k, t)| if let Thumb::Ready { last, .. } = t { Some((*last, k.clone())) } else { None })
        .filter(|(last, _)| *last + 2 < st.frame)
        .collect();
    order.sort();
    for (_, k) in order.into_iter().take(ready - KEEP_THUMBS) {
        if let Some(Thumb::Ready { img, .. }) = st.thumbs.remove(&k) {
            ui.free_image(img);
        }
    }
}

fn pump(st: &mut MediaState, ui: &mut Ui, paths: &Paths) {
    while let Ok(m) = st.loader.rx.try_recv() {
        match m {
            Msg::Scan(s) => {
                st.items = gather(s, paths);
                st.scanning = false;
                st.loaded = true;
            }
            Msg::Thumb { key, rgba, w, h } => {
                let img = ui.upload_image(rgba, w, h);
                if let Some(Thumb::Ready { img: old, .. }) = st.thumbs.insert(key, Thumb::Ready { img, last: st.frame }) {
                    ui.free_image(old);
                }
            }
            Msg::ThumbFailed { key } => {
                st.thumbs.insert(key, Thumb::Failed);
            }
            Msg::Full { path, rgba, w, h } => {
                if st.full_req.as_ref() == Some(&path) {
                    let img = ui.upload_image(rgba, w, h);
                    if let Some((_, old)) = st.full.replace((path, img)) {
                        ui.free_image(old);
                    }
                }
            }
            Msg::FullFailed { path } => st.full_failed = Some(path),
        }
    }
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum Act {
    None,
    /// The big button: view, play or open in Studio, by kind.
    Primary,
    /// Play an exported video (the button over its preview).
    Play,
    Close,
    Prev,
    Next,
    Copy,
    CopyLink,
    Folder,
    OpenFolder,
    Star,
    Bin,
    BinConfirmed,
    BinCancel,
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Blurred);
    let layers = l.assets.as_ref().unwrap().layers;
    let modal = l.media.viewer || l.media.confirm;
    let menu = l.media.share;
    let saved_input = ui.input.clone();
    if modal || menu {
        mute(ui);
    }
    let mut go = l.sidebar(ui, Some(3), false, true);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);

    let sz = ui.size();
    let now_ui = ui.time();
    let now_ms = timefmt::now_ms();
    let paths = l.paths.clone();
    let st = &mut l.media;
    st.frame += 1;

    // ---- data ---------------------------------------------------------------------------------
    if st.mock {
        if !st.loaded {
            st.items = mock_items(now_ms);
            st.loaded = true;
        }
    } else {
        if !st.scanning && (st.dirty || st.last_scan.is_none_or(|t| t.elapsed() > RESCAN)) {
            st.dirty = false;
            st.scanning = true;
            st.last_scan = Some(Instant::now());
            st.loader.scan(&paths, l.profiles.list());
        }
        pump(st, ui, &paths);
        ui.request_frame_in(RESCAN.as_secs_f32());
    }

    let vis = st.visible();
    if st.sel.as_ref().is_none_or(|u| !vis.iter().any(|&i| &st.items[i].uid == u)) {
        st.sel = vis.first().map(|&i| st.items[i].uid.clone());
    }
    let sel_vi = st.sel.as_ref().and_then(|u| vis.iter().position(|&i| &st.items[i].uid == u));
    let sel: Option<Item> = sel_vi.map(|v| st.items[vis[v]].clone());
    // the viewer / panel image of a selected screenshot
    let want = sel.as_ref().filter(|i| i.kind == MediaKind::Shot && !st.mock).map(|i| i.path.clone());
    if st.full_req != want {
        st.full_req = want.clone();
        st.full_failed = None;
        st.loader.want_full(want);
    }

    let panel = Rect::new(252.0, 72.0, sz.x - 270.0, sz.y - 90.0);
    let side_w = if panel.w >= 900.0 { 350.0 } else { 290.0 };
    let side = Rect::new(panel.right() - side_w, panel.y, side_w, panel.h);
    let x = panel.x + 26.0;
    let w = panel.w - side_w - 52.0;
    let mut act = Act::None;

    let xf = ui.rise(12.0, 0.05, 0.5, Ease::SPRING);
    ui.with_xf(xf, |ui| {
        ui.rect(panel, &style::dark_panel(22.0));
        ui.rect(Rect::new(side.x, panel.y, 1.0, panel.h), &BoxStyle::solid(Color::white(0.14)));

        // ---- heading --------------------------------------------------------------------------
        ui.text(Rect::new(x, panel.y + 20.0, w - 140.0, 44.0), t!("media.title"), &TextStyle::new(34.0, WHITE).weight(600));
        let total: u64 = st.items.iter().map(|i| i.size).sum();
        let sub = match st.items.len() {
            0 if !st.loaded => t!("media.subtitle").to_string(),
            n => t!("media.subtitle.items", count = n, size = gigabytes(total)),
        };
        ui.text(Rect::new(x, panel.y + 68.0, w, 18.0), &sub, &TextStyle::new(14.0, Color::white(0.7)).ellipsis());
        let (open_label, open_style) = (t!("media.open_folder"), TextStyle::new(13.0, WHITE).weight(500));
        let open_w = (ui.measure(open_label, &open_style).ceil() + 36.0 + 18.0).max(127.0);
        let open = Rect::new(x + w - open_w, panel.y + 25.0, open_w, 34.0);
        let oid = Id::new("media.openfolder");
        let resp = ui.interact(oid, open);
        let h = ui.hover_t(oid, resp.hovered);
        ui.rect(open, &BoxStyle::solid(Color::white(0.10 + 0.08 * h)).radius(17.0).border(1.0, Color::white(0.30)));
        ui.icon(&st.icons.folder, Rect::new(open.x + 16.0, open.y, 14.0, open.h), 14.0, WHITE);
        ui.text(Rect::new(open.x + 36.0, open.y, open.w - 36.0, open.h), open_label, &open_style);
        if resp.clicked {
            act = Act::OpenFolder;
        }

        // ---- tabs -----------------------------------------------------------------------------
        let tabs = [t!("media.tab.all"), t!("media.tab.shots"), t!("media.tab.clips"), t!("media.tab.favourites")];
        let counts: Vec<String> = (0..tabs.len()).map(|t| fmt::int(st.items.iter().filter(|i| st.in_tab(i, t)).count() as i64)).collect();
        let label = |t: usize| TextStyle::new(13.5, WHITE).weight(if st.tab == t { 600 } else { 500 });
        let mut widths = Vec::new();
        for (t, name) in tabs.iter().enumerate() {
            let a = ui.measure(name, &label(t)).ceil();
            let b = ui.measure(&counts[t], &TextStyle::new(12.0, WHITE)).ceil();
            widths.push(a + b + 5.0 + 24.0);
        }
        let ty = panel.y + 100.0;
        let strip = Rect::new(x, ty, widths.iter().sum::<f32>() + 6.0, 36.0);
        ui.rect(strip, &BoxStyle::solid(Color::white(0.09)).radius(18.0));
        let mut tx = x + 3.0;
        let mut picked = None;
        for (t, name) in tabs.iter().enumerate() {
            let r = Rect::new(tx, ty + 3.0, widths[t], 30.0);
            let id = Id::new("media.tab").with(t);
            let resp = ui.interact(id, r);
            let h = ui.hover_t(id, resp.hovered);
            let on = st.tab == t;
            if on {
                ui.rect(r, &BoxStyle::solid(WHITE).radius(15.0));
            } else if h > 0.0 {
                ui.rect(r, &BoxStyle::solid(Color::white(0.08 * h)).radius(15.0));
            }
            let ink = if on { Color::hex(0x10243a) } else { WHITE };
            let a = ui.measure(name, &label(t)).ceil();
            ui.text(Rect::new(r.x + 12.0, r.y, a + 2.0, r.h), name, &label(t).color(ink));
            ui.text(Rect::new(r.x + 17.0 + a, r.y, r.w - a - 17.0, r.h), &counts[t], &TextStyle::new(12.0, ink.mul_alpha(0.62)));
            if resp.clicked && !on {
                picked = Some(t);
            }
            tx += widths[t];
        }
        let order = if st.oldest_first { t!("media.sort.oldest") } else { t!("media.sort.newest") };
        let os = TextStyle::new(13.0, Color::white(0.85));
        let ow = ui.measure(order, &os).ceil() + 18.0;
        let ord = Rect::new(x + w - ow, ty + 3.0, ow, 30.0);
        if ord.x > strip.right() + 8.0 {
            let resp = ui.interact(Id::new("media.order"), ord);
            ui.text(Rect::new(ord.x, ord.y, ow - 14.0, ord.h), order, &os);
            ui.icon(&l.icons.chevron_down, Rect::new(ord.right() - 12.0, ord.y, 12.0, ord.h), 12.0, Color::white(0.85));
            if resp.clicked {
                st.oldest_first = !st.oldest_first;
            }
        }
        if let Some(t) = picked {
            st.tab = t;
        }

        // ---- the grid -------------------------------------------------------------------------
        let view = Rect::new(x, panel.y + 140.0, w + 12.0, panel.h - 150.0);
        let gap = 16.0;
        let cols = (((w + gap) / (150.0 + gap)).floor() as usize).max(1);
        let cell_w = (w - gap * (cols as f32 - 1.0)) / cols as f32;
        let tile_h = (cell_w * 9.0 / 16.0).round();
        let (rows, content_h) = layout(&vis, &st.items, now_ms, cols, tile_h);
        let mut wanted: Vec<ThumbJob> = Vec::new();
        let (mut clicked, mut opened): (Option<usize>, Option<usize>) = (None, None);
        let frame_no = st.frame;
        if vis.is_empty() {
            if st.loaded {
                let (title, body) = match st.tab {
                    1 => (t!("media.empty.shots.title"), t!("media.empty.shots.text")),
                    2 => (t!("media.empty.clips.title"), t!("media.empty.clips.text")),
                    3 => (t!("media.empty.favourites.title"), t!("media.empty.favourites.text")),
                    _ => (t!("media.empty.all.title"), t!("media.empty.all.text")),
                };
                ui.text(Rect::new(x, view.y + 60.0, w, 24.0), title, &TextStyle::new(17.0, WHITE).weight(500).align(Align::Center));
                ui.text(Rect::new(x + 30.0, view.y + 92.0, w - 60.0, 44.0), body, &TextStyle::new(13.0, Color::white(0.75)).align(Align::Center).wrap().top().line(19.0));
            }
        } else {
            widgets::scroll_view(ui, Id::new("media.scroll").with((st.tab, st.oldest_first)), view, content_h, |ui, off| {
                let y0 = view.y - off;
                for row in &rows {
                    match row {
                        Row::Head(y, text, count) => {
                            let r = Rect::new(x, y0 + y, w, 16.0);
                            if r.bottom() >= view.y && r.y <= view.bottom() {
                                let hs = TextStyle::new(12.0, Color::white(0.82)).weight(600).spacing(0.5);
                                ui.text(r, text, &hs);
                                let tw = ui.measure(text, &hs).ceil();
                                ui.text(Rect::new(r.x + tw + 8.0, r.y, 60.0, r.h), &fmt::int(*count as i64), &TextStyle::new(12.0, Color::white(0.55)));
                            }
                        }
                        Row::Tiles(y, first, n) => {
                            let ry = y0 + y;
                            // load what is on screen plus a row either side
                            let near = ry + tile_h >= view.y - tile_h - 60.0 && ry <= view.bottom() + tile_h + 60.0;
                            if !near {
                                continue;
                            }
                            let shown = ry + tile_h + 44.0 >= view.y - 4.0 && ry <= view.bottom() + 4.0;
                            for k in 0..*n {
                                let vi = first + k;
                                let item = &st.items[vis[vi]];
                                if let Art::File(key, path) = &item.art
                                    && !st.thumbs.contains_key(key)
                                {
                                    wanted.push(ThumbJob { key: key.clone(), path: path.clone() });
                                }
                                if !shown {
                                    continue;
                                }
                                let r = Rect::new(x + k as f32 * (cell_w + gap), ry, cell_w, tile_h);
                                let id = Id::new("media.tile").with(item.uid.as_str());
                                let resp = ui.interact(id, r);
                                let hv = ui.hover_t(id, resp.hovered);
                                if resp.clicked {
                                    clicked = Some(vi);
                                }
                                if resp.hovered && ui.input.double_click {
                                    opened = Some(vi);
                                }
                                let selected = st.sel.as_ref() == Some(&item.uid);
                                picture(ui, &mut st.thumbs, &layers, frame_no, &item.art, r, 12.0);
                                if hv > 0.001 {
                                    ui.rect(r, &BoxStyle::solid(Color::white(0.07 * hv)).radius(12.0));
                                }
                                if selected {
                                    ui.rect(r.inset(-2.0), &BoxStyle::solid(Color::TRANSPARENT).radius(14.0).border(2.0, Color::hex(0x57aeff)));
                                }
                                let icon = match item.kind {
                                    MediaKind::Shot => &st.icons.image,
                                    MediaKind::Export => &l.icons.sparkle,
                                    _ => &st.icons.film,
                                };
                                kind_badge(ui, icon, r.x + 8.0, r.y + 8.0, item.kind.badge());
                                let fav = st.stars.get(&item.uid).copied().unwrap_or(item.game_fav);
                                let corner = Rect::new(r.right() - 8.0 - 26.0, r.y + 8.0, 26.0, 26.0);
                                if fav {
                                    chip_icon(ui, corner, &st.icons.star, 13.0, Color::hex(0xf5b14a));
                                } else if item.upload.is_some() {
                                    chip_icon(ui, corner, &st.icons.up, 13.0, WHITE);
                                }
                                let studio = matches!(item.kind, MediaKind::Clip | MediaKind::Replay | MediaKind::Project);
                                if studio && resp.hovered {
                                    let (open_label, open_style) = (t!("media.open_in_studio"), TextStyle::new(11.5, WHITE).weight(600));
                                    let bw = (ui.measure(open_label, &open_style).ceil() + 38.0).max(118.0).min(r.w - 16.0);
                                    let b = Rect::new(r.x + 8.0, r.bottom() - 34.0, bw, 26.0);
                                    ui.rect(b, &BoxStyle::solid(Color::hex(0x1b74d6)).radius(13.0));
                                    ui.icon(&st.icons.film, Rect::new(b.x + 10.0, b.y, 13.0, b.h), 13.0, WHITE);
                                    ui.text(Rect::new(b.x + 28.0, b.y, b.w - 28.0, b.h), open_label, &open_style.ellipsis());
                                    let bid = id.with("open");
                                    if ui.interact(bid, b).clicked {
                                        clicked = Some(vi);
                                        opened = Some(vi);
                                    }
                                } else if item.kind != MediaKind::Shot {
                                    play_circle(ui, &st.icons.play, r, 30.0);
                                    duration_pill(ui, r, item.duration_ms);
                                }
                                ui.text(Rect::new(r.x, r.bottom() + 6.0, r.w, 17.0), &item.title, &TextStyle::new(13.5, WHITE).weight(500).ellipsis());
                                let what = if item.kind == MediaKind::Export { t!("media.tile.studio_export") } else { item.place.as_str() };
                                let line = format!("{what} · {}", timefmt::clock(item.created_ms));
                                ui.text(Rect::new(r.x, r.bottom() + 24.0, r.w, 16.0), &line, &TextStyle::new(12.0, Color::white(0.66)).ellipsis());
                            }
                        }
                    }
                }
            });
        }
        st.loader.want_thumbs(wanted);
        if let Some(v) = opened.or(clicked) {
            st.sel = Some(st.items[vis[v]].uid.clone());
            if opened.is_some() {
                act = Act::Primary;
            }
        }

        // ---- the side panel -------------------------------------------------------------------
        side_panel(ui, st, [&l.icons.sparkle, &l.icons.chevron_down], &layers, side, sel.as_ref(), now_ms, &mut act);
    });

    // ---- menu, viewer, confirm ----------------------------------------------------------------
    if modal || menu {
        ui.input = saved_input;
    }
    if menu {
        let a = share_menu(ui, &mut l.media, side, sel.as_ref(), now_ui);
        if a != Act::None {
            act = a;
        }
    }
    if modal {
        let a = draw_modals(ui, &mut l.media, sz, &vis, sel_vi, sel.as_ref(), now_ms);
        if a != Act::None {
            act = a;
        }
    }
    let go = run_action(act, ui, l, sel.as_ref(), &vis, sel_vi).or(go);
    evict(&mut l.media, ui);
    shell::window_chrome(ui, tb);
    go
}

/// An exported video opens in the system's player; a folder of frames (no ffmpeg) is shown.
fn play_export(path: &std::path::Path) {
    if path.is_dir() {
        launcher::show_in_folder(path);
    } else {
        crate::backend::open_video(path);
    }
}

/// Where the Share button sits, for the menu. It is wide enough for its label (109 at least).
fn share_button(ui: &mut Ui, side: Rect) -> Rect {
    let w = side.w - 42.0;
    let prev_h = (w * 9.0 / 16.0).min(side.h - 400.0).max(90.0).round();
    let label_w = (ui.measure(t!("media.share"), &TextStyle::new(13.5, WHITE).weight(500)).ceil() + 8.0).max(44.0);
    Rect::new(side.x + 28.0, side.y + 27.0 + prev_h + 68.0 + 4.0 * 28.0 + 12.0 + 24.0 + 15.0 + 56.0, 40.0 + label_w + 25.0, 44.0)
}

#[allow(clippy::too_many_arguments)]
fn side_panel(ui: &mut Ui, st: &mut MediaState, [sparkle, chevron]: [&Icon; 2], layers: &[Image; 3], side: Rect, sel: Option<&Item>, now_ms: i64, act: &mut Act) {
    let (x, w) = (side.x + 28.0, side.w - 42.0);
    let Some(item) = sel else {
        let msg = if st.loaded { t!("media.side.pick") } else { t!("media.side.loading") };
        ui.text(Rect::new(x, side.y + 120.0, w, 40.0), msg, &TextStyle::new(13.0, Color::white(0.75)).align(Align::Center).wrap());
        return;
    };
    let prev_h = (w * 9.0 / 16.0).min(side.h - 400.0).max(90.0).round();
    let prev = Rect::new(x, side.y + 27.0, w, prev_h);
    let id = Id::new("media.preview");
    let resp = ui.interact(id, prev);
    let full = st.full.as_ref().filter(|(p, _)| p == &item.path).map(|(_, i)| *i);
    match full {
        Some(img) => ui.image(img, prev, cover_uv(img.w / img.h, prev.w / prev.h), WHITE, 14.0),
        None => picture(ui, &mut st.thumbs, layers, st.frame, &item.art, prev, 14.0),
    }
    let icon = match item.kind {
        MediaKind::Shot => &st.icons.image,
        MediaKind::Export => sparkle,
        _ => &st.icons.film,
    };
    kind_badge(ui, icon, prev.x + 10.0, prev.y + 10.0, item.kind.badge());
    if item.kind != MediaKind::Shot {
        play_circle(ui, &st.icons.play, prev, 48.0);
        duration_pill(ui, prev, item.duration_ms);
    }
    if resp.clicked {
        // the play button over an exported video plays it; Studio is the button below
        *act = if item.kind == MediaKind::Export { Act::Play } else { Act::Primary };
    }

    let mut y = prev.bottom() + 14.0;
    ui.text(Rect::new(x, y, w, 24.0), &item.title, &TextStyle::new(19.0, WHITE).weight(500).ellipsis());
    let when = timefmt::run_label(item.created_ms, now_ms);
    let from = match item.kind {
        MediaKind::Shot => t!("media.what.shot"),
        MediaKind::Clip => t!("media.what.clip"),
        MediaKind::Replay => t!("media.what.replay"),
        MediaKind::Project => t!("media.what.project"),
        MediaKind::Export => t!("media.what.export"),
    };
    ui.text(Rect::new(x, y + 28.0, w, 17.0), &format!("{from} · {when}"), &TextStyle::new(12.5, Color::white(0.72)).ellipsis());
    y = prev.bottom() + 68.0;

    // ---- facts --------------------------------------------------------------------------------
    let ext = item.path.extension().map(|e| e.to_string_lossy().to_ascii_uppercase());
    let res = match (item.width, item.height) {
        (0, _) | (_, 0) => None,
        (_, 2160) => Some("4K".to_string()),
        (_, 1440) => Some("1440p".to_string()),
        (_, 1080) => Some("1080p".to_string()),
        (w, h) => Some(format!("{w}×{h}")),
    };
    let video = |kind: &str| [Some(kind.to_string()), res.clone(), (item.fps > 0).then(|| t!("media.value.fps", fps = item.fps))].into_iter().flatten().collect::<Vec<_>>().join(" · ");
    let what = match item.kind {
        MediaKind::Shot => (t!("media.fact.image"), video(ext.as_deref().unwrap_or("PNG"))),
        MediaKind::Export if item.path.is_dir() => (t!("media.fact.video"), video(t!("media.value.png_frames"))),
        MediaKind::Export => (t!("media.fact.video"), video(ext.as_deref().unwrap_or("MP4"))),
        MediaKind::Project => (t!("media.fact.kind"), t!("media.what.project").into()),
        _ => (t!("media.fact.kind"), t!("media.value.replay_file").into()),
    };
    let second = match (&item.upload, item.kind) {
        (Some(u), MediaKind::Shot) => (t!("media.fact.uploaded"), if u.at > 0 { format!("{} · {}", u.host, timefmt::run_label(u.at, now_ms)) } else { u.host.clone() }),
        (None, MediaKind::Shot) => (t!("media.fact.place"), item.place.clone()),
        _ => (t!("media.fact.length"), if item.duration_ms > 0 { length(item.duration_ms) } else { "—".into() }),
    };
    let facts = [what, second, (t!("media.fact.size"), gigabytes(item.size)), (t!("media.fact.profile"), item.profile_name.clone())];
    for (i, (name, value)) in facts.iter().enumerate() {
        let r = Rect::new(x, y + i as f32 * 28.0, w, 27.0);
        let name_style = TextStyle::new(13.0, Color::white(0.62));
        ui.text(r, name, &name_style);
        // the value starts after the name, at 70 or further for a long name
        let vx = (ui.measure(name, &name_style).ceil() + 12.0).max(70.0);
        ui.text(Rect::new(r.x + vx, r.y, r.w - vx, r.h), value, &TextStyle::new(13.0, WHITE).align(Align::Right).ellipsis());
        if i < facts.len() - 1 {
            ui.rect(Rect::new(x, r.bottom(), w, 1.0), &BoxStyle::solid(Color::white(0.12)));
        }
    }
    y += 4.0 * 28.0 + 12.0;

    // ---- tags ---------------------------------------------------------------------------------
    let mut tx = x;
    for tag in &item.tags {
        let label = format!("#{tag}");
        let ts = TextStyle::new(12.0, Color::white(0.92));
        let tw = ui.measure(&label, &ts).ceil() + 20.0;
        if tx + tw > x + w {
            break;
        }
        let r = Rect::new(tx, y, tw, 24.0);
        ui.rect(r, &BoxStyle::solid(Color::white(0.11)).radius(12.0));
        ui.text(r, &label, &ts.align(Align::Center));
        tx += tw + 6.0;
    }
    y += 24.0 + 15.0;

    // ---- actions ------------------------------------------------------------------------------
    let main = Rect::new(x, y, w, 46.0);
    let label = match item.kind {
        MediaKind::Shot => t!("media.action.view"),
        MediaKind::Export if st.project_of(item).is_none() && item.path.is_dir() => t!("media.action.frames"),
        MediaKind::Export if st.project_of(item).is_none() => t!("media.action.play"),
        _ => t!("media.open_in_studio"),
    };
    let id = Id::new("media.primary");
    let resp = ui.interact(id, main);
    let h = ui.hover_t(id, resp.hovered);
    ui.rect(main, &style::primary(23.0));
    if h > 0.001 {
        ui.rect(main, &BoxStyle::solid(Color::white(0.10 * h)).radius(23.0));
    }
    let lw = ui.measure(label, &TextStyle::new(14.0, WHITE).weight(600)).ceil();
    let lx = main.x + (main.w - lw - 24.0) * 0.5;
    ui.icon(if item.kind == MediaKind::Shot { &st.icons.image } else { &st.icons.film }, Rect::new(lx, main.y, 16.0, main.h), 16.0, WHITE);
    ui.text(Rect::new(lx + 24.0, main.y, lw + 2.0, main.h), label, &TextStyle::new(14.0, WHITE).weight(600));
    if resp.clicked {
        *act = Act::Primary;
    }

    let share = share_button(ui, side);
    let round = |i: f32| Rect::new(x + w - 44.0 - i * 52.0, share.y, 44.0, 44.0);
    let outline = |ui: &mut Ui, id: Id, r: Rect| {
        let resp = ui.interact(id, r);
        let h = ui.hover_t(id, resp.hovered);
        ui.rect(r, &BoxStyle::solid(Color::white(0.08 + 0.09 * h)).radius(r.h * 0.5).border(1.0, Color::white(0.28)));
        resp.clicked
    };
    if outline(ui, Id::new("media.share"), share) {
        st.share = !st.share;
    }
    ui.icon(&st.icons.up, Rect::new(share.x + 18.0, share.y, 14.0, share.h), 14.0, WHITE);
    ui.text(Rect::new(share.x + 40.0, share.y, share.w - 65.0, share.h), t!("media.share"), &TextStyle::new(13.5, WHITE).weight(500));
    ui.icon(chevron, Rect::new(share.right() - 25.0, share.y, 12.0, share.h), 12.0, Color::white(0.85));
    let fav = st.starred(item);
    if outline(ui, Id::new("media.star"), round(1.0)) {
        *act = Act::Star;
    }
    ui.icon(if fav { &st.icons.star } else { &st.icons.star_line }, round(1.0), 17.0, if fav { Color::hex(0xf5b14a) } else { WHITE });
    if outline(ui, Id::new("media.bin"), round(0.0)) {
        *act = Act::Bin;
    }
    ui.icon(&st.icons.close, round(0.0), 14.0, WHITE);
}

/// The Share menu. A click anywhere else closes it.
fn share_menu(ui: &mut Ui, st: &mut MediaState, side: Rect, sel: Option<&Item>, now_ui: f32) -> Act {
    let Some(item) = sel else {
        st.share = false;
        return Act::None;
    };
    let button = share_button(ui, side);
    let copy = match st.copied {
        Some((t, ok)) if now_ui - t < 1.6 => {
            if ok { t!("media.share.copied") } else { t!("media.share.copy_failed") }
        }
        _ if item.kind == MediaKind::Shot => t!("media.share.copy_image"),
        _ if cfg!(windows) => t!("media.share.copy_file"),
        _ => t!("media.share.copy_path"),
    };
    let mut entries: Vec<(&Icon, &str, Act)> = vec![(&st.icons.image, copy, Act::Copy)];
    if item.upload.is_some() {
        entries.push((&st.icons.link, t!("media.share.copy_link"), Act::CopyLink));
    }
    entries.push((&st.icons.folder, t!("media.share.show_in_folder"), Act::Folder));
    let h = entries.len() as f32 * 36.0 + 18.0;
    let below = button.bottom() + 16.0;
    let y = if below + h <= side.bottom() - 6.0 { below } else { button.y - 10.0 - h };
    let item_style = TextStyle::new(13.5, Color::hex(0x1d1d1f));
    let widest = entries.iter().map(|(_, label, _)| ui.measure(label, &item_style).ceil()).fold(0.0, f32::max);
    let card = Rect::new(button.x, y, (39.0 + widest + 24.0).max(218.0), h);
    ui.layer();
    let mut act = Act::None;
    ui.rect(card, &BoxStyle::solid(Color::WHITE).radius(12.0).shadow(10.0, 34.0, Color::rgba(0, 10, 25, 0.45)));
    for (i, (icon, label, a)) in entries.iter().enumerate() {
        let r = Rect::new(card.x + 6.0, card.y + 9.0 + i as f32 * 36.0, card.w - 12.0, 36.0);
        let id = Id::new("media.menu").with(i);
        let resp = ui.interact(id, r);
        let hv = ui.hover_t(id, resp.hovered);
        if hv > 0.001 {
            ui.rect(r, &BoxStyle::solid(Color::black(0.06 * hv)).radius(8.0));
        }
        ui.icon(icon, Rect::new(r.x + 12.0, r.y, 15.0, r.h), 15.0, Color::hex(0x3a3a40));
        ui.text(Rect::new(r.x + 39.0, r.y, r.w - 39.0, r.h), label, &item_style);
        if resp.clicked {
            act = *a;
        }
    }
    let outside = ui.input.released && !card.contains(ui.input.mouse) && !button.contains(ui.input.mouse);
    let on_button = ui.input.released && button.contains(ui.input.mouse);
    if outside || on_button || ui.input.keys.contains(&Key::Escape) {
        st.share = false;
    }
    act
}

/// The full-size viewer and the Move to Bin confirm, drawn above everything else. Returns what was asked.
#[allow(clippy::too_many_arguments)]
fn draw_modals(ui: &mut Ui, st: &mut MediaState, sz: jello_ui::Vec2, vis: &[usize], sel_vi: Option<usize>, sel: Option<&Item>, now_ms: i64) -> Act {
    let mut act = Act::None;
    let Some(item) = sel else {
        st.viewer = false;
        st.confirm = false;
        return act;
    };
    let full_rect = Rect::new(0.0, 0.0, sz.x, sz.y);
    if st.viewer {
        ui.layer();
        let sc = ui.progress(st.viewer_t0, 0.0, 0.25, Ease::OUT);
        ui.rect(full_rect, &BoxStyle::solid(Color::rgba(2, 10, 18, 0.84 * sc)));
        let back = ui.interact(Id::new("vback"), full_rect);
        let area = Rect::new(84.0, 60.0, sz.x - 168.0, sz.y - 60.0 - 118.0);
        let aspect = if item.height > 0 { item.width as f32 / item.height as f32 } else { 16.0 / 9.0 };
        let full = st.full.as_ref().filter(|(p, _)| p == &item.path).map(|(_, i)| *i);
        let thumb = match &item.art {
            Art::File(key, _) => match st.thumbs.get(key) {
                Some(Thumb::Ready { img, .. }) => Some(*img),
                _ => None,
            },
            _ => None,
        };
        let r = fit(area, full.or(thumb).map(|i| i.w / i.h).unwrap_or(aspect));
        let t0 = st.viewer_t0;
        // the arrows step through the screenshots only
        let shots: Vec<usize> = vis.iter().enumerate().filter(|(_, i)| st.items[**i].kind == MediaKind::Shot).map(|(v, _)| v).collect();
        let at = sel_vi.and_then(|v| shots.iter().position(|&s| s == v)).unwrap_or(0);
        let xf = ui.rise_since(t0, 14.0, 0.0, 0.4, Ease::SPRING);
        ui.with_xf(xf, |ui| {
            ui.interact(Id::new("vimg"), r);
            ui.rect(r.inset(-1.0), &BoxStyle::solid(Color::rgba(0, 0, 0, 0.0)).radius(15.0).shadow(14.0, 50.0, Color::rgba(0, 0, 0, 0.5)));
            match full.or(thumb) {
                Some(img) => ui.image(img, r, [0.0, 0.0, 1.0, 1.0], WHITE, 14.0),
                None => ui.rect(r, &BoxStyle::solid(Color::white(0.10)).radius(14.0)),
            }
            if full.is_none() && st.full_failed.as_ref() == Some(&item.path) {
                ui.text(r, t!("media.viewer.no_preview"), &TextStyle::new(13.0, Color::white(0.75)).align(Align::Center));
            }
        });
        // caption under the image
        let cy = area.bottom() + 16.0;
        let mut meta = timefmt::run_label(item.created_ms, now_ms);
        if item.width > 0 {
            meta.push_str(&format!(" · {}×{}", item.width, item.height));
        }
        let profile = t!("media.viewer.profile", profile = item.profile_name);
        let position = t!("media.viewer.position", index = fmt::int(at as i64 + 1), total = fmt::int(shots.len() as i64));
        meta.push_str(&format!(" · {profile} · {position}"));
        ui.text(Rect::new(0.0, cy, sz.x, 20.0), &item.title, &TextStyle::new(15.0, WHITE).weight(500).align(Align::Center));
        ui.text(Rect::new(0.0, cy + 22.0, sz.x, 16.0), &meta, &TextStyle::new(12.0, Color::white(0.72)).align(Align::Center));
        // arrows and close
        let mid = area.y + area.h / 2.0;
        let round = |ui: &mut Ui, id: Id, r: Rect, icon: &Icon| {
            let resp = ui.interact(id, r);
            let h = ui.hover_t(id, resp.hovered);
            ui.rect(r, &style::glass(r.h * 0.5).border(1.0, Color::white(0.30)));
            if h > 0.001 {
                ui.rect(r, &BoxStyle::solid(Color::white(0.12 * h)).radius(r.h * 0.5));
            }
            ui.icon(icon, r, 18.0, WHITE);
            resp.clicked
        };
        if at > 0 && round(ui, Id::new("vprev"), Rect::new(24.0, mid - 22.0, 44.0, 44.0), &st.icons.left) {
            act = Act::Prev;
        }
        if at + 1 < shots.len() && round(ui, Id::new("vnext"), Rect::new(sz.x - 24.0 - 44.0, mid - 22.0, 44.0, 44.0), &st.icons.right) {
            act = Act::Next;
        }
        if round(ui, Id::new("vclose"), Rect::new(sz.x - 24.0 - 40.0, 48.0, 40.0, 40.0), &st.icons.close) {
            act = Act::Close;
        }
        if !st.confirm {
            for k in ui.input.keys.clone() {
                match k {
                    Key::Escape => act = Act::Close,
                    Key::Left if at > 0 => act = Act::Prev,
                    Key::Right if at + 1 < shots.len() => act = Act::Next,
                    _ => {}
                }
            }
        }
        if back.clicked && !st.confirm && act == Act::None {
            // a click on the dark area closes it, like most galleries
            act = Act::Close;
        }
    }
    if st.confirm {
        ui.layer();
        ui.rect(full_rect, &BoxStyle::solid(Color::rgba(2, 10, 18, 0.55)));
        // the card grows when the text needs more than its two lines
        let (body, body_style) = (t!("media.bin.text"), TextStyle::new(13.0, Color::white(0.75)).wrap().top().line(18.0));
        let cw = 420.0;
        let grow = (ui.text_height(body, &body_style, cw - 48.0).1 - 36.0).max(0.0);
        let ch = if st.error.is_some() { 218.0 } else { 190.0 } + grow;
        let card = Rect::new((sz.x - cw) / 2.0, (sz.y - ch) / 2.0, cw, ch);
        let xf = ui.rise_since(st.confirm_t0, 12.0, 0.0, 0.4, Ease::SPRING);
        ui.with_xf(xf, |ui| {
            ui.rect(card, &style::glass(26.0).shadow(24.0, 70.0, Color::rgba(0, 10, 25, 0.45)));
            let i = card.inset(24.0);
            ui.text(Rect::new(i.x, i.y, i.w, 28.0), t!("media.bin.title"), &TextStyle::new(20.0, WHITE).weight(600));
            ui.text(Rect::new(i.x, i.y + 36.0, i.w, 20.0), &item.title, &TextStyle::new(13.0, Color::white(0.85)).weight(500).ellipsis());
            ui.text(Rect::new(i.x, i.y + 60.0, i.w, 44.0 + grow), body, &body_style);
            let by = card.bottom() - 24.0 - 38.0;
            if let Some(e) = &st.error {
                ui.text(Rect::new(i.x, by - 30.0, i.w, 16.0), e, &TextStyle::new(12.0, Color::hex(0xffb3ad)).ellipsis());
            }
            let (cancel_label, bin_label) = (t!("common.cancel"), t!("media.bin.confirm"));
            let (cw, mw) = (widgets::button_width(ui, cancel_label, 22.0), widgets::button_width(ui, bin_label, 22.0));
            if widgets::button(ui, Id::new("binok"), Rect::new(card.right() - 24.0 - mw, by, mw, 38.0), bin_label, ButtonKind::Danger).clicked {
                act = Act::BinConfirmed;
            }
            if widgets::button(ui, Id::new("bincancel"), Rect::new(card.right() - 24.0 - mw - 10.0 - cw, by, cw, 38.0), cancel_label, ButtonKind::Glass).clicked {
                act = Act::BinCancel;
            }
        });
        if ui.input.keys.contains(&Key::Escape) {
            act = Act::BinCancel;
        }
    }
    act
}

fn run_action(a: Act, ui: &mut Ui, l: &mut Launcher, sel: Option<&Item>, vis: &[usize], sel_vi: Option<usize>) -> Option<Screen> {
    let now = ui.time();
    match a {
        Act::None => {}
        Act::Primary => {
            let item = sel?;
            match item.kind {
                MediaKind::Shot => {
                    l.media.viewer = true;
                    l.media.viewer_t0 = now;
                }
                MediaKind::Export => match l.media.project_of(item) {
                    Some(id) => return l.open_in_studio(&item.profile_id, &id),
                    None => play_export(&item.path),
                },
                _ => return l.open_in_studio(&item.profile_id, item.studio_id.as_deref()?),
            }
        }
        Act::Play => play_export(&sel?.path),
        Act::Close => l.media.viewer = false,
        Act::Prev | Act::Next => {
            let v = sel_vi?;
            let st = &mut l.media;
            let shot = |i: &&usize| st.items[**i].kind == MediaKind::Shot;
            let next = if a == Act::Prev { vis[..v].iter().rev().find(shot) } else { vis[v + 1..].iter().find(shot) };
            if let Some(&i) = next {
                st.sel = Some(st.items[i].uid.clone());
            }
        }
        Act::Copy => {
            let item = sel?;
            let ok = if item.kind == MediaKind::Shot {
                // a one-off decode on the UI thread; a 1080p PNG takes a few tens of milliseconds
                image::open(&item.path).map(|img| img.to_rgba8()).ok().is_some_and(|img| {
                    let (w, h) = img.dimensions();
                    platform::clipboard_set_image(img.as_raw(), w, h)
                })
            } else if cfg!(windows) {
                platform::clipboard_set_file(&item.path)
            } else {
                ui.copy_to_clipboard(item.path.display().to_string());
                true
            };
            l.media.copied = Some((now, ok));
            ui.request_frame_in(1.7);
        }
        Act::CopyLink => {
            if let Some(u) = sel.and_then(|i| i.upload.as_ref()) {
                ui.copy_to_clipboard(u.url.clone());
                l.media.share = false;
                l.show_toast(t!("media.link_copied"));
            }
        }
        Act::Folder => {
            if let Some(i) = sel.filter(|i| !i.path.as_os_str().is_empty()) {
                launcher::show_in_folder(&i.path);
            }
        }
        Act::OpenFolder => {
            if l.media.mock {
                return None;
            }
            let profile = sel.map_or_else(|| l.profiles.selected().id.clone(), |i| i.profile_id.clone());
            let dir = match sel.filter(|i| i.path.is_file()).and_then(|i| i.path.parent()) {
                Some(d) => d.to_path_buf(),
                None => {
                    let d = l.paths.profile_screenshots_dir(&profile);
                    let _ = std::fs::create_dir_all(&d);
                    d
                }
            };
            launcher::show_in_folder(&dir);
        }
        Act::Star => {
            if let Some(i) = sel {
                l.media.toggle_star(&i.uid);
            }
        }
        Act::Bin => {
            let st = &mut l.media;
            st.confirm = true;
            st.confirm_t0 = now;
            st.error = None;
        }
        Act::BinCancel => {
            l.media.confirm = false;
            l.media.error = None;
        }
        Act::BinConfirmed => {
            let item = sel?;
            let done = match &item.shot {
                Some(s) => ScreenshotIndex::delete(&l.paths, s).map(|_| ()).map_err(|e| e.to_string()),
                None if l.media.mock => Ok(()),
                None if studio_file(&item.path) => ScreenshotIndex::bin_file(&l.paths, &item.path).map(|_| ()).map_err(|e| e.to_string()),
                None => Err(t!("media.bin.not_studio").to_string()),
            };
            let st = &mut l.media;
            match done {
                Ok(()) => {
                    st.confirm = false;
                    st.viewer = false;
                    st.error = None;
                    // the neighbour takes over the selection
                    let next = sel_vi.and_then(|v| vis.get(v + 1).or_else(|| v.checked_sub(1).and_then(|p| vis.get(p)))).map(|&i| st.items[i].uid.clone());
                    st.items.retain(|x| x.uid != item.uid);
                    st.sel = next.filter(|u| u != &item.uid);
                    st.dirty = true;
                }
                Err(e) => st.error = Some(t!("media.bin.error", error = e)),
            }
        }
    }
    None
}
