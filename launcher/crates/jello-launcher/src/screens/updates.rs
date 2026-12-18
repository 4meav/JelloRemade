//! Updates (boards R1, R2): the left card has a row for each release stream, the launcher and the Jello client,
//! each with its own version, state and action, then what's new; the right card is "Minecraft closed
//! unexpectedly" after a crash, else Versions. Reached from the bell, the pill while it checks or downloads, and
//! Settings.
use crate::launcher::{Launcher, Screen};
use crate::shell::{self, Wall};
use crate::timefmt;
use crate::updater::{self, ClientPhase, Fail, Phase, Release, UpdateError};
use jello_core::i18n::fmt;
use jello_core::{RunRecord, UpdateChannel, t};
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets;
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
    /// What's new shows the client's notes (0) or the launcher's (1); `None` until the switch is used.
    pub notes_tab: Option<usize>,
}

impl UpdatesUi {
    pub fn new() -> Self {
        UpdatesUi { crash: None, copied: None, notes_tab: None }
    }
}

/// Opening the screen: look up the crash, and read the client's version again.
pub fn enter(l: &mut Launcher) {
    let pid = l.profiles.selected().id.clone();
    l.updates_ui.crash = l.runlogs.list(&pid).into_iter().next().filter(|r| r.crashed);
    l.updates_ui.copied = None;
    l.updates_ui.notes_tab = None;
    l.updates.installed = None;
}

pub fn channel_name(c: UpdateChannel) -> &'static str {
    if c == UpdateChannel::Beta { t!("updates.channel.beta") } else { t!("updates.channel.stable") }
}

/// "Launcher 6.0 beta 2".
pub fn launcher(v: &str) -> String {
    t!("updates.launcher", version = updater::short(v))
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
    if bytes >= 1 << 30 { t!("unit.gb", n = fmt::dec(m / 1024.0, 1)) } else { t!("unit.mb", n = fmt::dec(m.max(if bytes > 0 { 1.0 } else { 0.0 }), 0)) }
}

fn mb_n(bytes: u64) -> String {
    fmt::dec(bytes as f64 / (1u64 << 20) as f64, 0)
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
            ui.text(Rect::new(x, y, w, 18.0), &t!("updates.notes.more", count = notes.len() - MAX), &TextStyle::new(13.0, Color::white(0.75)));
        }
        y += 28.0;
    }
    y
}

fn last_checked_line(l: &Launcher) -> String {
    let now = timefmt::now_ms();
    match l.settings.updates.last_checked {
        Some(ms) if timefmt::day_number(now) == timefmt::day_number(ms) => t!("updates.last_checked.today", time = timefmt::clock(ms)),
        Some(ms) if timefmt::day_number(now) - timefmt::day_number(ms) == 1 => t!("updates.last_checked.yesterday", time = timefmt::clock(ms)),
        // a date keeps its capitals (German "11. Dez.")
        Some(ms) => t!("updates.last_checked.on", when = timefmt::run_label(ms, now)),
        None => t!("updates.last_checked.never").into(),
    }
}

enum Left {
    None,
    Check,
    Download(Release),
    Cancel,
    Restart,
    Details,
    Notes(usize),
}

/// How a row's state line reads: done, on its way, needs a look, or nothing to say.
#[derive(Clone, Copy, PartialEq)]
enum Tone {
    Green,
    Blue,
    Amber,
    Grey,
}

fn tone(t: Tone) -> Color {
    match t {
        Tone::Green => Color::hex(0x8fe3b0),
        Tone::Blue => Color::hex(0xa9d2ff),
        Tone::Amber => Color::hex(0xffd27a),
        Tone::Grey => Color::white(0.72),
    }
}

/// One release stream on the Updates card: the launcher or the Jello client.
struct Stream<'a> {
    icon: &'a Icon,
    tile: (u32, u32),
    name: &'static str,
    sub: String,
    state: String,
    tone: Tone,
    /// A download in this row: (done, total) bytes.
    bar: Option<(u64, u64)>,
    button: Option<(&'static str, bool)>,
}

