//! Settings → Storage (board I3), Move Jello (I4), Remove Jello (I5), Old world backups (V9, V10) and the one-time
//! "Jello now keeps everything in one folder" prompt for an install from before (I2). The work itself is in
//! `relocate.rs`.
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::mpsc::{self, Receiver};

use crate::launcher::Launcher;
use crate::relocate::{self, Finish, Plan, ShortcutDirs};
use crate::screens::update_overlay::{dim, modal_card, spinner};
use crate::screens::updates::{btn, btn_w, progress_bar};
use crate::version_words as words;
use jello_core::i18n::fmt;
use jello_core::install::{self, Located, Target};
use jello_core::{Profile, WorldBackup, t, version_move};
use jello_ui::style::BoxStyle;
use jello_ui::widgets::{self, ButtonKind};
use jello_ui::{Align, Color, Ease, Id, Key, Rect, TextStyle, Ui, WindowCmd};

const WHITE: Color = Color::WHITE;
const DIM: Color = Color::rgba(255, 255, 255, 0.72);
const RED: Color = Color::rgba(255, 180, 171, 1.0);

/// What takes the space in the Jello folder.
#[derive(Clone, Copy, Debug, Default)]
pub struct Usage {
    pub game: u64,
    pub profiles: u64,
    pub media: u64,
    pub rest: u64,
    pub trash: u64,
    pub free: Option<u64>,
}

impl Usage {
    fn total(&self) -> u64 {
        self.game + self.profiles + self.media + self.rest
    }
    fn sample() -> Usage {
        let g = 1u64 << 30;
        Usage { game: 31 * g / 10, profiles: 58 * g / 10, media: 4 * g / 10, rest: g / 10, trash: 120 << 20, free: Some(214 * g) }
    }
}

pub struct MoveDlg {
    /// The one-time prompt (I2) rather than Move… (I4).
    pub first: bool,
    pub picked: Option<PathBuf>,
    pub target: Option<Result<Target, String>>,
    pub leave_game: bool,
    pub move_exe: bool,
    pub error: Option<String>,
    picking: Option<Receiver<Option<PathBuf>>>,
}

pub struct RemoveDlg {
    pub keep: bool,
    /// Worlds and bytes to keep, measured when the dialog opens.
    pub worlds: Option<(usize, u64)>,
    pub keep_to: Option<PathBuf>,
    pub error: Option<String>,
    picking: Option<Receiver<Option<PathBuf>>>,
}

/// Old world backups (V10). Delete asks first, on the backup's own row.
#[derive(Default)]
pub struct BackupsDlg {
    /// The backup a Delete asks about.
    pub confirm: Option<PathBuf>,
    pub error: Option<String>,
    /// The backup on its way to the system's bin, and the answer of the thread that moves it.
    pub moving: Option<(PathBuf, Receiver<jello_core::Result<()>>)>,
}

pub enum Dialog {
    Move(MoveDlg),
    Remove(RemoveDlg),
    Backups(BackupsDlg),
}

/// A copy running before the hand-off: Move to another drive, or keeping worlds before Remove.
struct Job {
    title: &'static str,
    done: Arc<AtomicU64>,
    total: u64,
    rx: Receiver<Result<(), String>>,
    plan: Plan,
    /// Back to this dialog if the copy fails.
    back: Dialog,
}

#[derive(Default)]
pub struct StorageState {
    pub usage: Option<Usage>,
    usage_rx: Option<Receiver<Usage>>,
    pub dialog: Option<Dialog>,
    job: Option<Job>,
    /// The helper has the plan: close the window.
    closing: bool,
    /// Sizes for the prompt's rows: (profiles and settings, Minecraft and Java, the launcher).
    sizes: Option<(u64, u64, u64)>,
    sizes_rx: Option<Receiver<(u64, u64, u64)>>,
    cleaning: Option<Receiver<()>>,
    /// The `backups/saves-*` folders "Switch and keep a backup" left, measured with the usage.
    pub backups: Option<Vec<WorldBackup>>,
    backups_rx: Option<Receiver<Vec<WorldBackup>>>,
}

/// "214 GB", "3.1 GB", "409 MB", "12 KB", in the language's way of writing numbers.
pub(crate) fn gb(b: u64) -> String {
    if b >= 100 << 30 {
        t!("unit.gb", n = fmt::int((b >> 30) as i64))
    } else if b >= 1 << 30 {
        t!("unit.gb", n = fmt::dec(b as f64 / (1u64 << 30) as f64, 1))
    } else if b >= 1 << 20 {
        t!("unit.mb", n = fmt::int((b >> 20) as i64))
    } else {
        t!("unit.kb", n = if b == 0 { 0 } else { (b >> 10).max(1) })
    }
}

/// "Clear · 3.1 GB"; just "Clear" when there is nothing.
fn with_size(verb: &str, b: Option<u64>) -> String {
    match b {
        None => format!("{verb} · …"),
        Some(0) => verb.to_string(),
        Some(b) => format!("{verb} · {}", gb(b)),
    }
}

fn drive_of(p: &Path) -> String {
    match p.components().next() {
        Some(std::path::Component::Prefix(x)) => x.as_os_str().to_string_lossy().to_string(),
        _ => t!("firststart.this_drive").into(),
    }
}

impl StorageState {
    /// Measure the folder in the background (opening the tab, after Clear or Empty).
    pub fn measure(&mut self, l_paths: &jello_core::Paths, profiles: Vec<Profile>, snapshot: bool) {
        if snapshot {
            self.usage = Some(Usage::sample());
            // the sample's sizes: about a gigabyte a world
            let mut list = version_move::world_backups(l_paths, &profiles);
            list.iter_mut().for_each(|b| b.bytes = b.worlds as u64 * (990 << 20));
            self.backups = Some(list);
            return;
        }
        let (btx, brx) = mpsc::channel();
        let p = l_paths.clone();
        std::thread::spawn(move || {
            let _ = btx.send(version_move::world_backups(&p, &profiles));
        });
        self.backups_rx = Some(brx);
        let (tx, rx) = mpsc::channel();
        let p = l_paths.clone();
        std::thread::spawn(move || {
            let root = p.root();
            let (_, all) = install::tree_size(root);
            let (_, game) = install::tree_size(&p.game_dir());
            let (_, trash) = install::tree_size(&p.trash_dir());
            let (_, profiles_all) = install::tree_size(&p.profiles_dir());
            let mut media = 0;
            if let Ok(rd) = std::fs::read_dir(p.profiles_dir()) {
                for e in rd.flatten() {
                    media += install::tree_size(&e.path().join("screenshots")).1;
                }
            }
            let profiles = profiles_all.saturating_sub(media);
            let rest = all.saturating_sub(game + profiles_all);
            let _ = tx.send(Usage { game, profiles, media, rest, trash, free: install::free_space(root) });
        });
        self.usage_rx = Some(rx);
    }

    fn poll(&mut self, ui: &mut Ui) {
        if let Some(rx) = &self.usage_rx {
            match rx.try_recv() {
                Ok(u) => {
                    self.usage = Some(u);
                    self.usage_rx = None;
                }
                Err(mpsc::TryRecvError::Empty) => ui.request_frame_in(0.2),
                Err(_) => self.usage_rx = None,
            }
        }
        if let Some(rx) = &self.backups_rx {
            match rx.try_recv() {
                Ok(b) => {
                    self.backups = Some(b);
                    self.backups_rx = None;
                }
                Err(mpsc::TryRecvError::Empty) => ui.request_frame_in(0.2),
                Err(_) => self.backups_rx = None,
            }
        }
        if let Some(rx) = &self.sizes_rx {
            match rx.try_recv() {
                Ok(s) => {
                    self.sizes = Some(s);
                    self.sizes_rx = None;
                }
                Err(mpsc::TryRecvError::Empty) => ui.request_frame_in(0.2),
                Err(_) => self.sizes_rx = None,
            }
        }
    }
}

/// The folder picker on its own thread (it blocks until the user answers).
fn pick_folder(ui: &mut Ui, title: &'static str) -> Receiver<Option<PathBuf>> {
    // the answer is read by poll_pick in a later frame, so ask for one
    ui.request_frame_in(0.15);
    let (tx, rx) = mpsc::channel();
    // development: JELLO_DEV_PICK answers the folder picker (scripted runs can't click a native dialog)
    if let Some(p) = std::env::var_os("JELLO_DEV_PICK").filter(|v| !v.is_empty()) {
        let _ = tx.send(Some(PathBuf::from(p)));
        return rx;
    }
    std::thread::spawn(move || {
        let _ = tx.send(rfd::FileDialog::new().set_title(title).pick_folder());
    });
    rx
}

fn poll_pick(rx: &mut Option<Receiver<Option<PathBuf>>>, ui: &mut Ui) -> Option<PathBuf> {
    let r = rx.as_ref()?.try_recv();
    match r {
        Ok(p) => {
            *rx = None;
            p
        }
        Err(mpsc::TryRecvError::Empty) => {
            ui.request_frame_in(0.15);
            None
        }
        Err(_) => {
            *rx = None;
            None
        }
    }
}

