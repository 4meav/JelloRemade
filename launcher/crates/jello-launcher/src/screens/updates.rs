//! Updates: the "update ready / what's new" card and the "Minecraft closed unexpectedly" card from
//! `mock/Updates.dc.html`. The left card is a small state machine over `UpdateState` (up to date, checking,
//! update ready with release notes, downloading, downloaded, and the two error states). The right card is the
//! crash report of the newest run when it crashed, else the installed versions. Checking goes through
//! `updater::UpdateSource`; nothing here makes a request by itself.
use crate::launcher::{Launcher, Screen};
use crate::shell::{self, Wall};
use crate::timefmt;
use crate::updater::{Phase, Release};
use jello_core::{ModList, RunRecord, UpdateChannel};
use jello_ui::style::{self, BoxStyle};
use jello_ui::{Align, Color, Icon, Id, Rect, TextStyle, Ui};

const WHITE: Color = Color::WHITE;
const PAD_X: f32 = 30.0;
const PAD_Y: f32 = 28.0;
const GAP: f32 = 14.0;
/// Tile colours of the release notes, from the mock.
const TILES: [(u32, u32); 4] = [(0xff9a5a, 0xd6456b), (0xf5c542, 0xe0894a), (0x5aa9ff, 0x2f6fd6), (0x7ee8c6, 0x2aa58a)];

pub struct UpdatesUi {
    /// The newest run of the selected profile when it crashed.
    pub crash: Option<RunRecord>,
    copied: Option<f32>,
    warn: Icon,
}

impl UpdatesUi {
    pub fn new() -> Self {
        UpdatesUi { crash: None, copied: None, warn: Icon::stroke(24.0, 2.0, &["M12 3l10 18H2z", "M12 10v5M12 18h.01"]) }
    }
}

/// Opening the screen: look up the crash and the client's version.
pub fn enter(l: &mut Launcher) {
    let pid = l.profiles.selected().id.clone();
    l.updates_ui.crash = l.runlogs.list(&pid).into_iter().next().filter(|r| r.crashed);
    l.updates_ui.copied = None;
    let profile = l.profiles.selected().clone();
    l.updates.client_version = ModList::load(&l.paths, &profile).ok().and_then(|m| m.user.into_iter().find(|u| u.id.as_deref() == Some("sigma")).and_then(|u| u.version));
}

/// A button as drawn in this mock: 38 px pill, 14 px label, border, blue gradient for the main one.
fn btn(ui: &mut Ui, id: Id, r: Rect, label: &str, primary: bool, enabled: bool) -> bool {
    let resp = if enabled { ui.interact(id, r) } else { Default::default() };
    let h = ui.hover_t(id, resp.hovered);
    let radius = r.h * 0.5;
    if primary {
        let mut s = BoxStyle::gradient(180.0, Color::rgba(92, 170, 255, 0.95), Color::rgba(51, 138, 236, 0.95)).radius(radius).border(1.0, Color::white(0.45));
        if !enabled {
            s = s.mul_alpha(0.55);
        }
        ui.rect(r, &s);
    } else {
        ui.rect(r, &BoxStyle::solid(Color::white(0.12)).radius(radius).border(1.0, Color::white(0.30)));
    }
    if h > 0.001 {
        ui.rect(r, &BoxStyle::solid(Color::white(0.10 * h)).radius(radius));
    }
    let a = if enabled { 1.0 } else { 0.6 };
    ui.text(r, label, &TextStyle::new(14.0, Color::white(a)).weight(if primary { 600 } else { 400 }).align(Align::Center));
    resp.clicked
}

fn btn_w(ui: &mut Ui, label: &str, primary: bool) -> f32 {
    ui.measure(label, &TextStyle::new(14.0, WHITE).weight(if primary { 600 } else { 400 })).ceil() + 36.0 + 2.0
}

/// Right-aligned row of buttons at `y`; returns the index clicked.
fn btn_row(ui: &mut Ui, right: f32, y: f32, id: &str, items: &[(&str, bool)], dry: bool, enabled: bool) -> Option<usize> {
    let mut x = right;
    let mut hit = None;
    for (i, (label, primary)) in items.iter().enumerate().rev() {
        let w = btn_w(ui, label, *primary);
        x -= w;
        if !dry && btn(ui, Id::new(id).with(i), Rect::new(x, y, w, 38.0), label, *primary, enabled) {
            hit = Some(i);
        }
        x -= 10.0;
    }
    hit
}

