//! Skins: the library in `jello_core::SkinLibrary`, a preview you can turn, and "Copy a player's skin".
//!
//! With a Microsoft account signed in, the worn skin is the one the Minecraft account wears (`account_skin`): it is
//! read when the screen opens and when the account changes, matched to the library by its pixels (or added to it),
//! and "Wear" uploads a skin to the account. It counts as worn only once Mojang has it; a failure is shown and the
//! old one stays. Without an account (or playing offline), Wear marks a skin in the library only.
use crate::account_skin::{self, Profile};
use crate::launcher::{Launcher, Screen};
use crate::mojang;
use crate::shell::{self, Wall};
use crate::skin_view::{SkinPixels, Turn};
use jello_core::{t, Paths, Skin, SkinLibrary, SkinModel};
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets::{self, ButtonKind};
use jello_ui::{Align, Color, Ease, Id, Key, PlayerModel, Rect, TextStyle, Ui, Xf};
use std::collections::HashMap;
use std::path::Path;
use std::sync::mpsc;

const WHITE: Color = Color::WHITE;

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

type Answer = mpsc::Receiver<Result<Profile, String>>;

/// The signed-in Microsoft account's side of things.
#[derive(Default)]
struct Link {
    /// The account (its UUID) this is about; `None`: no Microsoft account, or playing offline.
    uuid: Option<String>,
    /// Read the account's skin at the next frame.
    stale: bool,
    reading: Option<Answer>,
    /// Wearing this library skin: the upload is running.
    wearing: Option<(String, Answer)>,
    /// What the account wears: a library skin with its arms, or `None` for a default skin. Unknown until read.
    worn: Option<Option<(String, SkinModel)>>,
}

pub struct SkinsState {
    lib: Option<SkinLibrary>,
    opened: bool,
    pixels: HashMap<String, Option<SkinPixels>>,
    placeholder: SkinPixels,
    /// The skin shown in the preview (not always the worn one).
    sel: Option<String>,
    turn: Turn,
    rename: Option<String>,
    confirm_delete: bool,
    msg: Option<Msg>,
    copy: Option<CopyDialog>,
    link: Link,
}

impl SkinsState {
    pub fn new() -> SkinsState {
        SkinsState {
            lib: None,
            opened: false,
            pixels: HashMap::new(),
            placeholder: SkinPixels::placeholder(),
            sel: None,
            turn: Turn::default(),
            rename: None,
            confirm_delete: false,
            msg: None,
            copy: None,
            link: Link::default(),
        }
    }

    /// The screen opened: read the account's skin again (it may have been changed elsewhere).
    pub fn reread(&mut self) {
        // a read already on its way is new enough
        if self.link.reading.is_none() {
            self.link.stale = true;
        }
    }

    /// The library skin the account wears: the one with the same pixels, else the account's skin added to it.
    fn take_profile(&mut self, p: Profile) {
        let Some(w) = p.skin else {
            self.link.worn = Some(None);
            return;
        };
        let model = if w.slim { SkinModel::Slim } else { SkinModel::Classic };
        let Some(lib) = self.lib.as_mut() else { return };
        let found = lib.list().iter().find(|s| std::fs::read(lib.png_path(&s.id)).is_ok_and(|png| account_skin::same_pixels(&png, &w.png))).map(|s| s.id.clone());
        let id = match found {
            Some(id) => id,
            None => match lib.import_bytes(&w.png, &p.name, model) {
                Ok(s) => s.id.clone(),
                Err(e) => {
                    self.say(t!("skins.msg.account_not_added", error = e.to_string()), true);
                    return;
                }
            },
        };
        let _ = lib.select(&id);
        if self.sel.is_none() {
            self.sel = Some(id.clone());
        }
        self.link.worn = Some(Some((id, model)));
    }

    /// The worn skin's id: the account's when signed in with Microsoft, else the library's own mark.
    fn worn_id(&self) -> Option<String> {
        let lib = self.lib.as_ref()?;
        if self.link.uuid.is_none() {
            return lib.selected().map(|s| s.id.clone());
        }
        // a skin whose arms were changed here since is not what the account wears
        match &self.link.worn {
            Some(Some((id, m))) => lib.get(id).filter(|s| s.model == *m).map(|s| s.id.clone()),
            _ => None,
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
            Err(e) => self.say(t!("skins.msg.open_failed", error = e.to_string()), true),
        }
    }

    pub fn list(&self) -> Vec<Skin> {
        self.lib.as_ref().map(|l| l.list().to_vec()).unwrap_or_default()
    }

