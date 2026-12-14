//! Mods: the switches for what is built into Jello and the jars of the selected profile
//! (`mock/LMods.dc.html`). Built-in switches are stored per profile (`ProfileStore::set_builtin_mod`,
//! read back with `Profile::builtin_enabled`); applying them at launch is not done here. Jars in the
//! profile's mods folder switch by renaming to or from `.jar.disabled` (`ModList::set_user_enabled`).
use crate::launcher::{self, Launcher, Screen};
use crate::shell::{self, Wall};
use jello_core::{BUILTIN_MODS, ModList, Sharing, UserMod};
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets;
use jello_ui::{Align, Color, Ease, Id, Rect, TextStyle, Ui};
use std::path::PathBuf;
use std::sync::mpsc::{Receiver, TryRecvError};

const WHITE: Color = Color::WHITE;
/// Row height (its bottom border is the 47th px) and the distance between rows: the mock's flex gap adds 4.
const ROW_H: f32 = 46.0;
const PITCH: f32 = 51.0;
/// Fabric ids of jars the launcher installs and keeps itself: never shown as "your mods", never removable.
const MANAGED_IDS: [&str; 3] = ["sigma", "jello", "fabric-api"];

pub struct ModsState {
    list: Option<ModList>,
    /// Profile id the list was read for.
    for_profile: String,
    /// Read the mods folder again at the next frame.
    pub dirty: bool,
    /// The file dialog is open; its answer arrives here.
    picking: Option<Receiver<Option<PathBuf>>>,
    /// Last thing that happened (text, is an error).
    status: Option<(String, bool)>,
}

impl ModsState {
    pub fn new() -> Self {
        ModsState { list: None, for_profile: String::new(), dirty: true, picking: None, status: None }
    }
}

/// `jello.jar` and `fabric-api-*.jar` (by file name), or any jar whose Fabric id is Jello's, Fabric API's or
/// one of the built-in mods (a later build may ship those as separate jars next to `jello.jar`).
fn managed(m: &UserMod) -> bool {
    let n = m.file_name.to_ascii_lowercase();
    let n = n.strip_suffix(".disabled").unwrap_or(&n);
    n == "jello.jar" || (n.starts_with("fabric-api") && n.ends_with(".jar")) || m.id.as_deref().is_some_and(|id| MANAGED_IDS.contains(&id) || BUILTIN_MODS.iter().any(|b| b.key == id))
}

fn hex(c: &str) -> Color {
    Color::hex(u32::from_str_radix(c.trim_start_matches('#'), 16).unwrap_or(0x5aa9ff))
}

fn refresh(l: &mut Launcher) {
    let p = l.profiles.selected().clone();
    l.mods_ui.dirty = false;
    l.mods_ui.for_profile = p.id.clone();
    match ModList::load(&l.paths, &p) {
        Ok(m) => l.mods_ui.list = Some(m),
        Err(e) => {
            l.mods_ui.list = None;
            l.mods_ui.status = Some((format!("Could not read the mods folder: {e}"), true));
        }
    }
}

/// The dialog answered: copy the jar into the profile's mods folder.
fn add_picked(l: &mut Launcher, src: &std::path::Path) {
    let p = l.profiles.selected().clone();
    let name = src.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or_default();
    l.mods_ui.status = Some(match ModList::add_user_mod(&l.paths, &p, src) {
        Ok(_) => (format!("Added {name}. It loads next time you press Play."), false),
        Err(e) => (format!("{e}"), true),
    });
    l.mods_ui.dirty = true;
}