/// A column of text blocks: each call returns the y after it; with `dry` nothing is drawn (to measure first).
struct Col {
    x: f32,
    w: f32,
    y: f32,
    dry: bool,
}

impl Col {
    fn text(&mut self, ui: &mut Ui, s: &str, st: TextStyle, line: f32) {
        let st = st.wrap().top().line(line);
        let h = ui.text_height(s, &st, self.w).1.max(line);
        if !self.dry {
            ui.text(Rect::new(self.x, self.y, self.w, h), s, &st);
        }
        self.y += h + GAP;
    }
    fn eyebrow(&mut self, ui: &mut Ui, s: &str) {
        if !self.dry {
            ui.text(Rect::new(self.x, self.y, self.w, 16.0), s, &TextStyle::new(12.0, Color::white(0.7)).weight(600).spacing(0.5));
        }
        self.y += 16.0 + GAP;
    }
    fn h1(&mut self, ui: &mut Ui, s: &str) {
        self.text(ui, s, TextStyle::new(24.0, WHITE).weight(600), 30.0);
    }
}

fn mb(bytes: u64) -> String {
    if bytes >= 1 << 30 { format!("{:.1} GB", bytes as f64 / (1u64 << 30) as f64) } else { format!("{:.0} MB", bytes as f64 / (1u64 << 20) as f64) }
}

fn progress_bar(ui: &mut Ui, r: Rect, frac: Option<f32>) {
    ui.rect(r, &BoxStyle::solid(Color::white(0.18)).radius(r.h * 0.5));
    let t = ui.time();
    let (x, w) = match frac {
        Some(f) => (r.x, (r.w * f.clamp(0.0, 1.0)).max(r.h)),
        None => {
            // indeterminate: a block sliding back and forth
            let w = r.w * 0.3;
            let p = (t * 0.9).fract();
            let p = if p < 0.5 { p * 2.0 } else { 2.0 - p * 2.0 };
            (r.x + (r.w - w) * p, w)
        }
    };
    ui.with_clip(r, |ui| ui.rect(Rect::new(x, r.y, w, r.h), &BoxStyle::gradient(180.0, Color::rgba(92, 170, 255, 0.95), Color::rgba(51, 138, 236, 0.95)).radius(r.h * 0.5)));
    if frac.is_none() {
        ui.request_frame_in(0.0);
    }
}

fn notes(ui: &mut Ui, c: &mut Col, rel: &Release) {
    const MAX: usize = 5;
    for (i, n) in rel.notes.iter().take(MAX).enumerate() {
        let (tx, bx) = (c.x + 34.0 + 12.0, c.w - 34.0 - 12.0);
        let bh = if n.body.is_empty() { 0.0 } else { ui.text_height(&n.body, &TextStyle::new(13.0, WHITE).wrap().top().line(18.0), bx).1.max(18.0) };
        let h = (20.0 + if bh > 0.0 { 2.0 + bh } else { 0.0 }).max(34.0);
        if !c.dry {
            let (a, b) = TILES[i % TILES.len()];
            ui.rect(Rect::new(c.x, c.y, 34.0, 34.0), &BoxStyle::gradient(135.0, Color::hex(a), Color::hex(b)).radius(10.0));
            ui.text(Rect::new(tx, c.y, bx, 20.0), &n.title, &TextStyle::new(15.0, WHITE).weight(500).ellipsis());
            if bh > 0.0 {
                ui.text(Rect::new(tx, c.y + 22.0, bx, bh), &n.body, &TextStyle::new(13.0, Color::white(0.78)).wrap().top().line(18.0));
            }
        }
        c.y += h + GAP;
    }
    if rel.notes.len() > MAX {
        c.text(ui, &format!("and {} more", rel.notes.len() - MAX), TextStyle::new(13.0, Color::white(0.75)), 18.0);
    }
    if rel.notes.is_empty() {
        c.text(ui, "No release notes were written for this version.", TextStyle::new(13.0, Color::white(0.78)), 18.0);
    }
}

enum Left {
    None,
    Check,
    Update(Release),
    Later,
    Cancel,
    Folder(std::path::PathBuf),
    Done,
}

