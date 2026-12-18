//! Mods: the switches for what is built into Jello, the profile's Jello plugins and its other jars (`mock/LMods.dc.html`,
//! plugin boards L1, L2, L5, L6). Built-in switches are stored per profile (`ProfileStore::set_builtin_mod`). A plugin's
//! switch is Jello's own on/off in the profile's `sigma5/config.json` (`jello_core::plugins`); in a Jello Legit profile it
//! means "allowed in Legit". Other jars switch by renaming to or from `.jar.disabled` (`ModList::set_user_enabled`).
//! While the game has the files open, every switch still works and waits (`PendingChanges`) until it closes.
use crate::icons::Icons;
use crate::screens::mod_icons;
use crate::updater;
use crate::launcher::{self, Launcher, Screen};
use crate::shell::{self, Wall};
use jello_core::plugins::{self, WriteError};
use jello_core::plugins::ProfileChanges;
use jello_core::{BUILTIN_MODS, Choice, Client, ConfigRead, Hold, ModList, PluginApi, RunState, Sharing, StateFile, UserMod};
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets;
use jello_ui::{Align, Color, Ease, Icon, Id, Rect, TextStyle, Ui, Xf};
use std::path::PathBuf;
use std::sync::mpsc::{Receiver, TryRecvError};

const WHITE: Color = Color::WHITE;
/// Row height (its bottom border is the 47th px) and the distance between rows: the mock's flex gap adds 4.
const ROW_H: f32 = 46.0;
const PITCH: f32 = 51.0;
/// Fabric ids of jars the launcher installs and keeps itself: never shown as "your mods", never removable.
const MANAGED_IDS: [&str; 5] = ["sigma", "jello", "fabric-api", "viaversion", "viabackwards"];
const RED: Color = Color::rgba(0xff, 0xb4, 0xab, 1.0);
const AMBER: Color = Color::rgba(0xff, 0xd2, 0x7a, 1.0);
const GREEN: Color = Color::rgba(0x9b, 0xe8, 0xad, 1.0);
const SUB: Color = Color::rgba(255, 255, 255, 0.7);
/// Plugin tiles, picked by id.
const TILES: [u32; 6] = [0x4f8ff7, 0xe2894a, 0x8a6be8, 0x3fae8f, 0xd6456b, 0xc9a227];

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
    /// The profile's `sigma5/config.json`, plugins part.
    config: ConfigRead,
    /// What Jello said about its last run.
    state: Option<StateFile>,
    /// The row whose details replace Find mods: its file name without `.disabled`.
    selected: Option<String>,
    /// The built-in mods' own icons (drawn while the rest of the state is borrowed).
    icons: std::cell::RefCell<mod_icons::ModIcons>,
    /// The jars Play put in the mods folder (`updater::client_files`), lower case.
    installed: Vec<String>,
}

impl ModsState {
    pub fn new() -> Self {
        ModsState { list: None, for_profile: String::new(), dirty: true, picking: None, status: None, config: ConfigRead::Missing, state: None, selected: None, icons: Default::default(), installed: Vec::new() }
    }
}

/// `jello.jar` and `fabric-api-*.jar` (by file name), a jar Play put there with Jello (its add-ons, `installed`), or
/// any jar whose Fabric id is Jello's, Fabric API's or one of the built-in mods.
pub(crate) fn managed(m: &UserMod, installed: &[String]) -> bool {
    let n = m.file_name.to_ascii_lowercase();
    let n = n.strip_suffix(".disabled").unwrap_or(&n);
    n == "jello.jar"
        || (n.starts_with("fabric-api") && n.ends_with(".jar"))
        || installed.iter().any(|i| i == n)
        || m.id.as_deref().is_some_and(|id| MANAGED_IDS.contains(&id) || BUILTIN_MODS.iter().any(|b| b.key == id))
}

/// Two files can be one mod (`x.jar` next to `x.jar.disabled`): the later row is keyed by its full file name, so
/// each row keeps its own switch and selection.
fn unique_keys(rows: &mut [RowView]) {
    for i in 1..rows.len() {
        if rows[..i].iter().any(|r| r.key == rows[i].key) {
            rows[i].key = rows[i].file_name.clone();
        }
    }
}

fn hex(c: &str) -> Color {
    Color::hex(u32::from_str_radix(c.trim_start_matches('#'), 16).unwrap_or(0x5aa9ff))
}

fn base_name(file_name: &str) -> &str {
    file_name.strip_suffix(".disabled").unwrap_or(file_name)
}

fn write_note(e: &WriteError) -> Option<(String, bool)> {
    match e {
        WriteError::Missing => None,
        WriteError::ChangedMeanwhile => Some(("Jello is using this profile right now. Your change waits and is made when it closes.".into(), false)),
        WriteError::Unreadable => Some(("This profile's Jello settings could not be read, so your change waits. Jello repairs the file next time it starts.".into(), true)),
        WriteError::Io(e) => Some((format!("Could not save: {e}"), true)),
    }
}

