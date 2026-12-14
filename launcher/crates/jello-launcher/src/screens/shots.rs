//! Screenshots: every profile's screenshots newest first in a day-grouped thumbnail grid, a side panel for
//! the selected one, a full-size viewer (arrows and Esc), Copy image, Show in folder and Move to Bin
//! (with a confirm). "Uploaded" and "Favourites" come from what the in-game manager wrote to
//! `<profile>/sigma5/screenshots.json` and are read-only here; the launcher never uploads anything.
//! Decoding, downscaling and the thumbnail cache live in `shotload` (off the UI thread).
use crate::launcher::{self, Launcher, Screen};
use crate::shell::{self, Wall};
use crate::shotload::{ClientInfo, Loader, Msg, ThumbJob, thumb_key};
use crate::timefmt;
use jello_core::{Paths, Screenshot, ScreenshotIndex};
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets::{self, ButtonKind};
use jello_ui::{Align, Color, Ease, Icon, Id, Image, Key, Rect, TextStyle, Ui, Xf, platform};
use std::collections::HashMap;
use std::path::PathBuf;
use std::time::{Duration, Instant};

const WHITE: Color = Color::WHITE;
const TABS: [&str; 3] = ["All", "Uploaded", "Favourites"];
/// Thumbnails kept on the GPU; the least recently drawn go first.
const KEEP_THUMBS: usize = 320;
const RESCAN: Duration = Duration::from_secs(5);

enum Thumb {
    Ready { img: Image, last: u64 },
    Failed,
}

struct ShotIcons {
    star: Icon,
    up: Icon,
    expand: Icon,
    close: Icon,
    left: Icon,
    right: Icon,
}

pub struct ShotsState {
    loader: Loader,
    icons: ShotIcons,
    shots: Vec<Screenshot>,
    client: HashMap<(String, String), ClientInfo>,
    /// Look at the folders again at the next frame.
    pub dirty: bool,
    scanning: bool,
    loaded: bool,
    last_scan: Option<Instant>,
    tab: usize,
    sel: Option<PathBuf>,
    viewer: bool,
    viewer_t0: f32,
    confirm: bool,
    confirm_t0: f32,
    error: Option<String>,
    thumbs: HashMap<String, Thumb>,
    /// The decoded (downscaled) image of the selected shot: (file, image).
    full: Option<(PathBuf, Image)>,
    full_req: Option<PathBuf>,
    full_failed: Option<PathBuf>,
    frame: u64,
    /// UI time when "Copy image" was pressed, for its "Copied" label.
    copied: Option<(f32, bool)>,
    copied_link: Option<f32>,
}

impl ShotsState {
    pub fn new(paths: &Paths, snapshot: bool) -> ShotsState {
        let icons = ShotIcons {
            star: Icon::fill(24.0, &["M12 2.5l2.9 6 6.6.9-4.8 4.6 1.2 6.5L12 17.4l-5.9 3.1 1.2-6.5L2.5 9.4l6.6-.9z"]),
            up: Icon::stroke(24.0, 2.4, &["M12 19V5M6 11l6-6 6 6"]),
            expand: Icon::stroke(24.0, 2.0, &["M4 14v6h6M20 10V4h-6M4 20l7-7M20 4l-7 7"]),
            close: Icon::stroke(24.0, 2.2, &["M6 6l12 12M18 6L6 18"]),
            left: Icon::stroke(24.0, 2.4, &["M15 5l-7 7 7 7"]),
            right: Icon::stroke(24.0, 2.4, &["M9 5l7 7-7 7"]),
        };
        ShotsState {
            loader: Loader::new(paths.root().join("cache").join("thumbnails"), snapshot),
            icons,
            shots: Vec::new(),
            client: HashMap::new(),
            dirty: true,
            scanning: false,
            loaded: false,
            last_scan: None,
            tab: 0,
            sel: None,
            viewer: false,
            viewer_t0: -10.0,
            confirm: false,
            confirm_t0: -10.0,
            error: None,
            thumbs: HashMap::new(),
            full: None,
            full_req: None,
            full_failed: None,
            frame: 0,
            copied: None,
            copied_link: None,
        }
    }