/// Is the launcher running from outside its folder?
fn exe_outside(l: &Launcher) -> bool {
    !matches!(l.located, Located::Folder { exe_inside: true, .. })
}

/// The launcher file: the exe, an AppImage's own file (not its mounted program), or the program in Jello.app.
fn current_exe() -> PathBuf {
    install::launcher_file().unwrap_or_default()
}

/// Snapshots show sample folders, never the real ones of the PC they were taken on.
fn exe_label(l: &Launcher) -> String {
    if l.snapshot { "C:\\Users\\Nova\\Downloads\\Jello.exe".into() } else { current_exe().display().to_string() }
}

fn root_label(l: &Launcher) -> String {
    match (l.snapshot, &l.located) {
        (true, Located::Legacy(_)) => "C:\\Users\\Nova\\AppData\\Roaming\\Jello".into(),
        (true, _) => "C:\\Users\\Nova\\AppData\\Local\\Jello".into(),
        _ => l.paths.root().display().to_string(),
    }
}

/// The last two parts of a path ("Documents\\Jello worlds"), for a line that has to stay short.
fn short_path(p: &Path) -> String {
    let parts: Vec<String> = p.components().rev().take(2).map(|c| c.as_os_str().to_string_lossy().to_string()).collect();
    parts.into_iter().rev().collect::<Vec<_>>().join("\\")
}

/// Move and Remove only work on a real Jello folder, or the old folder (Move into one folder).
fn can_relocate(l: &Launcher) -> bool {
    match &l.located {
        Located::Folder { .. } | Located::Legacy(_) => true,
        Located::Env(p) => install::is_jello_folder(p),
        Located::Fresh(_) => false,
    }
}

fn legacy(l: &Launcher) -> bool {
    matches!(l.located, Located::Legacy(_))
}

/// Open the one-time prompt (start of a launcher that still uses the old folder).
pub fn open_first_prompt(l: &mut Launcher) {
    let target = install::default_folder().map(|d| install::check_target(&d, Some(l.paths.root()), &install::program_files()));
    l.storage.dialog = Some(Dialog::Move(MoveDlg { first: true, picked: install::default_folder(), target, leave_game: false, move_exe: true, error: None, picking: None }));
    measure_prompt_sizes(l);
}

fn measure_prompt_sizes(l: &mut Launcher) {
    if l.snapshot {
        l.storage.sizes = Some((63 * (1 << 30) / 10, 31 * (1 << 30) / 10, 24 << 20));
        return;
    }
    let (tx, rx) = mpsc::channel();
    let (root, game, profiles) = (l.paths.root().to_path_buf(), l.paths.game_dir(), l.paths.profiles_dir());
    let outside_profiles = !profiles.starts_with(&root);
    std::thread::spawn(move || {
        let all = install::tree_size(&root).1 + if outside_profiles { install::tree_size(&profiles).1 } else { 0 };
        let g = install::tree_size(&game).1;
        let exe = std::fs::metadata(current_exe()).map(|m| m.len()).unwrap_or(0);
        let _ = tx.send((all.saturating_sub(g), g, exe));
    });
    l.storage.sizes_rx = Some(rx);
}

// ---- the Storage tab -----------------------------------------------------------------------------

/// The Storage tab's card. Drawn by the Settings screen in place of its rows.
pub fn page(l: &mut Launcher, ui: &mut Ui, card_x: f32, card_y: f32) {
    if l.storage.usage.is_none() && l.storage.usage_rx.is_none() {
        let (p, list) = (l.paths.clone(), l.profiles.list().to_vec());
        l.storage.measure(&p, list, l.snapshot);
    }
    l.storage.poll(ui);
    if let Some(rx) = &l.storage.cleaning {
        if rx.try_recv().is_ok() {
            l.storage.cleaning = None;
            let (p, list) = (l.paths.clone(), l.profiles.list().to_vec());
            l.storage.measure(&p, list, l.snapshot);
        } else {
            ui.request_frame_in(0.2);
        }
    }
    let running = l.game_running();
    let usable = can_relocate(l);
    let backups = l.storage.backups.as_ref().filter(|b| !b.is_empty()).map(|b| (b.len(), b.iter().map(|x| x.bytes).sum::<u64>()));
    // the card fits the window; what doesn't fit scrolls above the footer line
    let content_h: f32 = 488.0 + if backups.is_some() { 80.0 } else { 0.0 };
    let sz = ui.size();
    let w = 740.0f32.min(sz.x - card_x - 20.0).max(560.0);
    let h = (content_h + 40.0).min(sz.y - card_y - 20.0).max(240.0);
    let card = Rect::new(card_x, card_y, w, h);
    let mut clicked: Option<&'static str> = None;
    let xf = ui.rise(12.0, 0.0, 0.5, Ease::SPRING);
    ui.with_xf(xf, |ui| {
        ui.rect(card, &jello_ui::style::glass(24.0));
        let (x, iw) = (card.x + 25.0, w - 50.0);
        widgets::scroll_view(ui, Id::new("st.scroll"), Rect::new(card.x, card.y, w, h - 40.0), content_h, |ui, off| {
            let mut y = card.y + 20.0 - off;
            ui.text(Rect::new(x, y, 400.0, 20.0), t!("storage.folder.title"), &TextStyle::new(15.0, WHITE).ellipsis());
            let hint = match &l.located {
                Located::Legacy(_) => t!("storage.folder.hint.legacy"),
                Located::Env(_) if !usable => t!("storage.folder.hint.dev"),
                _ => t!("storage.folder.hint"),
            };
            ui.text(Rect::new(x, y + 22.0, iw - 240.0, 16.0), hint, &TextStyle::new(12.0, DIM).ellipsis());
            let move_label = if legacy(l) { t!("storage.one.move") } else { t!("storage.move.button") };
            let open_label = t!("media.open_folder");
            let mw = widgets::button_width(ui, move_label, 18.0);
            let ow = widgets::button_width(ui, open_label, 18.0);
            let mr = Rect::new(x + iw - mw, y + 4.0, mw, 34.0);
            if widgets::button(ui, Id::new("st.open"), Rect::new(mr.x - 8.0 - ow, mr.y, ow, 34.0), open_label, ButtonKind::Soft).clicked {
                clicked = Some("open");
            }
            if usable && !running && widgets::button(ui, Id::new("st.move"), mr, move_label, ButtonKind::Soft).clicked {
                clicked = Some("move");
            } else if !usable || running {
                ui.rect(mr, &BoxStyle::solid(Color::white(0.08)).radius(17.0));
                ui.text(mr, move_label, &TextStyle::new(13.0, Color::white(0.4)).align(Align::Center));
            }
            y += 52.0;
            field(ui, &l.icons, Rect::new(x, y, iw, 40.0), &folder_label(l), None);
            y += 62.0;
            // what takes the space
            let u = l.storage.usage;
            let segs = [
                (Color::hex(0x5ba6f5), u.map_or(0, |u| u.game), t!("storage.use.game")),
                (Color::hex(0x9be8ad), u.map_or(0, |u| u.profiles), t!("storage.use.profiles")),
                (Color::hex(0xffd27a), u.map_or(0, |u| u.media), t!("storage.use.media")),
                (Color::hex(0xc9b6ff), u.map_or(0, |u| u.rest), t!("storage.use.rest")),
            ];
            let bar = Rect::new(x, y, iw, 10.0);
            ui.rect(bar, &BoxStyle::solid(Color::white(0.15)).radius(5.0));
            if let Some(u) = u {
                let tot = u.total().max(1) as f32;
                let mut bx = bar.x;
                for (i, (c, v, _)) in segs.iter().enumerate() {
                    let sw = (iw * *v as f32 / tot).max(if *v > 0 { 3.0 } else { 0.0 });
                    if sw > 0.0 {
                        let r = Rect::new(bx, bar.y, (sw - 2.0).max(1.0).min(bar.right() - bx), 10.0);
                        ui.rect(r, &BoxStyle::solid(*c).radius(if i == 0 { 5.0 } else { 1.5 }));
                    }
                    bx += sw;
                }
            }
            y += 22.0;
            for (i, (c, v, name)) in segs.iter().enumerate() {
                let (cx, cy) = (x + (i % 2) as f32 * (iw * 0.5), y + (i / 2) as f32 * 22.0);
                ui.rect(Rect::new(cx, cy + 5.0, 9.0, 9.0), &BoxStyle::solid(*c).radius(4.5));
                let ts = TextStyle::new(12.5, Color::white(0.86));
                // the name and its size share half the card
                let name_w = (iw * 0.5 - 17.0 - 70.0).max(220.0);
                ui.text(Rect::new(cx + 17.0, cy, name_w, 18.0), name, &ts.ellipsis());
                let nw = ui.measure(name, &ts).min(name_w);
                if u.is_some() {
                    ui.text(Rect::new(cx + 17.0 + nw + 6.0, cy, 90.0, 18.0), &gb(*v), &TextStyle::new(12.5, DIM));
                }
            }
            y += 50.0;
            // two facts on one line: the total, then the free space
            let total = match u {
                Some(u) => {
                    let all = t!("storage.in_all", size = gb(u.total()));
                    match u.free {
                        Some(f) => format!("{all} · {}", t!("storage.free_on", size = gb(f), drive = drive_of(l.paths.root()))),
                        None => all,
                    }
                }
                None => t!("storage.measuring").into(),
            };
            ui.text(Rect::new(x, y, iw, 18.0), &total, &TextStyle::new(12.5, DIM).ellipsis());
            y += 38.0;
            let cleaning = l.storage.cleaning.is_some();
            let mut rows: Vec<(&str, String, String, &'static str, bool)> = vec![
                (t!("storage.downloaded.title"), t!("storage.downloaded.sub").into(), if cleaning { t!("storage.downloaded.clearing").into() } else { with_size(t!("storage.downloaded.clear"), u.map(|u| u.game)) }, "clear", false),
                (t!("storage.trash.title"), t!("storage.trash.sub").into(), with_size(t!("storage.trash.empty"), u.map(|u| u.trash)), "trash", false),
            ];
            // only when "Switch and keep a backup" left some (board V9)
            if let Some((n, bytes)) = backups {
                rows.push((t!("storage.backups.title"), words::backups_row(n), with_size(t!("storage.backups.review"), Some(bytes)), "backups", false));
            }
            rows.push((t!("storage.remove"), if legacy(l) { t!("storage.remove.sub.legacy") } else { t!("storage.remove.sub") }.into(), t!("storage.remove.button").into(), "remove", true));
            for (title, sub, label, key, danger) in rows {
                ui.rect(Rect::new(x, y, iw, 1.0), &BoxStyle::solid(Color::white(0.13)));
                ui.text(Rect::new(x, y + 18.0, 480.0, 20.0), title, &TextStyle::new(15.0, if danger { RED } else { WHITE }).weight(500).ellipsis());
                ui.text(Rect::new(x, y + 40.0, iw - 190.0, 16.0), &sub, &TextStyle::new(12.5, DIM).ellipsis());
                let bw = widgets::button_width(ui, &label, 18.0).max(130.0);
                let br = Rect::new(x + iw - bw, y + 20.0, bw, 34.0);
                let off = cleaning || running && !matches!(key, "trash" | "backups") || (key == "remove" && (!usable || legacy(l))) || (key != "remove" && u.is_none());
                if off {
                    ui.rect(br, &BoxStyle::solid(Color::white(0.08)).radius(17.0));
                    ui.text(br, &label, &TextStyle::new(13.0, Color::white(0.4)).align(Align::Center));
                } else if danger {
                    if widgets::button(ui, Id::new("st.remove"), br, &label, ButtonKind::Danger).clicked {
                        clicked = Some(key);
                    }
                } else if widgets::button(ui, Id::new("st.row").with(key), br, &label, ButtonKind::Soft).clicked {
                    clicked = Some(key);
                }
                y += 80.0;
            }
        });
        let foot = if running { t!("storage.foot.running") } else { t!("storage.foot.closed") };
        ui.text(Rect::new(x, card.bottom() - 30.0, iw, 16.0), foot, &TextStyle::new(12.0, Color::white(0.5)).ellipsis());
    });
    match clicked {
        Some("open") => crate::launcher::show_in_folder(l.paths.root()),
        Some("move") => {
            if legacy(l) {
                open_first_prompt(l);
            } else {
                l.storage.dialog = Some(Dialog::Move(MoveDlg { first: false, picked: None, target: None, leave_game: false, move_exe: true, error: None, picking: None }));
            }
        }
        Some("remove") => open_remove(l),
        Some("backups") => l.storage.dialog = Some(Dialog::Backups(BackupsDlg::default())),
        Some("clear") if !l.snapshot => {
            let p = l.paths.clone();
            let (tx, rx) = mpsc::channel();
            std::thread::spawn(move || {
                let _ = p.clear_downloaded_files();
                let _ = tx.send(());
            });
            l.storage.cleaning = Some(rx);
        }
        Some("trash") if !l.snapshot => {
            let t = l.paths.trash_dir();
            let (tx, rx) = mpsc::channel();
            std::thread::spawn(move || {
                let _ = std::fs::remove_dir_all(&t);
                let _ = tx.send(());
            });
            l.storage.cleaning = Some(rx);
        }
        _ => {}
    }
}

