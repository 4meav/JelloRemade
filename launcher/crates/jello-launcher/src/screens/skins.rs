//! Skins: the library in `jello_core::SkinLibrary`, a preview you can turn, and "Copy a player's skin".
//!
//! "Wear" marks a skin as the worn one in the library. It does **not** upload it to the player's Minecraft account
//! (that needs an authenticated request and is not built), so the text on the page says so.
use crate::launcher::{Launcher, Screen};
use crate::mojang;
use crate::shell::{self, Wall};
use crate::skin_view::{self, Figure, SkinPixels, Turn, View};
use jello_core::{Paths, Skin, SkinLibrary, SkinModel};
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets::{self, ButtonKind};
use jello_ui::{Align, Color, Ease, Id, Key, Rect, TextStyle, Ui, Xf};
use std::collections::HashMap;
use std::path::Path;
use std::sync::mpsc;

const WHITE: Color = Color::WHITE;
/// Pixels per skin pixel in the big preview (the mock's 72 px head is 8 x 9).
pub const PREVIEW_TEXEL: f32 = 9.0;

struct Msg {
    text: String,
    error: bool,
    /// UI time it was first drawn; it fades out a few seconds later.
    since: Option<f32>,
}

enum CopyState {
    Idle,
    Loading(mpsc::Receiver<Result<mojang::Fetched, String>>),
    Failed(String),
}

struct CopyDialog {
    name: String,
    state: CopyState,
}

pub struct SkinsState {
    lib: Option<SkinLibrary>,
    opened: bool,
    pixels: HashMap<String, Option<SkinPixels>>,
    figs: HashMap<(String, bool, Option<View>), Figure>,
    placeholder: SkinPixels,
    /// The skin shown in the preview (not always the worn one).
    sel: Option<String>,
    turn: Turn,
    rename: Option<String>,
    confirm_delete: bool,
    msg: Option<Msg>,
    copy: Option<CopyDialog>,
}

impl SkinsState {
    pub fn new() -> SkinsState {
        SkinsState {
            lib: None,
            opened: false,
            pixels: HashMap::new(),
            figs: HashMap::new(),
            placeholder: SkinPixels::placeholder(),
            sel: None,
            turn: Turn::default(),
            rename: None,
            confirm_delete: false,
            msg: None,
            copy: None,
        }
    }

    /// Open the library on first use.
    pub fn ensure(&mut self, paths: &Paths) {
        if self.opened {
            return;
        }
        self.opened = true;
        match SkinLibrary::open(paths) {
            Ok(l) => {
                self.sel = l.selected().or(l.list().first()).map(|s| s.id.clone());
                self.lib = Some(l);
            }
            Err(e) => self.say(format!("Could not open the skin library: {e}"), true),
        }
    }

    pub fn list(&self) -> Vec<Skin> {
        self.lib.as_ref().map(|l| l.list().to_vec()).unwrap_or_default()
    }

    /// The skin being worn (the Wardrobe preview wears it too).
    pub fn worn(&self) -> Option<Skin> {
        self.lib.as_ref().and_then(|l| l.selected().cloned())
    }

    fn say(&mut self, text: impl Into<String>, error: bool) {
        let mut text: String = text.into();
        if let Some(c) = text.chars().next().filter(|c| c.is_lowercase()) {
            text.replace_range(..c.len_utf8(), &c.to_uppercase().to_string());
        }
        self.msg = Some(Msg { text, error, since: None });
    }

    /// A figure for a skin (or the stand-in for `None`): the whole player from `view`, or just the head for `None`.
    pub fn figure(&mut self, id: Option<&str>, view: Option<View>) -> &Figure {
        let (key_id, slim) = match id.and_then(|i| self.lib.as_ref().and_then(|l| l.get(i))) {
            Some(s) => (s.id.clone(), s.model == SkinModel::Slim),
            None => (String::new(), false),
        };
        let key = (key_id.clone(), slim, view);
        if !self.figs.contains_key(&key) {
            if !key_id.is_empty() && !self.pixels.contains_key(&key_id) {
                let loaded = self.lib.as_ref().and_then(|l| SkinPixels::load(&l.png_path(&key_id)));
                self.pixels.insert(key_id.clone(), loaded);
            }
            let px = self.pixels.get(&key_id).and_then(|p| p.as_ref()).unwrap_or(&self.placeholder);
            let model = if slim { SkinModel::Slim } else { SkinModel::Classic };
            let f = match view {
                Some(v) => skin_view::figure(px, model, v),
                None => skin_view::head(px),
            };
            self.figs.insert(key.clone(), f);
        }
        &self.figs[&key]
    }