    pub fn set_waker(&self, w: jello_ui::Waker) {
        self.loader.set_waker(w);
    }

    /// Opening the screen: show the newest shot, no viewer, rescan.
    pub fn enter(&mut self) {
        self.dirty = true;
        self.viewer = false;
        self.confirm = false;
        self.error = None;
    }

    fn info(&self, s: &Screenshot) -> Option<&ClientInfo> {
        self.client.get(&(s.profile_id.clone(), s.file_name.clone()))
    }

    fn visible(&self) -> Vec<usize> {
        (0..self.shots.len())
            .filter(|&i| match self.tab {
                1 => self.info(&self.shots[i]).is_some_and(|c| c.upload.is_some()),
                2 => self.info(&self.shots[i]).is_some_and(|c| c.favourite),
                _ => true,
            })
            .collect()
    }
}

fn copy_label(copied: Option<(f32, bool)>, now: f32) -> &'static str {
    match copied {
        Some((t, ok)) if now - t < 1.6 => {
            if ok { "Copied" } else { "Couldn't copy" }
        }
        _ => "Copy image",
    }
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
    Head(f32, String),
    Tiles(f32, usize, usize),
}

fn layout(vis: &[usize], shots: &[Screenshot], now: i64, cols: usize, tile_h: f32) -> (Vec<Row>, f32) {
    let mut rows = Vec::new();
    let mut y = 0.0;
    let mut i = 0;
    let mut day = i64::MIN;
    while i < vis.len() {
        let ms = shots[vis[i]].modified_secs * 1000;
        let d = timefmt::day_number(ms);
        if d != day {
            if day != i64::MIN {
                y += 8.0;
            }
            day = d;
            rows.push(Row::Head(y, timefmt::day_heading(ms, now)));
            y += 16.0 + 10.0;
        }
        let mut n = 0;
        while n < cols && i + n < vis.len() && timefmt::day_number(shots[vis[i + n]].modified_secs * 1000) == d {
            n += 1;
        }
        rows.push(Row::Tiles(y, i, n));
        y += tile_h + 10.0;
        i += n;
    }
    (rows, y)
}

fn pill(ui: &mut Ui, id: Id, r: Rect, label: &str, on: bool) -> bool {
    let resp = ui.interact(id, r);
    let h = ui.hover_t(id, resp.hovered);
    let bg = if on { 0.30 } else { 0.10 + 0.08 * h };
    ui.rect(r, &BoxStyle::solid(Color::white(bg)).radius(r.h * 0.5).border(1.0, Color::white(0.30)));
    ui.text(r, label, &TextStyle::new(14.0, WHITE).weight(if on { 600 } else { 400 }).align(Align::Center));
    resp.clicked
}

/// A round glass button with an icon (viewer arrows, close).
fn round_icon(ui: &mut Ui, id: Id, r: Rect, icon: &Icon) -> bool {
    let resp = ui.interact(id, r);
    let h = ui.hover_t(id, resp.hovered);
    ui.rect(r, &style::glass(r.h * 0.5).border(1.0, Color::white(0.30)));
    if h > 0.001 {
        ui.rect(r, &BoxStyle::solid(Color::white(0.12 * h)).radius(r.h * 0.5));
    }
    ui.icon(icon, r, 18.0, WHITE);
    resp.clicked
}