/// The profiles' names and folders (for Keep my worlds).
fn profile_dirs(l: &Launcher) -> Vec<(String, PathBuf)> {
    l.profiles.list().iter().map(|p| (p.name.clone(), l.paths.profile_dir(&p.id))).collect()
}

fn open_remove(l: &mut Launcher) {
    let worlds = if l.snapshot { Some((3, 16 * (1u64 << 30) / 10)) } else { Some(relocate::worlds_size(&profile_dirs(l))) };
    let keep_to = if l.snapshot { Some(PathBuf::from("C:\\Users\\Nova\\Documents").join(relocate::WORLDS_FOLDER)) } else { relocate::worlds_dir() };
    l.storage.dialog = Some(Dialog::Remove(RemoveDlg { keep: true, worlds, keep_to, error: None, picking: None }));
}

/// The path box with a folder icon, and Change… when `change` is given. True when Change… was clicked.
fn field(ui: &mut Ui, icons: &crate::icons::Icons, r: Rect, path: &str, change: Option<Id>) -> bool {
    ui.rect(r, &BoxStyle::solid(Color::rgba(0, 20, 32, 0.30)).radius(14.0).border(1.0, Color::white(0.22)));
    ui.icon(&icons.folder, Rect::new(r.x + 14.0, r.y, 17.0, r.h), 17.0, Color::white(0.85));
    let label = t!("firststart.change");
    let cw = widgets::button_width(ui, label, 14.0).ceil().max(88.0);
    let bw = if change.is_some() { cw + 8.0 } else { 0.0 };
    ui.text(Rect::new(r.x + 42.0, r.y, r.w - 52.0 - bw, r.h), path, &TextStyle::new(14.0, WHITE).ellipsis());
    match change {
        Some(id) => widgets::button(ui, id, Rect::new(r.right() - 6.0 - cw, r.y + (r.h - 32.0) * 0.5, cw, 32.0), label, ButtonKind::Soft).clicked,
        None => false,
    }
}

fn check_sub() -> TextStyle {
    TextStyle::new(12.5, DIM).wrap().top().line(17.0)
}

/// The height [`checkbox`] takes, without drawing it.
fn checkbox_h(ui: &mut Ui, w: f32, sub: &str) -> f32 {
    20.0 + if sub.is_empty() { 0.0 } else { ui.text_height(sub, &check_sub(), w - 28.0).1 + 2.0 }
}

/// A checkbox with a line under it. Returns its height. (Also the first-start window's.)
#[allow(clippy::too_many_arguments)]
pub(crate) fn checkbox(ui: &mut Ui, icons: &crate::icons::Icons, id: Id, x: f32, y: f32, w: f32, label: &str, sub: &str, on: &mut bool) -> f32 {
    let sub_st = check_sub();
    let h = checkbox_h(ui, w, sub);
    let sub_h = h - 20.0;
    let r = Rect::new(x, y, w, h);
    let resp = ui.interact(id, r);
    if resp.clicked {
        *on = !*on;
    }
    let bx = Rect::new(x, y + 1.0, 18.0, 18.0);
    if *on {
        ui.rect(bx, &BoxStyle::solid(Color::hex(0x3D99F6)).radius(5.0));
        ui.icon(&icons.check, bx, 13.0, WHITE);
    } else {
        let hv = ui.hover_t(id, resp.hovered);
        ui.rect(bx, &BoxStyle::solid(Color::rgba(0, 0, 0, 0.0)).radius(5.0).border(1.5, Color::white(0.55 + 0.2 * hv)));
    }
    ui.text(Rect::new(x + 28.0, y, w - 28.0, 20.0), label, &TextStyle::new(14.0, WHITE));
    if !sub.is_empty() {
        ui.text(Rect::new(x + 28.0, y + 21.0, w - 28.0, sub_h), sub, &sub_st);
    }
    h
}

fn wrap(ui: &mut Ui, r: Rect, s: &str, size: f32, color: Color) -> f32 {
    let st = TextStyle::new(size, color).wrap().top().line(size * 1.42);
    let h = ui.text_height(s, &st, r.w).1;
    ui.text(Rect::new(r.x, r.y, r.w, h), s, &st);
    h
}

/// The height [`wrap`] takes, without drawing.
/// One-folder's small lines (12.5 px, 18 px a line): how much taller than one line `s` is at width `w`.
fn line_extra(ui: &mut Ui, w: f32, s: &str) -> f32 {
    (ui.text_height(s, &TextStyle::new(12.5, WHITE).wrap().top().line(18.0), w).1 - 18.0).max(0.0)
}

