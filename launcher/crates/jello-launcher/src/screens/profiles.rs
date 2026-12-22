//! Profiles: the editor from `mock/Profiles.dc.html`. "New profile" is a draft that is created with
//! the button; for an existing profile every change is saved straight away through `ProfileStore`.
//! The profile list itself is the sidebar (click to select, pencil to edit, "+ New profile").
use crate::launcher::{Launcher, Screen};
use crate::shell::{self, Wall};
use crate::version_words as words;
use jello_core::i18n::fmt;
use jello_core::profile::snap_memory;
use jello_core::{Client, Graphics, MEMORY_MAX_MB, MEMORY_MIN_MB, MEMORY_SUGGEST_MAX_MB, MEMORY_SUGGEST_MIN_MB, PALETTE, Profile, Sharing, t};
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets;
use jello_ui::{Align, Color, Ease, Id, Key, Rect, TextStyle, Ui, Xf, vec2};

const WHITE: Color = Color::WHITE;
const GAP: f32 = 16.0;
const CARD_W: f32 = 640.0;
const NAME_MAX: usize = 32;
/// Extra height of the opened "Advanced" part: gap, Java row, gap, window row.
const ADV_EXTRA: f32 = GAP + 36.0 + GAP + 36.0;

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
enum Mode {
    /// The selected profile; changes save as they are made.
    Edit,
    /// A draft; "Create profile" makes it.
    New,
}

/// The values on the form, as text and choices (not yet a `Profile`).
#[derive(Clone)]
struct Form {
    name: String,
    colour: usize,
    client: Client,
    mods: Sharing,
    packs: Sharing,
    /// `None` follows Settings > Game.
    memory: Option<u32>,
    java: String,
    width: String,
    height: String,
    /// `None` follows Jello Settings in the game.
    graphics: Option<Graphics>,
    /// Edit: the profile's, and picking another goes through `Launcher::pick_version` (the move sheet asks first when
    /// the profile has worlds), never through saving this form. New: the version the profile is created on.
    version: String,
}

impl Form {
    fn blank(colour: usize) -> Form {
        Form { name: String::new(), colour: colour % PALETTE.len(), client: Client::Jello, mods: Sharing::Shared, packs: Sharing::Shared, memory: None, java: String::new(), width: String::new(), height: String::new(), graphics: None, version: jello_core::versions::newest() }
    }

    fn from_profile(p: &Profile) -> Form {
        let [w, h] = p.window_size.map_or([String::new(), String::new()], |[w, h]| [w.to_string(), h.to_string()]);
        Form {
            name: p.name.clone(),
            colour: PALETTE.iter().position(|c| *c == p.colour).unwrap_or(0),
            client: p.client,
            mods: p.mods,
            packs: p.packs,
            memory: p.memory_mb,
            java: p.java_args.clone().unwrap_or_default(),
            width: w,
            height: h,
            graphics: p.graphics,
            version: p.version.clone(),
        }
    }

    /// Write the form into a profile (the store brings every field into range afterwards).
    fn apply(&self, p: &mut Profile) {
        p.name = self.name.clone();
        p.colour = PALETTE[self.colour].to_string();
        p.client = self.client;
        p.mods = self.mods;
        p.packs = self.packs;
        p.memory_mb = self.memory;
        p.graphics = self.graphics;
        p.java_args = Some(self.java.clone());
        p.window_size = match (self.width.parse::<u32>(), self.height.parse::<u32>()) {
            (Ok(w), Ok(h)) => Some([w, h]),
            _ => None,
        };
    }

    fn has_advanced(&self) -> bool {
        !self.java.trim().is_empty() || !self.width.is_empty() || !self.height.is_empty()
    }
}

pub struct ProfilesState {
    mode: Mode,
    form: Form,
    /// Edit mode: id of the profile the form was loaded from (`None`: load again).
    loaded: Option<String>,
    advanced: bool,
    dragging: bool,
    confirm_delete: bool,
    error: Option<String>,
    /// The Minecraft version menu under its pill (board V5).
    versions_open: bool,
}