    /// The skin being worn, as the Skins screen marks it (the Wardrobe preview wears it too).
    pub fn worn(&self) -> Option<Skin> {
        let lib = self.lib.as_ref()?;
        // until the account answers (or if it can't), the skin it wore when it last did
        let id = if self.link.uuid.is_some() && self.link.worn.is_none() { lib.selected().map(|s| s.id.clone()) } else { self.worn_id() };
        lib.get(&id?).cloned()
    }

    fn say(&mut self, text: impl Into<String>, error: bool) {
        let mut text: String = text.into();
        if let Some(c) = text.chars().next().filter(|c| c.is_lowercase()) {
            text.replace_range(..c.len_utf8(), &c.to_uppercase().to_string());
        }
        self.msg = Some(Msg { text, error, since: None });
    }

    /// The 3D model for a skin (or the stand-in when `id` is `None` or unreadable) at the given angle.
    pub fn model(&mut self, id: Option<&str>, yaw: f32, pitch: f32, sway: f32) -> PlayerModel {
        let (key_id, slim) = match id.and_then(|i| self.lib.as_ref().and_then(|l| l.get(i))) {
            Some(s) => (s.id.clone(), s.model == SkinModel::Slim),
            None => (String::new(), false),
        };
        if !key_id.is_empty() && !self.pixels.contains_key(&key_id) {
            let loaded = self.lib.as_ref().and_then(|l| SkinPixels::load(&l.png_path(&key_id)));
            self.pixels.insert(key_id.clone(), loaded);
        }
        let px = self.pixels.get(&key_id).and_then(|p| p.as_ref()).unwrap_or(&self.placeholder);
        px.model(slim, yaw, pitch, sway)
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
                self.say(t!("skins.msg.added", name = name), false);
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
                self.say(t!("skins.msg.copied", name = name), false);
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
                Err(_) => Some(Err(t!("skins.copy.stopped").to_string())),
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

/// Keep up with the signed-in account: read its skin when the screen (Skins or Wardrobe) opens or the account
/// changes, and take the answers of reads and uploads.
pub fn sync(l: &mut Launcher, ui: &mut Ui) {
    let account = if l.dev_offline.is_some() { None } else { l.accounts.as_ref().and_then(|a| a.selected()).cloned() };
    let uuid = account.as_ref().map(|a| a.uuid.clone());
    if uuid != l.skins.link.uuid {
        // answers still on their way are for the other account
        l.skins.link = Link { uuid, stale: true, ..Link::default() };
    }
    // a snapshot reads only from a local stand-in
    let can = !l.snapshot || account_skin::local_api().is_some();
    if let Some(a) = account.filter(|_| can && l.skins.link.stale && l.skins.link.reading.is_none() && l.skins.link.wearing.is_none()) {
        l.skins.link.stale = false;
        let (secrets, snapshot) = (l.secrets.clone(), l.snapshot);
        l.skins.link.reading = Some(l.backend.fetch(async move {
            let token = account_skin::token(&a, secrets, snapshot).await?;
            account_skin::fetch(&token).await
        }));
    }
    let st = &mut l.skins;
    if let Some(rx) = &st.link.reading {
        match rx.try_recv() {
            Ok(r) => {
                st.link.reading = None;
                match r {
                    Ok(p) => st.take_profile(p),
                    Err(e) => st.say(e, true),
                }
            }
            Err(mpsc::TryRecvError::Disconnected) => st.link.reading = None,
            Err(mpsc::TryRecvError::Empty) => ui.request_frame_in(0.25),
        }
    }
    if let Some((id, rx)) = &st.link.wearing {
        match rx.try_recv() {
            Ok(r) => {
                let name = st.lib.as_ref().and_then(|l| l.get(id)).map(|s| s.name.clone()).unwrap_or_default();
                st.link.wearing = None;
                match r {
                    Ok(p) => {
                        st.take_profile(p);
                        st.say(t!("skins.msg.on_account", name = name), false);
                    }
                    Err(e) => st.say(t!("skins.msg.not_put_on", name = name, error = e), true),
                }
            }
            Err(mpsc::TryRecvError::Disconnected) => st.link.wearing = None,
            Err(mpsc::TryRecvError::Empty) => ui.request_frame_in(0.25),
        }
    }
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    l.skins.ensure(&l.paths);
    l.skins.poll_lookup();
    sync(l, ui);
    if matches!(l.skins.copy.as_ref().map(|c| &c.state), Some(CopyState::Loading(_))) {
        ui.request_frame_in(0.25);
    }

    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Flat);
    let mut go = l.sidebar(ui, Some(2), false, true);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);
    shell::page_title(ui, t!("skins.title"), t!("skins.subtitle"));

