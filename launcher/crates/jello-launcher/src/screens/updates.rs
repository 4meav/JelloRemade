//! Updates: the left card follows the update (`autoupdate-Check`, `-Available`, `-Downloading`, `-UpToDate`, the
//! three cards of `-Problems`); the right card is "Minecraft closed unexpectedly" after a crash, else Versions.
//! Reached from the bell, the pill while it checks or downloads, and Settings.
use crate::launcher::{Launcher, Screen};
use crate::shell::{self, Wall};
use crate::timefmt;
use crate::updater::{self, Fail, Phase, Release, UpdateError};
use jello_core::{ModList, RunRecord, UpdateChannel};
use jello_ui::style::{self, BoxStyle};
use jello_ui::{Align, Color, Icon, Id, Rect, TextStyle, Ui};

const WHITE: Color = Color::WHITE;
const PAD_X: f32 = 30.0;
const PAD_Y: f32 = 30.0;
const GAP: f32 = 14.0;
/// Note tiles: red map, orange people, blue camera, green bubble (the boards' colours).
pub const TILES: [(u32, u32); 4] = [(0xf2777a, 0xd94a5c), (0xf5b35a, 0xe58a35), (0x6aa8ff, 0x3f7be6), (0x6fd9a8, 0x34b07d)];

pub struct UpdatesUi {
    /// The newest run of the selected profile when it crashed.
    pub crash: Option<RunRecord>,
    copied: Option<f32>,
}

impl UpdatesUi {
    pub fn new() -> Self {
        UpdatesUi { crash: None, copied: None }
    }
}

/// Opening the screen: look up the crash and the client's version.
pub fn enter(l: &mut Launcher) {
    let pid = l.profiles.selected().id.clone();
    l.updates_ui.crash = l.runlogs.list(&pid).into_iter().next().filter(|r| r.crashed);
    l.updates_ui.copied = None;
    let profile = l.profiles.selected().clone();
    l.updates.client_version = ModList::load(&l.paths, &profile).ok().and_then(|m| m.user.into_iter().find(|u| matches!(u.id.as_deref(), Some("sigma" | "jello"))).and_then(|u| u.version));
}

pub fn channel_name(c: UpdateChannel) -> &'static str {
    if c == UpdateChannel::Beta { "Beta" } else { "Stable" }
}

/// "Jello 6.0".
pub fn jello(v: &str) -> String {
    format!("Jello {}", updater::short(v))
}

/// The tile icon and colours for a note, by what it is about.
pub fn note_tile(title: &str, i: usize) -> usize {
    let t = title.to_ascii_lowercase();
    if t.contains("atlas") || t.contains("map") {
        0
    } else if t.contains("orbit") || t.contains("network") || t.contains("friend") || t.contains("part") {
        1
    } else if t.contains("studio") || t.contains("replay") || t.contains("video") {
        2
    } else if t.contains("look") || t.contains("style") || t.contains("theme") {
        3
    } else {
        i % 4
    }
}

/// A button as on the boards: 38 px pill, 15 px label, glass or blue, an optional icon before the label.
pub fn btn(ui: &mut Ui, id: Id, r: Rect, icon: Option<&Icon>, label: &str, primary: bool) -> bool {
    let resp = ui.interact(id, r);
    let h = ui.hover_t(id, resp.hovered);
    let radius = r.h * 0.5;
    if primary {
        let s = BoxStyle::gradient(180.0, Color::rgba(92, 170, 255, 0.97), Color::rgba(47, 128, 230, 0.97)).radius(radius).border(1.0, Color::white(0.40)).shadow(6.0, 18.0, Color::rgba(20, 90, 180, 0.35));
        ui.rect(r, &s);
    } else {
        ui.rect(r, &BoxStyle::solid(Color::white(0.10)).radius(radius).border(1.0, Color::white(0.42)));
    }
    if h > 0.001 {
        ui.rect(r, &BoxStyle::solid(Color::white(0.10 * h)).radius(radius));
    }
    let ts = TextStyle::new(15.0, WHITE).weight(600);
    let tw = ui.measure(label, &ts).ceil();
    let iw = if icon.is_some() { 16.0 + 8.0 } else { 0.0 };
    let x0 = r.x + (r.w - tw - iw) * 0.5;
    if let Some(ic) = icon {
        ui.icon(ic, Rect::new(x0, r.y, 16.0, r.h), 16.0, WHITE);
    }
    ui.text(Rect::new(x0 + iw, r.y, tw + 2.0, r.h), label, &ts);
    resp.clicked
}