/// The left card's content. Returns its height (including padding) and what was clicked.
fn left(l: &mut Launcher, ui: &mut Ui, x: f32, y: f32, w: f32, dry: bool) -> (f32, Left) {
    let mut c = Col { x: x + PAD_X, w: w - 2.0 * PAD_X, y: y + PAD_Y, dry };
    let right = x + w - PAD_X;
    let mut act = Left::None;
    let phase = l.updates.phase.clone();
    let now = timefmt::now_ms();
    let channel = if l.settings.updates.channel == UpdateChannel::Beta { "Beta" } else { "Stable" };
    let busy_btn = |ui: &mut Ui, c: &mut Col, items: &[(&str, bool)], id: &str, enabled: bool| btn_row(ui, right, c.y, id, items, c.dry, enabled);
    match &phase {
        Phase::Idle | Phase::UpToDate | Phase::Checking => {
            let (eyebrow, title) = match phase {
                Phase::Checking => ("CHECKING", "Looking for updates…"),
                Phase::UpToDate => ("UP TO DATE", "Jello Launcher is up to date"),
                _ => ("UPDATES", "Check for updates"),
            };
            c.eyebrow(ui, eyebrow);
            c.h1(ui, title);
            let line = match l.updates.checked_ms {
                Some(ms) if !matches!(phase, Phase::Checking) => format!("Version {} · {channel} channel · checked {}", l.updates.current, timefmt::run_label(ms, now).to_lowercase()),
                _ => format!("Version {} · {channel} channel", l.updates.current),
            };
            c.text(ui, &line, TextStyle::new(14.0, Color::white(0.82)), 20.0);
            if matches!(phase, Phase::Checking) {
                if !c.dry {
                    progress_bar(ui, Rect::new(c.x, c.y, c.w, 8.0), None);
                }
                c.y += 8.0 + GAP;
                if busy_btn(ui, &mut c, &[("Cancel", false)], "upcancel", true).is_some() {
                    act = Left::Cancel;
                }
            } else if busy_btn(ui, &mut c, &[("Check for updates", true)], "upcheck", true).is_some() {
                act = Left::Check;
            }
            c.y += 38.0;
        }
        Phase::Available(rel) => {
            c.eyebrow(ui, if rel.prerelease { "BETA UPDATE READY" } else { "UPDATE READY" });
            c.h1(ui, &format!("What's new in Jello {}", rel.version));
            notes(ui, &mut c, rel);
            c.text(ui, "Update now downloads it. Installing it by itself isn't built yet, so for now the file is kept for you.", TextStyle::new(13.0, Color::white(0.75)), 18.0);
            match busy_btn(ui, &mut c, &[("Later", false), ("Update now", true)], "upready", true) {
                Some(0) => act = Left::Later,
                Some(_) => act = Left::Update(rel.clone()),
                None => {}
            }
            c.y += 38.0;
        }
        Phase::Downloading { release, done, total } => {
            c.eyebrow(ui, "DOWNLOADING");
            c.h1(ui, &format!("Downloading Jello {}", release.version));
            let frac = (*total > 0).then(|| *done as f32 / *total as f32);
            if !c.dry {
                progress_bar(ui, Rect::new(c.x, c.y, c.w, 8.0), frac);
            }
            c.y += 8.0 + 10.0;
            let label = match frac {
                Some(f) => format!("{:.0}% · {} of {}", f * 100.0, mb(*done), mb(*total)),
                None => mb(*done),
            };
            c.text(ui, &label, TextStyle::new(13.0, Color::white(0.75)), 18.0);
            if busy_btn(ui, &mut c, &[("Cancel", false)], "upcancel", true).is_some() {
                act = Left::Cancel;
            }
            c.y += 38.0;
        }
        Phase::Downloaded { release, file } => {
            c.eyebrow(ui, "DOWNLOADED");
            c.h1(ui, &format!("Jello {} is downloaded", release.version));
            c.text(ui, "The file is saved in the Jello updates folder. Installing it by itself isn't built yet; it will install the next time you press Play once that works.", TextStyle::new(14.0, Color::white(0.82)), 20.0);
            match busy_btn(ui, &mut c, &[("Show in folder", false), ("Done", true)], "updone", true) {
                Some(0) => act = Left::Folder(file.clone()),
                Some(_) => act = Left::Done,
                None => {}
            }
            c.y += 38.0;
        }
        Phase::Failed { download, error, release } => {
            let icon_y = c.y;
            c.y += 44.0 + GAP;
            c.h1(ui, if *download { "Couldn't download the update" } else { "Couldn't check for updates" });
            c.text(ui, &error.message(), TextStyle::new(15.0, Color::white(0.86)), 21.0);
            if !dry {
                let r = Rect::new(c.x, icon_y, 44.0, 44.0);
                ui.rect(r, &BoxStyle::solid(Color::rgba(255, 170, 80, 0.3)).radius(22.0));
                ui.icon(&l.updates_ui.warn, r, 22.0, Color::hex(0xffd08a));
            }
            let again = if *download { "Try again" } else { "Check again" };
            match busy_btn(ui, &mut c, &[("Close", false), (again, true)], "uperr", true) {
                Some(0) => act = Left::Done,
                Some(_) => act = if *download { release.clone().map_or(Left::Check, Left::Update) } else { Left::Check },
                None => {}
            }
            c.y += 38.0;
        }
    }
    (c.y + PAD_Y - y, act)
}

