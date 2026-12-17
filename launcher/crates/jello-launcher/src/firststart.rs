//! First start (board I1): "Where should Jello live?". Shown instead of the launcher when it starts
//! from a download and finds no Jello folder. Nothing is written until Install here.
use std::path::{Path, PathBuf};
use std::sync::mpsc::{self, Receiver};

use crate::assets::{self, Assets, Jobs};
use crate::icons::Icons;
use crate::relocate::{self, InstallChoice, ShortcutDirs};
use crate::screens::storage::checkbox;
use crate::screens::updates::btn;
use crate::shell::{self, Wall};
use jello_core::install::{self, Target};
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
    format!("{} GB", (b as f64 / (1u64 << 30) as f64).round() as u64)
}

impl FirstStart {
    pub fn new(default: PathBuf, snapshot: bool) -> FirstStart {
        let target = install::check_target(&default, None, &install::program_files());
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
        }
    }

    fn install(&mut self) {
        let Ok(t) = &self.target else { return };
        if self.snapshot {
            return;
        }
        let exe = match std::env::current_exe() {
            Ok(e) => e,
            Err(e) => {
                self.error = Some(format!("Jello could not find itself ({e})."));
                return;
            }
        };
        let c = InstallChoice { root: t.path.clone(), move_exe: self.move_exe, start_menu: self.start_menu, desktop: self.desktop };
        let r = relocate::install(&c, &exe, &ShortcutDirs::from_env()).and_then(|next| relocate::start_launcher(&next, self.move_exe.then_some(exe.as_path())));
        match r {
            Ok(()) => self.done = true,
            Err(e) => self.error = Some(format!("Jello could not install there ({e}). Try another folder.")),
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

    fn frame(&mut self, ui: &mut Ui) {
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
        let body = "Everything Jello keeps goes in one folder: the launcher, Minecraft, your profiles and worlds, logs and sign-ins. To remove Jello, delete that folder.";
        let bst = TextStyle::new(14.5, Color::white(0.86)).wrap().top().line(20.5).align(Align::Center);
        let bh = ui.text_height(body, &bst, iw).1;
        let extra = if self.error.is_some() { 26.0 } else { 0.0 } + if matches!(&self.target, Ok(Target { warning: Some(_), .. })) { 34.0 } else { 0.0 };
        let ch = 630.0 + bh + extra;
        let card = Rect::new(((sz.x - cw) * 0.5).round(), ((sz.y - ch) * 0.5).round().max(44.0), cw, ch);
        let mut act = 0;
        let xf = ui.pop(card.center(), 0.0, 0.65);
        let (icons, folder) = (&self.icons, self.folder.display().to_string());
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
            ui.text(Rect::new(card.x, y, cw, 32.0), "Where should Jello live?", &TextStyle::new(26.0, WHITE).weight(600).align(Align::Center));
            y += 44.0;
            ui.text(Rect::new(x, y, iw, bh), body, &bst);
            y += bh + 24.0;
            ui.text(Rect::new(x, y, iw, 16.0), "JELLO FOLDER", &TextStyle::new(11.5, Color::white(0.7)).weight(600));
            y += 20.0;
            let f = Rect::new(x, y, iw, 44.0);
            ui.rect(f, &BoxStyle::solid(Color::rgba(0, 20, 32, 0.30)).radius(14.0).border(1.0, Color::white(0.22)));
            ui.icon(&icons.folder, Rect::new(f.x + 14.0, f.y, 17.0, f.h), 17.0, Color::white(0.85));
            let shown = match &target {
                Ok(t) => t.path.display().to_string(),
                Err(_) => folder.clone(),
            };
            ui.text(Rect::new(f.x + 42.0, f.y, f.w - 150.0, f.h), &shown, &TextStyle::new(14.0, WHITE).ellipsis());
            if widgets::button(ui, Id::new("fs.change"), Rect::new(f.right() - 94.0, f.y + 6.0, 88.0, 32.0), "Change…", ButtonKind::Soft).clicked {
                act = 1;
            }
            y += 50.0;
            let line = match &target {
                Ok(t) => {
                    let free = install::free_space(&t.path).map(|b| format!(" · {} free on {}", gb(b), drive(&t.path))).unwrap_or_default();
                    (format!("About 1.5 GB to start, more as you add profiles and worlds{free}"), DIM)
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
            y += checkbox(ui, icons, Id::new("fs.exe"), x, y, iw, "Move the launcher into this folder", "The downloaded Jello.exe is deleted once Jello starts from the folder.", &mut move_exe) + 14.0;
            y += checkbox(ui, icons, Id::new("fs.start"), x, y, iw, "Add Jello to the Start menu", "", &mut start_menu) + 12.0;
            y += checkbox(ui, icons, Id::new("fs.desk"), x, y, iw, "Add a shortcut to the desktop", "", &mut desktop) + 16.0;
            let note = "Only the shortcuts (and the launcher, if you untick the first box) are outside the folder. Remove Jello takes them away too.";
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
                if btn(ui, Id::new("fs.go"), go, None, "Install here", true) {
                    act = 2;
                }
            } else {
                ui.rect(go, &BoxStyle::solid(Color::white(0.08)).radius(24.0));
                ui.text(go, "Install here", &TextStyle::new(15.0, Color::white(0.4)).weight(600).align(Align::Center));
            }
            y += 48.0 + 18.0;
            let ts = TextStyle::new(13.5, Color::white(0.9)).weight(500).align(Align::Center);
            let lab = "I already have a Jello folder…";
            let tw = ui.measure(lab, &ts) + 24.0;
            let lr = Rect::new(card.x + (cw - tw) * 0.5, y, tw, 26.0);
            let resp = ui.interact(Id::new("fs.have"), lr);
            let h = ui.hover_t(Id::new("fs.have"), resp.hovered);
            ui.text(lr, lab, &TextStyle::new(13.5, Color::white(0.85 + 0.15 * h)).weight(500).align(Align::Center));
            if resp.clicked {
                act = 3;
            }
            ui.text(Rect::new(card.x, card.bottom() - 34.0, cw, 18.0), &format!("Jello {} · no admin rights needed", crate::updater::short(crate::updater::VERSION)), &TextStyle::new(12.0, Color::white(0.55)).align(Align::Center));
        });
        (self.move_exe, self.start_menu, self.desktop) = (move_exe, start_menu, desktop);
        match act {
            1 if self.picking.is_none() && !self.snapshot => self.picking = Some(pick(ui, "Choose a folder for Jello")),
            2 => self.install(),
            3 if self.adopting.is_none() && !self.snapshot => self.adopting = Some(pick(ui, "Choose your Jello folder")),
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
        _ => "this drive".into(),
    }
}