pub fn btn_w(ui: &mut Ui, label: &str, icon: bool) -> f32 {
    ui.measure(label, &TextStyle::new(15.0, WHITE).weight(600)).ceil() + 44.0 + if icon { 24.0 } else { 0.0 }
}

/// Right-aligned row of buttons at `y`; returns the index clicked.
pub fn btn_row(ui: &mut Ui, right: f32, y: f32, id: &str, items: &[(Option<&Icon>, &str, bool)], dry: bool) -> Option<usize> {
    let mut x = right;
    let mut hit = None;
    for (i, (icon, label, primary)) in items.iter().enumerate().rev() {
        let w = btn_w(ui, label, icon.is_some());
        x -= w;
        if !dry && btn(ui, Id::new(id).with(i), Rect::new(x, y, w, 38.0), *icon, label, *primary) {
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
            ui.text(Rect::new(self.x, self.y, self.w, 16.0), s, &TextStyle::new(12.0, Color::white(0.78)).weight(600).spacing(1.0));
        }
        self.y += 16.0 + 12.0;
    }
    fn h1(&mut self, ui: &mut Ui, s: &str) {
        self.text(ui, s, TextStyle::new(24.0, WHITE).weight(600), 30.0);
        self.y -= 6.0;
    }
    fn body(&mut self, ui: &mut Ui, s: &str) {
        self.text(ui, s, TextStyle::new(15.0, Color::white(0.88)), 22.0);
    }
    fn small(&mut self, ui: &mut Ui, s: &str) {
        self.text(ui, s, TextStyle::new(13.0, Color::white(0.82)), 19.0);
    }
    /// The grey box with a sentence or two.
    fn note_box(&mut self, ui: &mut Ui, lines: &[&str]) {
        let st = TextStyle::new(13.5, Color::white(0.9)).wrap().top().line(20.0);
        let text = lines.join("\n");
        let h = ui.text_height(&text, &st, self.w - 32.0).1 + 26.0;
        if !self.dry {
            ui.rect(Rect::new(self.x, self.y, self.w, h), &BoxStyle::solid(Color::white(0.12)).radius(14.0));
            ui.text(Rect::new(self.x + 16.0, self.y + 13.0, self.w - 32.0, h - 26.0), &text, &st);
        }
        self.y += h + GAP + 4.0;
    }
    /// Icon in a tinted circle, for the up-to-date and problem cards.
    fn badge(&mut self, ui: &mut Ui, icon: &Icon, tint: Color) -> Rect {
        let r = Rect::new(self.x, self.y, 48.0, 48.0);
        if !self.dry {
            ui.rect(r, &BoxStyle::solid(tint).radius(24.0).border(1.0, Color::white(0.35)));
            ui.icon(icon, r, 22.0, WHITE);
        }
        r
    }
}

fn mb(bytes: u64) -> String {
    let m = bytes as f64 / (1u64 << 20) as f64;
    if bytes >= 1 << 30 { format!("{:.1} GB", m / 1024.0) } else { format!("{:.0} MB", m.max(if bytes > 0 { 1.0 } else { 0.0 })) }
}

fn mb_n(bytes: u64) -> String {
    format!("{:.0}", bytes as f64 / (1u64 << 20) as f64)
}