enum Right {
    None,
    CopyReport,
    OpenLog,
    PlayAgain,
    Settings,
}

fn row_pair(ui: &mut Ui, x: f32, w: f32, y: f32, name: &str, value: &str) {
    ui.text(Rect::new(x, y, w * 0.45, 18.0), name, &TextStyle::new(13.0, Color::white(0.7)));
    ui.text(Rect::new(x + w * 0.4, y, w * 0.6, 18.0), value, &TextStyle::new(14.0, WHITE).align(Align::Right).ellipsis());
}

fn right_card(l: &mut Launcher, ui: &mut Ui, x: f32, y: f32, w: f32, dry: bool) -> (f32, Right) {
    let mut c = Col { x: x + PAD_X, w: w - 2.0 * PAD_X, y: y + PAD_Y, dry };
    let right = x + w - PAD_X;
    let mut act = Right::None;
    if let Some(run) = l.updates_ui.crash.clone() {
        let icon_y = c.y;
        c.y += 44.0 + GAP;
        c.h1(ui, "Minecraft closed unexpectedly");
        let body = match &run.likely_cause {
            Some(cause) => format!("The most likely cause: {}.", cause.trim_end_matches('.')),
            None => "It stopped without saying why. The crash report and the log have the details.".to_string(),
        };
        c.text(ui, &body, TextStyle::new(15.0, Color::white(0.86)), 21.0);
        // "Play without your own mods": the game flow has no switch for it yet, so the row is shown but off and dimmed
        let b = Rect::new(c.x, c.y, c.w, 62.0);
        if !dry {
            ui.rect(b, &BoxStyle::solid(Color::rgba(0, 0, 0, 0.2)).radius(14.0));
            ui.text(Rect::new(b.x + 14.0, b.y + 12.0, b.w - 80.0, 20.0), "Play without your own mods", &TextStyle::new(14.0, Color::white(0.55)));
            ui.text(Rect::new(b.x + 14.0, b.y + 32.0, b.w - 80.0, 16.0), "Coming soon · Jello's built-in mods stay on", &TextStyle::new(12.0, Color::white(0.5)));
            let t = Rect::new(b.right() - 14.0 - 40.0, b.y + 20.0, 40.0, 22.0);
            ui.rect(t, &BoxStyle::solid(Color::white(0.18)).radius(11.0));
            ui.rect(Rect::new(t.x + 2.0, t.y + 2.0, 18.0, 18.0), &BoxStyle::solid(Color::white(0.55)).radius(9.0));
        }
        c.y += 62.0 + GAP;
        let copy = if l.updates_ui.copied.is_some_and(|t| ui.time() - t < 1.6) { "Copied" } else { "Copy report" };
        match btn_row(ui, right, c.y, "crashbtn", &[(copy, false), ("Open log", false), ("Play again", true)], dry, true) {
            Some(0) => act = Right::CopyReport,
            Some(1) => act = Right::OpenLog,
            Some(_) => act = Right::PlayAgain,
            None => {}
        }
        c.y += 38.0;
        if !dry {
            let r = Rect::new(c.x, icon_y, 44.0, 44.0);
            ui.rect(r, &BoxStyle::solid(Color::rgba(255, 170, 80, 0.3)).radius(22.0));
            ui.icon(&l.updates_ui.warn, r, 22.0, Color::hex(0xffd08a));
        }
    } else {
        c.eyebrow(ui, "THIS INSTALL");
        c.h1(ui, "Versions");
        let channel = if l.settings.updates.channel == UpdateChannel::Beta { "Beta" } else { "Stable" };
        let client = l.updates.client_version.clone().unwrap_or_else(|| "Added when you first press Play".into());
        let last = l.updates.checked_ms.map_or("Not yet".to_string(), |ms| timefmt::run_label(ms, timefmt::now_ms()));
        let source = if l.updates.source.is_demo() { "Demo (no update server yet)".to_string() } else { l.updates.source.name().to_string() };
        let rows = [
            ("Jello Launcher", l.updates.current.clone()),
            ("Jello client", client),
            ("Minecraft", l.profiles.selected().version.clone()),
            ("Update channel", channel.to_string()),
            ("Update source", source),
            ("Last checked", last),
        ];
        let b = Rect::new(c.x, c.y, c.w, 14.0 + rows.len() as f32 * 28.0 + 6.0);
        if !dry {
            ui.rect(b, &BoxStyle::solid(Color::rgba(0, 0, 0, 0.2)).radius(14.0));
            for (i, (n, v)) in rows.iter().enumerate() {
                row_pair(ui, b.x + 14.0, b.w - 28.0, b.y + 12.0 + i as f32 * 28.0, n, v);
            }
        }
        c.y += b.h + GAP;
        if let Some(0) = btn_row(ui, right, c.y, "upsettings", &[("Update settings", false)], dry, true) {
            act = Right::Settings;
        }
        c.y += 38.0;
    }
    (c.y + PAD_Y - y, act)
}