/// A small line in its 18 px row, or wrapped downward when it needs more (`extra` from `line_extra`).
fn small_lines(ui: &mut Ui, r: Rect, s: &str, st: TextStyle, extra: f32) {
    if extra > 0.0 {
        ui.text(Rect::new(r.x, r.y, r.w, r.h + extra), s, &st.wrap().top().line(18.0));
    } else {
        ui.text(r, s, &st.ellipsis());
    }
}

fn wrap_h(ui: &mut Ui, w: f32, s: &str, size: f32) -> f32 {
    ui.text_height(s, &TextStyle::new(size, WHITE).wrap().top().line(size * 1.42), w).1
}

// ---- the dialogs ---------------------------------------------------------------------------------

/// [`root_label`], with a Mac's or Linux's sample folder in snapshots (`--platform mac|linux`).
fn folder_label(l: &Launcher) -> String {
    match crate::selfbuild::shown().os {
        "macos" if l.snapshot => "/Users/Nova/Library/Application Support/Jello".into(),
        "linux" if l.snapshot => "/home/nova/.local/share/Jello".into(),
        _ => root_label(l),
    }
}

impl StorageState {
    /// Another launcher has started (the updates row's Move): close this window.
    pub fn close_for_handover(&mut self) {
        self.closing = true;
    }
}

/// Everything above the screen: the open dialog or the copy in progress. Call after the screen is drawn.
pub fn overlay(l: &mut Launcher, ui: &mut Ui) {
    if !l.storage.closing {
        overlay_inner(l, ui);
    }
    // a copy runs on its own thread: keep frames coming to show its progress and see it end
    if l.storage.job.is_some() {
        ui.request_frame_in(0.1);
    }
    // closes in the frame that hands off: the helper waits for this window, and nothing may ask for another frame
    if l.storage.closing {
        ui.window_cmd(WindowCmd::Close);
    }
}

fn overlay_inner(l: &mut Launcher, ui: &mut Ui) {
    l.storage.poll(ui);
    if l.storage.job.is_some() {
        job(l, ui);
        return;
    }
    let Some(d) = l.storage.dialog.take() else { return };
    ui.layer();
    dim(ui, 0.5);
    let sz = ui.size();
    ui.interact(Id::new("st.block"), Rect::new(0.0, 0.0, sz.x, sz.y));
    let keep = match d {
        Dialog::Move(m) if m.first => one_folder(l, ui, m),
        Dialog::Move(m) => move_dialog(l, ui, m),
        Dialog::Remove(r) => remove_dialog(l, ui, r),
        Dialog::Backups(b) => backups_dialog(l, ui, b),
    };
    if l.storage.dialog.is_none() && l.storage.job.is_none() {
        l.storage.dialog = keep;
    }
}

fn card(ui: &mut Ui, w: f32, h: f32) -> Rect {
    let sz = ui.size();
    let r = Rect::new(((sz.x - w) * 0.5).round(), ((sz.y - h) * 0.5).round().max(20.0), w, h);
    modal_card(ui, r);
    ui.interact(Id::new("st.card"), r);
    r
}

fn note_style() -> TextStyle {
    TextStyle::new(13.0, Color::white(0.9)).wrap().top().line(18.5)
}

/// The height [`note_box`] takes, without drawing.
fn note_h(ui: &mut Ui, w: f32, s: &str) -> f32 {
    ui.text_height(s, &note_style(), w - 52.0).1 + 22.0
}

fn note_box(ui: &mut Ui, icons: &crate::icons::Icons, r: Rect, s: &str, warn: bool) -> f32 {
    let st = note_style();
    let h = note_h(ui, r.w, s);
    let (fill, border) = if warn { (Color::rgba(255, 180, 80, 0.14), Color::rgba(255, 200, 120, 0.4)) } else { (Color::rgba(61, 153, 246, 0.14), Color::rgba(120, 180, 255, 0.35)) };
    let b = Rect::new(r.x, r.y, r.w, h);
    ui.rect(b, &BoxStyle::solid(fill).radius(12.0).border(1.0, border));
    ui.icon(if warn { &icons.warn } else { &icons.refresh }, Rect::new(b.x + 14.0, b.y + 11.0, 17.0, 18.0), 16.0, Color::hex(0x9fcbff));
    ui.text(Rect::new(b.x + 40.0, b.y + 11.0, r.w - 52.0, h - 22.0), s, &st);
    h
}

/// Same drive and nothing outside the folder: the helper renames the folder instead of copying it.
fn renames(l: &Launcher, to: &Path) -> bool {
    install::same_drive(l.paths.root(), to) && l.settings.general.game_folder.is_none()
}

/// The rename/copy note under the folder for Move.
fn move_note(l: &Launcher, to: &Path, leave_game: bool) -> String {
    let u = l.storage.usage.or(l.snapshot.then(Usage::sample));
    if renames(l, to) {
        return t!("storage.move.note.rename").into();
    }
    let size = u.map(|u| if leave_game { u.total() - u.game } else { u.total() }).map(gb);
    let free = install::free_space(to).or(if l.snapshot { Some(812 * (1u64 << 30)) } else { None }).map(gb);
    if crate::selfbuild::shown().os != "windows" {
        // no drive letters: name the other drive without one
        return match (size, free) {
            (Some(size), Some(free)) => t!("storage.move.note.other_drive.free", size = size, free = free),
            (Some(size), None) => t!("storage.move.note.other_drive", size = size),
            (None, Some(free)) => t!("storage.move.note.other_drive_all.free", free = free),
            (None, None) => t!("storage.move.note.other_drive_all").into(),
        };
    }
    let drive = drive_of(to);
    match (size, free) {
        (Some(size), Some(free)) => t!("storage.move.note.copy.free", drive = drive, size = size, free = free),
        (Some(size), None) => t!("storage.move.note.copy", drive = drive, size = size),
        (None, Some(free)) => t!("storage.move.note.copy_all.free", drive = drive, free = free),
        (None, None) => t!("storage.move.note.copy_all", drive = drive),
    }
}

/// I4: Move Jello.
fn move_dialog(l: &mut Launcher, ui: &mut Ui, mut m: MoveDlg) -> Option<Dialog> {
    if let Some(p) = poll_pick(&mut m.picking, ui) {
        m.target = Some(install::check_target(&p, Some(l.paths.root()), &install::program_files()));
        m.picked = Some(p);
        m.error = None;
    }
    // a Mac's Jello.app stays in Applications
    let outside = exe_outside(l);
    let exe_row = outside && crate::selfbuild::shown().os != "macos";
    let (w, x_pad) = (540.0, 32.0);
    let iw = w - x_pad * 2.0;
    // measure first: the card grows with the text
    let note = match &m.target {
        Some(Ok(t)) => Some((move_note(l, &t.path, m.leave_game), false)),
        Some(Err(e)) => Some((e.clone(), true)),
        None => None,
    };
    let warning = match &m.target {
        Some(Ok(Target { warning: Some(wn), .. })) => Some(wn.clone()),
        _ => None,
    };
    let intro = t!("storage.move.intro");
    let leave = match l.storage.usage.or(l.snapshot.then(Usage::sample)) {
        Some(u) => t!("storage.move.leave.size", size = gb(u.game)),
        None => t!("storage.move.leave").into(),
    };
    let leave_sub = t!("storage.move.leave.sub");
    let exe_sub = exe_row.then(|| {
        let at = if l.snapshot { "Downloads".to_string() } else { current_exe().parent().map(short_path).unwrap_or_default() };
        t!("storage.move.exe.sub", folder = at)
    });
    let how = match &m.target {
        Some(Ok(t)) if renames(l, &t.path) => t!("storage.move.how.rename"),
        _ => t!("storage.move.how.copy"),
    };
    let content = 28.0 + 36.0 + wrap_h(ui, iw, intro, 14.0) + 22.0 + 20.0 + 58.0
        + note.as_ref().map_or(0.0, |(s, _)| note_h(ui, iw, s) + 14.0)
        + warning.as_deref().map_or(0.0, |wn| wrap_h(ui, iw, wn, 12.5) + 10.0)
        + checkbox_h(ui, iw, leave_sub) + 14.0
        + exe_sub.as_deref().map_or(0.0, |s| checkbox_h(ui, iw, s) + 14.0)
        + wrap_h(ui, iw, how, 12.5);
    // the error sits above the buttons
    let room = content + 16.0 + 70.0 + if m.error.is_some() { 42.0 } else { 0.0 };
    let h: f32 = 484.0 + if outside { 54.0 } else { 0.0 } + if note.is_none() { -40.0 } else { 0.0 } + if m.error.is_some() { 40.0 } else { 0.0 };
    let r = card(ui, w, h.max(room.ceil()));
    let (x, mut y) = (r.x + x_pad, r.y + 28.0);
    let mut act = 0;
    ui.text(Rect::new(x, y, iw, 30.0), t!("storage.move.title"), &TextStyle::new(22.0, WHITE).weight(600).ellipsis());
    y += 36.0;
    y += wrap(ui, Rect::new(x, y, iw, 0.0), intro, 14.0, Color::white(0.86)) + 22.0;
    ui.text(Rect::new(x, y, iw, 16.0), t!("storage.move.new_folder"), &TextStyle::new(11.5, Color::white(0.7)).weight(600));
    y += 20.0;
    let shown = match (&m.target, &m.picked) {
        (Some(Ok(t)), _) => t.path.display().to_string(),
        (_, Some(p)) => p.display().to_string(),
        _ => t!("storage.choose_folder").into(),
    };
    if field(ui, &l.icons, Rect::new(x, y, iw, 44.0), &shown, Some(Id::new("st.mv.change"))) && m.picking.is_none() && !l.snapshot {
        m.picking = Some(pick_folder(ui, t!("storage.move.pick")));
    }
    y += 58.0;
    if let Some((s, warn)) = &note {
        y += note_box(ui, &l.icons, Rect::new(x, y, iw, 0.0), s, *warn) + 14.0;
    }
    if let Some(wn) = &warning {
        y += wrap(ui, Rect::new(x, y, iw, 0.0), wn, 12.5, RED) + 10.0;
    }
    y += checkbox(ui, &l.icons, Id::new("st.mv.leave"), x, y, iw, &leave, leave_sub, &mut m.leave_game) + 14.0;
    if let Some(sub) = &exe_sub {
        y += checkbox(ui, &l.icons, Id::new("st.mv.exe"), x, y, iw, t!("storage.move.exe"), sub, &mut m.move_exe) + 14.0;
    }
    wrap(ui, Rect::new(x, y, iw, 0.0), how, 12.5, DIM);
    if let Some(e) = &m.error {
        wrap(ui, Rect::new(x, r.bottom() - 112.0, iw, 0.0), e, 13.0, RED);
    }
    let by = r.bottom() - 28.0 - 42.0;
    let ok = matches!(m.target, Some(Ok(_)));
    let (go, cancel) = (t!("storage.move.go"), t!("common.cancel"));
    let mw = btn_w(ui, go, false);
    let cw = btn_w(ui, cancel, false);
    if btn(ui, Id::new("st.mv.cancel"), Rect::new(r.right() - x_pad - mw - 12.0 - cw, by, cw, 42.0), None, cancel, false) {
        act = 1;
    }
    let mr = Rect::new(r.right() - x_pad - mw, by, mw, 42.0);
    if ok {
        if btn(ui, Id::new("st.mv.go"), mr, None, go, true) {
            act = 2;
        }
    } else {
        ui.rect(mr, &BoxStyle::solid(Color::white(0.08)).radius(21.0));
        ui.text(mr, go, &TextStyle::new(15.0, Color::white(0.4)).weight(600).align(Align::Center));
    }
    match act {
        1 => None,
        2 => {
            let t = match &m.target {
                Some(Ok(t)) => t.path.clone(),
                _ => return Some(Dialog::Move(m)),
            };
            start_move(l, t, m)
        }
        _ => Some(Dialog::Move(m)),
    }
}