pub fn progress_bar(ui: &mut Ui, r: Rect, frac: Option<f32>) {
    ui.rect(r, &BoxStyle::solid(Color::white(0.22)).radius(r.h * 0.5));
    let t = ui.time();
    let (x, w) = match frac {
        Some(f) if f <= 0.0 => return,
        Some(f) => (r.x, (r.w * f.clamp(0.0, 1.0)).max(r.h)),
        None => {
            // indeterminate: a block sliding back and forth
            let w = r.w * 0.34;
            let p = (t * 0.7).fract();
            let p = if p < 0.5 { p * 2.0 } else { 2.0 - p * 2.0 };
            (r.x + (r.w - w) * (0.3 + 0.4 * p).clamp(0.0, 1.0), w)
        }
    };
    ui.with_clip(r, |ui| ui.rect(Rect::new(x, r.y, w, r.h), &BoxStyle::gradient(90.0, Color::rgba(80, 150, 255, 1.0), Color::rgba(120, 185, 255, 1.0)).radius(r.h * 0.5)));
    if frac.is_none() {
        ui.request_frame_in(0.0);
    }
}

/// The release notes with their tiles. `notes` from GitHub, or Jello 6's own.
pub fn note_rows(l: &Launcher, ui: &mut Ui, x: f32, y: f32, w: f32, notes: &[updater::Note], dry: bool) -> f32 {
    const MAX: usize = 5;
    let mut y = y;
    for (i, n) in notes.iter().take(MAX).enumerate() {
        let (tx, bx) = (x + 36.0 + 16.0, w - 36.0 - 16.0);
        let st = TextStyle::new(13.5, Color::white(0.84)).wrap().top().line(20.0);
        let bh = if n.body.is_empty() { 0.0 } else { ui.text_height(&n.body, &st, bx).1.max(20.0) };
        let h = (22.0 + bh).max(38.0);
        if !dry {
            let k = note_tile(&n.title, i);
            let (a, b) = TILES[k];
            let tile = Rect::new(x, y + 2.0, 36.0, 36.0);
            ui.rect(tile, &BoxStyle::gradient(135.0, Color::hex(a), Color::hex(b)).radius(10.0).border(1.0, Color::white(0.3)));
            ui.icon(&l.icons.notes[k], tile, 18.0, WHITE);
            ui.text(Rect::new(tx, y, bx, 21.0), &n.title, &TextStyle::new(15.5, WHITE).weight(600).ellipsis());
            if bh > 0.0 {
                ui.text(Rect::new(tx, y + 21.0, bx, bh), &n.body, &st);
            }
        }
        y += h + 10.0;
    }
    if notes.len() > MAX {
        if !dry {
            ui.text(Rect::new(x, y, w, 18.0), &format!("and {} more", notes.len() - MAX), &TextStyle::new(13.0, Color::white(0.75)));
        }
        y += 28.0;
    }
    y
}

enum Left {
    None,
    Check,
    Download(Release),
    Later,
    Cancel,
    Restart,
    Details,
    Dismiss,
}

fn last_checked_line(l: &Launcher) -> String {
    let now = timefmt::now_ms();
    match l.settings.updates.last_checked {
        Some(ms) if timefmt::day_number(now) == timefmt::day_number(ms) => format!("Last checked today at {}", timefmt::clock(ms)),
        Some(ms) => format!("Last checked {}", timefmt::run_label(ms, now).to_lowercase()),
        None => "Not checked yet".into(),
    }
}