fn card(ui: &mut Ui, r: Rect) {
    let mut s = style::glass(28.0).border(1.0, Color::white(0.34)).shadow(24.0, 70.0, Color::rgba(0, 10, 25, 0.45));
    s.fill = [Color::white(0.28), Color::white(0.12), Color::white(0.08)];
    ui.rect(r, &s);
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Shade(0.45));
    let mut go = l.sidebar(ui, None, false, true);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);
    l.updates.pump(timefmt::now_ms());
    if l.updates.busy() {
        ui.request_frame_in(0.25);
    }
    let sz = ui.size();
    let w = ((sz.x - 268.0 - 28.0 - 20.0) / 2.0).clamp(320.0, 470.0);
    let (lx, rx) = (268.0, 268.0 + w + 28.0);

    // left card
    let (h, _) = left(l, ui, lx, 0.0, w, true);
    let lr = Rect::new(lx, 110.0, w, h);
    let xf = ui.pop(lr.center(), 0.0, 0.55);
    let mut lact = Left::None;
    ui.with_xf(xf, |ui| {
        card(ui, lr);
        lact = left(l, ui, lx, lr.y, w, false).1;
    });
    // right card
    let (h, _) = right_card(l, ui, rx, 0.0, w, true);
    let rr = Rect::new(rx, 150.0, w, h);
    let xf = ui.pop(rr.center(), 0.1, 0.55);
    let mut ract = Right::None;
    ui.with_xf(xf, |ui| {
        card(ui, rr);
        ract = right_card(l, ui, rx, rr.y, w, false).1;
    });

    match lact {
        Left::None => {}
        Left::Check => l.updates.check(l.settings.updates.channel),
        Left::Update(rel) => l.updates.download(rel, l.paths.root().join("updates")),
        Left::Later => go = Some(Screen::Home),
        Left::Cancel => l.updates.cancel(),
        Left::Folder(f) => crate::launcher::show_in_folder(&f),
        Left::Done => l.updates.phase = Phase::Idle,
    }
    match ract {
        Right::None => {}
        Right::CopyReport => {
            let text = l
                .updates_ui
                .crash
                .as_ref()
                .and_then(|r| r.crash_report.as_ref().and_then(|p| std::fs::read(p).ok()).map(|b| String::from_utf8_lossy(&b[..b.len().min(256 * 1024)]).into_owned()).or_else(|| r.likely_cause.clone()))
                .unwrap_or_default();
            ui.copy_to_clipboard(text);
            l.updates_ui.copied = Some(ui.time());
            ui.request_frame_in(1.7);
        }
        Right::OpenLog => {
            l.logs.reset_for_profile();
            go = Some(Screen::Logs);
        }
        Right::PlayAgain => l.start_play(),
        Right::Settings => {
            l.settings_ui.tab = 4;
            go = Some(Screen::Settings);
        }
    }
    shell::window_chrome(ui, tb);
    go
}