    /// A file was dropped on the window.
    pub fn import_path(&mut self, p: &Path) {
        let slim = SkinPixels::load(p).is_some_and(|s| s.looks_slim());
        let model = if slim { SkinModel::Slim } else { SkinModel::Classic };
        let Some(lib) = self.lib.as_mut() else { return };
        match lib.import_file(p, None, model) {
            Ok(s) => {
                let (id, name) = (s.id.clone(), s.name.clone());
                self.sel = Some(id);
                self.say(format!("Added {name}."), false);
            }
            Err(e) => self.say(e.to_string(), true),
        }
    }

    fn import_fetched(&mut self, f: mojang::Fetched) {
        let model = if f.slim { SkinModel::Slim } else { SkinModel::Classic };
        let Some(lib) = self.lib.as_mut() else { return };
        match lib.import_bytes(&f.png, &f.name, model) {
            Ok(s) => {
                let (id, name) = (s.id.clone(), s.name.clone());
                self.sel = Some(id);
                self.copy = None;
                self.say(format!("Copied {name}'s skin."), false);
            }
            Err(e) => {
                if let Some(c) = self.copy.as_mut() {
                    c.state = CopyState::Failed(e.to_string());
                }
            }
        }
    }

    fn poll_lookup(&mut self) {
        let done = match self.copy.as_ref().map(|c| &c.state) {
            Some(CopyState::Loading(rx)) => match rx.try_recv() {
                Ok(r) => Some(r),
                Err(mpsc::TryRecvError::Empty) => None,
                Err(_) => Some(Err("The lookup stopped unexpectedly.".to_string())),
            },
            _ => None,
        };
        match done {
            Some(Ok(f)) => self.import_fetched(f),
            Some(Err(e)) => {
                if let Some(c) = self.copy.as_mut() {
                    c.state = CopyState::Failed(e);
                }
            }
            None => {}
        }
    }
}