/// The left card's content. Returns its height (including padding) and what was clicked.
fn left(l: &Launcher, ui: &mut Ui, x: f32, y: f32, w: f32, dry: bool) -> (f32, Left) {
    let mut c = Col { x: x + PAD_X, w: w - 2.0 * PAD_X, y: y + PAD_Y, dry };
    let right = x + w - PAD_X;
    let mut act = Left::None;
    let phase = l.updates.phase.clone();
    let channel = channel_name(l.settings.updates.channel);
    let current = jello(&l.updates.current);
    let ic = &l.icons;
    match &phase {
        Phase::Checking { manual } => {
            c.eyebrow(ui, "CHECKING");
            c.h1(ui, "Looking for a new Jello");
            c.body(ui, if *manual { "Nothing is downloaded yet and you can keep using the launcher." } else { "This is the quiet check Jello makes once a day. Nothing is downloaded yet and you can keep using the launcher." });
            c.y += 6.0;
            if !c.dry {
                progress_bar(ui, Rect::new(c.x, c.y, c.w, 8.0), None);
            }
            c.y += 8.0 + 12.0;
            let src = if l.updates.source.is_demo() { "Sample data: nothing is asked" } else { "Asking github.com, the Jello releases page" };
            c.small(ui, src);
            c.y += 18.0;
            if btn_row(ui, right, c.y, "upcancel", &[(None, "Cancel", false)], dry).is_some() {
                act = Left::Cancel;
            }
            c.y += 38.0;
        }
        Phase::Idle | Phase::UpToDate => {
            let checked = matches!(phase, Phase::UpToDate);
            let b = c.badge(ui, &ic.check_circle, Color::rgba(110, 200, 170, 0.32));
            if !dry {
                ui.text(Rect::new(b.right() + 10.0, b.y, 300.0, b.h), if checked { "UP TO DATE" } else { "UPDATES" }, &TextStyle::new(12.0, Color::white(0.78)).weight(600).spacing(1.0));
            }
            c.y += 48.0 + 18.0;
            c.h1(ui, if checked { "Jello is up to date" } else { "Check for a new Jello" });
            let body = if checked {
                format!("{current} is the newest {channel} version. Jello checks again tomorrow, or any time you press Check now.")
            } else {
                format!("You have {current}. Jello looks once a day when automatic updates are on, or any time you press Check now.")
            };
            c.body(ui, &body);
            let next = if l.settings.updates.auto_update { "Next automatic check: tomorrow" } else { "Automatic checks are off" };
            c.note_box(ui, &[&last_checked_line(l), next]);
            c.y += 6.0;
            if btn_row(ui, right, c.y, "upcheck", &[(Some(&ic.refresh), "Check now", false)], dry).is_some() {
                act = Left::Check;
            }
            c.y += 38.0;
        }
        Phase::Available(rel) => {
            c.eyebrow(ui, if rel.prerelease { "BETA AVAILABLE" } else { "UPDATE AVAILABLE" });
            c.h1(ui, &format!("What's new in {}", jello(&rel.version)));
            let notes = if rel.notes.is_empty() { updater::jello6_notes() } else { rel.notes.clone() };
            c.y = note_rows(l, ui, c.x, c.y, c.w, &notes, dry) + 4.0;
            let r = Rect::new(c.x, c.y, c.w, 46.0);
            if !dry {
                ui.rect(r, &BoxStyle::solid(Color::white(0.13)).radius(14.0));
                ui.text(r.pad(14.0, 0.0, 14.0, 0.0), "Download size", &TextStyle::new(14.0, Color::white(0.9)));
                ui.text(r.pad(14.0, 0.0, 14.0, 0.0), &mb(rel.size()), &TextStyle::new(14.0, WHITE).weight(700).align(Align::Right));
            }
            c.y += 46.0 + 12.0;
            let split = if rel.client_size() > 0 {
                format!("Launcher {} and Jello client with bundled mods {}. Saves, settings and accounts are not touched.", mb(rel.launcher.size), mb(rel.client_size()))
            } else {
                "Saves, settings and accounts are not touched.".to_string()
            };
            c.small(ui, &split);
            match btn_row(ui, right, c.y, "upready", &[(None, "Later", false), (Some(&ic.download), "Download now", true)], dry) {
                Some(0) => act = Left::Later,
                Some(_) => act = Left::Download(rel.clone()),
                None => {}
            }
            c.y += 38.0;
        }
        Phase::Downloading { release, launcher, client } => {
            c.eyebrow(ui, "DOWNLOADING");
            c.h1(ui, &format!("Getting {}", jello(&release.version)));
            c.body(ui, "In the background. Keep using the launcher, or close the game as usual.");
            let part = |ui: &mut Ui, c: &mut Col, name: &str, (done, total): (u64, u64), waiting: bool, note: &str| {
                let value = if waiting {
                    format!("Waiting, {}", mb(total))
                } else if done >= total && total > 0 {
                    format!("Checked, {}", mb(total))
                } else {
                    format!("{} of {} MB", mb_n(done), mb_n(total))
                };
                if !c.dry {
                    ui.text(Rect::new(c.x, c.y, c.w, 20.0), name, &TextStyle::new(15.0, WHITE).weight(600));
                    ui.text(Rect::new(c.x, c.y, c.w, 20.0), &value, &TextStyle::new(14.5, Color::white(0.9)).align(Align::Right));
                }
                c.y += 20.0 + 10.0;
                if !c.dry {
                    progress_bar(ui, Rect::new(c.x, c.y, c.w, 8.0), Some(if total > 0 { done as f32 / total as f32 } else { 0.0 }));
                }
                c.y += 8.0 + 8.0;
                c.small(ui, note);
            };
            part(ui, &mut c, "Jello Launcher", *launcher, false, "Checked as it arrives, installed only when you restart");
            if release.manifest.is_some() {
                let waiting = launcher.0 < launcher.1 && client.0 == 0;
                part(ui, &mut c, "Jello client and bundled mods", *client, waiting, "Waits its turn. Installed only just before you press Play");
            }
            let left_s = l.updates.seconds_left().map_or("Working out the time left".to_string(), |s| match s as u64 {
                0..=9 => "A few seconds left".to_string(),
                10..=59 => format!("About {} seconds left", ((s / 10.0).round() as u64 * 10).max(10)),
                n => format!("About {} minutes left", n.div_ceil(60)),
            });
            c.y += 2.0;
            c.body(ui, &left_s);
            let src = if l.updates.source.is_demo() { "Sample data: nothing is downloaded" } else { "Only from github.com over HTTPS" };
            if !dry {
                ui.text(Rect::new(c.x, c.y, c.w - 140.0, 38.0), src, &TextStyle::new(13.0, Color::white(0.82)));
            }
            if btn_row(ui, right, c.y, "upcancel", &[(Some(&ic.close), "Cancel", false)], dry).is_some() {
                act = Left::Cancel;
            }
            c.y += 38.0;
        }
        Phase::Ready { release, .. } | Phase::Installing { release, .. } => {
            c.eyebrow(ui, "UPDATE READY");
            c.h1(ui, &format!("{} is ready", jello(&release.version)));
            c.body(ui, "Downloaded and checked. Restart the launcher to finish. It takes a few seconds and the game and your saves stay as they are.");
            c.y += 4.0;
            match btn_row(ui, right, c.y, "uprestart", &[(None, "Later", false), (Some(&ic.refresh), "Restart to update", true)], dry) {
                Some(0) => act = Left::Later,
                Some(_) => act = Left::Restart,
                None => {}
            }
            c.y += 38.0;
        }
        Phase::Failed(fail) => {
            let (icon, tint, eyebrow, title, body, boxed, buttons): (&Icon, Color, &str, String, String, String, Vec<(Option<&Icon>, &str, bool)>) = match fail {
                Fail::Check(e) => {
                    let offline = *e == UpdateError::Offline;
                    (
                        &ic.wifi_off,
                        Color::rgba(196, 190, 120, 0.42),
                        "CAN'T CHECK",
                        if offline { "You're offline".into() } else { "GitHub didn't answer".into() },
                        if offline { e.message() } else { format!("{} Jello could not look for a new version.", e.message()) },
                        "Nothing was changed. Jello tries again next time the launcher starts, or when you press Try again.".into(),
                        vec![(Some(&ic.refresh), "Try again", true)],
                    )
                }
                Fail::Download { error, .. } => {
                    let bad = error.is_bad_file();
                    (
                        &ic.warn,
                        Color::rgba(196, 190, 120, 0.42),
                        if bad { "BAD DOWNLOAD" } else { "DOWNLOAD STOPPED" },
                        if bad { "That download didn't check out".into() } else { "The download stopped".into() },
                        error.message(),
                        format!("Nothing was changed. You are still on {current} and everything works as before."),
                        vec![(Some(&ic.download), "Download again", true)],
                    )
                }
                Fail::RolledBack { version } => (
                    &ic.undo,
                    Color::rgba(110, 160, 230, 0.45),
                    "ROLLED BACK",
                    format!("{} didn't start, so we went back", jello(version)),
                    format!("The new launcher could not open, so Jello put {current} back. You are on your old version again."),
                    "Saves, settings and accounts were not touched. Jello won't retry this version until you ask.".into(),
                    vec![(None, "Details", false), (None, "Try later", false)],
                ),
            };
            c.badge(ui, icon, tint);
            c.y += 48.0 + 22.0;
            c.eyebrow(ui, eyebrow);
            c.y -= 6.0;
            c.h1(ui, &title);
            c.body(ui, &body);
            c.note_box(ui, &[&boxed]);
            c.y += 6.0;
            if let Some(i) = btn_row(ui, right, c.y, "uperr", &buttons, dry) {
                act = match (fail, i) {
                    (Fail::Check(_), _) => Left::Check,
                    (Fail::Download { release, .. }, _) => Left::Download(release.clone()),
                    (Fail::RolledBack { .. }, 0) => Left::Details,
                    (Fail::RolledBack { .. }, _) => Left::Dismiss,
                };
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

fn right_card(l: &Launcher, ui: &mut Ui, x: f32, y: f32, w: f32, dry: bool) -> (f32, Right) {
    let mut c = Col { x: x + 26.0, w: w - 52.0, y: y + 26.0, dry };
    let right = x + w - 26.0;
    let mut act = Right::None;
    if let Some(run) = l.updates_ui.crash.clone() {
        c.badge(ui, &l.icons.warn, Color::rgba(255, 170, 80, 0.3));
        c.y += 48.0 + GAP;
        c.h1(ui, "Minecraft closed unexpectedly");
        let body = match &run.likely_cause {
            Some(cause) => format!("The most likely cause: {}.", cause.trim_end_matches('.')),
            None => "It stopped without saying why. The crash report and the log have the details.".to_string(),
        };
        c.body(ui, &body);
        let copy = if l.updates_ui.copied.is_some_and(|t| ui.time() - t < 1.6) { "Copied" } else { "Copy report" };
        match btn_row(ui, right, c.y, "crashbtn", &[(None, copy, false), (None, "Open log", false), (None, "Play again", true)], dry) {
            Some(0) => act = Right::CopyReport,
            Some(1) => act = Right::OpenLog,
            Some(_) => act = Right::PlayAgain,
            None => {}
        }
        c.y += 38.0;
        return (c.y + 26.0 - y, act);
    }
    if !dry {
        ui.text(Rect::new(c.x, c.y, c.w, 16.0), "VERSIONS", &TextStyle::new(12.0, Color::white(0.78)).weight(600).spacing(1.0));
    }
    c.y += 16.0 + 10.0;
    let s = &l.settings.updates;
    let channel = channel_name(s.channel);
    let last = s.last_checked.map_or("Not yet".to_string(), |ms| timefmt::run_label(ms, timefmt::now_ms()));
    let mut rows = vec![
        ("Jello".to_string(), jello(&l.updates.current), false),
        ("Minecraft".to_string(), l.profiles.selected().version.clone(), false),
        ("Channel".to_string(), channel.to_string(), false),
        ("Automatic updates".to_string(), if s.auto_update { "On" } else { "Off" }.to_string(), false),
        ("Last checked".to_string(), last, false),
    ];
    if let Some(r) = l.updates.newer() {
        rows.push((format!("Newest {channel}"), jello(&r.version), true));
    }
    if l.updates.source.is_demo() && !l.snapshot {
        rows.push(("Update source".into(), "Sample data".into(), false));
    }
    for (n, v, accent) in &rows {
        if !dry {
            ui.rect(Rect::new(c.x, c.y, c.w, 1.0), &BoxStyle::solid(Color::white(0.18)));
            ui.text(Rect::new(c.x, c.y, c.w * 0.6, 38.0), n, &TextStyle::new(14.0, Color::white(0.88)));
            let color = if *accent { Color::hex(0xa9d2ff) } else { WHITE };
            ui.text(Rect::new(c.x + c.w * 0.4, c.y, c.w * 0.6, 38.0), v, &TextStyle::new(14.0, color).weight(700).align(Align::Right).ellipsis());
        }
        c.y += 38.0;
    }
    c.y += 12.0;
    if !dry {
        let ts = TextStyle::new(14.0, WHITE).weight(500);
        let tw = ui.measure("Update settings", &ts).ceil();
        let r = Rect::new(c.x, c.y, tw + 2.0, 22.0);
        let resp = ui.interact(Id::new("upsettings"), r);
        ui.text(r, "Update settings", &ts);
        ui.rect(Rect::new(r.x, r.y + 19.0, tw, 1.0), &BoxStyle::solid(Color::white(if resp.hovered { 1.0 } else { 0.8 })));
        if resp.clicked {
            act = Right::Settings;
        }
    }
    c.y += 22.0;
    (c.y + 26.0 - y, act)
}

pub fn card(ui: &mut Ui, r: Rect) {
    let mut s = style::glass(28.0).border(1.0, Color::white(0.38)).shadow(20.0, 60.0, Color::rgba(0, 10, 25, 0.35));
    s.fill = [Color::white(0.24), Color::white(0.12), Color::white(0.08)];
    ui.rect(r, &s);
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Shade(0.25));
    let mut go = l.sidebar(ui, Some(0), false, true);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);
    if l.updates.busy() {
        ui.request_frame_in(0.25);
    }
    let sz = ui.size();
    let w = ((sz.x - 268.0 - 28.0 - 44.0) / 2.0).clamp(320.0, 470.0);
    let (lx, rx) = (268.0, 268.0 + w + 28.0);

    // left card
    let (h, _) = left(l, ui, lx, 0.0, w, true);
    let top = 110.0f32.min(sz.y - 30.0 - h).max(70.0);
    let lr = Rect::new(lx, top, w, h);
    let xf = ui.pop(lr.center(), 0.0, 0.55);
    let mut lact = Left::None;
    ui.with_xf(xf, |ui| {
        card(ui, lr);
        lact = left(l, ui, lx, lr.y, w, false).1;
    });
    // right card
    let (h, _) = right_card(l, ui, rx, 0.0, w, true);
    let rr = Rect::new(rx, 130.0, w, h);
    let xf = ui.pop(rr.center(), 0.1, 0.55);
    let mut ract = Right::None;
    ui.with_xf(xf, |ui| {
        card(ui, rr);
        ract = right_card(l, ui, rx, rr.y, w, false).1;
    });

    match lact {
        Left::None => {}
        Left::Check => l.check_updates_now(),
        Left::Download(rel) => l.updates.download(rel),
        Left::Later => {
            l.updates.dismissed = true;
            go = Some(Screen::Home);
        }
        Left::Cancel => l.updates.cancel(),
        Left::Restart => l.updates.begin_install(),
        Left::Details => crate::launcher::show_in_folder(&l.updates.dir.join("update.log")),
        Left::Dismiss => l.updates.phase = Phase::Idle,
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