fn refresh(l: &mut Launcher) {
    let p = l.profiles.selected().clone();
    l.mods_ui.dirty = false;
    if l.mods_ui.for_profile != p.id {
        l.mods_ui.selected = None;
        l.mods_ui.status = None;
    }
    l.mods_ui.for_profile = p.id.clone();
    if let Some(note) = l.apply_plugin_changes().as_ref().and_then(write_note) {
        l.mods_ui.status = Some(note);
    }
    match ModList::load(&l.paths, &p) {
        Ok(m) => {
            l.mods_ui.icons.get_mut().refresh(&l.paths, &m, (!l.snapshot).then_some(&l.backend));
            l.mods_ui.list = Some(m);
        }
        Err(e) => {
            l.mods_ui.list = None;
            l.mods_ui.status = Some((format!("Could not read the mods folder: {e}"), true));
        }
    }
    l.mods_ui.installed = updater::client_files(&l.paths.mods_dir_for(&p)).iter().map(|n| n.to_ascii_lowercase()).collect();
    let dir = l.paths.profile_dir(&p.id);
    l.mods_ui.config = plugins::read_config(&dir);
    l.mods_ui.state = plugins::read_state(&dir);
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

#[derive(Clone)]
enum Act {
    Builtin(usize, bool),
    /// Plugin id, the switches to set, what config.json says now.
    Plugin(String, Choice, Choice),
    /// File name as on disk, load it, loads now.
    File(String, bool, bool),
    Select(String),
    Back,
    UndoAll,
    OpenLog,
    Copy(String),
    ShowFile(PathBuf),
    Add,
    OpenFolder,
}

#[derive(Clone, Copy, PartialEq)]
enum Switch {
    Toggle(bool),
    /// Nothing to choose (it cannot run on this Jello).
    Disabled,
    /// Not marked Legit-safe, in a Legit profile.
    Lock,
}

/// One row of "Jello plugins" or "Other mods", worked out before drawing.
#[derive(Clone)]
struct RowView {
    key: String,
    file_name: String,
    path: PathBuf,
    name: String,
    version: Option<String>,
    description: Option<String>,
    authors: Vec<String>,
    /// Plugin tile colour; `None` = an initial on grey.
    tile: Option<Color>,
    plugin: bool,
    dim: bool,
    sub: Vec<(String, Color)>,
    switch: Switch,
    /// What flipping the switch does.
    flip: Option<Act>,
    p: Option<PluginFacts>,
}

#[derive(Clone)]
struct PluginFacts {
    legit_safe: bool,
    api: i64,
    min_jello: Option<String>,
    needs_restart: bool,
    /// Why it cannot run here: (a newer Jello fixes it, the reason).
    incompatible: Option<(bool, String)>,
    /// The error of a failed last run.
    failed: Option<String>,
}

struct Ctx<'a> {
    legit: bool,
    hold: Hold,
    safe_run: bool,
    config: &'a ConfigRead,
    pending: Option<&'a ProfileChanges>,
    state: Option<&'a StateFile>,
    jello_version: Option<String>,
    api: Option<PluginApi>,
}

fn version_part(v: &Option<String>) -> String {
    v.as_ref().map_or("version unknown".into(), |v| format!("version {v}"))
}

/// "Made for Jello 6.2.0, you have 6.0.0." → "made for Jello 6.2.0, you have 6.0.0" for the end of a row.
fn inline(reason: &str) -> String {
    let r = reason.trim_end_matches('.');
    let mut c = r.chars();
    c.next().map(|f| f.to_lowercase().chain(c).collect()).unwrap_or_default()
}

fn plugin_row(m: &UserMod, cx: &Ctx) -> RowView {
    let meta = m.plugin.clone().unwrap_or_default();
    let id = m.id.clone().unwrap_or_default();
    let cfg = match cx.config {
        ConfigRead::Read(map) => map.get(&id).copied().unwrap_or_default(),
        _ => Choice::default(),
    };
    let pend = cx.pending.and_then(|p| p.plugins.get(&id)).copied().unwrap_or_default();
    let want = cfg.with(pend);
    // a jar changed after Jello's report was not part of that run
    let fresh = |s: &&StateFile| match (s.written, std::fs::metadata(&m.path).and_then(|x| x.modified()).ok()) {
        (Some(w), Some(j)) => j <= w,
        _ => true,
    };
    let run = cx.state.filter(fresh).and_then(|s| s.plugins.get(&id));
    let api = cx.api.or_else(|| cx.state.and_then(|s| s.plugin_api).map(|v| PluginApi { version: v, min_supported: 1 }));
    let incompatible = plugins::check(&meta, cx.jello_version.as_deref(), api).map(|i| (i.newer_jello, i.reason)).or_else(|| {
        run.filter(|r| r.state == RunState::Incompatible).map(|r| (false, r.error.clone().unwrap_or_else(|| "Jello could not run it.".into())))
    });
    let failed = run.filter(|r| r.state == RunState::Failed).map(|r| r.error.clone().unwrap_or_default());
    let running = cx.hold.config && run.is_some_and(|r| r.state == RunState::Running);
    let ver = version_part(&m.version);

    let on = if cx.legit { want.enabled() && want.legit() } else { want.enabled() };
    let changed = cx.hold.config && if cx.legit { !pend.is_empty() } else { pend.enabled.is_some() };
    let says_safe = "says it is Legit-safe".to_string();
    let (sub, switch, dim): (Vec<(String, Color)>, Switch, bool) = if cx.legit && !meta.legit_safe {
        (vec![("Off in Legit · not marked Legit-safe, runs in Jello profiles".into(), SUB)], Switch::Lock, true)
    } else if let Some((newer, reason)) = &incompatible {
        let head = if *newer { "Needs a newer Jello" } else { "Can't run on this Jello" };
        let tail = if cx.legit { says_safe.clone() } else { inline(reason) };
        (vec![(head.into(), AMBER), (tail, SUB)], Switch::Disabled, false)
    } else if changed {
        let s = if on { "Starts next time you press Play" } else { "Turns off when you close the game" };
        (vec![(s.into(), AMBER)], Switch::Toggle(on), false)
    } else if cx.legit && on && matches!(cx.config, ConfigRead::Missing) {
        (vec![("Allowed after this profile's first run".into(), AMBER)], Switch::Toggle(on), false)
    } else if on && cx.hold.config && cx.safe_run {
        (vec![("Off for this run · safe mode".into(), SUB)], Switch::Toggle(on), false)
    } else if on && running {
        let head = if cx.legit { ("Running in Legit".to_string(), GREEN) } else { ("Running".to_string(), SUB) };
        (vec![head, (ver.clone(), SUB)], Switch::Toggle(on), false)
    } else if on && !cx.hold.config && failed.is_some() {
        (vec![("Failed last time".into(), RED), ("it gets another try next time you press Play".into(), SUB)], Switch::Toggle(on), false)
    } else if cx.legit {
        let head = if on { ("Allowed in Legit".to_string(), GREEN) } else { ("Not allowed".to_string(), SUB) };
        (vec![head, (says_safe.clone(), SUB)], Switch::Toggle(on), false)
    } else if on {
        let mut v = vec![("On".to_string(), SUB), (ver.clone(), SUB)];
        if meta.legit_safe {
            v.push(("Legit-safe".into(), SUB));
        }
        (v, Switch::Toggle(on), false)
    } else {
        (vec![("Off".into(), SUB), (ver.clone(), SUB)], Switch::Toggle(on), false)
    };
    let change = match (cx.legit, on) {
        (false, now) => Choice { enabled: Some(!now), legit: None },
        // allowing in Legit turns the plugin on with it; taking it back leaves Jello's own switch as it is
        (true, false) => Choice { enabled: Some(true), legit: Some(true) },
        (true, true) => Choice { enabled: None, legit: Some(false) },
    };
    let tile = TILES[id.bytes().fold(0usize, |a, b| a.wrapping_mul(31).wrapping_add(b as usize)) % TILES.len()];
    RowView {
        key: base_name(&m.file_name).to_string(),
        file_name: m.file_name.clone(),
        path: m.path.clone(),
        name: m.name.clone(),
        version: m.version.clone(),
        description: m.description.clone(),
        authors: m.authors.clone(),
        tile: Some(Color::hex(tile)),
        plugin: true,
        dim,
        sub,
        switch,
        flip: matches!(switch, Switch::Toggle(_)).then(|| Act::Plugin(id.clone(), change, cfg)),
        p: Some(PluginFacts { legit_safe: meta.legit_safe, api: meta.api, min_jello: meta.min_jello, needs_restart: meta.needs_restart, incompatible, failed: if on { failed } else { None } }),
    }
}