/// Draws a stream row at `y`; returns its height and whether its button was clicked.
fn stream_row(ui: &mut Ui, c: &Col, y: f32, s: &Stream, id: &str) -> (f32, bool) {
    let bw = s.button.map_or(0.0, |(label, _)| btn_w(ui, label, false) + 14.0);
    let tx = c.x + 36.0 + 16.0;
    let tw = c.w - 36.0 - 16.0 - bw;
    let h = if s.bar.is_some() { 78.0 } else { 64.0 };
    let mut clicked = false;
    if !c.dry {
        let tile = Rect::new(c.x, y + 3.0, 36.0, 36.0);
        ui.rect(tile, &BoxStyle::gradient(135.0, Color::hex(s.tile.0), Color::hex(s.tile.1)).radius(10.0).border(1.0, Color::white(0.32)));
        ui.icon(s.icon, tile, 18.0, WHITE);
        ui.text(Rect::new(tx, y, tw, 22.0), s.name, &TextStyle::new(16.5, WHITE).weight(600).ellipsis());
        ui.text(Rect::new(tx, y + 22.0, tw, 19.0), &s.sub, &TextStyle::new(13.5, Color::white(0.86)).ellipsis());
        ui.text(Rect::new(tx, y + 42.0, tw, 19.0), &s.state, &TextStyle::new(13.5, tone(s.tone)).weight(600).ellipsis());
        if let Some((done, total)) = s.bar {
            progress_bar(ui, Rect::new(tx, y + 68.0, tw, 6.0), Some(if total > 0 { done as f32 / total as f32 } else { 0.0 }));
        }
        if let Some((label, primary)) = s.button {
            let w = bw - 14.0;
            clicked = btn(ui, Id::new(id), Rect::new(c.x + c.w - w, y + (h - 38.0) * 0.5 - 4.0, w, 38.0), None, label, primary);
        }
    }
    (h, clicked)
}

fn divider(ui: &mut Ui, c: &Col, y: f32) {
    if !c.dry {
        ui.rect(Rect::new(c.x, y, c.w, 1.0), &BoxStyle::solid(Color::white(0.16)));
    }
}

/// "6.0 beta 1 → 6.0 beta 2".
fn arrow(from: &str, to: &str) -> String {
    format!("{} → {}", updater::short(from), updater::short(to))
}

fn time_left(l: &Launcher) -> String {
    l.updates.seconds_left().map_or(t!("updates.downloading").to_string(), |s| match s as u64 {
        0..=9 => t!("updates.downloading.few_seconds").to_string(),
        10..=59 => t!("updates.downloading.seconds", count = ((s / 10.0).round() as u64 * 10).max(10)),
        n => t!("updates.downloading.minutes", count = n.div_ceil(60)),
    })
}

