//! First start (board I1): "Where should Jello live?". Shown instead of the launcher when it starts
//! from a download and finds no Jello folder. Nothing is written until Install here.
//!
//! On a Mac (board P2) Jello.app goes to Applications and only the data goes in the folder; on Linux (board P3) the
//! AppImage moves into the folder and an apps-menu entry replaces the Start menu shortcut.
use std::path::{Path, PathBuf};
use std::sync::mpsc::{self, Receiver};

use crate::assets::{self, Assets, Jobs};
use crate::icons::Icons;
use crate::relocate::{self, InstallChoice, ShortcutDirs};
use crate::selfbuild::{self, Install};
use crate::screens::storage::checkbox;
use crate::screens::updates::btn;
use crate::shell::{self, Wall};
use jello_core::i18n::fmt;
use jello_core::install::{self, Target};
use jello_core::{Paths, Settings, t};
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets::{self, ButtonKind};
use jello_ui::{Align, App, Color, Gfx, Id, Rect, TextStyle, Ui, WindowCmd};

const WHITE: Color = Color::WHITE;
const DIM: Color = Color::rgba(255, 255, 255, 0.72);
const RED: Color = Color::rgba(255, 180, 171, 1.0);

pub struct FirstStart {
    jobs: Option<Jobs>,
    assets: Option<Assets>,
    icons: Icons,
    folder: PathBuf,
    target: Result<Target, String>,
    move_exe: bool,
    start_menu: bool,
    desktop: bool,
    picking: Option<Receiver<Option<PathBuf>>>,
    adopting: Option<Receiver<Option<PathBuf>>>,
    error: Option<String>,
    snapshot: bool,
    done: bool,
    /// `windows`, `macos` or `linux` (`--platform` in a snapshot).
    os: &'static str,
    /// Mac: Jello.app is in Applications already, so there's nothing to move.
    in_applications: bool,
    /// Shown as `~` in folder paths off Windows.
    home: Option<PathBuf>,
    /// The card's height, measured in the last frame (the boxes differ per system, the words per language).
    card_h: f32,
    /// The language pill (board L2): what is saved as `general.language` ("" = match this computer).
    language: String,
    lang_open: bool,
    /// The Jello data: the computer's language pack downloads while a folder is chosen (board L4).
    data: crate::jellodata::DataState,
    backend: crate::backend::Backend,
    data_started: bool,
}

/// What first start says, per system (boards I1, P2, P3), in the language in use.
struct Words {
    title: &'static str,
    body: &'static str,
    /// The launcher's own box: into the folder (Windows, Linux), to Applications (Mac); `None`: nothing to move.
    move_box: Option<(&'static str, &'static str)>,
    /// Start menu (Windows), apps menu (Linux).
    menu_box: Option<(&'static str, &'static str)>,
    desktop_box: bool,
    note: &'static str,
    /// "Jello 6.0 beta 5 · Apple silicon and Intel · no password needed".
    version: String,
}

fn words(os: &str, in_applications: bool, from_downloads: bool, appimage: bool) -> Words {
    let version = crate::updater::short(crate::updater::VERSION);
    match os {
        "macos" => Words {
            title: t!("firststart.mac.title"),
            body: t!("firststart.mac.intro"),
            move_box: (!in_applications).then(|| {
                (t!("firststart.mac.move"), if from_downloads { t!("firststart.mac.move.sub.downloads") } else { t!("firststart.mac.move.sub") })
            }),
            menu_box: None,
            desktop_box: false,
            note: t!("firststart.mac.note"),
            version: t!("firststart.mac.version", version = version),
        },
        "linux" => Words {
            title: t!("firststart.title"),
            body: t!("firststart.linux.intro"),
            move_box: Some((t!("firststart.move"), if appimage { t!("firststart.linux.move.sub.appimage") } else { t!("firststart.linux.move.sub") })),
            menu_box: Some((t!("firststart.linux.apps_menu"), t!("firststart.linux.apps_menu.sub"))),
            desktop_box: false,
            note: t!("firststart.linux.note"),
            version: t!("firststart.linux.version", version = version, arch = selfbuild::shown().arch),
        },
        _ => Words {
            title: t!("firststart.title"),
            body: t!("firststart.intro"),
            move_box: Some((t!("firststart.move"), t!("firststart.move.sub"))),
            menu_box: Some((t!("firststart.start_menu"), "")),
            desktop_box: true,
            note: t!("firststart.note"),
            version: t!("firststart.version", version = version),
        },
    }
}