enum Act {
    Select(String),
    Wear(String),
    Model(String, SkinModel),
    StartRename,
    CommitRename,
    CancelRename,
    AskDelete,
    ConfirmDelete,
    CancelDelete,
    AddHelp,
    OpenCopy,
    CloseCopy,
    StartLookup,
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    l.skins.ensure(&l.paths);
    l.skins.poll_lookup();
    if matches!(l.skins.copy.as_ref().map(|c| &c.state), Some(CopyState::Loading(_))) {
        ui.request_frame_in(0.25);
    }

    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Flat);
    let mut go = l.sidebar(ui, Some(2), false, true);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);
    shell::page_title(ui, "Skins", "Keep a library and switch with one click.");

    let skins = l.skins.list();
    let st = &mut l.skins;
    if st.sel.as_ref().is_none_or(|id| !skins.iter().any(|s| &s.id == id)) {
        st.sel = st.lib.as_ref().and_then(|l| l.selected().map(|s| s.id.clone())).or_else(|| skins.first().map(|s| s.id.clone()));
        st.rename = None;
        st.confirm_delete = false;
    }
    let worn_id = st.lib.as_ref().and_then(|l| l.selected().map(|s| s.id.clone()));
    let sel: Option<Skin> = st.sel.as_ref().and_then(|id| skins.iter().find(|s| &s.id == id)).cloned();
    let live = st.copy.is_none();
    let mut acts: Vec<Act> = Vec::new();

    // message line (fades after a few seconds)
    let now = ui.time();
    if let Some(m) = st.msg.as_mut() {
        let since = *m.since.get_or_insert(now);
        if now - since > 9.0 {
            st.msg = None;
        } else {
            ui.request_frame_in(9.0 - (now - since) + 0.05);
        }
    }

    // ---- top buttons
    let xf = ui.rise(28.0, 0.1, 0.6, Ease::SPRING);
    ui.with_xf(xf, |ui| {
        let (a, b) = ("Add from file", "Copy a player's skin");
        let wa = widgets::button_width(ui, a, 16.0);
        let wb = widgets::button_width(ui, b, 16.0);
        if widgets::button(ui, Id::new("sk-add"), Rect::new(598.0, 96.0, wa, 34.0), a, ButtonKind::Glass).clicked && live {
            acts.push(Act::AddHelp);
        }
        if widgets::button(ui, Id::new("sk-copy"), Rect::new(598.0 + wa + 8.0, 96.0, wb, 34.0), b, ButtonKind::Glass).clicked && live {
            acts.push(Act::OpenCopy);
        }
    });

    // ---- left card: preview
    let sz = ui.size();
    let card = Rect::new(262.0, 96.0, 320.0, sz.y - 96.0 - 20.0);
    let xf = ui.rise(28.0, 0.15, 0.7, Ease::SPRING);
    let cx = card.x + card.w * 0.5;
    ui.with_xf(xf, |ui| {
        ui.rect(card, &style::glass(24.0));
        // Classic / Slim
        let opts = ["Classic arms", "Slim arms"];
        let ts = TextStyle::new(13.0, WHITE).align(Align::Center);
        let ws: Vec<f32> = opts.iter().map(|o| ui.measure(o, &ts).ceil() + 28.0).collect();
        let total = ws.iter().sum::<f32>() + 6.0;
        let track = Rect::new(cx - total * 0.5, card.y + 20.0, total, 34.0);
        ui.rect(track, &BoxStyle::solid(Color::black(0.2)).radius(17.0));
        let mut x = track.x + 3.0;
        for (i, o) in opts.iter().enumerate() {
            let r = Rect::new(x, track.y + 3.0, ws[i], 28.0);
            let on = sel.as_ref().is_some_and(|s| (s.model == SkinModel::Slim) == (i == 1));
            let id = Id::new("sk-model").with(i);
            let resp = ui.interact(id, r);
            let t = ui.tween(id.with("on"), if on { 1.0 } else { 0.0 }, 0.14, Ease::EASE);
            let h = ui.hover_t(id.with("h"), resp.hovered && !on);
            ui.rect(r, &BoxStyle::solid(Color::white(0.30 * t + 0.08 * h)).radius(14.0));
            ui.text(r, o, &ts.color(Color::white(if sel.is_some() { 1.0 } else { 0.5 })));
            if resp.clicked
                && live
                && let Some(s) = &sel
            {
                acts.push(Act::Model(s.id.clone(), if i == 1 { SkinModel::Slim } else { SkinModel::Classic }));
            }
            x += ws[i];
        }

        // the player: drag to turn
        let area = Rect::new(card.x, card.y + 94.0, card.w, 330.0);
        let turn = ui.interact(Id::new("sk-turn"), area);
        let view = st.turn.update(ui, turn.held);
        let fig = st.figure(sel.as_ref().map(|s| s.id.as_str()), Some(view));
        let (fw, top) = (fig.w as f32 * PREVIEW_TEXEL, card.y + 94.0);
        ui.rect(Rect::new(cx - 54.0, top + 296.0, 108.0, 14.0), &BoxStyle::solid(Color::black(0.25)).radius(7.0));
        fig.draw(ui, (cx - fw * 0.5).round(), top, PREVIEW_TEXEL);

        // name (or the rename box), and the hint
        let name_r = Rect::new(card.x + 20.0, top + 342.0, card.w - 40.0, 24.0);
        if let Some(text) = st.rename.as_mut() {
            let field = Rect::new(card.x + 40.0, name_r.y - 5.0, card.w - 80.0, 34.0);
            ui.rect(field, &BoxStyle::solid(Color::black(0.25)).radius(12.0).border(1.0, Color::white(0.3)));
            let enter = ui.input.keys.contains(&Key::Enter);
            let esc = ui.input.keys.contains(&Key::Escape);
            let fid = Id::new("sk-rename");
            if ui.focus != Some(fid) && !st.confirm_delete {
                ui.focus = Some(fid);
            }
            widgets::text_field(ui, fid, field.pad(12.0, 0.0, 12.0, 0.0), text, "Name", &TextStyle::new(15.0, WHITE));
            if live && enter {
                acts.push(Act::CommitRename);
            } else if live && esc {
                acts.push(Act::CancelRename);
            }
        } else {
            let name = sel.as_ref().map_or("No skin yet", |s| s.name.as_str());
            ui.text(name_r, name, &TextStyle::new(17.0, WHITE).weight(500).align(Align::Center).ellipsis());
        }
        let hint = if sel.is_some() { "Drag to turn" } else { "Add one to see it here" };
        ui.text(Rect::new(card.x, top + 370.0, card.w, 18.0), hint, &TextStyle::new(13.0, Color::white(0.75)).align(Align::Center));

        // Rename / Delete
        if sel.is_some() {
            let by = card.bottom() - 22.0 - 34.0;
            let renaming = st.rename.is_some();
            let (l1, l2) = if renaming {
                ("Save", "Cancel")
            } else if st.confirm_delete {
                ("Keep it", "Delete it")
            } else {
                ("Rename", "Delete")
            };
            let (w1, w2) = (widgets::button_width(ui, l1, 18.0).max(86.0), widgets::button_width(ui, l2, 18.0).max(86.0));
            let x0 = cx - (w1 + w2 + 8.0) * 0.5;
            if widgets::button(ui, Id::new("sk-b1"), Rect::new(x0, by, w1, 34.0), l1, ButtonKind::Glass).clicked && live {
                acts.push(if renaming {
                    Act::CommitRename
                } else if st.confirm_delete {
                    Act::CancelDelete
                } else {
                    Act::StartRename
                });
            }
            let kind = if st.confirm_delete { ButtonKind::Danger } else { ButtonKind::Glass };
            if widgets::button(ui, Id::new("sk-b2"), Rect::new(x0 + w1 + 8.0, by, w2, 34.0), l2, kind).clicked && live {
                acts.push(if renaming {
                    Act::CancelRename
                } else if st.confirm_delete {
                    Act::ConfirmDelete
                } else {
                    Act::AskDelete
                });
            }
            if st.confirm_delete {
                let m = format!("Delete {}? It moves to the bin folder.", sel.as_ref().map_or("", |s| s.name.as_str()));
                ui.text(Rect::new(card.x + 20.0, by - 26.0, card.w - 40.0, 18.0), &m, &TextStyle::new(12.0, Color::white(0.8)).align(Align::Center).ellipsis());
            }
        }
    });

    // ---- grid
    let gx = 598.0;
    let gw = sz.x - 20.0 - gx;
    let cols = 5usize;
    let tw = ((gw - 12.0 * (cols as f32 - 1.0)) / cols as f32).floor();
    let bottom_card_y = sz.y - 20.0 - 76.0;
    let view = Rect::new(gx - 4.0, 138.0, gw + 8.0, bottom_card_y - 12.0 - 138.0);
    let rows = skins.len().div_ceil(cols);
    let content_h = if rows == 0 { 0.0 } else { 8.0 + rows as f32 * 140.0 - 12.0 + 8.0 };
    let xf = ui.rise(28.0, 0.25, 0.7, Ease::SPRING);
    ui.with_xf(xf, |ui| {
        if skins.is_empty() {
            let r = Rect::new(gx, 146.0, gw, 150.0);
            ui.rect(r, &style::glass(20.0));
            ui.text(Rect::new(r.x, r.y + 38.0, r.w, 24.0), "No skins in your library yet", &TextStyle::new(17.0, WHITE).weight(500).align(Align::Center));
            ui.text(
                Rect::new(r.x + 40.0, r.y + 72.0, r.w - 80.0, 40.0),
                "Drop a skin PNG onto this window, or copy a player's skin. Skins are 64 x 64 (or 64 x 32) pixels.",
                &TextStyle::new(13.0, Color::white(0.8)).align(Align::Center).wrap().line(19.0),
            );
            return;
        }
        widgets::scroll_view(ui, Id::new("sk-grid"), view, content_h, |ui, off| {
            for (i, s) in skins.iter().enumerate() {
                let (col, row) = (i % cols, i / cols);
                let r = Rect::new(gx + col as f32 * (tw + 12.0), 146.0 + row as f32 * 140.0 - off, tw, 128.0);
                if r.bottom() < view.y - 8.0 || r.y > view.bottom() + 8.0 {
                    continue;
                }
                let id = Id::new("sk-tile").with(i);
                let resp = ui.interact(id, r);
                let lift = ui.tween(id.with("lift"), if resp.hovered { -4.0 } else { 0.0 }, 0.2, Ease::SPRING);
                if resp.clicked && live {
                    acts.push(Act::Select(s.id.clone()));
                }
                ui.with_xf(Xf::offset(0.0, lift), |ui| {
                    ui.rect(r, &style::glass(20.0));
                    if sel.as_ref().is_some_and(|x| x.id == s.id) {
                        ui.rect(r.inset(-2.0), &BoxStyle::solid(Color::TRANSPARENT).radius(22.0).border(2.0, WHITE));
                    }
                    let head = st.figure(Some(&s.id), None);
                    ui.rect(Rect::new(r.x + (r.w - 48.0) * 0.5, r.y + 26.0 + 3.0, 48.0, 48.0), &BoxStyle::solid(Color::TRANSPARENT).radius(4.0).shadow(6.0, 14.0, Color::black(0.25)));
                    head.draw(ui, (r.x + (r.w - 48.0) * 0.5).round(), r.y + 29.0, 6.0);
                    ui.text(Rect::new(r.x + 8.0, r.y + 29.0 + 48.0 + 10.0, r.w - 16.0, 19.0), &s.name, &TextStyle::new(14.0, WHITE).weight(500).align(Align::Center).ellipsis());
                    if worn_id.as_deref() == Some(s.id.as_str()) {
                        let ts = TextStyle::new(10.0, WHITE).weight(600).align(Align::Center);
                        let bw = ui.measure("Worn", &ts).ceil() + 14.0;
                        let b = Rect::new(r.right() - 9.0 - bw, r.y + 9.0, bw, 16.0);
                        ui.rect(b, &BoxStyle::solid(Color::hex(0x3D99F6)).radius(8.0));
                        ui.text(b, "Worn", &ts);
                    }
                });
            }
        });
    });

    // ---- bottom card
    let bc = Rect::new(gx, bottom_card_y, gw, 76.0);
    let xf = ui.rise(28.0, 0.35, 0.7, Ease::SPRING);
    ui.with_xf(xf, |ui| {
        ui.rect(bc, &style::glass(22.0));
        let (label, is_worn) = match &sel {
            Some(s) => (if worn_id.as_deref() == Some(s.id.as_str()) { "Worn".to_string() } else { format!("Wear {}", s.name) }, worn_id.as_deref() == Some(s.id.as_str())),
            None => ("Wear".to_string(), false),
        };
        let bs = TextStyle::new(16.0, WHITE).weight(600);
        let bw = (ui.measure(&label, &bs).ceil() + 52.0).clamp(110.0, 240.0);
        let btn = Rect::new(bc.right() - 14.0 - bw, bc.y + 15.0, bw, 46.0);
        let tr = Rect::new(bc.x + 22.0, bc.y, btn.x - bc.x - 22.0 - 18.0, bc.h);
        if let Some(m) = &st.msg {
            let c = if m.error { Color::rgba(255, 205, 195, 1.0) } else { Color::white(0.95) };
            ui.text(tr, &m.text, &TextStyle::new(14.0, c).wrap().line(19.0));
        } else {
            ui.text(
                tr,
                "Wear marks a skin as yours in this library. It is not sent to your Minecraft account yet, so other players still see the skin you set there.",
                &TextStyle::new(13.0, Color::white(0.88)).wrap().line(18.0),
            );
        }
        if sel.is_none() || is_worn {
            ui.rect(btn, &style::glass(23.0).border(1.0, Color::white(0.26)));
            ui.text(btn, &label, &bs.align(Align::Center).color(Color::white(if sel.is_some() { 0.9 } else { 0.5 })));
        } else if widgets::primary_button(ui, Id::new("sk-wear"), btn, None, &label).clicked
            && live
            && let Some(s) = &sel
        {
            acts.push(Act::Wear(s.id.clone()));
        }
    });

    // ---- "Copy a player's skin"
    if st.copy.is_some() {
        copy_dialog(ui, st, &mut acts);
    }

    // ---- apply
    for a in acts {
        apply(l, ui, a);
    }
    shell::window_chrome(ui, tb);
    go
}