fn file_row(m: &UserMod, cx: &Ctx) -> RowView {
    let key = base_name(&m.file_name).to_string();
    let pend = cx.pending.and_then(|p| p.files.get(&key)).copied();
    let on = pend.unwrap_or(m.enabled);
    let mut sub = match (pend, on) {
        (Some(_), true) => vec![("Loads next time you press Play".to_string(), AMBER)],
        (Some(_), false) => vec![("Stops loading when you close the game".to_string(), AMBER)],
        (None, true) => vec![(m.version.as_ref().map_or("Version unknown".into(), |v| format!("Version {v}")), SUB)],
        (None, false) => vec![("Off".to_string(), SUB)].into_iter().chain(m.version.as_ref().map(|v| (format!("version {v}"), SUB))).collect(),
    };
    if m.plugin.is_some() && pend.is_none() && !on {
        sub.push(("Jello plugin".into(), SUB));
    }
    RowView {
        key,
        file_name: m.file_name.clone(),
        path: m.path.clone(),
        name: m.name.clone(),
        version: m.version.clone(),
        description: m.description.clone(),
        authors: m.authors.clone(),
        tile: None,
        plugin: false,
        dim: false,
        sub,
        switch: Switch::Toggle(on),
        flip: Some(Act::File(m.file_name.clone(), !on, m.enabled)),
        p: None,
    }
}

enum Block {
    Banner { lock: bool, title: &'static str, body: &'static str, h: f32 },
    Head { left: &'static str, right: &'static str },
    Builtin(usize),
    Row(usize),
    Empty,
    Note(&'static str, f32),
    Gap(f32),
    Hidden,
}

impl Block {
    fn height(&self) -> f32 {
        match self {
            Block::Banner { h, .. } => h + 14.0,
            Block::Head { .. } => 22.0,
            Block::Builtin(_) | Block::Row(_) | Block::Empty => PITCH,
            Block::Note(_, h) => h + 6.0,
            Block::Gap(g) => *g,
            Block::Hidden => 22.0,
        }
    }
}

const NOTE_JELLO: &str = "A plugin's switch turns off what it adds to Jello. Its file still loads with the game.";
const NOTE_LEGIT: &str = "Legit-safe is the author's promise, and Jello cannot check it. Allow only plugins you trust to follow server rules.";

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

    let hold = l.hold_for(&profile);
    let held = hold.config || hold.files;
    let safe_run = hold.config && l.play.as_ref().is_some_and(|p| p.safe_mode);
    let legit = profile.client == Client::JelloLegit;
    // built-in switches whose add-on isn't in this version's list yet keep their row with a label (board V6)
    let addons = l.updates.addons_for(&profile.version);
    let not_out: Vec<bool> = BUILTIN_MODS.iter().map(|b| crate::version_switch::switch_not_out(b.key, addons)).collect();
    let not_out_label = crate::version_words::not_out_for(&profile.version);
    let st = &l.mods_ui;
    let pending = l.plugin_changes.of(&profile.id);
    let pending_n = pending.map_or(0, ProfileChanges::count);

    // what to show, worked out once
    let mut rows: Vec<RowView> = Vec::new();
    let (mut n_plugins, mut hidden) = (0, 0);
    if let Some(list) = &st.list {
        let (jello_version, api) = plugins::jello_of(list);
        let cx = Ctx { legit, hold, safe_run, config: &st.config, pending, state: st.state.as_ref(), jello_version, api };
        let user: Vec<&UserMod> = list.user.iter().filter(|m| !managed(m, &st.installed)).collect();
        hidden = list.user.len() - user.len();
        // a plugin whose file is not loaded is just a file that is off: it shows under Other mods
        let file_on = |m: &UserMod| pending.and_then(|p| p.files.get(base_name(&m.file_name))).copied().unwrap_or(m.enabled);
        rows.extend(user.iter().filter(|m| m.plugin.is_some() && file_on(m)).map(|m| plugin_row(m, &cx)));
        n_plugins = rows.len();
        rows.extend(user.iter().filter(|m| !(m.plugin.is_some() && file_on(m))).map(|m| file_row(m, &cx)));
        unique_keys(&mut rows);
    }
    let selected = st.selected.as_ref().and_then(|k| rows.iter().position(|r| &r.key == k));

    let mut acts: Vec<Act> = Vec::new();
    let picking = st.picking.is_some();
    let card = Rect::new(262.0, 96.0, 560.0, sz.y - 96.0 - 20.0);
    let (ix, iw) = (card.x + 22.0, card.w - 44.0);

    // the list's blocks, top to bottom
    let mut blocks: Vec<Block> = Vec::new();
    let banner_st = TextStyle::new(12.0, Color::white(0.8)).wrap().top().line(17.0);
    let mut banner = |ui: &mut Ui, lock: bool, title: &'static str, body: &'static str| {
        let h = 11.0 + 18.0 + 3.0 + ui.text_height(body, &banner_st, iw - 14.0 - 27.0 - 14.0).1 + 11.0;
        blocks.push(Block::Banner { lock, title, body, h });
    };
    if held {
        banner(ui, false, "Minecraft is running", "Jello never changes files while Minecraft is open. Your changes are kept and made when you close the game.");
    } else if legit && n_plugins > 0 {
        banner(ui, true, "Jello Legit: plugins are off unless you allow them", "This profile runs Jello Legit. Only plugins that say they are Legit-safe can run here, and only after you allow each one.");
    }
    blocks.push(Block::Head { left: "BUILT INTO JELLO", right: "" });
    if let Some(list) = &st.list {
        blocks.extend((0..list.builtin.len()).map(Block::Builtin));
    }
    blocks.push(Block::Gap(16.0));
    let where_ = if profile.mods == Sharing::Shared { "Shared with other profiles" } else { "Only for this profile" };
    if n_plugins > 0 {
        blocks.push(Block::Head { left: "JELLO PLUGINS", right: if legit { "Allowed in Legit, for this profile" } else { "On or off for this profile" } });
        blocks.extend((0..n_plugins).map(Block::Row));
        let note = if legit { NOTE_LEGIT } else { NOTE_JELLO };
        let h = ui.text_height(note, &TextStyle::new(11.5, WHITE).wrap().top().line(16.0), iw).1;
        blocks.push(Block::Note(note, h));
        blocks.push(Block::Gap(16.0));
        blocks.push(Block::Head { left: "OTHER MODS", right: where_ });
    } else {
        blocks.push(Block::Head { left: "YOUR MODS", right: where_ });
    }
    if rows.len() == n_plugins {
        blocks.push(Block::Empty);
    }
    blocks.extend((n_plugins..rows.len()).map(Block::Row));
    if hidden > 0 {
        blocks.push(Block::Hidden);
    }
    let content_h: f32 = blocks.iter().map(Block::height).sum();