    let skins = l.skins.list();
    let st = &mut l.skins;
    if st.sel.as_ref().is_none_or(|id| !skins.iter().any(|s| &s.id == id)) {
        st.sel = st.worn_id().or_else(|| skins.first().map(|s| s.id.clone()));
        st.rename = None;
        st.confirm_delete = false;
    }
    let worn_id = st.worn_id();
    let wearing = st.link.wearing.as_ref().map(|(id, _)| id.clone());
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
        let (a, b) = (t!("skins.add_file"), t!("skins.copy.title"));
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
        let opts = [t!("skins.arms.classic"), t!("skins.arms.slim")];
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
        let (yaw, pitch) = st.turn.update(ui, turn.held);
        let model = st.model(sel.as_ref().map(|s| s.id.as_str()), yaw, pitch, ui.time());
        let top = card.y + 94.0;
        ui.rect(Rect::new(cx - 46.0, top + 302.0, 92.0, 8.0), &BoxStyle::solid(Color::black(0.18)).radius(4.0).shadow(0.0, 18.0, Color::black(0.4)));
        ui.player(Id::new("sk-player"), Rect::new(cx - 140.0, top - 6.0, 280.0, 330.0), &model);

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
            widgets::text_field(ui, fid, field.pad(12.0, 0.0, 12.0, 0.0), text, t!("skins.name"), &TextStyle::new(15.0, WHITE));
            if live && enter {
                acts.push(Act::CommitRename);
            } else if live && esc {
                acts.push(Act::CancelRename);
            }
        } else {
            let name = sel.as_ref().map_or(t!("skins.none"), |s| s.name.as_str());
            ui.text(name_r, name, &TextStyle::new(17.0, WHITE).weight(500).align(Align::Center).ellipsis());
        }
        let hint = if sel.is_some() { t!("wardrobe.drag") } else { t!("skins.add_hint") };
        ui.text(Rect::new(card.x, top + 370.0, card.w, 18.0), hint, &TextStyle::new(13.0, Color::white(0.75)).align(Align::Center));

        // Rename / Delete
        if sel.is_some() {
            let by = card.bottom() - 22.0 - 34.0;
            let renaming = st.rename.is_some();
            let (l1, l2) = if renaming {
                (t!("common.save"), t!("common.cancel"))
            } else if st.confirm_delete {
                (t!("skins.delete.keep"), t!("skins.delete.confirm"))
            } else {
                (t!("skins.rename"), t!("profiles.delete"))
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
                let m = t!("skins.delete.ask", name = sel.as_ref().map_or("", |s| s.name.as_str()));
                let ms = TextStyle::new(12.0, Color::white(0.8)).align(Align::Center);
                // a longer sentence takes a second line above the buttons
                if ui.measure(&m, &ms) > card.w - 40.0 {
                    ui.text(Rect::new(card.x + 20.0, by - 44.0, card.w - 40.0, 36.0), &m, &ms.line(17.0).lines(2).top());
                } else {
                    ui.text(Rect::new(card.x + 20.0, by - 26.0, card.w - 40.0, 18.0), &m, &ms);
                }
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
            ui.text(Rect::new(r.x, r.y + 38.0, r.w, 24.0), t!("skins.empty.title"), &TextStyle::new(17.0, WHITE).weight(500).align(Align::Center));
            ui.text(
                Rect::new(r.x + 40.0, r.y + 72.0, r.w - 80.0, 40.0),
                t!("skins.empty.text"),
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
                    let thumb = st.model(Some(&s.id), crate::skin_view::REST_YAW, crate::skin_view::REST_PITCH, 0.0);
                    ui.player(id.with("player"), Rect::new(r.x + (r.w - 70.0) * 0.5, r.y + 6.0, 70.0, 92.0), &thumb);
                    ui.text(Rect::new(r.x + 8.0, r.y + 100.0, r.w - 16.0, 19.0), &s.name, &TextStyle::new(14.0, WHITE).weight(500).align(Align::Center).ellipsis());
                    if worn_id.as_deref() == Some(s.id.as_str()) {
                        let ts = TextStyle::new(10.0, WHITE).weight(600).align(Align::Center);
                        let bw = ui.measure(t!("skins.worn"), &ts).ceil() + 14.0;
                        let b = Rect::new(r.right() - 9.0 - bw, r.y + 9.0, bw, 16.0);
                        ui.rect(b, &BoxStyle::solid(Color::hex(0x3D99F6)).radius(8.0));
                        ui.text(b, t!("skins.worn"), &ts);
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
            Some(_) if wearing.is_some() => (t!("skins.wearing").to_string(), true),
            Some(s) => (if worn_id.as_deref() == Some(s.id.as_str()) { t!("skins.worn").to_string() } else { t!("skins.wear_name", name = s.name) }, worn_id.as_deref() == Some(s.id.as_str())),
            None => (t!("skins.wear").to_string(), false),
        };
        let bs = TextStyle::new(16.0, WHITE).weight(600);
        let bw = (ui.measure(&label, &bs).ceil() + 52.0).clamp(110.0, 240.0);
        let btn = Rect::new(bc.right() - 14.0 - bw, bc.y + 15.0, bw, 46.0);
        let tr = Rect::new(bc.x + 22.0, bc.y, btn.x - bc.x - 22.0 - 18.0, bc.h);
        if let Some(m) = &st.msg {
            let c = if m.error { Color::rgba(255, 205, 195, 1.0) } else { Color::white(0.95) };
            ui.text(tr, &m.text, &TextStyle::new(14.0, c).wrap().line(19.0));
        } else {
            let text = if st.link.uuid.is_none() {
                t!("skins.note.signed_out")
            } else if wearing.is_some() {
                t!("skins.note.putting_on")
            } else {
                match &st.link.worn {
                    None if st.link.reading.is_some() => t!("skins.note.checking"),
                    Some(None) => t!("skins.note.default"),
                    _ => t!("skins.note.how"),
                }
            };
            ui.text(tr, text, &TextStyle::new(13.0, Color::white(0.88)).wrap().line(18.0));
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
    let Some(dlg) = st.copy.as_mut() else { return };
    let loading = matches!(dlg.state, CopyState::Loading(_));
    // the card grows when a language needs more lines than English (two for the text, two under the field)
    let text_st = TextStyle::new(13.0, Color::white(0.85)).wrap().line(19.0);
    let tw = 470.0 - 52.0;
    let extra_text = (ui.text_height(t!("skins.copy.text"), &text_st, tw).1 - 38.0).max(0.0);
    let info_st = match &dlg.state {
        CopyState::Failed(_) => TextStyle::new(13.0, Color::rgba(255, 205, 195, 1.0)).wrap().line(18.0),
        _ => TextStyle::new(11.0, Color::white(0.6)).wrap().line(15.0),
    };
    let info_text = match &dlg.state {
        CopyState::Failed(m) => m.clone(),
        _ => t!("skins.copy.privacy").to_string(),
    };
    let extra_info = (ui.text_height(&info_text, &info_st, tw).1 - 40.0).max(0.0);
    let card = Rect::new(0.0, 0.0, sz.x, sz.y).centered(470.0, 300.0 + extra_text + extra_info);
    ui.rect(card, &style::glass(24.0).backdrop(1.7));
    if ui.input.pressed && !card.contains(ui.input.mouse) {
        acts.push(Act::CloseCopy);
    }
    ui.text(Rect::new(card.x + 26.0, card.y + 22.0, card.w - 52.0, 26.0), t!("skins.copy.title"), &TextStyle::new(19.0, WHITE).weight(600));
    ui.text(Rect::new(card.x + 26.0, card.y + 56.0, tw, 56.0 + extra_text), t!("skins.copy.text"), &text_st);
    let field = Rect::new(card.x + 26.0, card.y + 122.0 + extra_text, card.w - 52.0, 42.0);
    ui.rect(field, &BoxStyle::solid(Color::black(0.25)).radius(14.0).border(1.0, Color::white(0.3)));
    let fid = Id::new("sk-copy-name");
    let enter = ui.input.keys.contains(&Key::Enter);
    let esc = ui.input.keys.contains(&Key::Escape);
    if ui.focus.is_none() && !loading {
        ui.focus = Some(fid);
    }
    if !loading {
        let before = dlg.name.clone();
        widgets::text_field(ui, fid, field.pad(14.0, 0.0, 14.0, 0.0), &mut dlg.name, t!("skins.copy.placeholder"), &TextStyle::new(15.0, WHITE));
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
    let info = Rect::new(card.x + 26.0, field.bottom() + 8.0, tw, 40.0 + extra_info);
    match &dlg.state {
        CopyState::Loading(_) => {
            let dots = ".".repeat(1 + ((ui.time() * 3.0) as usize % 3));
            ui.text(info, &format!("{}{dots}", t!("skins.copy.looking_up", name = dlg.name)), &TextStyle::new(13.0, Color::white(0.9)));
        }
        _ => {
            ui.text(info, &info_text, &info_st);
        }
    }
    // the buttons size to their words
    let by = card.bottom() - 24.0 - 40.0;
    let cancel = t!("common.cancel");
    let cancel_w = widgets::button_width(ui, cancel, 16.0).max(96.0);
    let go_label = if loading { t!("skins.copy.busy") } else { t!("skins.copy.go") };
    let go_st = TextStyle::new(15.0, Color::white(0.5)).weight(600).align(Align::Center);
    let go_w = [t!("skins.copy.go"), t!("skins.copy.busy")].map(|w| ui.measure(w, &go_st).ceil() + 40.0).into_iter().fold(150.0, f32::max);
    if widgets::button(ui, Id::new("sk-copy-cancel"), Rect::new(card.right() - 26.0 - go_w - 10.0 - cancel_w, by + 3.0, cancel_w, 34.0), cancel, ButtonKind::Glass).clicked {
        acts.push(Act::CloseCopy);
    }
    let ok = !loading && mojang::valid_name(&dlg.name);
    let go = Rect::new(card.right() - 26.0 - go_w, by, go_w, 40.0);
    if ok {
        if widgets::primary_button(ui, Id::new("sk-copy-go"), go, None, t!("skins.copy.go")).clicked || enter {
            acts.push(Act::StartLookup);
        }
    } else {
        ui.rect(go, &style::glass(20.0).border(1.0, Color::white(0.2)));
        ui.text(go, go_label, &go_st);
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
            let Some(skin) = st.lib.as_ref().and_then(|l| l.get(&id)).cloned() else { return };
            let account = if l.dev_offline.is_some() { None } else { l.accounts.as_ref().and_then(|a| a.selected()).cloned() };
            match account {
                // on the account: worn once Mojang has it
                Some(a) if st.link.wearing.is_none() && (!l.snapshot || account_skin::local_api().is_some()) => {
                    let png = match st.lib.as_ref().map(|lib| std::fs::read(lib.png_path(&id))) {
                        Some(Ok(png)) => png,
                        _ => return st.say(t!("skins.msg.unreadable", name = skin.name), true),
                    };
                    let (secrets, snapshot, slim) = (l.secrets.clone(), l.snapshot, skin.model == SkinModel::Slim);
                    st.msg = None;
                    let rx = l.backend.fetch(async move {
                        let token = account_skin::token(&a, secrets, snapshot).await?;
                        account_skin::upload(&token, &png, slim).await
                    });
                    l.skins.link.wearing = Some((id, rx));
                }
                Some(_) => {}
                None => {
                    if let Some(lib) = st.lib.as_mut() {
                        let r = lib.select(&id);
                        result(st, r, t!("skins.msg.worn_here", name = skin.name));
                    }
                }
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
                st.sel = None;
                result(st, r, t!("skins.msg.deleted", name = name));
            }
        }
        Act::AddHelp => st.say(t!("skins.msg.drop_help"), false),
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

#[cfg(test)]
mod tests {
    use super::*;

    fn png(c: [u8; 4]) -> Vec<u8> {
        let mut out = Vec::new();
        image::RgbaImage::from_pixel(64, 64, image::Rgba(c)).write_to(&mut std::io::Cursor::new(&mut out), image::ImageFormat::Png).unwrap();
        out
    }

    #[test]
    fn the_wardrobe_wears_the_accounts_skin() {
        let d = std::env::temp_dir().join(format!("jello-skins-test-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&d);
        let mut st = SkinsState::new();
        st.ensure(&Paths::new(&d));
        let lib = st.lib.as_mut().unwrap();
        let mine = lib.import_bytes(&png([1, 2, 3, 255]), "Mine", SkinModel::Classic).unwrap().id.clone();
        lib.select(&mine).unwrap();
        // no Microsoft account: the library's own mark
        assert_eq!(st.worn().map(|s| s.id), Some(mine.clone()));
        // signed in: until Mojang answers, the skin the account wore last time
        st.link = Link { uuid: Some("abc".into()), ..Link::default() };
        assert_eq!(st.worn().map(|s| s.id), Some(mine.clone()));
        // then the account's own skin, added to the library
        st.take_profile(Profile { name: "Nova_K".into(), skin: Some(account_skin::Worn { png: png([9, 9, 9, 255]), slim: true }) });
        let worn = st.worn().unwrap();
        assert!(worn.id != mine && worn.model == SkinModel::Slim);
        // a default skin (nothing uploaded): the stand-in
        st.take_profile(Profile { name: "Nova_K".into(), skin: None });
        assert!(st.worn().is_none());
        let _ = std::fs::remove_dir_all(&d);
    }
}