fn copy_dialog(ui: &mut Ui, st: &mut SkinsState, acts: &mut Vec<Act>) {
    let sz = ui.size();
    ui.layer();
    ui.rect(Rect::new(0.0, 0.0, sz.x, sz.y), &BoxStyle::solid(Color::black(0.38)));
    let card = Rect::new(0.0, 0.0, sz.x, sz.y).centered(470.0, 300.0);
    ui.rect(card, &style::glass(24.0).backdrop(1.7));
    if ui.input.pressed && !card.contains(ui.input.mouse) {
        acts.push(Act::CloseCopy);
    }
    let Some(dlg) = st.copy.as_mut() else { return };
    let loading = matches!(dlg.state, CopyState::Loading(_));
    ui.text(Rect::new(card.x + 26.0, card.y + 22.0, card.w - 52.0, 26.0), "Copy a player's skin", &TextStyle::new(19.0, WHITE).weight(600));
    ui.text(
        Rect::new(card.x + 26.0, card.y + 56.0, card.w - 52.0, 56.0),
        "Type a Minecraft name. Jello asks Mojang's public profile service for that player's skin and keeps a copy in your library.",
        &TextStyle::new(13.0, Color::white(0.85)).wrap().line(19.0),
    );
    let field = Rect::new(card.x + 26.0, card.y + 122.0, card.w - 52.0, 42.0);
    ui.rect(field, &BoxStyle::solid(Color::black(0.25)).radius(14.0).border(1.0, Color::white(0.3)));
    let fid = Id::new("sk-copy-name");
    let enter = ui.input.keys.contains(&Key::Enter);
    let esc = ui.input.keys.contains(&Key::Escape);
    if ui.focus.is_none() && !loading {
        ui.focus = Some(fid);
    }
    if !loading {
        let before = dlg.name.clone();
        widgets::text_field(ui, fid, field.pad(14.0, 0.0, 14.0, 0.0), &mut dlg.name, "Minecraft name", &TextStyle::new(15.0, WHITE));
        if dlg.name != before {
            dlg.name.retain(|c| c.is_ascii_alphanumeric() || c == '_');
            dlg.name.truncate(16);
            if matches!(dlg.state, CopyState::Failed(_)) {
                dlg.state = CopyState::Idle;
            }
        }
    } else {
        ui.text(field.pad(14.0, 0.0, 14.0, 0.0), &dlg.name, &TextStyle::new(15.0, Color::white(0.7)));
    }
    let info = Rect::new(card.x + 26.0, card.y + 172.0, card.w - 52.0, 40.0);
    match &dlg.state {
        CopyState::Loading(_) => {
            let dots = ".".repeat(1 + ((ui.time() * 3.0) as usize % 3));
            ui.text(info, &format!("Looking up {}{dots}", dlg.name), &TextStyle::new(13.0, Color::white(0.9)));
        }
        CopyState::Failed(m) => {
            ui.text(info, m, &TextStyle::new(13.0, Color::rgba(255, 205, 195, 1.0)).wrap().line(18.0));
        }
        CopyState::Idle => {
            ui.text(
                info,
                "Only the name you type is sent, to Mojang (api.minecraftservices.com, sessionserver.mojang.com, textures.minecraft.net).",
                &TextStyle::new(11.0, Color::white(0.6)).wrap().line(15.0),
            );
        }
    }
    let by = card.bottom() - 24.0 - 40.0;
    let cancel_w = 96.0;
    if widgets::button(ui, Id::new("sk-copy-cancel"), Rect::new(card.right() - 26.0 - 150.0 - 10.0 - cancel_w, by + 3.0, cancel_w, 34.0), "Cancel", ButtonKind::Glass).clicked {
        acts.push(Act::CloseCopy);
    }
    let ok = !loading && mojang::valid_name(&dlg.name);
    let go = Rect::new(card.right() - 26.0 - 150.0, by, 150.0, 40.0);
    if ok {
        if widgets::primary_button(ui, Id::new("sk-copy-go"), go, None, "Copy skin").clicked || enter {
            acts.push(Act::StartLookup);
        }
    } else {
        ui.rect(go, &style::glass(20.0).border(1.0, Color::white(0.2)));
        ui.text(go, if loading { "Looking up…" } else { "Copy skin" }, &TextStyle::new(15.0, Color::white(0.5)).weight(600).align(Align::Center));
    }
    if esc && !loading {
        acts.push(Act::CloseCopy);
    }
}