    let xf = ui.rise(12.0, 0.0, 0.5, Ease::SPRING);
    ui.with_xf(xf, |ui| {
        ui.rect(card, &style::glass(24.0));
        let head = TextStyle::new(12.0, Color::white(0.7)).weight(600).spacing(0.5);

        // footer: what waits (or the last status), then Add a mod file… and Open folder
        let foot = Rect::new(ix, card.bottom() - 18.0 - 24.0, iw, 24.0);
        let line = Rect::new(ix, foot.y - 22.0, iw, 16.0);
        let status_h = if held && pending_n > 0 {
            let s = if pending_n == 1 { "1 change waits for Minecraft to close".to_string() } else { format!("{pending_n} changes wait for Minecraft to close") };
            ui.text(line, &s, &TextStyle::new(12.0, Color::white(0.8)));
            if link(ui, Id::new("mods-undo"), line, "Undo all", 12.0, Align::Right) {
                acts.push(Act::UndoAll);
            }
            24.0
        } else if let Some((text, error)) = &st.status {
            let col = if *error { Color::hex(0xffb4ab) } else { Color::white(0.78) };
            ui.text(line, text, &TextStyle::new(12.0, col).ellipsis());
            24.0
        } else {
            0.0
        };
        let add_label = if picking { "Choosing a file…" } else { "Add a mod file…" };
        if !picking && link(ui, Id::new("mods-add"), foot, add_label, 13.0, Align::Left) {
            acts.push(Act::Add);
        } else if picking {
            ui.text(foot, add_label, &TextStyle::new(13.0, Color::white(0.85)).weight(500));
        }
        if link(ui, Id::new("mods-open"), foot, "Open folder", 13.0, Align::Right) {
            acts.push(Act::OpenFolder);
        }

        // the lists scroll above it
        let area = Rect::new(ix, card.y + 18.0, iw + 8.0, (foot.y - 8.0 - status_h - card.y - 18.0).max(60.0));
        let Some(list) = &st.list else { return };
        widgets::scroll_view(ui, Id::new("mods-scroll"), area, content_h, |ui, off| {
            let mut y = area.y - off;
            for b in &blocks {
                let h = b.height();
                if y + h < area.y - 4.0 || y > area.bottom() + 4.0 {
                    y += h;
                    continue;
                }
                match b {
                    Block::Banner { lock, title, body, h } => {
                        let r = Rect::new(ix, y, iw, *h);
                        ui.rect(r, &BoxStyle::solid(Color::black(0.18)).radius(12.0).border(1.0, Color::white(0.14)));
                        let ic = if *lock { &l.icons.lock } else { &l.icons.pause };
                        ui.icon(ic, Rect::new(r.x + 14.0, r.y + 11.0, 17.0, 18.0), 16.0, WHITE);
                        ui.text(Rect::new(r.x + 41.0, r.y + 11.0, r.w - 55.0, 18.0), title, &TextStyle::new(13.0, WHITE).weight(600).ellipsis());
                        ui.text(Rect::new(r.x + 41.0, r.y + 32.0, r.w - 55.0, h - 43.0), body, &banner_st);
                    }
                    Block::Head { left, right } => {
                        ui.text(Rect::new(ix, y, iw, 14.0), left, &head);
                        ui.text(Rect::new(ix, y, iw, 14.0), right, &TextStyle::new(11.0, Color::white(0.55)).align(Align::Right));
                    }
                    Block::Builtin(i) => {
                        let m = &list.builtin[*i];
                        // its switch stays as it was, for when the add-on comes out
                        let later = BUILTIN_MODS.iter().position(|b| b.key == m.info.key).is_some_and(|k| not_out[k]);
                        if later {
                            ui.rect(Rect::new(ix - 10.0, y + 1.0, iw + 20.0, ROW_H - 2.0), &BoxStyle::solid(Color::black(0.16)).radius(10.0));
                        }
                        let fade = Xf { alpha: if later { 0.5 } else { 1.0 }, ..Xf::IDENTITY };
                        ui.with_xf(fade, |ui| {
                            if !st.icons.borrow_mut().draw(ui, m.info.key, Rect::new(ix, y + 8.0, 30.0, 30.0), 8.0) {
                                tile(ui, &l.icons, ix, y, Some(hex(m.info.tile)), false, false, None);
                            }
                        });
                        let sub = if later { Color::white(0.5) } else { SUB };
                        name_and_sub(ui, ix, iw, y, m.info.name, false, later, &[(m.info.description.to_string(), sub)]);
                        ui.rect(Rect::new(ix, y + ROW_H, iw, 1.0), &BoxStyle::solid(Color::white(0.12)));
                        if later {
                            let ts = TextStyle::new(12.0, WHITE).weight(600).align(Align::Center);
                            let w = ui.measure(&not_out_label, &ts).ceil() + 30.0;
                            let r = Rect::new(ix + iw - w, y + 10.0, w, 26.0);
                            ui.rect(r, &BoxStyle::solid(Color::black(0.42)).radius(13.0));
                            ui.text(r, &not_out_label, &ts);
                        } else {
                            let mut on = m.enabled;
                            if widgets::toggle(ui, Id::new("mods-b").with(i), Rect::new(ix + iw - 40.0, y + 12.0, 40.0, 22.0), &mut on) {
                                acts.push(Act::Builtin(*i, on));
                            }
                        }
                    }
                    Block::Row(i) => {
                        let r = &rows[*i];
                        let id = Id::new("mods-row").with(&r.key);
                        // the row opens its details (only where the details panel fits)
                        if sz.x >= 1100.0 {
                            let hit = Rect::new(ix - 10.0, y, iw - 40.0, ROW_H);
                            let resp = ui.interact(id, hit);
                            let hv = ui.hover_t(id, resp.hovered);
                            let sel: f32 = if selected == Some(*i) { 1.0 } else { 0.0 };
                            let a = (0.12 * sel).max(0.06 * hv);
                            if a > 0.001 {
                                ui.rect(Rect::new(ix - 10.0, y + 1.0, iw + 20.0, ROW_H - 2.0), &BoxStyle::solid(Color::white(a)).radius(10.0));
                            }
                            if resp.clicked {
                                acts.push(if selected == Some(*i) { Act::Back } else { Act::Select(r.key.clone()) });
                            }
                        }
                        let initial = r.name.chars().next().map(|c| c.to_uppercase().to_string());
                        tile(ui, &l.icons, ix, y, r.tile, false, r.plugin, initial.as_deref());
                        name_and_sub(ui, ix, iw, y, &r.name, r.plugin, r.dim, &r.sub);
                        ui.rect(Rect::new(ix, y + ROW_H, iw, 1.0), &BoxStyle::solid(Color::white(0.12)));
                        if let Some(a) = switch(ui, &l.icons, id.with("sw"), Rect::new(ix + iw - 40.0, y + 12.0, 40.0, 22.0), r.switch, r.flip.as_ref()) {
                            acts.push(a);
                        }
                    }
                    Block::Empty => {
                        ui.text(Rect::new(ix, y, iw, ROW_H), "Nothing here yet. Add a .jar below, or put one in the mods folder.", &TextStyle::new(13.0, Color::white(0.7)));
                        ui.rect(Rect::new(ix, y + ROW_H, iw, 1.0), &BoxStyle::solid(Color::white(0.12)));
                    }
                    Block::Note(text, h) => {
                        ui.text(Rect::new(ix, y + 6.0, iw, *h), text, &TextStyle::new(11.5, Color::white(0.6)).wrap().top().line(16.0));
                    }
                    Block::Gap(_) => {}
                    Block::Hidden => {
                        ui.text(Rect::new(ix, y + 4.0, iw, 14.0), "Jello, Fabric API and the mods Jello comes with are installed and updated by the launcher.", &TextStyle::new(11.0, Color::white(0.55)));
                    }
                }
                y += h;
            }
        });
    });