/// `/Users/nova/Library/Application Support/Jello` -> `~/Library/Application Support/Jello`.
fn tilde(p: &Path, home: Option<&Path>) -> String {
    match home.and_then(|h| p.strip_prefix(h).ok()) {
        Some(rest) if rest.as_os_str().is_empty() => "~".into(),
        Some(rest) => format!("~/{}", rest.display()),
        None => p.display().to_string(),
    }
}

fn pick(ui: &mut Ui, title: &'static str) -> Receiver<Option<PathBuf>> {
    // the answer is read by poll in a later frame, so ask for one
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

fn poll(rx: &mut Option<Receiver<Option<PathBuf>>>, ui: &mut Ui) -> Option<PathBuf> {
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

fn gb(b: u64) -> String {
    fmt::gb((b as f64 / (1u64 << 30) as f64).round())
}

impl FirstStart {
    pub fn new(default: PathBuf, snapshot: bool) -> FirstStart {
        let os = selfbuild::shown().os;
        // a snapshot of a Mac or Linux shows that system's sample folder (a sample account, never this PC's)
        let default = match os {
            "macos" if snapshot => PathBuf::from("/Users/Nova/Library/Application Support/Jello"),
            "linux" if snapshot => PathBuf::from("/home/nova/.local/share/Jello"),
            _ => default,
        };
        // a snapshot shows the sample folder as it is
        let target = if snapshot { Ok(Target { path: default.clone(), warning: None }) } else { install::check_target(&default, None, &install::program_files()) };
        let in_applications = !snapshot
            && matches!(&selfbuild::this().install, Install::MacApp(a) if a.parent().is_some_and(|d| d == Path::new("/Applications") || dirs::home_dir().is_some_and(|h| d == h.join("Applications"))));
        let home = match (snapshot, os) {
            (_, "windows") => None,
            (true, "macos") => Some(PathBuf::from("/Users/Nova")),
            (true, _) => Some(PathBuf::from("/home/nova")),
            (false, _) => dirs::home_dir(),
        };
        FirstStart {
            jobs: Some(assets::spawn_decoders()),
            assets: None,
            icons: Icons::new(),
            folder: default,
            target,
            move_exe: true,
            start_menu: true,
            desktop: false,
            picking: None,
            adopting: None,
            error: None,
            snapshot,
            done: false,
            os,
            in_applications,
            home,
            card_h: 0.0,
            language: String::new(),
            lang_open: false,
            data: {
                let d = crate::jellodata::DataState::new(snapshot);
                // the computer's language, from the cache (main picked the language before the pack was in)
                if let Some(i) = jello_core::i18n::wanted("")
                    && d.install_cached(i)
                    && jello_core::i18n::active() == 0
                {
                    jello_core::i18n::set_language("");
                }
                d
            },
            backend: crate::backend::Backend::new(),
            data_started: false,
        }
    }

    fn install(&mut self) {
        let Ok(t) = &self.target else { return };
        if self.snapshot {
            return;
        }
        // the launcher file: Jello.app on a Mac, an AppImage's own file on Linux
        let mac = cfg!(target_os = "macos");
        let found = match &selfbuild::this().install {
            Install::MacApp(app) => Ok(app.clone()),
            _ => std::env::current_exe().map(|e| install::launcher_file().unwrap_or(e)),
        };
        let exe = match found {
            Ok(e) => e,
            Err(e) => {
                self.error = Some(t!("firststart.error.self", error = e.to_string()));
                return;
            }
        };
        // a Mac's Jello.app goes to Applications, not into the folder
        let into_folder = self.move_exe && !mac;
        let to_applications = self.move_exe && mac && !self.in_applications && exe.extension().is_some_and(|e| e == "app");
        let c = InstallChoice { root: t.path.clone(), move_exe: into_folder, start_menu: self.start_menu && !mac, desktop: self.desktop && cfg!(windows) };
        let lang = self.language.clone();
        let r = relocate::install(&c, &exe, &ShortcutDirs::from_env()).and_then(|next| {
            // a language picked with the pill goes in with the rest of the first-start settings
            if !lang.is_empty() {
                let paths = Paths::new(&c.root);
                let mut s = Settings::load(&paths);
                s.general.language = lang;
                let _ = s.save(&paths);
            }
            let next = if to_applications { relocate::app_to_applications(&exe)? } else { next };
            relocate::start_launcher(&next, into_folder.then_some(exe.as_path()))
        });
        match r {
            Ok(()) => self.done = true,
            Err(e) => self.error = Some(t!("firststart.error.install", error = e.to_string())),
        }
    }

    fn adopt(&mut self, root: &Path) {
        let r = std::env::current_exe().and_then(|exe| relocate::adopt(root, &exe)).and_then(|next| relocate::start_launcher(&next, None));
        match r {
            Ok(()) => self.done = true,
            Err(e) => self.error = Some(e.to_string()),
        }
    }
}

impl App for FirstStart {
    fn init(&mut self, gfx: &mut Gfx) {
        self.assets = Some(self.jobs.take().expect("init once").upload(gfx));
    }

    fn set_waker(&mut self, w: jello_ui::Waker) {
        self.backend.set_waker(w);
    }

    fn frame(&mut self, ui: &mut Ui) {
        crate::screens::language::sync(ui);
        // the computer's language (or the one picked) arrives in the background; English until it is in
        if !std::mem::replace(&mut self.data_started, true) {
            let langs = jello_core::i18n::wanted(&self.language).map(|i| vec![jello_core::i18n::LANGUAGES[i].tag.to_string()]).unwrap_or_default();
            self.data.refresh(&self.backend, false, langs);
        }
        if self.data.poll(crate::timefmt::now_ms()).lang_ready.is_some() {
            jello_core::i18n::set_language(&self.language);
            ui.request_frame_in(0.0);
        }
        if let Some(p) = poll(&mut self.picking, ui) {
            self.target = install::check_target(&p, None, &install::program_files());
            self.folder = p;
            self.error = None;
        }
        if let Some(p) = poll(&mut self.adopting, ui) {
            self.adopt(&p);
        }
        let sz = ui.size();
        let a = self.assets.as_ref().expect("init first");
        shell::wallpaper(ui, a, Wall::Shade(0.18));
        let logo = a.logo;
        let (cw, pad) = (620.0, 50.0);
        let iw = cw - pad * 2.0;
        let appimage = install::launcher_file().is_some_and(|f| install::name_in_folder(&f) == install::APPIMAGE_NAME) || (self.snapshot && self.os == "linux");
        let from_downloads = self.snapshot || install::launcher_file().is_some_and(|f| f.components().any(|c| c.as_os_str() == "Downloads" || c.as_os_str() == "AppTranslocation"));
        let w = words(self.os, self.in_applications, from_downloads, appimage);
        let body = w.body;
        let bst = TextStyle::new(14.5, Color::white(0.86)).wrap().top().line(20.5).align(Align::Center);
        let bh = ui.text_height(body, &bst, iw).1;
        let extra = if self.error.is_some() { 26.0 } else { 0.0 } + if matches!(&self.target, Ok(Target { warning: Some(_), .. })) { 34.0 } else { 0.0 };
        // measured in the last frame, so it grows with the boxes of each system and the longer words of a
        // language (board L2); Windows' English height for the first frame
        let ch = if self.card_h > 0.0 { self.card_h } else { 630.0 + bh + extra };
        let card = Rect::new(((sz.x - cw) * 0.5).round(), ((sz.y - ch) * 0.5).round().max(44.0), cw, ch);
        let mut act = 0;
        let xf = ui.pop(card.center(), 0.0, 0.65);
        let (icons, folder) = (&self.icons, tilde(&self.folder, self.home.as_deref()));
        let (snapshot, os, home) = (self.snapshot, self.os, self.home.clone());
        let mut end = 0.0;
        let (mut move_exe, mut start_menu, mut desktop) = (self.move_exe, self.start_menu, self.desktop);
        let target = self.target.clone();
        let error = self.error.clone();
        ui.with_xf(xf, |ui| {
            ui.rect(card, &style::glass(28.0));
            let x = card.x + pad;
            let mut y = card.y + 34.0;
            let lw = 150.0;
            let lh = (lw * logo.h / logo.w).round();
            ui.image_fit(logo, Rect::new(card.x + (cw - lw) * 0.5, y, lw, lh));
            y += lh + 18.0;
            ui.text(Rect::new(card.x, y, cw, 32.0), w.title, &TextStyle::new(26.0, WHITE).weight(600).align(Align::Center));
            y += 44.0;
            ui.text(Rect::new(x, y, iw, bh), body, &bst);
            y += bh + 24.0;
            ui.text(Rect::new(x, y, iw, 16.0), t!("firststart.folder"), &TextStyle::new(11.5, Color::white(0.7)).weight(600));
            y += 20.0;
            let f = Rect::new(x, y, iw, 44.0);
            ui.rect(f, &BoxStyle::solid(Color::rgba(0, 20, 32, 0.30)).radius(14.0).border(1.0, Color::white(0.22)));
            ui.icon(&icons.folder, Rect::new(f.x + 14.0, f.y, 17.0, f.h), 17.0, Color::white(0.85));
            let shown = match &target {
                Ok(t) => tilde(&t.path, home.as_deref()),
                Err(_) => folder.clone(),
            };
            let chw = widgets::button_width(ui, t!("firststart.change"), 14.0).max(88.0);
            ui.text(Rect::new(f.x + 42.0, f.y, (f.w - 150.0).min(f.w - 56.0 - chw), f.h), &shown, &TextStyle::new(14.0, WHITE).ellipsis());
            if widgets::button(ui, Id::new("fs.change"), Rect::new(f.right() - 6.0 - chw, f.y + 6.0, chw, 32.0), t!("firststart.change"), ButtonKind::Soft).clicked {
                act = 1;
            }
            y += 50.0;
            let line = match &target {
                Ok(t) => {
                    let size = fmt::gb(1.5);
                    let free = match (snapshot, os) {
                        // sample numbers, never the PC the picture was taken on
                        (true, "macos") => Some((fmt::gb(214.0), t!("firststart.this_mac").to_string())),
                        (true, "linux") => Some((fmt::gb(118.0), "/home".to_string())),
                        _ => install::free_space(&t.path).map(|b| (gb(b), drive(&t.path))),
                    };
                    let line = match free {
                        Some((free, drive)) => t!("firststart.size.free", size = size, free = free, drive = drive),
                        None => t!("firststart.size", size = size),
                    };
                    (line, DIM)
                }
                Err(e) => (e.clone(), RED),
            };
            ui.text(Rect::new(x + 2.0, y, iw, 18.0), &line.0, &TextStyle::new(12.5, line.1).ellipsis());
            y += 24.0;
            if let Ok(Target { warning: Some(w), .. }) = &target {
                let st = TextStyle::new(12.5, RED).wrap().top().line(17.0);
                ui.text(Rect::new(x + 2.0, y, iw, 34.0), w, &st);
                y += 34.0;
            }
            y += 14.0;
            if let Some((title, sub)) = w.move_box {
                y += checkbox(ui, icons, Id::new("fs.exe"), x, y, iw, title, sub, &mut move_exe) + 14.0;
            }
            if let Some((title, sub)) = w.menu_box {
                y += checkbox(ui, icons, Id::new("fs.start"), x, y, iw, title, sub, &mut start_menu) + if w.desktop_box { 12.0 } else { 16.0 };
            }
            if w.desktop_box {
                y += checkbox(ui, icons, Id::new("fs.desk"), x, y, iw, t!("firststart.desktop"), "", &mut desktop) + 16.0;
            }
            let note = w.note;
            let nst = TextStyle::new(12.5, DIM).wrap().top().line(17.0);
            let nh = ui.text_height(note, &nst, iw).1;
            ui.text(Rect::new(x, y, iw, nh), note, &nst);
            y += nh + 22.0;
            if let Some(e) = &error {
                ui.text(Rect::new(x, y - 8.0, iw, 18.0), e, &TextStyle::new(13.0, RED).ellipsis());
                y += 26.0;
            }
            let go = Rect::new(x, y, iw, 48.0);
            if target.is_ok() {
                if btn(ui, Id::new("fs.go"), go, None, t!("firststart.install"), true) {
                    act = 2;
                }
            } else {
                ui.rect(go, &BoxStyle::solid(Color::white(0.08)).radius(24.0));
                ui.text(go, t!("firststart.install"), &TextStyle::new(15.0, Color::white(0.4)).weight(600).align(Align::Center));
            }
            y += 48.0 + 18.0;
            let ts = TextStyle::new(13.5, Color::white(0.9)).weight(500).align(Align::Center);
            let lab = t!("firststart.have");
            let tw = ui.measure(lab, &ts) + 24.0;
            let lr = Rect::new(card.x + (cw - tw) * 0.5, y, tw, 26.0);
            let resp = ui.interact(Id::new("fs.have"), lr);
            let h = ui.hover_t(Id::new("fs.have"), resp.hovered);
            ui.text(lr, lab, &TextStyle::new(13.5, Color::white(0.85 + 0.15 * h)).weight(500).align(Align::Center));
            if resp.clicked {
                act = 3;
            }
            end = y + 26.0 + 47.0 - card.y;
            ui.text(Rect::new(card.x, card.bottom() - 34.0, cw, 18.0), &w.version, &TextStyle::new(12.0, Color::white(0.55)).align(Align::Center));
        });
        // the next frame draws the card in the new language, or at its measured height
        let picked = crate::screens::language::pill(ui, &self.icons, &mut self.language, &mut self.lang_open);
        if picked
            && let Some(i) = jello_core::i18n::wanted(&self.language)
            && !jello_core::i18n::installed(i)
        {
            self.data.fetch_lang(&self.backend, i);
        }
        let resized = (end - self.card_h).abs() > 0.5;
        if resized {
            self.card_h = end;
        }
        if picked || resized {
            ui.request_frame_in(0.0);
        }
        (self.move_exe, self.start_menu, self.desktop) = (move_exe, start_menu, desktop);
        match act {
            1 if self.picking.is_none() && !self.snapshot => self.picking = Some(pick(ui, t!("firststart.pick.folder"))),
            2 => self.install(),
            3 if self.adopting.is_none() && !self.snapshot => self.adopting = Some(pick(ui, t!("firststart.pick.have"))),
            _ => {}
        }
        shell::window_chrome(ui, Rect::new(sz.x - 138.0, 10.0, 0.0, 40.0));
        // in this frame: nothing may ask for another one once the new launcher is up
        if self.done {
            ui.window_cmd(WindowCmd::Close);
        }
    }
}

fn drive(p: &Path) -> String {
    match p.components().next() {
        Some(std::path::Component::Prefix(x)) => x.as_os_str().to_string_lossy().to_string(),
        _ => mount_point(p),
    }
}

/// Unix: the disk a folder is on, by name: its mount point (`/home`), a Mac's `/Volumes/<name>`, or "this Mac".
#[cfg(unix)]
fn mount_point(p: &Path) -> String {
    use std::os::unix::fs::MetadataExt;
    let Some(mut cur) = p.ancestors().find(|a| a.exists()).map(Path::to_path_buf) else { return t!("firststart.this_disk").into() };
    let dev = std::fs::metadata(&cur).map(|m| m.dev()).unwrap_or(0);
    while let Some(up) = cur.parent().filter(|u| std::fs::metadata(u).is_ok_and(|m| m.dev() == dev)) {
        cur = up.to_path_buf();
    }
    match cur.strip_prefix("/Volumes") {
        Ok(name) if cfg!(target_os = "macos") && !name.as_os_str().is_empty() => name.display().to_string(),
        _ if cfg!(target_os = "macos") => t!("firststart.this_mac").into(),
        _ => cur.display().to_string(),
    }
}

#[cfg(not(unix))]
fn mount_point(_p: &Path) -> String {
    t!("firststart.this_drive").into()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn paths_and_words() {
        let home = Path::new("/Users/nova");
        assert_eq!(tilde(Path::new("/Users/nova/Library/Application Support/Jello"), Some(home)), "~/Library/Application Support/Jello");
        assert_eq!(tilde(Path::new("/Volumes/Games/Jello"), Some(home)), "/Volumes/Games/Jello");
        assert_eq!(tilde(Path::new("/Users/nova/Jello"), None), "/Users/nova/Jello");
        let mac = words("macos", false, true, false);
        assert_eq!(mac.move_box.as_ref().map(|b| b.0), Some("Move Jello to Applications"));
        assert!(mac.move_box.unwrap().1.starts_with("It is running from Downloads."));
        assert!(words("macos", true, false, false).move_box.is_none());
        let linux = words("linux", false, true, true);
        assert_eq!(linux.move_box.unwrap().1, "Jello.AppImage moves out of Downloads, so it can update itself.");
        assert!(!linux.desktop_box && linux.menu_box.is_some());
        assert!(words("windows", false, true, false).desktop_box);
        #[cfg(unix)]
        assert!(!mount_point(&std::env::temp_dir()).is_empty());
    }
}