/// The launcher's row, and what its button does; plus a sentence for a problem.
fn launcher_stream<'a>(l: &'a Launcher) -> (Stream<'a>, Left, Option<String>) {
    let cur = l.updates.current.clone();
    let mut s = Stream { icon: &l.icons.app, tile: (0x6aa8ff, 0x3f7be6), name: t!("updates.stream.launcher"), sub: updater::short(&cur), state: String::new(), tone: Tone::Grey, bar: None, button: None };
    let mut act = Left::None;
    let mut problem = None;
    match &l.updates.phase {
        Phase::Idle => s.state = last_checked_line(l),
        Phase::UpToDate => (s.state, s.tone) = (t!("updates.state.up_to_date").into(), Tone::Green),
        Phase::Checking { manual } => (s.state, s.tone) = (if *manual { t!("updates.state.checking") } else { t!("updates.state.checking_daily") }.into(), Tone::Blue),
        Phase::Available(rel) => {
            s.sub = format!("{} · {}", arrow(&cur, &rel.version), mb(rel.size()));
            (s.state, s.tone) = (t!("updates.state.available").into(), Tone::Blue);
            s.button = Some((t!("updates.button.download"), true));
            act = Left::Download(rel.clone());
        }
        Phase::Downloading { release, launcher, .. } => {
            s.sub = format!("{} · {}", arrow(&cur, &release.version), t!("updates.mb_of", done = mb_n(launcher.0), total = mb_n(launcher.1)));
            (s.state, s.tone) = (time_left(l), Tone::Blue);
            s.bar = Some(*launcher);
            s.button = Some((t!("common.cancel"), false));
            act = Left::Cancel;
        }
        Phase::Ready { release, .. } | Phase::Installing { release, .. } => {
            s.sub = format!("{} · {}", arrow(&cur, &release.version), mb(release.size()));
            (s.state, s.tone) = (t!("updates.state.ready").into(), Tone::Green);
            s.button = Some((t!("updates.button.restart"), true));
            act = Left::Restart;
        }
        Phase::Failed(Fail::Check(e)) => {
            let st = if *e == UpdateError::Offline { t!("updates.state.check_failed.offline") } else { t!("updates.state.check_failed.github") };
            (s.state, s.tone) = (st.into(), Tone::Amber);
            problem = Some(t!("updates.problem.check", error = e.message()));
        }
        Phase::Failed(Fail::Download { error, release }) => {
            s.sub = format!("{} · {}", arrow(&cur, &release.version), mb(release.size()));
            let st = if error.is_bad_file() { t!("updates.state.download_bad") } else { t!("updates.state.download_stopped") };
            (s.state, s.tone) = (st.into(), Tone::Amber);
            s.button = Some((t!("updates.button.download_again"), true));
            act = Left::Download(release.clone());
            problem = Some(t!("updates.problem.download", error = error.message(), version = updater::short(&cur)));
        }
        Phase::Failed(Fail::RolledBack { version }) => {
            (s.state, s.tone) = (t!("updates.state.rolled_back", version = updater::short(version)), Tone::Amber);
            s.button = Some((t!("updates.button.details"), false));
            act = Left::Details;
            problem = Some(format!(
                "The new launcher could not open, so Jello put launcher {} back. The Jello client, saves, settings and accounts were not touched. Jello won't retry this version until you press Check now.",
                updater::short(&cur)
            ));
        }
    }
    // a copy that can't replace itself never downloads (boards P4, P5)
    if let Some(b) = crate::selfbuild::shown_blocked()
        && matches!(act, Left::Download(_))
    {
        let flatpak = *b == crate::selfbuild::Blocked::Flatpak;
        (s.state, s.tone) = if flatpak { (t!("updates.state.flathub").into(), Tone::Grey) } else { (t!("updates.state.cant_update").into(), Tone::Amber) };
        s.button = None;
        act = Left::None;
        problem = (!flatpak).then(|| crate::selfbuild::blocked_sentence(b, crate::selfbuild::shown().os));
    }
    (s, act, problem)
}

/// The Jello client's row for the selected profile.
fn client_stream<'a>(l: &'a Launcher, installed: Option<&str>) -> Stream<'a> {
    let u = &l.updates;
    let mc = u.target.as_ref().map_or_else(|| l.selected_profile().version.clone(), |r| r.manifest.minecraft.clone());
    let mut s = Stream { icon: &l.icons.cube, tile: (0xa48cff, 0x7a5be6), name: t!("updates.stream.client"), sub: format!("Minecraft {mc}"), state: String::new(), tone: Tone::Grey, bar: None, button: None };
    let from = |to: &str| match installed {
        Some(i) => arrow(i, to),
        None => updater::short(to),
    };
    if let Some(job) = &u.client {
        s.sub = format!("{} · Minecraft {mc}", from(&job.version));
        s.tone = Tone::Blue;
        s.state = match &job.phase {
            ClientPhase::Planning => t!("updates.client.checking").into(),
            ClientPhase::Downloading { done, total } => {
                s.bar = Some((*done, *total));
                t!("updates.client.updating", percent = if *total > 0 { (*done as f32 / *total as f32 * 100.0).floor() as u32 } else { 0 })
            }
            ClientPhase::WaitingForGame => t!("updates.client.waits_for_game").into(),
            ClientPhase::Swapping => t!("updates.client.swapping").into(),
        };
    } else if let Some(r) = u.client_waiting(installed) {
        let size: u64 = r.files().iter().map(|f| f.size).sum();
        s.sub = format!("{} · {} · Minecraft {mc}", from(&r.version), mb(size));
        match &u.prefetch {
            Some((v, done, total)) if *v == r.version => {
                (s.state, s.tone) = (t!("updates.client.downloading", done = mb_n(*done), total = mb_n(*total)), Tone::Blue);
                s.bar = Some((*done, *total));
            }
            _ if u.prefetched.as_ref() == Some(&r.version) => (s.state, s.tone) = (t!("updates.client.downloaded").into(), Tone::Green),
            _ => (s.state, s.tone) = (t!("updates.client.at_play").into(), Tone::Blue),
        }
    } else if let (None, Some((v, _))) = (installed, &u.client_needs) {
        s.sub = format!("{} · Minecraft {mc}", updater::short(v));
        (s.state, s.tone) = (t!("updates.client.waits_for_launcher").into(), Tone::Amber);
    } else if let Some(i) = installed {
        s.sub = format!("{} · Minecraft {mc}", t!("updates.client.you_have", version = updater::short(i)));
        let st = if u.client_needs.is_some() { t!("updates.client.up_to_date_launcher") } else { t!("updates.state.up_to_date") };
        (s.state, s.tone) = (st.into(), Tone::Green);
    } else {
        s.state = if u.looked() { t!("updates.client.none").into() } else { t!("updates.client.not_looked").into() };
    }
    s
}