impl ProfilesState {
    pub fn new() -> Self {
        ProfilesState { mode: Mode::Edit, form: Form::blank(0), loaded: None, advanced: false, dragging: false, confirm_delete: false, error: None, versions_open: false }
    }

    /// "+ New profile": an empty draft; the colour follows the palette like `ProfileStore::create`.
    pub fn open_new(&mut self, existing: usize) {
        *self = ProfilesState { mode: Mode::New, form: Form::blank(existing), ..ProfilesState::new() };
    }

    /// Edit whichever profile is selected.
    pub fn open_edit(&mut self) {
        *self = ProfilesState::new();
    }
}

enum Act {
    None,
    Cancel,
    Create,
    Duplicate,
    AskDelete,
    /// A version from the menu.
    Version(String),
}

fn gb(mb: u32) -> String {
    fmt::gb(mb as f64 / 1024.0)
}

fn digits(s: &mut String) {
    s.retain(|c| c.is_ascii_digit());
    s.truncate(5);
}

fn hex(c: &str) -> Color {
    Color::hex(u32::from_str_radix(c.trim_start_matches('#'), 16).unwrap_or(0x5aa9ff))
}

/// A text box in the mock's input look (dark glass, 12 px corners).
fn input(ui: &mut Ui, id: Id, r: Rect, text: &mut String, placeholder: &str) -> bool {
    let focused = ui.focus == Some(id);
    ui.rect(r, &BoxStyle::solid(Color::black(0.18)).radius(r.h * 0.3).border(1.0, Color::white(if focused { 0.6 } else { 0.3 })));
    widgets::text_field(ui, id, r.pad(14.0, 0.0, 14.0, 0.0), text, placeholder, &TextStyle::new(15.0, WHITE))
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum Look {
    Glass,
    Primary,
    Danger,
}

/// The editor's 40 px pill buttons (15 px text; `widgets::button` is the 13 px chip).
fn pill(ui: &mut Ui, id: Id, at: (f32, f32), label: &str, look: Look, enabled: bool) -> (Rect, bool) {
    let w = ui.measure(label, &TextStyle::new(15.0, WHITE).weight(if look == Look::Primary { 600 } else { 400 })).ceil() + if look == Look::Primary { 44.0 } else { 40.0 };
    let r = Rect::new(at.0 - w, at.1, w, 40.0);
    let resp = if enabled { ui.interact(id, r) } else { Default::default() };
    let h = ui.hover_t(id, resp.hovered);
    let k = if enabled { 1.0 } else { 0.45 };
    let base = match look {
        Look::Glass => BoxStyle::solid(Color::white(0.12)).radius(20.0).border(1.0, Color::white(0.3)),
        Look::Primary => {
            let mut st = style::primary(20.0);
            st.shadow = Color::TRANSPARENT;
            st
        }
        Look::Danger => BoxStyle::solid(Color::rgba(255, 95, 87, 0.32)).radius(20.0).border(1.0, Color::rgba(255, 140, 130, 0.55)),
    };
    ui.rect(r, &base.mul_alpha(k));
    if h > 0.001 {
        ui.rect(r, &BoxStyle::solid(Color::white(0.10 * h)).radius(20.0));
    }
    let weight = if look == Look::Primary { 600 } else { 400 };
    ui.text(r, label, &TextStyle::new(15.0, WHITE.mul_alpha(k)).weight(weight).align(Align::Center));
    (r, resp.clicked)
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    let sz = ui.size();
    // The delete dialog blocks everything under it: draw the rest with the pointer "outside".
    let modal = l.profiles_ui.confirm_delete;
    let pointer_inside = ui.input.mouse_inside;
    if modal {
        ui.input.mouse_inside = false;
        ui.focus = None;
    }

    // keep the form in step with the selected profile
    {
        let sel = l.profiles.selected();
        let st = &mut l.profiles_ui;
        if st.mode == Mode::Edit && st.loaded.as_deref() != Some(sel.id.as_str()) {
            st.form = Form::from_profile(sel);
            st.loaded = Some(sel.id.clone());
            st.advanced = st.form.has_advanced();
            st.error = None;
            st.versions_open = false;
        }
        // a switch (the move sheet's) changes the version under the form
        if st.mode == Mode::Edit {
            st.form.version = sel.version.clone();
        }
    }

    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Shade(0.45));
    let mut go = l.sidebar(ui, Some(0), false, true);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);

    let profile_count = l.profiles.list().len();
    let settings_mb = l.settings.game.memory_mb;
    let (win_w, win_h) = (l.settings.game.window_width, l.settings.game.window_height);
    let st = &mut l.profiles_ui;
    let is_new = st.mode == Mode::New;

    // card geometry: the mock's 640 px card at (380, 96); the form scrolls when the window is short
    let adv_t = ui.tween(Id::new("pf-adv"), if st.advanced { 1.0 } else { 0.0 }, 0.2, Ease::EASE);
    let content_h = [30.0, 62.0, 22.0, 33.0, 33.0, 33.0, 34.0, 33.0, 53.0, 18.0].iter().sum::<f32>() + GAP * 9.0 + ADV_EXTRA * adv_t;
    let foot_gap = GAP + 6.0;
    let want = 28.0 + content_h + foot_gap + 40.0 + 28.0;
    let avail = (sz.y - 96.0 - 20.0).max(300.0);
    let card = Rect::new(380.0f32.min(sz.x - CARD_W - 20.0).max(262.0), 96.0, CARD_W, want.min(avail));
    let (ix, iw) = (card.x + 32.0, card.w - 64.0);
    let foot_y = card.bottom() - 28.0 - 40.0;
    let form_area = Rect::new(ix, card.y + 28.0, iw + 20.0, (foot_y - 12.0 - card.y - 28.0).max(60.0));

    let mut changed = false;
    let mut act = Act::None;
    let mut version_pill = None;
    let pop = ui.pop(Rect::new(card.x, 96.0, CARD_W, 540.0).center(), 0.0, 0.55);
    ui.with_xf(pop, |ui| {
        ui.rect(card, &style::glass(28.0).shadow(24.0, 70.0, Color::rgba(0, 10, 25, 0.45)));

        let f = &mut st.form;
        widgets::scroll_view(ui, Id::new("pf-scroll"), form_area, content_h, |ui, off| {
            let mut y = form_area.y - off;
            let mut take = |h: f32| {
                let r = y;
                y += h + GAP;
                r
            };
            let y0 = take(30.0);
            ui.text(Rect::new(ix, y0, iw, 30.0), if is_new { t!("profiles.title.new") } else { t!("profiles.title.edit") }, &TextStyle::new(24.0, WHITE).weight(600));

            let y1 = take(62.0);
            ui.text(Rect::new(ix, y1, iw, 16.0), t!("profiles.name"), &TextStyle::new(13.0, Color::white(0.75)));
            let name_r = Rect::new(ix, y1 + 22.0, iw, 40.0);
            if input(ui, Id::new("pf-name"), name_r, &mut f.name, "Bedwars") {
                f.name = f.name.chars().take(NAME_MAX).collect();
                changed = true;
            }

            let y2 = take(22.0);
            ui.text(Rect::new(ix, y2, 200.0, 22.0), t!("profiles.colour"), &TextStyle::new(15.0, WHITE));
            let dots_x = ix + iw - (6.0 * 22.0 + 5.0 * 10.0);
            for (i, c) in PALETTE.iter().enumerate() {
                let r = Rect::new(dots_x + i as f32 * 32.0, y2, 22.0, 22.0);
                let id = Id::new("pf-dot").with(i);
                let resp = ui.interact(id, Rect::new(r.x - 4.0, r.y - 4.0, 30.0, 30.0));
                if f.colour == i {
                    ui.rect(r.inset(-4.0), &BoxStyle::solid(WHITE).radius(15.0));
                    ui.rect(r.inset(-2.0), &BoxStyle::solid(Color::hex(0x0b2230)).radius(13.0));
                }
                let h = ui.hover_t(id, resp.hovered && f.colour != i);
                if h > 0.0 {
                    ui.rect(r.inset(-2.0 * h), &BoxStyle::solid(Color::white(0.55 * h)).radius(11.0 + 2.0 * h));
                }
                ui.rect(r, &BoxStyle::solid(hex(c)).radius(11.0));
                if resp.clicked && f.colour != i {
                    f.colour = i;
                    changed = true;
                }
            }

            // the game's mode: Jello, Jello Legit or No Addons (board V11)
            let clients = Client::ALL.map(Client::label);
            let sharing = [t!("profiles.sharing.shared"), t!("profiles.sharing.own")];
            let rows: [(&str, &str, &[&str], usize); 3] = [
                (t!("profiles.client"), words::client_hint(f.client), &clients, Client::ALL.iter().position(|c| *c == f.client).unwrap_or(0)),
                (t!("profiles.mods"), t!("profiles.mods.sub"), &sharing, f.mods as usize),
                (t!("profiles.packs"), t!("profiles.packs.sub"), &sharing, f.packs as usize),
            ];
            for (k, (name, hint, opts, sel)) in rows.iter().enumerate() {
                let y = take(33.0);
                ui.text(Rect::new(ix, y, iw - 220.0, 18.0), name, &TextStyle::new(15.0, WHITE));
                let hint_w = (iw - 200.0).min(iw - seg_width(ui, opts) - 16.0);
                ui.text(Rect::new(ix, y + 20.0, hint_w, 14.0), hint, &TextStyle::new(12.0, Color::white(0.68)).ellipsis());
                let mut s = *sel;
                if widgets::segmented(ui, Id::new("pf-seg").with(k), ix + iw, y + 17.0, opts, &mut s) {
                    match k {
                        0 => f.client = Client::ALL[s],
                        1 => f.mods = [Sharing::Shared, Sharing::Own][s],
                        _ => f.packs = [Sharing::Shared, Sharing::Own][s],
                    }
                    changed = true;
                }
            }

            // Minecraft version: the pill opens a small menu like the toolbar's (board V5)
            let y = take(34.0);
            ui.text(Rect::new(ix, y, 300.0, 34.0), t!("profiles.version"), &TextStyle::new(15.0, WHITE));
            let vt = if jello_core::versions::is_latest(&f.version) { t!("profiles.version.latest", version = f.version.as_str()) } else { f.version.clone() };
            let vt = vt.as_str();
            let vw = ui.measure(vt, &TextStyle::new(14.0, WHITE)).ceil() + 14.0 + 8.0 + 11.0 + 14.0;
            let pr = Rect::new(ix + iw - vw, y, vw, 34.0);
            let id = Id::new("pf-version");
            let resp = ui.interact(id, pr);
            let h = ui.hover_t(id, resp.hovered || st.versions_open);
            ui.rect(pr, &BoxStyle::solid(Color::white(0.14 + 0.08 * h)).radius(17.0));
            ui.text(Rect::new(pr.x + 14.0, pr.y, vw, 34.0), vt, &TextStyle::new(14.0, WHITE));
            ui.icon(&l.icons.chevron_down, Rect::new(pr.right() - 14.0 - 11.0, pr.y, 11.0, 34.0), 11.0, WHITE);
            if resp.clicked {
                st.versions_open = !st.versions_open;
            }
            version_pill = Some(pr);

            // graphics backend: the game decides unless the profile sets one, which Play passes as
            // `-Djello.graphics` (board V11)
            let y = take(33.0);
            let opts = &words::graphics_choices();
            ui.text(Rect::new(ix, y, iw - 220.0, 18.0), t!("profiles.graphics.title"), &TextStyle::new(15.0, WHITE));
            let hint_w = iw - seg_width(ui, opts) - 16.0;
            ui.text(Rect::new(ix, y + 20.0, hint_w, 14.0), words::graphics_hint(f.graphics), &TextStyle::new(12.0, Color::white(0.68)).ellipsis());
            let mut s = GRAPHICS_ORDER.iter().position(|g| *g == f.graphics).unwrap_or(0);
            if widgets::segmented(ui, Id::new("pf-gfx"), ix + iw, y + 17.0, opts, &mut s) {
                f.graphics = GRAPHICS_ORDER[s];
                changed = true;
            }

            // memory
            let y = take(53.0);
            let mb = f.memory.unwrap_or(settings_mb);
            ui.text(Rect::new(ix, y, 240.0, 18.0), t!("profiles.memory"), &TextStyle::new(15.0, WHITE));
            ui.text(Rect::new(ix + iw - 120.0, y, 120.0, 18.0), &gb(mb), &TextStyle::new(15.0, Color::white(0.8)).align(Align::Right));
            let tw = ui.measure(t!("profiles.memory"), &TextStyle::new(15.0, WHITE)).ceil();
            if f.memory.is_some() {
                let label = t!("profiles.memory.use_settings", size = gb(settings_mb));
                let w = ui.measure(&label, &TextStyle::new(12.0, WHITE)).ceil();
                let r = Rect::new(ix + tw + 14.0, y + 1.0, w, 16.0);
                let id = Id::new("pf-mem-reset");
                let resp = ui.interact(id, r);
                let h = ui.hover_t(id, resp.hovered);
                ui.text(r, &label, &TextStyle::new(12.0, Color::white(0.6 + 0.35 * h)));
                if resp.clicked {
                    f.memory = None;
                    changed = true;
                }
            } else {
                ui.text(Rect::new(ix + tw + 14.0, y + 1.0, 200.0, 16.0), t!("profiles.memory.from_settings"), &TextStyle::new(12.0, Color::white(0.6)));
            }
            let track = Rect::new(ix, y + 26.0, iw, 6.0);
            let frac = (mb.saturating_sub(MEMORY_MIN_MB)) as f32 / (MEMORY_MAX_MB - MEMORY_MIN_MB) as f32;
            ui.rect(track, &BoxStyle::solid(Color::white(0.2)).radius(3.0));
            ui.rect(Rect::new(track.x, track.y, track.w * frac, 6.0), &BoxStyle::solid(Color::hex(0x5aa9ff)).radius(3.0));
            let thumb = Rect::new(track.x + track.w * frac - 10.0, track.y - 7.0, 20.0, 20.0);
            ui.rect(thumb, &BoxStyle::solid(WHITE).radius(10.0).shadow(2.0, 6.0, Color::black(0.3)));
            let resp = ui.interact(Id::new("pf-mem"), Rect::new(ix - 10.0, y + 16.0, iw + 20.0, 26.0));
            // not through the version menu over it
            if resp.hovered && ui.input.pressed && !st.versions_open {
                st.dragging = true;
            }
            if st.dragging {
                let t = ((ui.mouse().x - ix) / iw).clamp(0.0, 1.0);
                let v = snap_memory(MEMORY_MIN_MB + (t * (MEMORY_MAX_MB - MEMORY_MIN_MB) as f32) as u32);
                if v != mb || f.memory.is_none() {
                    f.memory = Some(v);
                    changed = true;
                }
                if !ui.input.down {
                    st.dragging = false;
                }
            }
            let small = TextStyle::new(11.0, Color::white(0.6));
            ui.text(Rect::new(ix, y + 40.0, 100.0, 13.0), &fmt::gb(2.0), &small);
            let sug = t!("profiles.memory.suggest", min = MEMORY_SUGGEST_MIN_MB / 1024, max = MEMORY_SUGGEST_MAX_MB / 1024);
            ui.text(Rect::new(ix, y + 40.0, iw, 13.0), &sug, &small.align(Align::Center));
            ui.text(Rect::new(ix + iw - 100.0, y + 40.0, 100.0, 13.0), &fmt::gb(16.0), &small.align(Align::Right));

            // advanced
            let y = take(18.0);
            let id = Id::new("pf-advanced");
            let resp = ui.interact(id, Rect::new(ix, y - 6.0, iw, 30.0));
            let h = ui.hover_t(id, resp.hovered);
            ui.text(Rect::new(ix, y, iw - 30.0, 18.0), t!("profiles.advanced"), &TextStyle::new(15.0, Color::white(0.8 + 0.15 * h)));
            let chev = if st.advanced { &l.icons.chevron_down } else { &l.icons.chevron_right };
            ui.icon(chev, Rect::new(ix + iw - 12.0, y, 12.0, 18.0), 12.0, WHITE);
            if resp.clicked {
                st.advanced = !st.advanced;
            }
            if adv_t > 0.01 {
                let open = Rect::new(ix, y + 18.0, iw, ADV_EXTRA * adv_t);
                ui.with_clip(open, |ui| {
                    let fy = y + 18.0 + GAP;
                    ui.text(Rect::new(ix, fy, 200.0, 36.0), t!("profiles.java_args"), &TextStyle::new(15.0, WHITE));
                    if input(ui, Id::new("pf-java"), Rect::new(ix + iw - 320.0, fy, 320.0, 36.0), &mut f.java, t!("profiles.java_args.default")) {
                        changed = true;
                    }
                    let fy = fy + 36.0 + GAP;
                    ui.text(Rect::new(ix, fy, 200.0, 36.0), t!("profiles.window_size"), &TextStyle::new(15.0, WHITE));
                    let (w, x0) = (92.0, ix + iw - 92.0 * 2.0 - 28.0);
                    if input(ui, Id::new("pf-w"), Rect::new(x0, fy, w, 36.0), &mut f.width, &win_w.to_string()) {
                        digits(&mut f.width);
                        changed = true;
                    }
                    ui.text(Rect::new(x0 + w, fy, 28.0, 36.0), "×", &TextStyle::new(15.0, Color::white(0.8)).align(Align::Center));
                    if input(ui, Id::new("pf-h"), Rect::new(x0 + w + 28.0, fy, w, 36.0), &mut f.height, &win_h.to_string()) {
                        digits(&mut f.height);
                        changed = true;
                    }
                });
            }
        });

        // footer, always visible
        let right = card.right() - 32.0;
        if is_new {
            let can = !st.form.name.trim().is_empty();
            let (r, ok) = pill(ui, Id::new("pf-create"), (right, foot_y), t!("profiles.create"), Look::Primary, can);
            if ok {
                act = Act::Create;
            }
            let (_, ok) = pill(ui, Id::new("pf-cancel"), (r.x - 10.0, foot_y), t!("common.cancel"), Look::Glass, true);
            if ok {
                act = Act::Cancel;
            }
        } else {
            let (_, ok) = pill(ui, Id::new("pf-done"), (right, foot_y), t!("common.done"), Look::Primary, true);
            if ok {
                act = Act::Cancel;
            }
            let left = card.x + 32.0;
            let dw = ui.measure(t!("profiles.delete"), &TextStyle::new(15.0, WHITE)).ceil() + 40.0;
            let (_, ok) = pill(ui, Id::new("pf-delete"), (left + dw, foot_y), t!("profiles.delete"), Look::Danger, profile_count > 1);
            if ok {
                act = Act::AskDelete;
            }
            let uw = ui.measure(t!("profiles.duplicate"), &TextStyle::new(15.0, WHITE)).ceil() + 40.0;
            let (_, ok) = pill(ui, Id::new("pf-dup"), (left + dw + 10.0 + uw, foot_y), t!("profiles.duplicate"), Look::Glass, true);
            if ok {
                act = Act::Duplicate;
            }
        }
    });

    // under the card: what went wrong, or why Delete is dimmed
    let note = st.error.clone().or_else(|| (!is_new && profile_count == 1).then(|| t!("profiles.only_profile").to_string()));
    if let Some(n) = note {
        let col = if st.error.is_some() { Color::hex(0xffb4ab) } else { Color::white(0.62) };
        ui.text(Rect::new(card.x, card.bottom() + 12.0, card.w, 16.0), &n, &TextStyle::new(12.0, col).align(Align::Center));
    }

    // the version menu, over the card
    if let Some(pr) = version_pill.filter(|_| l.profiles_ui.versions_open && !modal) {
        if let Some(v) = version_menu(ui, &l.icons.check, pr, &l.profiles_ui.form.version, &mut l.profiles_ui.versions_open) {
            act = Act::Version(v);
        }
    } else {
        ui.tween(Id::new("pf-verpop"), 0.0, 0.0, Ease::Linear);
    }

    // Escape closes the delete dialog (before the text fields could swallow it)
    let esc = modal && ui.input.keys.contains(&Key::Escape);

    // ---- what happened this frame ----
    if changed {
        ui.request_frame_in(0.0);
        if !is_new {
            let form = l.profiles_ui.form.clone();
            let id = l.profiles.selected().id.clone();
            l.profiles_ui.error = l.profiles.update(&id, |p| form.apply(p)).err().map(|e| t!("profiles.error.save", error = e.to_string()));
        }
    }
    match act {
        Act::None => {}
        Act::Cancel => go = Some(Screen::Home),
        Act::Create => {
            let form = l.profiles_ui.form.clone();
            let made = l.profiles.create(&form.name).map(|p| p.id.clone());
            let done = made.and_then(|id| {
                l.profiles.update(&id, |p| {
                    form.apply(p);
                    p.version = form.version.clone();
                })?;
                l.profiles.select(&id)?;
                Ok(id)
            });
            match done {
                Ok(_) => {
                    l.logs.reset_for_profile();
                    l.profiles_ui.open_edit();
                    go = Some(Screen::Home);
                }
                Err(e) => l.profiles_ui.error = Some(t!("party.version.create_failed", error = e.to_string())),
            }
        }
        Act::Duplicate => {
            let id = l.profiles.selected().id.clone();
            match l.profiles.duplicate(&id).map(|p| p.id.clone()) {
                Ok(copy) => l.select_profile(&copy),
                Err(e) => l.profiles_ui.error = Some(t!("profiles.error.duplicate", error = e.to_string())),
            }
        }
        Act::AskDelete => l.profiles_ui.confirm_delete = true,
        // a draft just takes it; a profile moves there now, or after the move sheet asks
        Act::Version(v) if is_new => l.profiles_ui.form.version = v,
        Act::Version(v) => {
            let id = l.profiles.selected().id.clone();
            l.pick_version(&id, &v);
        }
    }

    if modal {
        ui.input.mouse_inside = pointer_inside;
        if delete_dialog(l, ui, esc) {
            l.logs.reset_for_profile();
            l.profiles_ui.open_edit();
        }
    }

    shell::window_chrome(ui, tb);
    go
}