enum Act {
    Builtin(usize, bool),
    User(String, bool),
    Add,
    OpenFolder,
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    let sz = ui.size();
    // the file dialog's answer
    if let Some(rx) = &l.mods_ui.picking {
        match rx.try_recv() {
            Ok(picked) => {
                l.mods_ui.picking = None;
                if let Some(p) = picked {
                    add_picked(l, &p);
                }
            }
            Err(TryRecvError::Empty) => ui.request_frame_in(0.25),
            Err(TryRecvError::Disconnected) => l.mods_ui.picking = None,
        }
    }
    if l.mods_ui.dirty || l.mods_ui.for_profile != l.profiles.selected().id {
        refresh(l);
    }

    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Flat);
    let mut go = l.sidebar(ui, Some(4), false, true);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);
    let profile = l.profiles.selected().clone();
    shell::page_title(ui, "Mods", &format!("For the {} profile. Changes apply next time you press Play.", profile.name));

    let mut acts: Vec<Act> = Vec::new();
    let st = &l.mods_ui;
    let picking = st.picking.is_some();
    let card = Rect::new(262.0, 96.0, 560.0, sz.y - 96.0 - 20.0);
    let xf = ui.rise(12.0, 0.0, 0.5, Ease::SPRING);
    ui.with_xf(xf, |ui| {
        ui.rect(card, &style::glass(24.0));
        let (ix, iw) = (card.x + 22.0, card.w - 44.0);
        let head = TextStyle::new(12.0, Color::white(0.7)).weight(600).spacing(0.5);

        // footer: status line, then Add a mod file… and Open folder
        let foot = Rect::new(ix, card.bottom() - 18.0 - 24.0, iw, 24.0);
        if let Some((text, error)) = &st.status {
            let col = if *error { Color::hex(0xffb4ab) } else { Color::white(0.78) };
            ui.text(Rect::new(ix, foot.y - 22.0, iw, 16.0), text, &TextStyle::new(12.0, col).ellipsis());
        }
        let status_h = if st.status.is_some() { 24.0 } else { 0.0 };
        let add_label = if picking { "Choosing a file…" } else { "Add a mod file…" };
        let aw = ui.measure(add_label, &TextStyle::new(13.0, WHITE).weight(500)).ceil();
        let add = Rect::new(ix, foot.y, aw, 24.0);
        let resp = if picking { Default::default() } else { ui.interact(Id::new("mods-add"), add) };
        let h = ui.hover_t(Id::new("mods-add"), resp.hovered);
        ui.text(add, add_label, &TextStyle::new(13.0, Color::white(0.85 + 0.15 * h)).weight(500));
        if resp.clicked {
            acts.push(Act::Add);
        }
        let ow = ui.measure("Open folder", &TextStyle::new(13.0, WHITE).weight(500)).ceil();
        let open = Rect::new(ix + iw - ow, foot.y, ow, 24.0);
        let resp = ui.interact(Id::new("mods-open"), open);
        let h = ui.hover_t(Id::new("mods-open"), resp.hovered);
        ui.text(open, "Open folder", &TextStyle::new(13.0, Color::white(0.85 + 0.15 * h)).weight(500));
        if resp.clicked {
            acts.push(Act::OpenFolder);
        }

        // the lists scroll above it
        let area = Rect::new(ix, card.y + 18.0, iw + 8.0, (foot.y - 8.0 - status_h - card.y - 18.0).max(60.0));
        let Some(list) = &st.list else { return };
        let user: Vec<&UserMod> = list.user.iter().filter(|m| !managed(m)).collect();
        let hidden = list.user.len() - user.len();
        let user_rows = user.len().max(1) as f32;
        let content_h = 22.0 + list.builtin.len() as f32 * PITCH + 38.0 + user_rows * PITCH + if hidden > 0 { 22.0 } else { 0.0 };
        widgets::scroll_view(ui, Id::new("mods-scroll"), area, content_h, |ui, off| {
            let mut y = area.y - off;
            ui.text(Rect::new(ix, y, iw, 14.0), "BUILT INTO JELLO", &head);
            y += 22.0;
            for (i, m) in list.builtin.iter().enumerate() {
                let id = Id::new("mods-b").with(i);
                row(ui, ix, iw, y, hex(m.info.tile), m.info.name, m.info.description, Color::white(0.7), None);
                let mut on = m.enabled;
                if widgets::toggle(ui, id, Rect::new(ix + iw - 40.0, y + 12.0, 40.0, 22.0), &mut on) {
                    acts.push(Act::Builtin(i, on));
                }
                y += PITCH;
            }
            y += 16.0;
            ui.text(Rect::new(ix, y, iw, 14.0), "YOUR MODS", &head);
            let where_ = if profile.mods == Sharing::Shared { "Shared with other profiles" } else { "Only for this profile" };
            ui.text(Rect::new(ix, y, iw, 14.0), where_, &TextStyle::new(11.0, Color::white(0.55)).align(Align::Right));
            y += 22.0;
            if user.is_empty() {
                ui.text(Rect::new(ix, y, iw, ROW_H), "Nothing here yet. Add a .jar below, or put one in the mods folder.", &TextStyle::new(13.0, Color::white(0.7)));
                ui.rect(Rect::new(ix, y + ROW_H, iw, 1.0), &BoxStyle::solid(Color::white(0.12)));
                y += PITCH;
            }
            for (i, m) in user.iter().enumerate() {
                let sub = match (&m.version, m.enabled) {
                    (Some(v), true) => format!("Version {v}"),
                    (Some(v), false) => format!("Off · version {v}"),
                    (None, true) => "Version unknown".to_string(),
                    (None, false) => "Off".to_string(),
                };
                let initial = m.name.chars().next().map(|c| c.to_uppercase().to_string());
                row(ui, ix, iw, y, Color::white(0.2), &m.name, &sub, Color::white(0.7), initial.as_deref());
                let mut on = m.enabled;
                if widgets::toggle(ui, Id::new("mods-u").with(i), Rect::new(ix + iw - 40.0, y + 12.0, 40.0, 22.0), &mut on) {
                    acts.push(Act::User(m.file_name.clone(), on));
                }
                y += PITCH;
            }
            if hidden > 0 {
                ui.text(Rect::new(ix, y + 4.0, iw, 14.0), "Jello and Fabric API are installed and updated by the launcher.", &TextStyle::new(11.0, Color::white(0.55)));
            }
        });
    });

    // Find mods: not built yet, so the panel only says so
    if sz.x >= 1100.0 {
        let panel = Rect::new(838.0, 76.0, sz.x - 838.0 - 20.0, sz.y - 76.0 - 20.0);
        let xf = ui.rise(12.0, 0.06, 0.5, Ease::SPRING);
        ui.with_xf(xf, |ui| {
            ui.rect(panel, &style::glass(24.0));
            let (x, w) = (panel.x + 18.0, panel.w - 36.0);
            let search = Rect::new(x, panel.y + 16.0, w, 38.0);
            ui.rect(search, &BoxStyle::solid(Color::black(0.22)).radius(19.0));
            ui.icon(&l.icons.search, Rect::new(search.x + 14.0, search.y, 15.0, 38.0), 15.0, Color::white(0.65));
            ui.text(Rect::new(search.x + 37.0, search.y, w - 50.0, 38.0), "Find mods on Modrinth", &TextStyle::new(14.0, Color::white(0.55)));
            ui.text(Rect::new(x, search.bottom() + 12.0, w, 14.0), "WORKS WITH JELLO 26.3", &TextStyle::new(12.0, Color::white(0.7)).weight(600).spacing(0.5));
            let body = Rect::new(x, search.bottom() + 40.0, w, 120.0);
            ui.rect(body, &BoxStyle::solid(Color::white(0.08)).radius(16.0));
            ui.text(Rect::new(body.x, body.y + 28.0, body.w, 22.0), "Coming soon", &TextStyle::new(16.0, WHITE).weight(500).align(Align::Center));
            ui.text(
                Rect::new(body.x + 24.0, body.y + 56.0, body.w - 48.0, 40.0),
                "Searching Modrinth from here is not built yet. Use Add a mod file for now.",
                &TextStyle::new(13.0, Color::white(0.72)).wrap().top().line(18.0).align(Align::Center),
            );
            ui.text(
                Rect::new(x, panel.bottom() - 16.0 - 32.0, w, 32.0),
                "Mods go in this profile's folder and load next time you press Play.",
                &TextStyle::new(11.0, Color::white(0.68)).wrap().top().line(16.0),
            );
        });
    }

    for a in acts {
        ui.request_frame_in(0.0);
        match a {
            Act::Builtin(i, on) => {
                let key = BUILTIN_MODS[i].key;
                if let Err(e) = l.profiles.set_builtin_mod(&profile.id, key, on) {
                    l.mods_ui.status = Some((format!("Could not save: {e}"), true));
                }
                if let Some(m) = l.mods_ui.list.as_mut().and_then(|x| x.builtin.get_mut(i)) {
                    m.enabled = on;
                }
            }
            Act::User(file, on) => {
                l.mods_ui.status = ModList::set_user_enabled(&l.paths, &profile, &file, on).err().map(|e| (format!("{e}"), true));
                l.mods_ui.dirty = true;
            }
            Act::Add => {
                l.mods_ui.status = None;
                l.mods_ui.picking = Some(l.pick_mod_file());
            }
            Act::OpenFolder => {
                let dir = l.paths.mods_dir_for(&profile);
                let _ = std::fs::create_dir_all(&dir);
                launcher::show_in_folder(&dir);
            }
        }
    }

    shell::window_chrome(ui, tb);
    go
}

/// One 46 px row: tile, name, one-line description. The caller adds the switch.
#[allow(clippy::too_many_arguments)]
fn row(ui: &mut Ui, x: f32, w: f32, y: f32, tile: Color, name: &str, sub: &str, sub_col: Color, initial: Option<&str>) {
    let t = Rect::new(x, y + 8.0, 30.0, 30.0);
    ui.rect(t, &BoxStyle::solid(tile).radius(8.0));
    if let Some(c) = initial {
        ui.text(t, c, &TextStyle::new(14.0, Color::white(0.9)).weight(600).align(Align::Center));
    }
    ui.text(Rect::new(x + 42.0, y + 8.0, w - 42.0 - 52.0, 19.0), name, &TextStyle::new(15.0, WHITE).weight(500).ellipsis());
    ui.text(Rect::new(x + 42.0, y + 25.0, w - 42.0 - 52.0, 15.0), sub, &TextStyle::new(12.0, sub_col).ellipsis());
    ui.rect(Rect::new(x, y + ROW_H, w, 1.0), &BoxStyle::solid(Color::white(0.12)));
}