/// I2: the one-time prompt for an install from before the one folder.
fn one_folder(l: &mut Launcher, ui: &mut Ui, mut m: MoveDlg) -> Option<Dialog> {
    if let Some(p) = poll_pick(&mut m.picking, ui) {
        m.target = Some(install::check_target(&p, Some(l.paths.root()), &install::program_files()));
        m.picked = Some(p);
        m.error = None;
    }
    let (w, pad) = (700.0, 44.0);
    let iw = w - pad * 2.0;
    let note = match &m.target {
        Some(Ok(t)) => (move_note(l, &t.path, false), false),
        Some(Err(e)) => (e.clone(), true),
        None => (t!("storage.one.choose").into(), true),
    };
    // measure first: the card grows with the text
    let intro = t!("storage.one.intro");
    let exe_sub = t!("storage.one.exe.sub");
    let note_extra = line_extra(ui, iw, &note.0);
    let later_extra = line_extra(ui, iw, t!("storage.one.later"));
    let close_extra = line_extra(ui, iw, t!("storage.one.close_first"));
    let extra = note_extra + later_extra + close_extra;
    let room = 594.0 + wrap_h(ui, iw, intro, 14.5) + checkbox_h(ui, iw, exe_sub) + if m.error.is_some() { 22.0 } else { 0.0 } + 30.0 + extra;
    let r = card(ui, w, (716.0f32 + extra + if m.error.is_some() { 30.0 } else { 0.0 }).max(room.ceil()));
    let (x, mut y) = (r.x + pad, r.y + 30.0);
    ui.text(Rect::new(x, y, iw, 32.0), t!("storage.one.title"), &TextStyle::new(24.0, WHITE).weight(600).ellipsis());
    y += 40.0;
    y += wrap(ui, Rect::new(x, y, iw, 0.0), intro, 14.5, Color::white(0.86)) + 16.0;
    ui.text(Rect::new(x, y, iw, 16.0), t!("storage.one.what_moves"), &TextStyle::new(11.5, Color::white(0.7)).weight(600));
    y += 22.0;
    let s = l.storage.sizes;
    let n_acc = l.accounts.as_ref().map_or(0, |a| a.list().len());
    let gf = l.settings.general.game_folder.clone();
    let rows: Vec<(&jello_ui::Icon, &str, String, String)> = vec![
        (&l.icons.puzzle, t!("storage.one.profiles"), match &gf {
            Some(g) => t!("list.and", first = folder_label(l), last = g.display().to_string()),
            None => folder_label(l),
        }, s.map_or("…".into(), |s| gb(s.0))),
        (&l.icons.download, t!("storage.use.game"), t!("storage.one.game.from").into(), s.map_or("…".into(), |s| gb(s.1))),
        (&l.icons.monitor, t!("storage.one.launcher"), exe_label(l), s.map_or("…".into(), |s| gb(s.2))),
        (&l.icons.lock, t!("storage.one.signins"), t!("storage.one.signins.from").into(), t!("storage.one.accounts", count = n_acc)),
    ];
    for (ic, name, from, size) in rows {
        let tile = Rect::new(x, y + 9.0, 32.0, 32.0);
        ui.rect(tile, &BoxStyle::solid(Color::white(0.14)).radius(9.0));
        ui.icon(ic, tile, 17.0, WHITE);
        ui.text(Rect::new(x + 44.0, y + 7.0, iw - 160.0, 19.0), name, &TextStyle::new(14.0, WHITE).weight(500).ellipsis());
        ui.text(Rect::new(x + 44.0, y + 25.0, iw - 160.0, 17.0), &from, &TextStyle::new(12.5, DIM).ellipsis());
        ui.text(Rect::new(x + iw - 110.0, y, 110.0, 50.0), &size, &TextStyle::new(13.0, Color::white(0.85)).align(Align::Right));
        ui.rect(Rect::new(x, y + 50.0, iw, 1.0), &BoxStyle::solid(Color::white(0.12)));
        y += 56.0;
    }
    y += 16.0;
    ui.text(Rect::new(x, y, iw, 16.0), t!("storage.one.move_to"), &TextStyle::new(11.5, Color::white(0.7)).weight(600));
    y += 20.0;
    let shown = match (&m.target, &m.picked) {
        (Some(Ok(t)), _) => t.path.display().to_string(),
        (_, Some(p)) => p.display().to_string(),
        _ => t!("storage.choose_folder").into(),
    };
    if field(ui, &l.icons, Rect::new(x, y, iw, 44.0), &shown, Some(Id::new("st.of.change"))) && m.picking.is_none() && !l.snapshot {
        m.picking = Some(pick_folder(ui, t!("firststart.pick.folder")));
    }
    y += 52.0;
    let ns = TextStyle::new(12.5, if note.1 { RED } else { DIM });
    small_lines(ui, Rect::new(x + 2.0, y, iw, 18.0), &note.0, ns, note_extra);
    y += 32.0 + note_extra;
    y += checkbox(ui, &l.icons, Id::new("st.of.exe"), x, y, iw, t!("firststart.move"), exe_sub, &mut m.move_exe) + 22.0;
    if let Some(e) = &m.error {
        ui.text(Rect::new(x, y - 12.0, iw, 18.0), e, &TextStyle::new(13.0, RED).ellipsis());
        y += 22.0;
    }
    let ok = matches!(m.target, Some(Ok(_)));
    let (go_label, later_label) = (t!("storage.one.move"), t!("common.not_now"));
    let go = Rect::new(x, y, btn_w(ui, go_label, false).max(300.0), 46.0);
    let mut act = 0;
    if ok {
        if btn(ui, Id::new("st.of.go"), go, None, go_label, true) {
            act = 2;
        }
    } else {
        ui.rect(go, &BoxStyle::solid(Color::white(0.08)).radius(23.0));
        ui.text(go, go_label, &TextStyle::new(15.0, Color::white(0.4)).weight(600).align(Align::Center));
    }
    let later_w = btn_w(ui, later_label, false).max(140.0);
    if btn(ui, Id::new("st.of.later"), Rect::new(go.right() + 16.0, y, later_w, 46.0), None, later_label, false) {
        act = 1;
    }
    y += 62.0;
    small_lines(ui, Rect::new(x, y, iw, 18.0), t!("storage.one.later"), TextStyle::new(12.5, DIM), later_extra);
    small_lines(ui, Rect::new(x, y + 40.0 + later_extra, iw, 18.0), t!("storage.one.close_first"), TextStyle::new(12.5, Color::white(0.6)), close_extra);
    match act {
        1 => {
            l.settings.general.one_folder_asked = true;
            l.save_settings();
            None
        }
        2 if l.game_running() => {
            m.error = Some(t!("storage.close_game_first").into());
            Some(Dialog::Move(m))
        }
        2 => {
            let t = match &m.target {
                Some(Ok(t)) => t.path.clone(),
                _ => return Some(Dialog::Move(m)),
            };
            l.settings.general.one_folder_asked = true;
            l.save_settings();
            start_move(l, t, m)
        }
        _ => Some(Dialog::Move(m)),
    }
}