/// The Minecraft versions under the editor's version pill `pill`, newest first, with a check on `current`: the rows
/// and labels of the toolbar's menu at the pill's size. Returns the version picked; a click elsewhere or Escape closes
/// it.
fn version_menu(ui: &mut Ui, check: &jello_ui::Icon, pill: Rect, current: &str, open: &mut bool) -> Option<String> {
    // the built-in versions and those a client release was found for since
    let versions = jello_core::versions::all();
    ui.layer();
    let sz = ui.size();
    if ui.interact(Id::new("pf-ver.away"), Rect::new(0.0, 32.0, sz.x, sz.y - 32.0)).clicked || ui.input.keys.contains(&Key::Escape) {
        *open = false;
    }
    let w = 160.0f32.max(pill.w);
    let h = 8.0 + versions.len() as f32 * 48.0 - 4.0 + 8.0;
    let below = pill.bottom() + 6.0;
    let y = if below + h > sz.y - 12.0 { pill.y - 6.0 - h } else { below };
    let r = Rect::new(pill.right() - w, y, w, h);
    ui.interact(Id::new("pf-ver.panel"), r);
    let t = ui.tween(Id::new("pf-verpop"), 1.0, 0.4, Ease::SPRING);
    let xf = Xf { origin: vec2(r.right(), r.y), scale: 0.96 + 0.04 * t, offset: vec2(0.0, -6.0 * (1.0 - t)), alpha: t.clamp(0.0, 1.0) };
    let mut pick = None;
    ui.with_xf(xf, |ui| {
        ui.rect(r, &style::glass(18.0).shadow(16.0, 48.0, Color::rgba(0, 10, 25, 0.45)));
        for (i, v) in versions.iter().enumerate() {
            let row = Rect::new(r.x + 8.0, r.y + 8.0 + i as f32 * 48.0, w - 16.0, 44.0);
            let on = current == v;
            let id = Id::new("pf-ver.row").with(i);
            let resp = ui.interact(id, row);
            let hv = ui.hover_t(id, resp.hovered && !on);
            let bg = if on { 0.16 } else { 0.08 * hv };
            if bg > 0.0 {
                ui.rect(row, &BoxStyle::solid(Color::white(bg)).radius(12.0));
            }
            ui.text(Rect::new(row.x + 12.0, row.y + 5.0, row.w - 44.0, 19.0), v, &TextStyle::new(15.0, WHITE).weight(600));
            let sub = if i == 0 { t!("version.menu.latest") } else { t!("version.menu.older") };
            ui.text(Rect::new(row.x + 12.0, row.y + 24.0, row.w - 44.0, 15.0), sub, &TextStyle::new(12.0, Color::white(0.72)));
            if on {
                ui.icon(check, Rect::new(row.right() - 32.0, row.y, 22.0, row.h), 14.0, WHITE);
            }
            if resp.clicked {
                *open = false;
                if !on {
                    pick = Some(v.to_string());
                }
            }
        }
    });
    pick
}