fn apply(l: &mut Launcher, ui: &mut Ui, a: Act) {
    let st = &mut l.skins;
    let result = |st: &mut SkinsState, r: jello_core::Result<()>, ok: String| match r {
        Ok(()) => st.say(ok, false),
        Err(e) => st.say(e.to_string(), true),
    };
    match a {
        Act::Select(id) => {
            if st.sel.as_deref() != Some(id.as_str()) {
                st.sel = Some(id);
                st.rename = None;
                st.confirm_delete = false;
            }
        }
        Act::Wear(id) => {
            let name = st.lib.as_ref().and_then(|l| l.get(&id)).map(|s| s.name.clone()).unwrap_or_default();
            if let Some(lib) = st.lib.as_mut() {
                let r = lib.select(&id);
                result(st, r, format!("{name} is now your worn skin here."));
            }
        }
        Act::Model(id, m) => {
            if let Some(lib) = st.lib.as_mut() {
                let r = lib.set_model(&id, m);
                if let Err(e) = r {
                    st.say(e.to_string(), true);
                }
            }
        }
        Act::StartRename => {
            st.rename = st.sel.as_ref().and_then(|id| st.lib.as_ref().and_then(|l| l.get(id))).map(|s| s.name.clone());
            st.confirm_delete = false;
            ui.focus = None;
        }
        Act::CommitRename => {
            if let (Some(name), Some(id)) = (st.rename.take(), st.sel.clone()) {
                ui.focus = None;
                if let Some(lib) = st.lib.as_mut() {
                    let r = lib.rename(&id, &name);
                    if let Err(e) = r {
                        st.rename = Some(name);
                        st.say(e.to_string(), true);
                    }
                }
            }
        }
        Act::CancelRename => {
            st.rename = None;
            ui.focus = None;
        }
        Act::AskDelete => st.confirm_delete = true,
        Act::CancelDelete => st.confirm_delete = false,
        Act::ConfirmDelete => {
            st.confirm_delete = false;
            if let (Some(id), Some(lib)) = (st.sel.clone(), st.lib.as_mut()) {
                let name = lib.get(&id).map(|s| s.name.clone()).unwrap_or_default();
                let r = lib.delete(&id);
                st.pixels.remove(&id);
                st.figs.retain(|k, _| k.0 != id);
                st.sel = None;
                result(st, r, format!("Deleted {name}. The file is in the bin folder."));
            }
        }
        Act::AddHelp => st.say("Drop a skin PNG file onto this window to add it.", false),
        Act::OpenCopy => {
            st.copy = Some(CopyDialog { name: String::new(), state: CopyState::Idle });
            ui.focus = None;
        }
        Act::CloseCopy => {
            // a lookup that is running finishes unseen
            st.copy = None;
            ui.focus = None;
        }
        Act::StartLookup => {
            let name = st.copy.as_ref().map(|c| c.name.clone()).unwrap_or_default();
            if mojang::valid_name(&name) {
                // the user pressed "Copy skin": this is the only place a lookup starts from the UI
                let rx = l.lookup_skin(name);
                if let Some(c) = l.skins.copy.as_mut() {
                    c.state = CopyState::Loading(rx);
                }
            }
        }
    }
}