/// The plan for the helper (Move or Remove).
fn plan(l: &Launcher, finish: Finish) -> Plan {
    // a Mac's launcher is Jello.app itself
    let exe = match crate::selfbuild::this().install.clone() {
        crate::selfbuild::Install::MacApp(app) => app,
        _ => current_exe(),
    };
    let exe_inside = matches!(l.located, Located::Folder { exe_inside: true, .. });
    let root = l.paths.root().to_path_buf();
    let pointer = install::pointer_dir(&exe).and_then(|d| install::pointer_at(&d));
    // Jello.app is always Jello's own: Remove moves it to the Trash
    let delete_exe = !exe_inside && (legacy(l) || pointer.as_deref() == Some(root.as_path()) || exe.extension().is_some_and(|e| e == "app"));
    Plan { pid: std::process::id(), root, exe, exe_inside, delete_exe, links: ShortcutDirs::from_env(), finish }
}

/// Move: same drive is a rename by the helper; another drive is copied here first, with progress.
fn start_move(l: &mut Launcher, to: PathBuf, m: MoveDlg) -> Option<Dialog> {
    if l.snapshot {
        return Some(Dialog::Move(m));
    }
    let root = l.paths.root().to_path_buf();
    // profiles from the old "Game folder" come in too
    let extra: Vec<(PathBuf, String)> = match &l.settings.general.game_folder {
        Some(_) => l.profiles.list().iter().map(|p| (l.paths.profile_dir(&p.id), p.id.clone())).filter(|(d, _)| d.is_dir()).collect(),
        None => Vec::new(),
    };
    let rename = renames(l, &to);
    let mut delete: Vec<PathBuf> = extra.iter().map(|(d, _)| d.clone()).collect();
    if rename && m.leave_game {
        // renamed whole, then Minecraft and Java are deleted from the new place
        let game = l.paths.game_dir();
        delete.push(to.join(game.strip_prefix(&root).unwrap_or(&game)));
    }
    let p = plan(l, Finish::Move { to: to.clone(), rename, delete, move_exe: m.move_exe && exe_outside(l) && !cfg!(target_os = "macos") });
    if rename {
        return match relocate::start_finish(&p) {
            Ok(()) => {
                l.storage.closing = true;
                None
            }
            Err(e) => Some(Dialog::Move(MoveDlg { error: Some(t!("storage.move.failed", error = e.to_string())), ..m })),
        };
    }
    let done = Arc::new(AtomicU64::new(0));
    let total = install::tree_size(&root).1 + extra.iter().map(|(d, _)| install::tree_size(d).1).sum::<u64>();
    let skip_game = if m.leave_game { install::tree_size(&l.paths.game_dir()).1 } else { 0 };
    let (tx, rx) = mpsc::channel();
    let d2 = done.clone();
    let leave = m.leave_game;
    std::thread::spawn(move || {
        let _ = tx.send(relocate::copy_for_move(&root, &to, leave, &extra, &d2).map_err(|e| e.to_string()));
    });
    l.storage.job = Some(Job { title: t!("storage.job.move"), done, total: total.saturating_sub(skip_game).max(1), rx, plan: p, back: Dialog::Move(m) });
    None
}

/// I5: Remove Jello.
fn remove_dialog(l: &mut Launcher, ui: &mut Ui, mut d: RemoveDlg) -> Option<Dialog> {
    if let Some(p) = poll_pick(&mut d.picking, ui) {
        d.keep_to = Some(p.join(relocate::WORLDS_FOLDER));
    }
    let (w, pad) = (540.0, 32.0);
    let iw = w - pad * 2.0;
    let os = crate::selfbuild::shown().os;
    let title = match os {
        "macos" => t!("storage.remove.ask.mac"),
        "linux" => t!("storage.remove.ask.linux"),
        _ => t!("storage.remove.ask.pc"),
    };
    // the folder and its size: two facts on one line
    let folder = match l.storage.usage {
        Some(u) => format!("{} · {}", t!("storage.remove.folder"), gb(u.total())),
        None => t!("storage.remove.folder").into(),
    };
    let outside = exe_outside(l) && plan(l, Finish::Remove).delete_exe;
    // a Mac's Jello.app is never in the folder: it has its own line
    let folder_sub = if os == "macos" {
        t!("storage.remove.folder.sub.mac").into()
    } else if outside {
        t!("storage.remove.folder.sub.exe", exe = exe_label(l))
    } else {
        t!("storage.remove.folder.sub").into()
    };
    let outside_item = match os {
        "macos" => ("Jello.app", t!("storage.remove.app.sub")),
        "linux" => (t!("storage.remove.apps_menu"), t!("storage.remove.apps_menu.sub")),
        _ => (t!("storage.remove.shortcut"), t!("storage.remove.shortcut.sub")),
    };
    let items = [(&l.icons.folder, folder.as_str(), Some(folder_label(l)), folder_sub.as_str()), (&l.icons.monitor, outside_item.0, None, outside_item.1)];
    let (n, bytes) = d.worlds.unwrap_or((0, 0));
    let to = d.keep_to.as_deref().map(short_path).unwrap_or_else(|| "Documents".into());
    let keep_sub = t!("storage.remove.keep.sub", count = n, size = gb(bytes), folder = to);
    let change = t!("firststart.change");
    let chw = widgets::button_width(ui, change, 14.0).ceil().max(84.0);
    let keep_w = iw - chw - 12.0;
    let ns = t!("storage.remove.not_touched");
    let sub_st = TextStyle::new(12.5, DIM).wrap().top().line(18.0);
    let ns_st = TextStyle::new(12.5, Color::white(0.8)).wrap().top().line(18.0);
    // measure first: the card grows with the text
    let mut room = 28.0 + 36.0 + 32.0;
    for (_, _, path, s) in &items {
        room += 22.0 + if path.is_some() { 18.0 } else { 0.0 } + ui.text_height(s, &sub_st, iw - 30.0).1 + 16.0;
    }
    let keep_step = (checkbox_h(ui, keep_w, &keep_sub) + 22.0).max(78.0);
    let nh = ui.text_height(ns, &ns_st, iw - 54.0).1 + 22.0;
    room += 14.0 + keep_step + nh + 16.0 + 18.0 + d.error.as_deref().map_or(0.0, |e| 6.0 + wrap_h(ui, iw, e, 13.0)) + 16.0 + 70.0;
    let r = card(ui, w, (524.0f32 + if d.error.is_some() { 30.0 } else { 0.0 }).max(room.ceil()));
    let (x, mut y) = (r.x + pad, r.y + 28.0);
    ui.text(Rect::new(x, y, iw, 30.0), title, &TextStyle::new(22.0, WHITE).weight(600).ellipsis());
    y += 36.0;
    ui.text(Rect::new(x, y, iw, 20.0), t!("storage.remove.deletes"), &TextStyle::new(14.0, Color::white(0.86)).ellipsis());
    y += 32.0;
    for (ic, t, path, s) in items {
        ui.icon(ic, Rect::new(x, y + 1.0, 18.0, 20.0), 18.0, WHITE);
        ui.text(Rect::new(x + 30.0, y, iw - 30.0, 20.0), t, &TextStyle::new(14.0, WHITE).weight(500).ellipsis());
        let mut yy = y + 22.0;
        if let Some(p) = path {
            ui.text(Rect::new(x + 30.0, yy, iw - 30.0, 18.0), &p, &TextStyle::new(12.5, DIM).ellipsis());
            yy += 18.0;
        }
        let hh = ui.text_height(s, &sub_st, iw - 30.0).1;
        ui.text(Rect::new(x + 30.0, yy, iw - 30.0, hh), s, &sub_st);
        y = yy + hh + 16.0;
    }
    ui.rect(Rect::new(x, y - 4.0, iw, 1.0), &BoxStyle::solid(Color::white(0.14)));
    y += 14.0;
    checkbox(ui, &l.icons, Id::new("st.rm.keep"), x, y, keep_w, t!("storage.remove.keep"), &keep_sub, &mut d.keep);
    if widgets::button(ui, Id::new("st.rm.where"), Rect::new(x + iw - chw, y, chw, 30.0), change, ButtonKind::Soft).clicked && d.picking.is_none() && !l.snapshot {
        d.picking = Some(pick_folder(ui, t!("storage.remove.pick")));
    }
    y += keep_step;
    ui.rect(Rect::new(x, y, iw, nh), &BoxStyle::solid(Color::rgba(0, 0, 0, 0.18)).radius(12.0).border(1.0, Color::white(0.14)));
    ui.icon(&l.icons.shield, Rect::new(x + 14.0, y + 11.0, 16.0, 18.0), 16.0, Color::white(0.8));
    ui.text(Rect::new(x + 40.0, y + 11.0, iw - 54.0, nh - 22.0), ns, &ns_st);
    y += nh + 16.0;
    ui.text(Rect::new(x, y, iw, 18.0), t!("storage.remove.undone"), &TextStyle::new(12.5, RED).weight(500).ellipsis());
    if let Some(e) = &d.error {
        wrap(ui, Rect::new(x, y + 24.0, iw, 0.0), e, 13.0, RED);
    }
    let by = r.bottom() - 28.0 - 42.0;
    let (go, cancel) = (t!("storage.remove"), t!("common.cancel"));
    let rw = btn_w(ui, go, false);
    let cw = btn_w(ui, cancel, false);
    let mut act = 0;
    if btn(ui, Id::new("st.rm.cancel"), Rect::new(r.right() - pad - rw - 12.0 - cw, by, cw, 42.0), None, cancel, false) {
        act = 1;
    }
    let rr = Rect::new(r.right() - pad - rw, by, rw, 42.0);
    if widgets::button(ui, Id::new("st.rm.go"), rr, go, ButtonKind::Danger).clicked {
        act = 2;
    }
    match act {
        1 => None,
        2 if l.snapshot => Some(Dialog::Remove(d)),
        2 if l.game_running() => Some(Dialog::Remove(RemoveDlg { error: Some(t!("storage.close_game_first").into()), ..d })),
        2 => start_remove(l, d),
        _ => Some(Dialog::Remove(d)),
    }
}