/// The left card: the two release streams, what's new, and Check now. Returns its height and what was clicked.
/// `shown`: at most this many notes under What's new (fewer when the window is short).
#[allow(clippy::too_many_arguments)]
fn left(l: &Launcher, ui: &mut Ui, x: f32, y: f32, w: f32, installed: Option<&str>, shown: usize, dry: bool) -> (f32, Left) {
    let mut c = Col { x: x + PAD_X, w: w - 2.0 * PAD_X, y: y + PAD_Y, dry };
    let right = x + w - PAD_X;
    let mut act = Left::None;
    c.eyebrow(ui, if l.settings.updates.channel == UpdateChannel::Beta { t!("updates.eyebrow.beta") } else { t!("updates.eyebrow.stable") });

    let (ls, lact, problem) = launcher_stream(l);
    let (h, hit) = stream_row(ui, &c, c.y, &ls, "up.launcher");
    if hit {
        act = lact;
    }
    c.y += h + 10.0;
    if let Some(p) = &problem {
        c.note_box(ui, &[p]);
    }
    divider(ui, &c, c.y);
    c.y += 16.0;
    let cs = client_stream(l, installed);
    let (h, _) = stream_row(ui, &c, c.y, &cs, "up.client");
    c.y += h + 10.0;

    // a newer client waits for a newer launcher
    if let Some((v, need)) = &l.updates.client_needs {
        let keep = installed.or(l.updates.target.as_ref().map(|r| r.version.as_str()));
        let head = t!("updates.needs.title", version = updater::short(v), launcher = updater::short(need));
        let body = match keep {
            Some(k) => t!("updates.needs.text_keep", version = updater::short(k)),
            None => t!("updates.needs.text").to_string(),
        };
        let hs = TextStyle::new(13.5, WHITE).weight(700).wrap().top().line(20.0);
        let bs = TextStyle::new(13.5, Color::white(0.9)).wrap().top().line(20.0);
        let iw = c.w - 16.0 - 22.0 - 14.0;
        let hh = ui.text_height(&head, &hs, iw).1;
        let bh = ui.text_height(&body, &bs, iw).1;
        let r = Rect::new(c.x, c.y, c.w, hh + bh + 26.0);
        if !dry {
            ui.rect(r, &BoxStyle::solid(Color::rgba(255, 196, 90, 0.13)).radius(14.0).border(1.0, Color::rgba(255, 210, 122, 0.5)));
            ui.icon(&l.icons.alert, Rect::new(r.x + 14.0, r.y + 13.0, 18.0, 20.0), 16.0, Color::hex(0xffd27a));
            ui.text(Rect::new(r.x + 16.0 + 22.0, r.y + 13.0, iw, hh), &head, &hs);
            ui.text(Rect::new(r.x + 16.0 + 22.0, r.y + 13.0 + hh, iw, bh), &body, &bs);
        }
        c.y += r.h + GAP;
    }

    // what's new: the client's notes, the launcher's, or a switch between the two
    let client_notes = l.updates.target.as_ref().map(|r| r.notes.clone()).filter(|n| !n.is_empty());
    let launcher_notes = l.updates.newer().map(|r| r.notes.clone()).filter(|n| !n.is_empty());
    let both = client_notes.is_some() && launcher_notes.is_some();
    let tab = match (l.updates_ui.notes_tab, &client_notes, &launcher_notes) {
        (Some(t), Some(_), Some(_)) => t,
        (_, Some(_), Some(_)) => usize::from(l.updates.client_waiting(installed).is_none()),
        (_, None, Some(_)) => 1,
        _ => 0,
    };
    if let Some(notes) = if tab == 1 { launcher_notes.as_ref() } else { client_notes.as_ref() } {
        divider(ui, &c, c.y);
        c.y += 16.0;
        if !dry {
            ui.text(Rect::new(c.x, c.y, c.w, 34.0), t!("updates.whats_new"), &TextStyle::new(17.0, WHITE).weight(600));
            if both {
                let mut sel = tab;
                if widgets::segmented(ui, Id::new("up.notes"), right, c.y + 17.0, &[t!("updates.notes.client"), t!("updates.notes.launcher")], &mut sel) {
                    act = Left::Notes(sel);
                }
            }
        }
        c.y += 34.0 + 12.0;
        c.y = note_rows(l, ui, c.x, c.y, c.w, &notes[..notes.len().min(shown)], dry);
        if notes.len() > shown {
            if !dry {
                ui.text(Rect::new(c.x + 52.0, c.y - 4.0, c.w, 18.0), &t!("updates.notes.more", count = notes.len() - shown), &TextStyle::new(13.0, Color::white(0.75)));
            }
            c.y += 20.0;
        }
        c.y += 4.0;
    }

    let foot = if l.settings.updates.auto_update {
        t!("updates.foot.auto")
    } else {
        t!("updates.foot.manual")
    };
    c.small(ui, foot);
    c.y += 4.0;
    let checking = matches!(l.updates.phase, Phase::Checking { .. });
    let label = if checking {
        t!("common.cancel")
    } else if matches!(l.updates.phase, Phase::Failed(Fail::Check(_))) {
        t!("common.try_again")
    } else {
        t!("updates.check_now")
    };
    let busy = matches!(l.updates.phase, Phase::Downloading { .. } | Phase::Installing { .. });
    if !busy {
        let icon = if checking { &l.icons.close } else { &l.icons.refresh };
        if btn_row(ui, right, c.y, "up.check", &[(Some(icon), label, false)], dry).is_some() {
            act = if checking { Left::Cancel } else { Left::Check };
        }
        c.y += 38.0;
    } else {
        c.y -= GAP;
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

fn right_card(l: &Launcher, ui: &mut Ui, x: f32, y: f32, w: f32, installed: Option<&str>, dry: bool) -> (f32, Right) {
    let mut c = Col { x: x + 26.0, w: w - 52.0, y: y + 26.0, dry };
    let right = x + w - 26.0;
    let mut act = Right::None;
    if let Some(run) = l.updates_ui.crash.clone() {
        c.badge(ui, &l.icons.warn, Color::rgba(255, 170, 80, 0.3));
        c.y += 48.0 + GAP;
        c.h1(ui, t!("updates.crash.title"));
        let body = match &run.likely_cause {
            Some(cause) => t!("updates.crash.cause", cause = cause.trim_end_matches('.')),
            None => t!("updates.crash.unknown").to_string(),
        };
        c.body(ui, &body);
        let copy = if l.updates_ui.copied.is_some_and(|t| ui.time() - t < 1.6) { t!("updates.crash.copied") } else { t!("updates.crash.copy") };
        match btn_row(ui, right, c.y, "crashbtn", &[(None, copy, false), (None, t!("updates.crash.open_log"), false), (None, t!("updates.crash.play_again"), true)], dry) {
            Some(0) => act = Right::CopyReport,
            Some(1) => act = Right::OpenLog,
            Some(_) => act = Right::PlayAgain,
            None => {}
        }
        c.y += 38.0;
        return (c.y + 26.0 - y, act);
    }
    if !dry {
        ui.text(Rect::new(c.x, c.y, c.w, 16.0), t!("updates.versions.title"), &TextStyle::new(12.0, Color::white(0.78)).weight(600).spacing(1.0));
    }
    c.y += 16.0 + 10.0;
    let s = &l.settings.updates;
    let channel = channel_name(s.channel);
    let last = s.last_checked.map_or(t!("updates.versions.not_yet").to_string(), |ms| timefmt::run_label(ms, timefmt::now_ms()));
    let mut rows = vec![
        (t!("updates.versions.launcher").to_string(), updater::short(&l.updates.current), Tone::Grey),
        (t!("updates.versions.client").to_string(), installed.map_or(t!("updates.versions.not_installed").into(), updater::short), Tone::Grey),
        ("Minecraft".to_string(), l.profiles.selected().version.clone(), Tone::Grey),
        (t!("updates.versions.channel").to_string(), channel.to_string(), Tone::Grey),
        (t!("updates.versions.auto").to_string(), if s.auto_update { t!("updates.versions.on") } else { t!("updates.versions.off") }.to_string(), Tone::Grey),
        (t!("updates.versions.last_checked").to_string(), last, Tone::Grey),
    ];
    if let Some(r) = l.updates.newer() {
        rows.push((t!("updates.versions.newest_launcher").into(), updater::short(&r.version), Tone::Blue));
    }
    if let Some((v, need)) = &l.updates.client_needs {
        rows.push((t!("updates.versions.newest_client").into(), t!("updates.versions.needs", version = updater::short(v), launcher = updater::short(need)), Tone::Amber));
    } else if let Some(r) = l.updates.client_waiting(installed) {
        rows.push((t!("updates.versions.newest_client").into(), updater::short(&r.version), Tone::Blue));
    }
    if l.updates.source.is_demo() && !l.snapshot {
        rows.push((t!("updates.versions.source").into(), t!("updates.versions.sample").into(), Tone::Grey));
    }
    for (n, v, t) in &rows {
        if !dry {
            ui.rect(Rect::new(c.x, c.y, c.w, 1.0), &BoxStyle::solid(Color::white(0.18)));
            ui.text(Rect::new(c.x, c.y, c.w * 0.45, 38.0), n, &TextStyle::new(14.0, Color::white(0.88)));
            let color = if *t == Tone::Grey { WHITE } else { tone(*t) };
            ui.text(Rect::new(c.x + c.w * 0.3, c.y, c.w * 0.7, 38.0), v, &TextStyle::new(14.0, color).weight(700).align(Align::Right).ellipsis());
        }
        c.y += 38.0;
    }
    c.y += 12.0;
    if !dry {
        let ts = TextStyle::new(14.0, WHITE).weight(500);
        let link = t!("updates.settings_link");
        let tw = ui.measure(link, &ts).ceil();
        let r = Rect::new(c.x, c.y, tw + 2.0, 22.0);
        let resp = ui.interact(Id::new("upsettings"), r);
        ui.text(r, link, &ts);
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
    if l.updates.prefetch.is_some() || l.updates.client.is_some() {
        ui.request_frame_in(0.25);
    }
    let installed = l.installed_client();
    let installed = installed.as_deref();
    let sz = ui.size();
    let w = ((sz.x - 268.0 - 28.0 - 44.0) / 2.0).clamp(320.0, 470.0);
    let (lx, rx) = (268.0, 268.0 + w + 28.0);

    // left card
    // three notes when they fit, else fewer
    let (mut shown, mut h) = (3, 0.0);
    while shown >= 1 {
        h = left(l, ui, lx, 0.0, w, installed, shown, true).0;
        if 64.0 + h <= sz.y - 24.0 || shown == 1 {
            break;
        }
        shown -= 1;
    }
    let top = 110.0f32.min(sz.y - 24.0 - h).max(64.0);
    let lr = Rect::new(lx, top, w, h);
    let xf = ui.pop(lr.center(), 0.0, 0.55);
    let mut lact = Left::None;
    ui.with_xf(xf, |ui| {
        card(ui, lr);
        lact = left(l, ui, lx, lr.y, w, installed, shown, false).1;
    });
    // right card
    let (h, _) = right_card(l, ui, rx, 0.0, w, installed, true);
    let rr = Rect::new(rx, top + 20.0, w, h);
    let xf = ui.pop(rr.center(), 0.1, 0.55);
    let mut ract = Right::None;
    ui.with_xf(xf, |ui| {
        card(ui, rr);
        ract = right_card(l, ui, rx, rr.y, w, installed, false).1;
    });

    match lact {
        Left::None => {}
        Left::Check => l.check_updates_now(),
        Left::Download(rel) => l.updates.download(rel),
        Left::Cancel => l.updates.cancel(),
        Left::Restart => l.updates.begin_install(),
        Left::Details => crate::launcher::show_in_folder(&l.updates.dir.join("update.log")),
        Left::Notes(t) => l.updates_ui.notes_tab = Some(t),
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