    // right: one row's details, or Find mods (not built yet, so the panel only says so)
    if sz.x >= 1100.0 {
        let version = l.profiles.selected().version.clone();
        let panel = Rect::new(838.0, 76.0, sz.x - 838.0 - 20.0, sz.y - 76.0 - 20.0);
        let xf = ui.rise(12.0, 0.06, 0.5, Ease::SPRING);
        ui.with_xf(xf, |ui| {
            ui.rect(panel, &style::glass(24.0));
            match selected.map(|i| &rows[i]) {
                Some(r) => details(ui, &l.icons, panel, r, legit, held, &mut acts),
                None => find_mods(ui, &l.icons, panel, &version),
            }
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
                if let Some(list) = l.mods_ui.list.as_mut() {
                    for m in list.builtin.iter_mut() {
                        if m.info.key == key {
                            m.enabled = on;
                        } else if on && jello_core::excluded_by(key).any(|k| k == m.info.key) {
                            m.enabled = false;
                        }
                    }
                }
            }
            Act::Plugin(id, change, cfg) => {
                l.mods_ui.status = match l.plugin_changes.set_plugin(&profile.id, &id, change, cfg) {
                    Err(e) => Some((format!("Could not save: {e}"), true)),
                    Ok(()) => l.plugin_changes.apply(&l.paths, &profile, hold).as_ref().and_then(write_note),
                };
                l.mods_ui.config = plugins::read_config(&l.paths.profile_dir(&profile.id));
            }
            Act::File(file, load, on_disk) => {
                l.mods_ui.status = if hold.files {
                    l.plugin_changes.set_file(&profile.id, &file, load, on_disk).err().map(|e| (format!("Could not save: {e}"), true))
                } else {
                    ModList::set_user_enabled(&l.paths, &profile, &file, load).err().map(|e| (format!("{e}"), true))
                };
                l.mods_ui.dirty = true;
            }
            Act::Select(key) => l.mods_ui.selected = Some(key),
            Act::Back => l.mods_ui.selected = None,
            Act::UndoAll => {
                if let Err(e) = l.plugin_changes.undo_all(&profile.id) {
                    l.mods_ui.status = Some((format!("Could not save: {e}"), true));
                }
            }
            Act::OpenLog => go = Some(Screen::Logs),
            Act::Copy(text) => {
                ui.copy_to_clipboard(text);
                l.show_toast("Copied the error.");
            }
            Act::ShowFile(p) => launcher::show_in_folder(&p),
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

/// A text link with a hover brighten, aligned inside `r`. True when clicked.
fn link(ui: &mut Ui, id: Id, r: Rect, label: &str, size: f32, align: Align) -> bool {
    let w = ui.measure(label, &TextStyle::new(size, WHITE).weight(500)).ceil();
    let x = match align {
        Align::Right => r.right() - w,
        _ => r.x,
    };
    let hit = Rect::new(x, r.y, w, r.h);
    let resp = ui.interact(id, hit);
    let h = ui.hover_t(id, resp.hovered);
    ui.text(hit, label, &TextStyle::new(size, Color::white(0.85 + 0.15 * h)).weight(500));
    resp.clicked
}

/// The row tile (30 px, or 48 px in the details): a plain colour (built-ins), a colour with the plugin piece, or an
/// initial on grey (other jars).
#[allow(clippy::too_many_arguments)]
fn tile(ui: &mut Ui, icons: &Icons, x: f32, y: f32, colour: Option<Color>, big: bool, piece: bool, initial: Option<&str>) {
    let s = if big { 48.0 } else { 30.0 };
    let t = Rect::new(x, if big { y } else { y + 8.0 }, s, s);
    let radius = if big { 13.0 } else { 8.0 };
    ui.rect(t, &BoxStyle::solid(colour.unwrap_or(Color::white(0.2))).radius(radius));
    if piece {
        ui.icon(&icons.puzzle, t, s * 0.56, WHITE);
    } else if let Some(c) = initial {
        ui.text(t, c, &TextStyle::new(if big { 20.0 } else { 14.0 }, Color::white(0.9)).weight(600).align(Align::Center));
    }
}

/// Name (with a PLUGIN chip) and the line under it, made of parts joined by " · ".
#[allow(clippy::too_many_arguments)]
fn name_and_sub(ui: &mut Ui, x: f32, w: f32, y: f32, name: &str, chip: bool, dim: bool, sub: &[(String, Color)]) {
    let room = w - 42.0 - 52.0;
    let nst = TextStyle::new(15.0, if dim { Color::white(0.6) } else { WHITE }).weight(500).ellipsis();
    let chip_w = if chip { 8.0 + ui.measure("PLUGIN", &TextStyle::new(10.5, WHITE).weight(600).spacing(0.3)).ceil() + 14.0 } else { 0.0 };
    // measured without the ellipsis (a bounded style measures as "…")
    let nw = ui.measure(name, &TextStyle::new(15.0, WHITE).weight(500)).ceil().min(room - chip_w);
    ui.text(Rect::new(x + 42.0, y + 8.0, nw + 1.0, 19.0), name, &nst);
    if chip {
        let c = Rect::new(x + 42.0 + nw + 8.0, y + 9.0, chip_w - 8.0, 17.0);
        ui.rect(c, &BoxStyle::solid(Color::white(0.16)).radius(8.5));
        ui.text(c, "PLUGIN", &TextStyle::new(10.5, Color::white(0.9)).weight(600).spacing(0.3).align(Align::Center));
    }
    sub_line(ui, Rect::new(x + 42.0, y + 25.0, room, 15.0), sub, 12.0);
}

fn sub_line(ui: &mut Ui, r: Rect, parts: &[(String, Color)], size: f32) {
    let mut x = r.x;
    for (i, (s, c)) in parts.iter().enumerate() {
        let s = if i == 0 { s.clone() } else { format!(" · {s}") };
        let st = TextStyle::new(size, *c).ellipsis();
        let w = ui.measure(&s, &TextStyle::new(size, *c)).ceil();
        let left = r.right() - x;
        if left <= 8.0 {
            break;
        }
        ui.text(Rect::new(x, r.y, w.min(left), r.h), &s, &st);
        x += w;
    }
}

/// The row's switch. Returns its action when flipped.
fn switch(ui: &mut Ui, icons: &Icons, id: Id, r: Rect, sw: Switch, flip: Option<&Act>) -> Option<Act> {
    match sw {
        Switch::Toggle(mut on) => widgets::toggle(ui, id, r, &mut on).then(|| flip.cloned()).flatten(),
        Switch::Disabled => {
            ui.rect(r, &BoxStyle::solid(Color::white(0.25 * 0.38)).radius(r.h * 0.5));
            ui.rect(Rect::new(r.x + 2.0, r.y + 2.0, r.h - 4.0, r.h - 4.0), &BoxStyle::solid(Color::white(0.38)).radius((r.h - 4.0) * 0.5));
            None
        }
        Switch::Lock => {
            ui.rect(r, &BoxStyle::solid(Color::white(0.10)).radius(r.h * 0.5).border(1.0, Color::white(0.18)));
            ui.icon(&icons.lock, r, 13.0, Color::white(0.75));
            None
        }
    }
}

fn find_mods(ui: &mut Ui, icons: &Icons, panel: Rect, version: &str) {
    let (x, w) = (panel.x + 18.0, panel.w - 36.0);
    let search = Rect::new(x, panel.y + 16.0, w, 38.0);
    ui.rect(search, &BoxStyle::solid(Color::black(0.22)).radius(19.0));
    ui.icon(&icons.search, Rect::new(search.x + 14.0, search.y, 15.0, 38.0), 15.0, Color::white(0.65));
    ui.text(Rect::new(search.x + 37.0, search.y, w - 50.0, 38.0), "Find mods on Modrinth", &TextStyle::new(14.0, Color::white(0.55)));
    ui.text(Rect::new(x, search.bottom() + 12.0, w, 14.0), &format!("WORKS WITH JELLO {version}"), &TextStyle::new(12.0, Color::white(0.7)).weight(600).spacing(0.5));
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
}

/// A coloured box: icon and title, then text, then optional links under it. Returns its height.
#[allow(clippy::too_many_arguments)]
fn callout(ui: &mut Ui, icon: Option<&Icon>, r: Rect, title: &str, body: &str, tint: Option<Color>, links: &[(&str, Act)], acts: &mut Vec<Act>) -> f32 {
    let bst = TextStyle::new(12.0, Color::white(0.86)).wrap().top().line(17.0);
    let bh = ui.text_height(body, &bst, r.w - 28.0).1;
    let h = 11.0 + 18.0 + 5.0 + bh + if links.is_empty() { 0.0 } else { 26.0 } + 11.0;
    let r = Rect::new(r.x, r.y, r.w, h);
    let (fill, border) = match tint {
        Some(c) => (c.with_alpha(0.16), c.with_alpha(0.35)),
        None => (Color::black(0.18), Color::white(0.14)),
    };
    ui.rect(r, &BoxStyle::solid(fill).radius(12.0).border(1.0, border));
    let col = tint.unwrap_or(WHITE);
    let tx = if let Some(ic) = icon {
        ui.icon(ic, Rect::new(r.x + 14.0, r.y + 11.0, 16.0, 18.0), 16.0, col);
        r.x + 38.0
    } else {
        r.x + 14.0
    };
    ui.text(Rect::new(tx, r.y + 11.0, r.right() - 14.0 - tx, 18.0), title, &TextStyle::new(13.0, col).weight(600).ellipsis());
    ui.text(Rect::new(r.x + 14.0, r.y + 34.0, r.w - 28.0, bh), body, &bst);
    let mut lx = r.x + 14.0;
    for (i, (label, act)) in links.iter().enumerate() {
        let w = ui.measure(label, &TextStyle::new(12.0, WHITE).weight(500)).ceil();
        if link(ui, Id::new("mods-callout").with(i), Rect::new(lx, r.y + 34.0 + bh + 8.0, w, 16.0), label, 12.0, Align::Left) {
            acts.push(act.clone());
        }
        lx += w + 18.0;
    }
    h
}

/// One row's details in place of Find mods (board L2).
#[allow(clippy::too_many_arguments)]
fn details(ui: &mut Ui, icons: &Icons, panel: Rect, r: &RowView, legit: bool, held: bool, acts: &mut Vec<Act>) {
    let (x, w) = (panel.x + 20.0, panel.w - 40.0);
    // back to Find mods
    let back = Rect::new(x, panel.y + 18.0, 110.0, 22.0);
    let resp = ui.interact(Id::new("mods-back"), back);
    let hv = ui.hover_t(Id::new("mods-back"), resp.hovered);
    let c = Color::white(0.85 + 0.15 * hv);
    ui.icon(&icons.chevron_left, Rect::new(back.x - 2.0, back.y, 15.0, back.h), 15.0, c);
    ui.text(Rect::new(back.x + 17.0, back.y, 90.0, back.h), "Find mods", &TextStyle::new(13.0, c).weight(500));
    if resp.clicked {
        acts.push(Act::Back);
    }

    let mut y = panel.y + 56.0;
    let initial = r.name.chars().next().map(|c| c.to_uppercase().to_string());
    tile(ui, icons, x, y, r.tile, true, r.plugin, initial.as_deref());
    ui.text(Rect::new(x + 62.0, y, w - 62.0, 26.0), &r.name, &TextStyle::new(20.0, WHITE).weight(600).ellipsis());
    let mut what = vec![if r.plugin { "Jello plugin".to_string() } else { "Fabric mod".to_string() }, version_part(&r.version)];
    if let Some(a) = r.authors.first() {
        what.push(a.clone());
    }
    ui.text(Rect::new(x + 62.0, y + 28.0, w - 62.0, 16.0), &what.join(" · "), &TextStyle::new(12.0, SUB).ellipsis());
    y += 48.0 + 16.0;
    if let Some(d) = &r.description {
        let st = TextStyle::new(13.0, Color::white(0.85)).wrap().top().line(18.0);
        let h = ui.text_height(d, &st, w).1.min(36.0);
        ui.with_clip(Rect::new(x, y, w, h), |ui| {
            ui.text(Rect::new(x, y, w, h), d, &st);
        });
        y += h + 12.0;
    }

    let p = r.p.as_ref();
    // what happened last time, or why it cannot run
    if let Some(p) = p {
        if let Some(err) = &p.failed {
            let body = "Jello turned it off for that session after an error. It gets another try next time you press Play.";
            let body = if err.is_empty() { body.to_string() } else { format!("{body}\n{err}") };
            y += callout(ui, Some(&icons.alert), Rect::new(x, y, w, 0.0), "Failed last time", &body, Some(RED), &[("Open log", Act::OpenLog), ("Copy error", Act::Copy(err.clone()))], acts) + 14.0;
        } else if let Some((newer, reason)) = &p.incompatible {
            let title = if *newer { "Needs a newer Jello" } else { "Can't run on this Jello" };
            let body = if *newer { format!("{reason} It runs again after Jello updates.") } else { reason.clone() };
            y += callout(ui, Some(&icons.alert), Rect::new(x, y, w, 0.0), title, &body, Some(AMBER), &[], acts) + 14.0;
        }
    }

    // facts, one per line
    let mut facts: Vec<(&str, String)> = Vec::new();
    let sw_label = match (p.is_some(), legit) {
        (true, false) => "On in Jello",
        (true, true) => "Allowed in Jello Legit",
        (false, _) => "Loads with the game",
    };
    let first = y;
    y += 41.0;
    if let Some(p) = p {
        facts.push(("In Jello Legit", if p.legit_safe { "Legit-safe, by its author".into() } else { "Not marked Legit-safe".into() }));
        let works = match (p.api, &p.min_jello) {
            (a, _) if a <= 0 => "Does not say".to_string(),
            (a, Some(m)) => format!("Jello {m} or newer · API {a}"),
            (a, None) => format!("Jello 6 · API {a}"),
        };
        facts.push(("Works with", works));
        let when = if held { "When you close the game" } else if p.needs_restart { "Next time you press Play (it needs a restart)" } else { "Next time you press Play" };
        facts.push(("Changes apply", when.into()));
    } else if held {
        facts.push(("Changes apply", "When you close the game".into()));
    }
    facts.push(("File", r.file_name.clone()));
    let row = |ui: &mut Ui, y: f32, k: &str| {
        ui.text(Rect::new(x, y + 11.0, 150.0, 18.0), k, &TextStyle::new(13.0, Color::white(0.72)));
        ui.rect(Rect::new(x, y + 40.0, w, 1.0), &BoxStyle::solid(Color::white(0.12)));
    };
    row(ui, first, sw_label);
    if let Some(a) = switch(ui, icons, Id::new("mods-detail-sw").with(&r.key), Rect::new(x + w - 40.0, first + 9.0, 40.0, 22.0), r.switch, r.flip.as_ref()) {
        acts.push(a);
    }
    for (k, v) in &facts {
        row(ui, y, k);
        ui.text(Rect::new(x + 120.0, y + 11.0, w - 120.0, 18.0), v, &TextStyle::new(13.0, WHITE).weight(500).align(Align::Right).ellipsis());
        y += 41.0;
    }

    // bottom: the full-access note for plugins, then the file's own buttons
    let by = panel.bottom() - 18.0 - 34.0;
    if r.plugin {
        let body = "Plugins are Fabric mods. Off in Jello stops what it adds to Jello, but its file still loads with the game. To take it out completely, stop loading the file.";
        let bst = TextStyle::new(12.0, Color::white(0.86)).wrap().top().line(17.0);
        let h = 11.0 + 18.0 + 5.0 + ui.text_height(body, &bst, w - 28.0).1 + 11.0;
        let top = (by - 16.0 - h).max(y + 12.0);
        callout(ui, None, Rect::new(x, top, w, 0.0), "Full access", body, None, &[], acts);
        let label = "Don't load this file";
        let bw = widgets::button_width(ui, label, 18.0).ceil();
        if widgets::button(ui, Id::new("mods-unload"), Rect::new(x, by, bw, 34.0), label, widgets::ButtonKind::Soft).clicked {
            acts.push(Act::File(r.file_name.clone(), false, true));
            acts.push(Act::Back);
        }
        if link(ui, Id::new("mods-show"), Rect::new(x + bw + 16.0, by, 140.0, 34.0), "Show in folder", 13.0, Align::Left) {
            acts.push(Act::ShowFile(r.path.clone()));
        }
    } else if link(ui, Id::new("mods-show"), Rect::new(x, by, 140.0, 34.0), "Show in folder", 13.0, Align::Left) {
        acts.push(Act::ShowFile(r.path.clone()));
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use jello_core::{PluginMeta, PluginRun};
    use std::collections::BTreeMap;

    fn jar(id: &str, legit_safe: bool, api: i64, min: Option<&str>) -> UserMod {
        UserMod {
            file_name: format!("{id}.jar"),
            path: PathBuf::from(format!("{id}.jar")),
            enabled: true,
            id: Some(id.into()),
            name: id.into(),
            version: Some("1.0.0".into()),
            size_bytes: 1,
            description: None,
            authors: Vec::new(),
            plugin: Some(PluginMeta { api, legit_safe, needs_restart: false, min_jello: min.map(str::to_string) }),
            plugin_api: None,
        }
    }

    fn ctx<'a>(legit: bool, hold: Hold, config: &'a ConfigRead, pending: Option<&'a ProfileChanges>, state: Option<&'a StateFile>) -> Ctx<'a> {
        Ctx { legit, hold, safe_run: false, config, pending, state, jello_version: Some("6.0.0".into()), api: Some(PluginApi { version: 1, min_supported: 1 }) }
    }

    fn words(r: &RowView) -> String {
        r.sub.iter().map(|(s, _)| s.as_str()).collect::<Vec<_>>().join(" · ")
    }

    #[test]
    fn rows_say_what_the_game_said() {
        let config = ConfigRead::Read(BTreeMap::from([("off".to_string(), Choice { enabled: Some(false), legit: None })]));
        let mut state = StateFile::default();
        state.plugins.insert("bad".into(), PluginRun { state: RunState::Failed, error: Some("boom".into()) });
        state.plugins.insert("ok".into(), PluginRun { state: RunState::Running, error: None });
        let cx = ctx(false, Hold::default(), &config, None, Some(&state));
        let bad = plugin_row(&jar("bad", false, 1, None), &cx);
        assert_eq!(words(&bad), "Failed last time · it gets another try next time you press Play");
        assert_eq!(bad.p.unwrap().failed.as_deref(), Some("boom"));
        assert_eq!(words(&plugin_row(&jar("ok", true, 1, None), &cx)), "On · version 1.0.0 · Legit-safe");
        let off = plugin_row(&jar("off", false, 1, None), &cx);
        assert_eq!(words(&off), "Off · version 1.0.0");
        assert!(off.switch == Switch::Toggle(false));
        let newer = plugin_row(&jar("chat", true, 1, Some("6.2.0")), &cx);
        assert_eq!(words(&newer), "Needs a newer Jello · made for Jello 6.2.0, you have 6.0.0");
        assert!(newer.switch == Switch::Disabled && newer.flip.is_none());
        // while the game runs, "Running" comes from the state file
        let running = ctx(false, Hold { config: true, files: true }, &config, None, Some(&state));
        assert_eq!(words(&plugin_row(&jar("ok", true, 1, None), &running)), "Running · version 1.0.0");
    }

    #[test]
    fn a_switch_flipped_while_running_waits() {
        let config = ConfigRead::Read(BTreeMap::new());
        let pending = ProfileChanges { plugins: BTreeMap::from([("a".to_string(), Choice { enabled: Some(false), legit: None })]), files: BTreeMap::from([("z.jar".to_string(), true)]) };
        let held = ctx(false, Hold { config: true, files: true }, &config, Some(&pending), None);
        let a = plugin_row(&jar("a", false, 1, None), &held);
        assert_eq!(words(&a), "Turns off when you close the game");
        assert!(a.switch == Switch::Toggle(false));
        let mut z = jar("z", false, 1, None);
        z.plugin = None;
        z.enabled = false;
        z.file_name = "z.jar.disabled".into();
        assert_eq!(words(&file_row(&z, &held)), "Loads next time you press Play");
    }

    #[test]
    fn add_ons_jello_put_there_are_not_your_mods() {
        let installed = vec!["jello.jar".to_string(), "nuit-interop-fabric-1.0.0+mc26.3.jar".to_string(), "baritone-api-fabric-1.20.0.jar".to_string()];
        let mut ni = jar("nuit_interop", false, 1, None);
        ni.plugin = None;
        ni.file_name = "Nuit-Interop-Fabric-1.0.0+mc26.3.jar.disabled".into();
        assert!(managed(&ni, &installed));
        let mut own = jar("zoom", false, 1, None);
        own.plugin = None;
        assert!(!managed(&own, &installed));
        // without a record, Fabric ids still catch Jello's own and the built-in switches
        let mut sodium = jar("sodium", false, 1, None);
        sodium.file_name = "anything.jar".into();
        assert!(managed(&sodium, &[]));
    }

    #[test]
    fn two_files_of_one_mod_keep_their_own_switches() {
        let config = ConfigRead::Read(BTreeMap::new());
        let cx = ctx(false, Hold::default(), &config, None, None);
        let mut on = jar("z", false, 1, None);
        on.plugin = None;
        let mut off = on.clone();
        off.file_name = "z.jar.disabled".into();
        off.enabled = false;
        let mut rows = vec![file_row(&on, &cx), file_row(&off, &cx)];
        unique_keys(&mut rows);
        assert_eq!(rows.iter().map(|r| r.key.as_str()).collect::<Vec<_>>(), ["z.jar", "z.jar.disabled"]);
        assert!(rows[0].switch == Switch::Toggle(true) && rows[1].switch == Switch::Toggle(false));
    }

    #[test]
    fn legit_needs_legit_safe_and_allowed() {
        let config = ConfigRead::Read(BTreeMap::from([("yes".to_string(), Choice { enabled: Some(true), legit: Some(true) })]));
        let cx = ctx(true, Hold::default(), &config, None, None);
        let unsafe_ = plugin_row(&jar("w", false, 1, None), &cx);
        assert!(unsafe_.switch == Switch::Lock && unsafe_.dim && unsafe_.flip.is_none());
        let allowed = plugin_row(&jar("yes", true, 1, None), &cx);
        assert_eq!(words(&allowed), "Allowed in Legit · says it is Legit-safe");
        let not = plugin_row(&jar("no", true, 1, None), &cx);
        assert_eq!(words(&not), "Not allowed · says it is Legit-safe");
        // allowing turns it on in Jello too; taking it back leaves Jello's own switch alone
        match not.flip {
            Some(Act::Plugin(_, c, _)) => assert_eq!(c, Choice { enabled: Some(true), legit: Some(true) }),
            _ => panic!("no switch"),
        }
        match allowed.flip {
            Some(Act::Plugin(_, c, _)) => assert_eq!(c, Choice { enabled: None, legit: Some(false) }),
            _ => panic!("no switch"),
        }
    }
}