fn start_remove(l: &mut Launcher, d: RemoveDlg) -> Option<Dialog> {
    let p = plan(l, Finish::Remove);
    if !install::is_jello_folder(&p.root) {
        return Some(Dialog::Remove(RemoveDlg { error: Some(t!("storage.remove.not_jello").into()), ..d }));
    }
    // sign-ins left in Credential Manager or the Keychain (from before the move) go too, and on Mac and Linux the key
    // that unlocks secrets.dat
    #[cfg(any(windows, target_os = "macos", target_os = "linux"))]
    if let Some(a) = &l.accounts {
        use jello_auth::SecretStore;
        let k = crate::launcher::keyring();
        let file = crate::network::config::NetFile::new(l.paths.root());
        let mut servers: Vec<String> = file.servers().into_iter().map(|s| s.url).collect();
        servers.extend(file.server());
        servers.push(crate::network::config::THIS_PC.into());
        for acc in a.list() {
            let _ = k.delete(&acc.id);
            for s in &servers {
                let _ = k.delete(&format!("network:{s}:{}", crate::network::config::undashed(&acc.uuid)));
            }
        }
        if !cfg!(windows) {
            let _ = jello_auth::FileSecretStore::in_folder(l.paths.root()).forget_key();
        }
    }
    if !d.keep {
        return match relocate::start_finish(&p) {
            Ok(()) => {
                l.storage.closing = true;
                None
            }
            Err(e) => Some(Dialog::Remove(RemoveDlg { error: Some(t!("storage.remove.failed", error = e.to_string())), ..d })),
        };
    }
    let Some(to) = d.keep_to.clone() else {
        return Some(Dialog::Remove(RemoveDlg { error: Some(t!("storage.remove.pick_first").into()), ..d }));
    };
    let profiles = profile_dirs(l);
    let done = Arc::new(AtomicU64::new(0));
    let total = d.worlds.map_or(1, |w| w.1.max(1));
    let (tx, rx) = mpsc::channel();
    let d2 = done.clone();
    std::thread::spawn(move || {
        let _ = tx.send(relocate::keep_worlds(&profiles, &to, &d2).map(|_| ()).map_err(|e| e.to_string()));
    });
    l.storage.job = Some(Job { title: t!("storage.job.keep"), done, total, rx, plan: p, back: Dialog::Remove(d) });
    None
}

/// The copy in progress; then the hand-off to the helper and the window closes.
fn job(l: &mut Launcher, ui: &mut Ui) {
    let Some(j) = l.storage.job.take() else { return };
    match j.rx.try_recv() {
        Ok(Ok(())) => {
            match relocate::start_finish(&j.plan) {
                Ok(()) => l.storage.closing = true,
                Err(e) => l.storage.dialog = Some(with_error(j.back, t!("storage.job.failed", error = e.to_string()))),
            }
            return;
        }
        Ok(Err(e)) => {
            l.storage.dialog = Some(with_error(j.back, t!("storage.job.copy_failed", error = e)));
            return;
        }
        Err(mpsc::TryRecvError::Disconnected) => {
            l.storage.dialog = Some(with_error(j.back, t!("storage.job.stopped").into()));
            return;
        }
        Err(mpsc::TryRecvError::Empty) => {}
    }
    ui.layer();
    dim(ui, 0.5);
    let sz = ui.size();
    ui.interact(Id::new("st.block"), Rect::new(0.0, 0.0, sz.x, sz.y));
    let r = card(ui, 440.0, 200.0);
    let done = j.done.load(Ordering::Relaxed).min(j.total);
    ui.text(Rect::new(r.x, r.y + 30.0, r.w, 28.0), j.title, &TextStyle::new(21.0, WHITE).weight(600).align(Align::Center).ellipsis());
    ui.text(Rect::new(r.x, r.y + 66.0, r.w, 20.0), &words::copied_of(&gb(done), &gb(j.total)), &TextStyle::new(14.0, Color::white(0.85)).align(Align::Center));
    progress_bar(ui, Rect::new(r.x + 40.0, r.y + 106.0, r.w - 80.0, 6.0), Some(done as f32 / j.total as f32));
    spinner(ui, jello_ui::vec2(r.x + r.w * 0.5, r.y + 150.0), 9.0, WHITE);
    ui.text(Rect::new(r.x, r.y + 168.0, r.w, 18.0), t!("storage.job.note"), &TextStyle::new(12.5, DIM).align(Align::Center).ellipsis());
    ui.request_frame_in(0.1);
    l.storage.job = Some(j);
}

fn with_error(d: Dialog, e: String) -> Dialog {
    match d {
        Dialog::Move(m) => Dialog::Move(MoveDlg { error: Some(e), ..m }),
        Dialog::Remove(r) => Dialog::Remove(RemoveDlg { error: Some(e), ..r }),
        Dialog::Backups(b) => Dialog::Backups(BackupsDlg { error: Some(e), ..b }),
    }
}

/// What a backup that didn't reach the bin says: Windows' No to deleting it for good, or why it failed.
fn bin_error(e: &jello_core::Error, os: &str) -> String {
    match e {
        jello_core::Error::Io { source, .. } if source.kind() == std::io::ErrorKind::Interrupted => t!("storage.backups.not_moved").to_string(),
        jello_core::Error::Io { source, .. } => words::trash_failed(&source.to_string(), os),
        e => words::trash_failed(&e.to_string(), os),
    }
}