/// The "Delete this profile?" dialog. Returns true when the profile was deleted.
fn delete_dialog(l: &mut Launcher, ui: &mut Ui, esc: bool) -> bool {
    let sz = ui.size();
    let name = l.profiles.selected().name.clone();
    ui.layer();
    ui.rect(Rect::new(0.0, 0.0, sz.x, sz.y), &BoxStyle::solid(Color::rgba(2, 10, 18, 0.5)));
    let r = Rect::new(0.0, 0.0, sz.x, sz.y).centered(440.0, 196.0);
    let xf = ui.pop(r.center(), 0.0, 0.3);
    let (mut cancel, mut delete) = (esc, false);
    ui.with_xf(xf, |ui| {
        ui.rect(r, &style::glass(24.0).shadow(24.0, 70.0, Color::rgba(0, 10, 25, 0.55)));
        let x = r.x + 28.0;
        let w = r.w - 56.0;
        ui.text(Rect::new(x, r.y + 24.0, w, 26.0), &t!("profiles.delete.title", name = name.as_str()), &TextStyle::new(18.0, WHITE).weight(600).ellipsis());
        ui.text(
            Rect::new(x, r.y + 58.0, w, 62.0),
            t!("profiles.delete.text"),
            &TextStyle::new(13.0, Color::white(0.82)).wrap().top().line(19.0),
        );
        let by = r.bottom() - 24.0 - 40.0;
        let (b, ok) = pill(ui, Id::new("pf-del-yes"), (r.right() - 28.0, by), t!("profiles.delete.confirm"), Look::Danger, true);
        delete = ok;
        let (_, ok) = pill(ui, Id::new("pf-del-no"), (b.x - 10.0, by), t!("common.cancel"), Look::Glass, true);
        cancel |= ok;
        // a click outside the dialog cancels too
        if ui.input.pressed && !ui.hovered(r) {
            cancel = true;
        }
    });
    if delete {
        let id = l.profiles.selected().id.clone();
        match l.profiles.delete(&id) {
            Ok(()) => {
                l.profiles_ui.confirm_delete = false;
                // its folder, world backups and all, is in the Trash now: Storage measures again
                l.storage.usage = None;
                return true;
            }
            Err(e) => {
                l.profiles_ui.error = Some(t!("profiles.error.delete", error = e.to_string()));
                l.profiles_ui.confirm_delete = false;
            }
        }
    } else if cancel {
        l.profiles_ui.confirm_delete = false;
    }
    false
}

/// Edit profile's Graphics choices, in `words::graphics_choices` order.
const GRAPHICS_ORDER: [Option<Graphics>; 3] = [None, Some(Graphics::Vulkan), Some(Graphics::OpenGl)];

/// The width `widgets::segmented` draws `opts` at.
fn seg_width(ui: &mut Ui, opts: &[&str]) -> f32 {
    let ts = TextStyle::new(13.0, WHITE).align(Align::Center);
    opts.iter().map(|o| ui.measure(o, &ts).ceil() + 24.0).sum::<f32>() + 6.0
}