/// Remove stale GPU images beyond [`KEEP_THUMBS`], oldest-drawn first.
fn evict(st: &mut ShotsState, ui: &mut Ui) {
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

fn pump(st: &mut ShotsState, ui: &mut Ui) {
    while let Ok(m) = st.loader.rx.try_recv() {
        match m {
            Msg::Scan(s) => {
                st.shots = s.shots;
                st.client = s.client;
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

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Flat);
    let modal = l.shots.viewer || l.shots.confirm;
    let saved_input = ui.input.clone();
    if modal {
        mute(ui);
    }
    let mut go = l.sidebar(ui, Some(3), false, true);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);
    shell::page_title(ui, "Screenshots", "From every profile, newest first.");

    let sz = ui.size();
    let now_ui = ui.time();
    let now_ms = timefmt::now_ms();
    let paths = l.paths.clone();
    let st = &mut l.shots;
    st.frame += 1;

    // ---- data ---------------------------------------------------------------------------------
    if !st.scanning && (st.dirty || st.last_scan.is_none_or(|t| t.elapsed() > RESCAN)) {
        st.dirty = false;
        st.scanning = true;
        st.last_scan = Some(Instant::now());
        st.loader.scan(&paths, l.profiles.list());
    }
    pump(st, ui);
    ui.request_frame_in(RESCAN.as_secs_f32());

    let vis = st.visible();
    if st.sel.as_ref().is_none_or(|p| !vis.iter().any(|&i| &st.shots[i].path == p)) {
        st.sel = vis.first().map(|&i| st.shots[i].path.clone());
    }
    let sel_vi = st.sel.as_ref().and_then(|p| vis.iter().position(|&i| &st.shots[i].path == p));
    let sel_shot: Option<Screenshot> = sel_vi.map(|v| st.shots[vis[v]].clone());
    // the viewer / panel image for the selection
    if st.full_req != st.sel {
        st.full_req = st.sel.clone();
        st.full_failed = None;
        st.loader.want_full(st.sel.clone());
    }

    // ---- tabs ---------------------------------------------------------------------------------
    let mut x = 262.0;
    for (i, name) in TABS.iter().enumerate() {
        let w = ui.measure(name, &TextStyle::new(14.0, WHITE).weight(if st.tab == i { 600 } else { 400 })).ceil() + 32.0;
        if pill(ui, Id::new("shottab").with(i), Rect::new(x, 96.0, w, 34.0), name, st.tab == i) && st.tab != i {
            st.tab = i;
        }
        x += w + 8.0;
    }

    // ---- the grid -----------------------------------------------------------------------------
    let panel = Rect::new(sz.x - 20.0 - 340.0, 76.0, 340.0, sz.y - 76.0 - 20.0);
    let view = Rect::new(262.0, 146.0, (panel.x - 262.0 - 6.0).max(200.0), sz.y - 146.0 - 20.0);
    let grid_w = view.w - 14.0;
    let cols = (((grid_w + 10.0) / 160.0).floor() as usize).max(3);
    let cell_w = (grid_w - 10.0 * (cols as f32 - 1.0)) / cols as f32;
    let tile_h = (cell_w * 92.0 / 152.0).round();
    let (rows, content_h) = layout(&vis, &st.shots, now_ms, cols, tile_h);
    let mut wanted: Vec<ThumbJob> = Vec::new();
    let mut clicked_tile: Option<usize> = None;
    let mut open_tile: Option<usize> = None;
    let frame_no = st.frame;
    let xf = ui.rise(12.0, 0.1, 0.5, Ease::SPRING);
    let scroll_id = Id::new("shotscroll").with(st.tab);
    let empty = vis.is_empty();
    ui.with_xf(xf, |ui| {
        if empty {
            if st.loaded {
                let (title, body) = match st.tab {
                    1 => ("Nothing uploaded yet", "Uploads are made from the game's Screenshots screen. The ones you make show up here."),
                    2 => ("No favourites yet", "Star a screenshot in the game's Screenshots screen and it shows up here."),
                    _ => ("No screenshots yet", "Press F2 in the game to take one. Screenshots from every profile show up here."),
                };
                let card = Rect::new(262.0, 146.0, grid_w, 130.0);
                ui.rect(card, &style::glass(24.0));
                ui.text(Rect::new(card.x, card.y + 30.0, card.w, 24.0), title, &TextStyle::new(17.0, WHITE).weight(500).align(Align::Center));
                ui.text(Rect::new(card.x + 40.0, card.y + 62.0, card.w - 80.0, 44.0), body, &TextStyle::new(13.0, Color::white(0.75)).align(Align::Center).wrap().top().line(19.0));
            }
            return;
        }
        widgets::scroll_view(ui, scroll_id, view, content_h, |ui, off| {
            let y0 = view.y - off;
            for row in &rows {
                match row {
                    Row::Head(y, text) => {
                        let r = Rect::new(view.x, y0 + y, grid_w, 16.0);
                        if r.bottom() >= view.y && r.y <= view.bottom() {
                            ui.text(r, text, &TextStyle::new(13.0, Color::white(0.75)).weight(600).spacing(0.5));
                        }
                    }
                    Row::Tiles(y, first, n) => {
                        let ry = y0 + y;
                        // load what is on screen plus a row either side
                        let near = ry + tile_h >= view.y - tile_h - 10.0 && ry <= view.bottom() + tile_h + 10.0;
                        let shown = ry + tile_h >= view.y - 4.0 && ry <= view.bottom() + 4.0;
                        if !near {
                            continue;
                        }
                        for k in 0..*n {
                            let vi = first + k;
                            let s = &st.shots[vis[vi]];
                            let r = Rect::new(view.x + k as f32 * (cell_w + 10.0), ry, cell_w, tile_h);
                            let key = thumb_key(s);
                            let state = st.thumbs.get_mut(&key);
                            let has = matches!(state, Some(Thumb::Ready { .. }) | Some(Thumb::Failed));
                            if !has {
                                wanted.push(ThumbJob { key: key.clone(), path: s.path.clone() });
                            }
                            if !shown {
                                continue;
                            }
                            let id = Id::new("shot").with(vi);
                            let resp = ui.interact(id, r);
                            let hv = ui.tween(id.with("hv"), if resp.hovered { 1.0 } else { 0.0 }, 0.2, Ease::SPRING);
                            if resp.clicked {
                                clicked_tile = Some(vi);
                            }
                            if resp.hovered && ui.input.double_click {
                                open_tile = Some(vi);
                            }
                            let selected = st.sel.as_ref() == Some(&s.path);
                            let xf = Xf::scale_about(r.center(), 1.0 + 0.04 * hv);
                            let info = st.client.get(&(s.profile_id.clone(), s.file_name.clone()));
                            let (fav, up) = (info.is_some_and(|c| c.favourite), info.is_some_and(|c| c.upload.is_some()));
                            ui.with_xf(xf, |ui| {
                                match st.thumbs.get_mut(&key) {
                                    Some(Thumb::Ready { img, last }) => {
                                        *last = frame_no;
                                        let ia = img.w / img.h;
                                        ui.image(*img, r, cover_uv(ia, r.w / r.h), WHITE, 14.0);
                                    }
                                    Some(Thumb::Failed) => {
                                        ui.rect(r, &BoxStyle::solid(Color::white(0.10)).radius(14.0));
                                        ui.text(r, "No preview", &TextStyle::new(11.0, Color::white(0.6)).align(Align::Center));
                                    }
                                    None => ui.rect(r, &BoxStyle::solid(Color::white(0.10)).radius(14.0)),
                                }
                                if selected {
                                    ui.rect(r.inset(-4.0), &BoxStyle::solid(Color::TRANSPARENT).radius(16.0).border(2.0, WHITE));
                                }
                                // badges: star for favourites, arrow for uploaded
                                let mut bx = r.x + 7.0;
                                for (on, icon, col) in [(fav, &st.icons.star, Color::hex(0xffd36b)), (up, &st.icons.up, WHITE)] {
                                    if on {
                                        let b = Rect::new(bx, r.bottom() - 7.0 - 18.0, 18.0, 18.0);
                                        ui.rect(b, &BoxStyle::solid(Color::rgba(0, 12, 24, 0.5)).radius(9.0));
                                        ui.icon(icon, b, 11.0, col);
                                        bx += 22.0;
                                    }
                                }
                            });
                        }
                    }
                }
            }
        });
    });
    st.loader.want_thumbs(std::mem::take(&mut wanted));
    if let Some(v) = open_tile.or(clicked_tile) {
        st.sel = Some(st.shots[vis[v]].path.clone());
        if open_tile.is_some() {
            st.viewer = true;
            st.viewer_t0 = now_ui;
        }
    }

    // ---- the side panel -----------------------------------------------------------------------
    let mut act = Act::None;
    let xf = ui.pop(panel.center(), 0.2, 0.6);
    ui.with_xf(xf, |ui| {
        ui.rect(panel, &style::glass(24.0));
        let inner = panel.inset(16.0);
        let Some(s) = &sel_shot else {
            let msg = if st.loaded { "Pick a screenshot to see it here." } else { "Looking for screenshots…" };
            ui.text(Rect::new(inner.x, panel.y + 70.0, inner.w, 40.0), msg, &TextStyle::new(13.0, Color::white(0.75)).align(Align::Center));
            return;
        };
        let prev = Rect::new(inner.x, inner.y, inner.w, 180.0);
        let resp = ui.interact(Id::new("shotprev"), prev);
        let hv = ui.hover_t(Id::new("shotprev"), resp.hovered);
        let full = st.full.as_ref().filter(|(p, _)| p == &s.path).map(|(_, i)| *i);
        let thumb = match st.thumbs.get(&thumb_key(s)) {
            Some(Thumb::Ready { img, .. }) => Some(*img),
            _ => None,
        };
        match full.or(thumb) {
            Some(img) => ui.image(img, prev, cover_uv(img.w / img.h, prev.w / prev.h), WHITE, 14.0),
            None => {
                ui.rect(prev, &BoxStyle::solid(Color::white(0.10)).radius(14.0));
                if st.full_failed.as_ref() == Some(&s.path) {
                    ui.text(prev, "No preview for this file type", &TextStyle::new(12.0, Color::white(0.6)).align(Align::Center));
                }
            }
        }
        if hv > 0.001 {
            let b = Rect::new(prev.right() - 8.0 - 28.0, prev.bottom() - 8.0 - 28.0, 28.0, 28.0);
            ui.rect(b, &BoxStyle::solid(Color::rgba(0, 12, 24, 0.55 * hv)).radius(14.0));
            ui.icon(&st.icons.expand, b, 14.0, Color::white(hv));
        }
        if resp.clicked {
            act = Act::View;
        }
        let mut y = prev.bottom() + 12.0;
        ui.text(Rect::new(inner.x, y, inner.w, 20.0), &s.file_name, &TextStyle::new(15.0, WHITE).weight(500).ellipsis());
        y += 22.0;
        let mut meta = timefmt::run_label(s.modified_secs * 1000, now_ms);
        if let (Some(w), Some(h)) = (s.width, s.height) {
            meta.push_str(&format!(" · {w}×{h}"));
        }
        meta.push_str(&format!(" · {} profile", s.profile_name));
        ui.text(Rect::new(inner.x, y, inner.w, 16.0), &meta, &TextStyle::new(12.0, Color::white(0.72)).ellipsis());
        y += 16.0 + 12.0;

        let bw = (inner.w - 8.0) / 2.0;
        let cell = |i: usize| Rect::new(inner.x + (i % 2) as f32 * (bw + 8.0), y + (i / 2) as f32 * 42.0, bw, 34.0);
        let copy_label = copy_label(st.copied, now_ui);
        if widgets::button(ui, Id::new("shotcopy"), cell(0), copy_label, ButtonKind::Soft).clicked {
            act = Act::Copy;
        }
        let upload = info_of(&st.client, s).and_then(|c| c.upload.as_ref());
        match upload {
            Some(_) => {
                let r = cell(1);
                let resp = ui.interact(Id::new("shotlink"), r);
                let hv = ui.hover_t(Id::new("shotlink"), resp.hovered);
                ui.rect(r, &style::primary(17.0));
                if hv > 0.001 {
                    ui.rect(r, &BoxStyle::solid(Color::white(0.10 * hv)).radius(17.0));
                }
                let lbl = if st.copied_link.is_some_and(|t| now_ui - t < 1.6) { "Link copied" } else { "Copy link" };
                ui.text(r, lbl, &TextStyle::new(13.0, WHITE).weight(600).align(Align::Center));
                if resp.clicked {
                    act = Act::CopyLink;
                }
            }
            None => {
                let r = cell(1);
                ui.rect(r, &BoxStyle::solid(Color::white(0.08)).radius(17.0));
                ui.text(r, "Not uploaded", &TextStyle::new(13.0, Color::white(0.5)).align(Align::Center));
            }
        }
        if widgets::button(ui, Id::new("shotfolder"), cell(2), "Show in folder", ButtonKind::Soft).clicked {
            act = Act::Folder;
        }
        if widgets::button(ui, Id::new("shotbin"), cell(3), "Move to Bin", ButtonKind::Danger).clicked {
            act = Act::Bin;
        }
        y += 42.0 * 2.0 + 4.0;
        if let Some(u) = upload {
            let b = Rect::new(inner.x, y, inner.w, 70.0);
            ui.rect(b, &BoxStyle::solid(Color::rgba(0, 0, 0, 0.2)).radius(14.0));
            let when = if u.at > 0 { format!(" · {}", timefmt::run_label(u.at, now_ms)) } else { String::new() };
            ui.text(Rect::new(b.x + 12.0, b.y + 10.0, b.w - 24.0, 16.0), &format!("Uploaded to {}{}", u.host, when), &TextStyle::new(12.0, Color::white(0.72)).ellipsis());
            ui.text(Rect::new(b.x + 12.0, b.y + 28.0, b.w - 24.0, 18.0), &u.url, &TextStyle::new(13.0, WHITE).weight(500).ellipsis());
            ui.text(Rect::new(b.x + 12.0, b.y + 48.0, b.w - 24.0, 16.0), "Remove it from the game's Screenshots screen", &TextStyle::new(12.0, Color::white(0.7)).ellipsis());
        }
        let note = "Uploading happens in the game. Here you can look, copy, find the file or move it to the Bin.";
        let nh = ui.text_height(note, &TextStyle::new(11.0, WHITE).wrap().line(16.0), inner.w).1;
        ui.text(Rect::new(inner.x, inner.bottom() - nh, inner.w, nh), note, &TextStyle::new(11.0, Color::white(0.68)).wrap().top().line(16.0));
    });

    // ---- actions ------------------------------------------------------------------------------
    if modal {
        ui.input = saved_input.clone();
    }
    let mut act2 = Act::None;
    if modal {
        act2 = draw_modals(ui, st, sz, &vis, sel_vi, sel_shot.as_ref(), now_ms, now_ui);
    }
    let a = if matches!(act2, Act::None) { act } else { act2 };
    run_action(a, ui, l, sel_shot.as_ref(), &vis, sel_vi);
    evict(&mut l.shots, ui);
    shell::window_chrome(ui, tb);
    go
}

fn info_of<'a>(c: &'a HashMap<(String, String), ClientInfo>, s: &Screenshot) -> Option<&'a ClientInfo> {
    c.get(&(s.profile_id.clone(), s.file_name.clone()))
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum Act {
    None,
    View,
    Close,
    Prev,
    Next,
    Copy,
    CopyLink,
    Folder,
    Bin,
    BinConfirmed,
    BinCancel,
}

/// The viewer and the Move to Bin confirm, drawn above everything else. Returns what was asked.
#[allow(clippy::too_many_arguments)]
fn draw_modals(ui: &mut Ui, st: &mut ShotsState, sz: jello_ui::Vec2, vis: &[usize], sel_vi: Option<usize>, sel: Option<&Screenshot>, now_ms: i64, now_ui: f32) -> Act {
    let mut act = Act::None;
    let Some(s) = sel else {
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
        let aspect = match (s.width, s.height) {
            (Some(w), Some(h)) if h > 0 => w as f32 / h as f32,
            _ => 16.0 / 9.0,
        };
        let full = st.full.as_ref().filter(|(p, _)| p == &s.path).map(|(_, i)| *i);
        let thumb = match st.thumbs.get(&thumb_key(s)) {
            Some(Thumb::Ready { img, .. }) => Some(*img),
            _ => None,
        };
        let img_aspect = full.or(thumb).map(|i| i.w / i.h).unwrap_or(aspect);
        let r = fit(area, img_aspect);
        let t0 = st.viewer_t0;
        let xf = ui.rise_since(t0, 14.0, 0.0, 0.4, Ease::SPRING);
        ui.with_xf(xf, |ui| {
            ui.interact(Id::new("vimg"), r);
            ui.rect(r.inset(-1.0), &BoxStyle::solid(Color::rgba(0, 0, 0, 0.0)).radius(15.0).shadow(14.0, 50.0, Color::rgba(0, 0, 0, 0.5)));
            match full.or(thumb) {
                Some(img) => ui.image(img, r, [0.0, 0.0, 1.0, 1.0], WHITE, 14.0),
                None => ui.rect(r, &BoxStyle::solid(Color::white(0.10)).radius(14.0)),
            }
            if full.is_none() && st.full_failed.as_ref() == Some(&s.path) {
                ui.text(r, "This file can't be previewed here", &TextStyle::new(13.0, Color::white(0.75)).align(Align::Center));
            }
        });
        // caption and actions under the image
        let cy = area.bottom() + 16.0;
        let n = vis.len();
        let at = sel_vi.unwrap_or(0);
        let mut meta = timefmt::run_label(s.modified_secs * 1000, now_ms);
        if let (Some(w), Some(h)) = (s.width, s.height) {
            meta.push_str(&format!(" · {w}×{h}"));
        }
        meta.push_str(&format!(" · {} profile · {} of {}", s.profile_name, at + 1, n));
        ui.text(Rect::new(0.0, cy, sz.x, 20.0), &s.file_name, &TextStyle::new(15.0, WHITE).weight(500).align(Align::Center));
        ui.text(Rect::new(0.0, cy + 22.0, sz.x, 16.0), &meta, &TextStyle::new(12.0, Color::white(0.72)).align(Align::Center));
        let labels = [(copy_label(st.copied, now_ui), ButtonKind::Glass, Act::Copy), ("Show in folder", ButtonKind::Glass, Act::Folder), ("Move to Bin", ButtonKind::Danger, Act::Bin)];
        let ws: Vec<f32> = labels.iter().map(|(t, ..)| widgets::button_width(ui, t, 20.0)).collect();
        let total = ws.iter().sum::<f32>() + 8.0 * 2.0;
        let mut bx = (sz.x - total) / 2.0;
        for (i, (t, kind, a)) in labels.iter().enumerate() {
            if widgets::button(ui, Id::new("vbtn").with(i), Rect::new(bx, cy + 48.0, ws[i], 34.0), t, *kind).clicked {
                act = *a;
            }
            bx += ws[i] + 8.0;
        }
        // arrows and close
        let mid = area.y + area.h / 2.0;
        if at > 0 && round_icon(ui, Id::new("vprev"), Rect::new(24.0, mid - 22.0, 44.0, 44.0), &st.icons.left) {
            act = Act::Prev;
        }
        if at + 1 < n && round_icon(ui, Id::new("vnext"), Rect::new(sz.x - 24.0 - 44.0, mid - 22.0, 44.0, 44.0), &st.icons.right) {
            act = Act::Next;
        }
        if round_icon(ui, Id::new("vclose"), Rect::new(sz.x - 24.0 - 40.0, 48.0, 40.0, 40.0), &st.icons.close) {
            act = Act::Close;
        }
        if !st.confirm {
            for k in ui.input.keys.clone() {
                match k {
                    Key::Escape => act = Act::Close,
                    Key::Left if at > 0 => act = Act::Prev,
                    Key::Right if at + 1 < n => act = Act::Next,
                    _ => {}
                }
            }
        }
        if back.clicked && !st.confirm {
            // a click on the dark area closes it, like most galleries
            act = Act::Close;
        }
    }
    if st.confirm {
        ui.layer();
        ui.rect(full_rect, &BoxStyle::solid(Color::rgba(2, 10, 18, 0.55)));
        let (cw, ch) = (420.0, if st.error.is_some() { 218.0 } else { 190.0 });
        let card = Rect::new((sz.x - cw) / 2.0, (sz.y - ch) / 2.0, cw, ch);
        let xf = ui.rise_since(st.confirm_t0, 12.0, 0.0, 0.4, Ease::SPRING);
        ui.with_xf(xf, |ui| {
            ui.rect(card, &style::glass(26.0).shadow(24.0, 70.0, Color::rgba(0, 10, 25, 0.45)));
            let i = card.inset(24.0);
            ui.text(Rect::new(i.x, i.y, i.w, 28.0), "Move to the Bin?", &TextStyle::new(20.0, WHITE).weight(600));
            ui.text(Rect::new(i.x, i.y + 36.0, i.w, 20.0), &s.file_name, &TextStyle::new(13.0, Color::white(0.85)).weight(500).ellipsis());
            ui.text(
                Rect::new(i.x, i.y + 60.0, i.w, 44.0),
                "The file moves to the Jello Bin folder. It isn't deleted, and you can move it back from there.",
                &TextStyle::new(13.0, Color::white(0.75)).wrap().top().line(18.0),
            );
            let mut by = card.bottom() - 24.0 - 38.0;
            if let Some(e) = &st.error {
                ui.text(Rect::new(i.x, by - 30.0, i.w, 16.0), e, &TextStyle::new(12.0, Color::hex(0xffb3ad)).ellipsis());
                by = card.bottom() - 24.0 - 38.0;
            }
            let (cw, mw) = (widgets::button_width(ui, "Cancel", 22.0), widgets::button_width(ui, "Move to Bin", 22.0));
            if widgets::button(ui, Id::new("binok"), Rect::new(card.right() - 24.0 - mw, by, mw, 38.0), "Move to Bin", ButtonKind::Danger).clicked {
                act = Act::BinConfirmed;
            }
            if widgets::button(ui, Id::new("bincancel"), Rect::new(card.right() - 24.0 - mw - 10.0 - cw, by, cw, 38.0), "Cancel", ButtonKind::Glass).clicked {
                act = Act::BinCancel;
            }
        });
        if ui.input.keys.contains(&Key::Escape) {
            act = Act::BinCancel;
        }
    }
    act
}

fn run_action(a: Act, ui: &mut Ui, l: &mut Launcher, sel: Option<&Screenshot>, vis: &[usize], sel_vi: Option<usize>) {
    let now = ui.time();
    let st = &mut l.shots;
    let go_to = |st: &mut ShotsState, v: usize| {
        if let Some(&i) = vis.get(v) {
            st.sel = Some(st.shots[i].path.clone());
        }
    };
    match a {
        Act::None => {}
        Act::View => {
            st.viewer = true;
            st.viewer_t0 = now;
        }
        Act::Close => st.viewer = false,
        Act::Prev => {
            if let Some(v) = sel_vi.and_then(|v| v.checked_sub(1)) {
                go_to(st, v);
            }
        }
        Act::Next => {
            if let Some(v) = sel_vi {
                go_to(st, v + 1);
            }
        }
        Act::Copy => {
            if let Some(s) = sel {
                // a one-off decode on the UI thread; a 1080p PNG takes a few tens of milliseconds
                let ok = image::open(&s.path).map(|img| img.to_rgba8()).ok().is_some_and(|img| {
                    let (w, h) = img.dimensions();
                    platform::clipboard_set_image(img.as_raw(), w, h)
                });
                st.copied = Some((now, ok));
                ui.request_frame_in(1.7);
            }
        }
        Act::CopyLink => {
            if let Some(u) = sel.and_then(|s| info_of(&st.client, s)).and_then(|c| c.upload.as_ref()) {
                ui.copy_to_clipboard(u.url.clone());
                st.copied_link = Some(now);
                ui.request_frame_in(1.7);
            }
        }
        Act::Folder => {
            if let Some(s) = sel {
                launcher::show_in_folder(&s.path);
            }
        }
        Act::Bin => {
            st.confirm = true;
            st.confirm_t0 = now;
            st.error = None;
        }
        Act::BinCancel => {
            st.confirm = false;
            st.error = None;
        }
        Act::BinConfirmed => {
            let Some(s) = sel else { return };
            match ScreenshotIndex::delete(&l.paths, s) {
                Ok(_) => {
                    st.confirm = false;
                    st.error = None;
                    // next newer-to-older neighbour takes over the selection
                    let next = sel_vi.and_then(|v| vis.get(v + 1).or_else(|| v.checked_sub(1).and_then(|p| vis.get(p)))).map(|&i| st.shots[i].path.clone());
                    st.shots.retain(|x| x.path != s.path);
                    st.sel = next.filter(|p| p != &s.path);
                    if st.sel.is_none() {
                        st.viewer = false;
                    }
                    st.dirty = true;
                }
                Err(e) => st.error = Some(format!("Couldn't move it: {e}")),
            }
        }
    }
}