/// Old world backups (V10): each with its size, a folder button and Delete, which asks first on the same row and
/// moves the backup to the system's bin: the Recycle Bin on Windows, the Trash on macOS and Linux.
fn backups_dialog(l: &mut Launcher, ui: &mut Ui, mut d: BackupsDlg) -> Option<Dialog> {
    let os = crate::selfbuild::shown().os;
    // the bin's answer for the backup on its way there
    let answer = d.moving.as_ref().and_then(|(dir, rx)| match rx.try_recv() {
        Ok(r) => Some(r),
        Err(mpsc::TryRecvError::Empty) => None,
        Err(mpsc::TryRecvError::Disconnected) => Some(Err(jello_core::Error::Io { path: dir.clone(), source: std::io::ErrorKind::Interrupted.into() })),
    });
    if let Some(r) = answer {
        let dir = d.moving.take().map(|(dir, _)| dir).unwrap_or_default();
        match r {
            Ok(()) => {
                d.confirm = None;
                if let Some(b) = &mut l.storage.backups {
                    b.retain(|x| x.dir != dir);
                }
                // the profile's folder shrank: measure again
                l.storage.usage = None;
            }
            Err(e) => d.error = Some(bin_error(&e, os)),
        }
    }
    if d.moving.is_some() {
        ui.request_frame_in(0.05);
    }
    let list = l.storage.backups.clone().unwrap_or_default();
    // 640 wide: Windows' "Move to Recycle Bin" leaves the question room
    let (w, pad, row_h) = (640.0, 32.0, 66.0);
    let iw = w - pad * 2.0;
    let intro = t!("storage.backups.intro");
    let ist = TextStyle::new(13.5, Color::white(0.82)).wrap().top().line(19.0);
    let ih = ui.text_height(intro, &ist, iw).1;
    let head = 28.0 + 36.0 + ih + 18.0;
    let foot = 20.0 + 42.0 + 28.0 + if d.error.is_some() { 26.0 } else { 0.0 };
    let list_h = list.len().max(1) as f32 * row_h;
    let r = card(ui, w, (head + list_h + foot).min(ui.size().y - 40.0));
    let (x, y) = (r.x + pad, r.y + 28.0);
    ui.text(Rect::new(x, y, iw, 30.0), t!("storage.backups.title"), &TextStyle::new(22.0, WHITE).weight(600));
    ui.text(Rect::new(x, y + 36.0, iw, ih), intro, &ist);
    let area = Rect::new(r.x, r.y + head, w, r.bottom() - foot - r.y - head);
    let mut act: Option<(usize, &'static str)> = None;
    widgets::scroll_view(ui, Id::new("st.bk.scroll"), area, list_h, |ui, off| {
        if list.is_empty() {
            ui.text(Rect::new(x, area.y + 20.0 - off, iw, 20.0), t!("storage.backups.none_left"), &TextStyle::new(14.0, DIM));
        }
        for (i, b) in list.iter().enumerate() {
            let ry = area.y + i as f32 * row_h - off;
            ui.rect(Rect::new(x, ry, iw, 1.0), &BoxStyle::solid(Color::white(0.13)));
            let (name, colour) = l.profiles.get(&b.profile_id).map_or((b.profile_id.clone(), 0x5aa9ff), |p| (p.name.clone(), u32::from_str_radix(p.colour.trim_start_matches('#'), 16).unwrap_or(0x5aa9ff)));
            let id = Id::new("st.bk").with(i);
            if d.confirm.as_deref() == Some(b.dir.as_path()) {
                let go = if d.moving.is_some() { t!("storage.backups.moving") } else { words::to_bin(os) };
                let mw = widgets::button_width(ui, words::to_bin(os), 18.0).max(widgets::button_width(ui, t!("storage.backups.moving"), 18.0));
                let cw = widgets::button_width(ui, t!("storage.backups.cancel"), 18.0);
                let tw = iw - mw - 8.0 - cw - 16.0;
                ui.text(Rect::new(x, ry + 14.0, tw, 20.0), &words::trash_backup_ask(&name, os), &TextStyle::new(14.5, WHITE).weight(500).ellipsis());
                ui.text(Rect::new(x, ry + 35.0, tw, 16.0), &words::trash_frees(&gb(b.bytes), os), &TextStyle::new(12.5, DIM).ellipsis());
                let mr = Rect::new(x + iw - mw, ry + 16.0, mw, 34.0);
                if widgets::button(ui, id.with("cancel"), Rect::new(mr.x - 8.0 - cw, mr.y, cw, 34.0), t!("storage.backups.cancel"), ButtonKind::Soft).clicked {
                    act = Some((i, "cancel"));
                }
                if widgets::button(ui, id.with("go"), mr, go, ButtonKind::Danger).clicked {
                    act = Some((i, "trash"));
                }
                continue;
            }
            ui.rect(Rect::new(x, ry + 19.5, 9.0, 9.0), &BoxStyle::solid(Color::hex(colour)).radius(4.5));
            let ts = TextStyle::new(14.5, WHITE).weight(500);
            let nw = ui.measure(&name, &ts).ceil().min(iw - 330.0);
            ui.text(Rect::new(x + 18.0, ry + 14.0, nw, 20.0), &name, &ts.ellipsis());
            ui.text(Rect::new(x + 18.0 + nw + 8.0, ry + 15.0, 120.0, 18.0), &words::backup_of(&b.version), &TextStyle::new(12.5, DIM));
            ui.text(Rect::new(x + 18.0, ry + 35.0, iw - 260.0, 16.0), &words::backup_sub(b.worlds, &b.date), &TextStyle::new(12.5, DIM).ellipsis());
            let label = words::delete_backup(&gb(b.bytes));
            let dw = widgets::button_width(ui, &label, 18.0).max(130.0);
            let dr = Rect::new(x + iw - dw, ry + 16.0, dw, 34.0);
            if widgets::button(ui, id.with("del"), dr, &label, ButtonKind::Soft).clicked {
                act = Some((i, "ask"));
            }
            let fr = Rect::new(dr.x - 8.0 - 34.0, dr.y, 34.0, 34.0);
            let fid = id.with("open");
            let fresp = ui.interact(fid, fr);
            let fh = ui.hover_t(fid, fresp.hovered);
            ui.rect(fr, &BoxStyle::solid(Color::white(0.10 + 0.10 * fh)).radius(17.0));
            ui.icon(&l.icons.folder, fr, 15.0, Color::white(0.8 + 0.2 * fh));
            if fresp.clicked {
                act = Some((i, "open"));
            }
        }
    });
    let by = r.bottom() - 28.0 - 42.0;
    if let Some(e) = &d.error {
        ui.text(Rect::new(x, by - 26.0, iw, 18.0), e, &TextStyle::new(12.5, RED).ellipsis());
    }
    let total: u64 = list.iter().map(|b| b.bytes).sum();
    if !list.is_empty() {
        ui.text(Rect::new(x, by, iw - 140.0, 42.0), &words::backups_total(list.len(), &gb(total)), &TextStyle::new(13.0, DIM));
    }
    let cw = btn_w(ui, t!("storage.backups.close"), false);
    let mut close = btn(ui, Id::new("st.bk.close"), Rect::new(r.right() - pad - cw, by, cw, 42.0), None, t!("storage.backups.close"), false);
    // Escape backs out of a Delete question first, then closes the list
    if act.is_none() && ui.input.keys.contains(&Key::Escape) {
        match d.confirm {
            Some(_) => act = Some((0, "cancel")),
            None => close = true,
        }
    }
    // while a backup is on its way to the bin, the list waits for the answer (Windows may be asking something)
    if d.moving.is_some() {
        close = false;
        act = act.filter(|(_, a)| *a == "open");
    }
    match act {
        Some((i, "open")) => crate::launcher::show_in_folder(&list[i].dir),
        Some((i, "ask")) => {
            d.confirm = Some(list[i].dir.clone());
            d.error = None;
        }
        Some((_, "cancel")) => d.confirm = None,
        // captures never touch this PC's bin: there the backup only leaves the list
        Some((i, "trash")) if l.snapshot => {
            d.confirm = None;
            if let Some(b) = &mut l.storage.backups {
                b.retain(|x| x.dir != list[i].dir);
            }
        }
        // off the UI thread: the bin may take a moment, and Windows asks before deleting anything for good
        Some((i, "trash")) => {
            let (paths, b) = (l.paths.clone(), list[i].clone());
            let (tx, rx) = mpsc::channel();
            std::thread::spawn(move || {
                let _ = tx.send(version_move::remove_backup(&paths, &b, crate::system_bin::move_to_bin));
            });
            d.moving = Some((list[i].dir.clone(), rx));
            d.error = None;
        }
        _ => {}
    }
    (!close).then_some(Dialog::Backups(d))
}

/// `--demo storage-move | storage-remove | storage-backups | storage-backups-ask | one-folder`: the dialogs with sample folders, for captures.
pub fn demo(l: &mut Launcher, name: &str) -> bool {
    match name {
        "storage-move" => {
            l.settings_ui.tab = crate::data::STORAGE_TAB;
            l.storage.usage = Some(Usage::sample());
            let to = PathBuf::from("D:\\Games\\Jello");
            l.storage.dialog = Some(Dialog::Move(MoveDlg { first: false, target: Some(Ok(Target { path: to.clone(), warning: None })), picked: Some(to), leave_game: false, move_exe: true, error: None, picking: None }));
        }
        "storage-backups" | "storage-backups-ask" => {
            l.settings_ui.tab = crate::data::STORAGE_TAB;
            let (p, list) = (l.paths.clone(), l.profiles.list().to_vec());
            l.storage.measure(&p, list, true);
            let confirm = if name.ends_with("-ask") { l.storage.backups.as_ref().and_then(|b| b.first()).map(|b| b.dir.clone()) } else { None };
            l.storage.dialog = Some(Dialog::Backups(BackupsDlg { confirm, ..Default::default() }));
        }
        "storage-remove" => {
            l.settings_ui.tab = crate::data::STORAGE_TAB;
            l.storage.usage = Some(Usage::sample());
            open_remove(l);
        }
        "one-folder" => {
            let to = PathBuf::from("C:\\Users\\Nova\\AppData\\Local\\Jello");
            l.storage.dialog = Some(Dialog::Move(MoveDlg { first: true, target: Some(Ok(Target { path: to.clone(), warning: None })), picked: Some(to), leave_game: false, move_exe: true, error: None, picking: None }));
            measure_prompt_sizes(l);
        }
        _ => return false,
    }
    true
}
