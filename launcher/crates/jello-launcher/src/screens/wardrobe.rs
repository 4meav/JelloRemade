//! Wardrobe: capes, wings, hats, halos, pets and emotes. Reads and writes the same `sigma5/cosmetics.json` the game
//! does, for the selected profile (see `cosmetics.rs`), so what you pick here is what the game shows next time it starts.
//!
//! The preview wears the skin from the Skins library and draws each cosmetic as flat shapes in its colours; the game
//! draws the real 3D models, so shapes here are a sketch, not a copy.
use crate::cosmetics::{self, CATEGORIES, Category, Item, Wardrobe, WHEEL_SIZE};
use crate::launcher::{Launcher, Screen};
use crate::shell::{self, Wall};
use crate::skin_view::{Turn, View};
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets::{self, ButtonKind};
use jello_ui::{Align, Color, Ease, Id, Rect, TextStyle, Ui, Xf};

const WHITE: Color = Color::WHITE;
/// Pixels per skin pixel in the preview (the mock's 64 px head is 8 x 8).
const TEXEL: f32 = 8.0;

pub struct WardrobeState {
    cat: usize,
    /// The profile whose file is loaded.
    store: Option<(String, Wardrobe)>,
    turn: Turn,
    msg: Option<(String, bool, Option<f32>)>,
    /// The emote the preview plays: key and the time it started.
    playing: Option<(&'static str, f32)>,
    /// Emote last clicked (what "Play an emote" plays).
    picked: Option<&'static str>,
}

impl WardrobeState {
    pub fn new() -> WardrobeState {
        WardrobeState { cat: 0, store: None, turn: Turn::default(), msg: None, playing: None, picked: None }
    }
}

fn hex(c: u32) -> Color {
    Color::hex(c)
}

fn grad(light: u32, dark: u32) -> BoxStyle {
    BoxStyle::gradient(180.0, hex(light), hex(dark))
}

enum Act {
    Cat(usize),
    Item(usize),
    Emote(&'static str),
    PlayEmote,
    TakeOff,
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    l.skins.ensure(&l.paths);
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Flat);
    let mut go = l.sidebar(ui, Some(1), false, true);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);
    shell::page_title(ui, "Wardrobe", "Everything here is free. Only you see it in game.");

    // the selected profile's file
    let (pid, pname) = {
        let p = l.profiles.selected();
        (p.id.clone(), p.name.clone())
    };
    let ws = &mut l.wardrobe;
    if ws.store.as_ref().is_none_or(|(id, _)| *id != pid) {
        ws.store = Some((pid.clone(), Wardrobe::open(&l.paths.profile_dir(&pid))));
    }
    let now = ui.time();
    if let Some(m) = ws.msg.as_mut() {
        let since = *m.2.get_or_insert(now);
        if now - since > 8.0 {
            ws.msg = None;
        } else {
            ui.request_frame_in(8.0 - (now - since) + 0.05);
        }
    }
    let cat = CATEGORIES[ws.cat];
    let mut acts: Vec<Act> = Vec::new();

    // ---- category pills
    let xf = ui.rise(28.0, 0.1, 0.6, Ease::SPRING);
    ui.with_xf(xf, |ui| {
        let mut x = 262.0;
        for (i, c) in CATEGORIES.iter().enumerate() {
            let on = i == ws.cat;
            let ts = TextStyle::new(14.0, WHITE).weight(if on { 600 } else { 400 }).align(Align::Center);
            let w = ui.measure(c.title(), &ts).ceil() + 34.0;
            let r = Rect::new(x, 96.0, w, 34.0);
            let id = Id::new("wd-cat").with(i);
            let resp = ui.interact(id, r);
            let h = ui.hover_t(id.with("h"), resp.hovered && !on);
            ui.rect(r, &BoxStyle::solid(Color::white(if on { 0.30 } else { 0.10 + 0.06 * h })).radius(17.0).border(1.0, Color::white(0.30)));
            ui.text(r, c.title(), &ts);
            if resp.clicked {
                acts.push(Act::Cat(i));
            }
            x += w + 8.0;
        }
    });

    // ---- left card: the player wearing everything
    let sz = ui.size();
    let card = Rect::new(262.0, 146.0, 320.0, sz.y - 146.0 - 20.0);
    let cx = card.x + card.w * 0.5;
    let worn = l.skins.worn();
    let xf = ui.rise(28.0, 0.15, 0.7, Ease::SPRING);
    let store = &ws.store.as_ref().expect("loaded above").1;
    let playing = ws.playing.filter(|(k, t0)| {
        let secs = cosmetics::emote(k).map_or(0.0, |e| e.seconds);
        now - t0 < if secs > 0.0 { secs } else { 3.0 }
    });
    if ws.playing.is_some() && playing.is_none() {
        ws.playing = None;
    }
    if playing.is_some() {
        ui.request_frame_in(0.016);
    }
    ui.with_xf(xf, |ui| {
        ui.rect(card, &style::glass(24.0));
        let area = Rect::new(card.x, card.y + 40.0, card.w, 320.0);
        let grabbed = ui.interact(Id::new("wd-turn"), area).held;
        let view = ws.turn.update(ui, grabbed);
        // hop while an emote plays on the preview
        let hop = playing.map_or(0.0, |(_, t0)| -((now - t0) * 9.0).sin().abs() * 9.0);
        let fig = l.skins.figure(worn.as_ref().map(|s| s.id.as_str()), Some(view));
        let (fw, fh) = (fig.w as f32 * TEXEL, fig.h as f32 * TEXEL);
        let fx = (cx - fw * 0.5).round();
        let fy = card.y + 70.0 + 8.0;
        ui.rect(Rect::new(cx - 50.0, fy + fh + 8.0, 100.0, 14.0), &BoxStyle::solid(Color::black(0.25)).radius(7.0));
        ui.with_xf(Xf::offset(0.0, hop), |ui| {
            let body = if matches!(view, View::Front | View::Back) { (fx + 4.0 * TEXEL, fx + 12.0 * TEXEL) } else { (fx + 2.0 * TEXEL, fx + 6.0 * TEXEL) };
            let head = (fx + (if matches!(view, View::Front | View::Back) { 4.0 } else { 0.0 }) * TEXEL, 8.0 * TEXEL);
            let g = Geo { view, body_x0: body.0, body_x1: body.1, body_top: fy + 8.0 * TEXEL, head_x: head.0, head_w: head.1, head_y: fy };
            if let Some(w) = store.equipped(Category::Wings) {
                draw_wings(ui, w, &g);
            }
            if let Some(c) = store.equipped(Category::Capes) {
                draw_cape(ui, c, &g, false);
            }
            l.skins.figure(worn.as_ref().map(|s| s.id.as_str()), Some(view)).draw(ui, fx, fy, TEXEL);
            if let Some(c) = store.equipped(Category::Capes) {
                draw_cape(ui, c, &g, true);
            }
            if let Some(h) = store.equipped(Category::Hats) {
                draw_hat(ui, h, &g);
            }
            if let Some(h) = store.equipped(Category::Halos) {
                draw_halo(ui, h, &g, store.equipped(Category::Hats).is_some());
            }
            if let Some(p) = store.equipped(Category::Pets) {
                draw_pet(ui, p, cx + 62.0, fy + fh);
            }
        });

        // what the current tab is wearing
        let eq_line = match cat {
            Category::Emotes => match store.wheel().len() {
                0 => "Nothing on the wheel".to_string(),
                1 => "1 emote on your wheel".to_string(),
                n => format!("{n} emotes on your wheel"),
            },
            _ => match store.equipped(cat) {
                Some(i) => format!("{}{}", i.name, suffix(cat)),
                None => format!("No {}", noun(cat)),
            },
        };
        let ty = card.y + 70.0 + 300.0 + 24.0;
        ui.text(Rect::new(card.x + 16.0, ty, card.w - 32.0, 24.0), &eq_line, &TextStyle::new(17.0, WHITE).weight(500).align(Align::Center).ellipsis());
        ui.text(Rect::new(card.x, ty + 25.0, card.w, 18.0), "Drag to turn", &TextStyle::new(13.0, Color::white(0.75)).align(Align::Center));
        // where it is saved and when it shows
        let small = |ui: &mut Ui, y: f32, t: &str, c: Color| {
            ui.text(Rect::new(card.x + 20.0, y, card.w - 40.0, 17.0), t, &TextStyle::new(12.0, c).align(Align::Center).ellipsis());
        };
        match &ws.msg {
            Some((m, err, _)) => {
                let c = if *err { Color::rgba(255, 205, 195, 1.0) } else { Color::white(0.85) };
                ui.text(Rect::new(card.x + 20.0, ty + 54.0, card.w - 40.0, 40.0), m, &TextStyle::new(12.0, c).align(Align::Center).wrap().line(17.0));
            }
            None => {
                small(ui, ty + 54.0, &format!("{} worn · saved for {pname}", store.equipped_count()), Color::white(0.7));
                small(ui, ty + 72.0, "Shows the next time the game starts.", Color::white(0.7));
            }
        }
        ui.text(Rect::new(card.x + 28.0, ty + 100.0, card.w - 56.0, 36.0), cat.hint(), &TextStyle::new(12.0, Color::white(0.6)).align(Align::Center).wrap().line(16.0));

        let by = card.bottom() - 22.0 - 34.0;
        let (a, b) = ("Play an emote", "Take it all off");
        let (wa, wb) = (widgets::button_width(ui, a, 16.0), widgets::button_width(ui, b, 16.0));
        let x0 = cx - (wa + wb + 8.0) * 0.5;
        if widgets::button(ui, Id::new("wd-play"), Rect::new(x0, by, wa, 34.0), a, ButtonKind::Glass).clicked {
            acts.push(Act::PlayEmote);
        }
        if widgets::button(ui, Id::new("wd-off"), Rect::new(x0 + wa + 8.0, by, wb, 34.0), b, ButtonKind::Glass).clicked {
            acts.push(Act::TakeOff);
        }
    });

    // ---- grid
    let gx = 598.0;
    let gw = sz.x - 20.0 - gx;
    let cols = 4usize;
    let tw = ((gw - 12.0 * (cols as f32 - 1.0)) / cols as f32).floor();
    let n = if cat == Category::Emotes { cosmetics::EMOTES.len() } else { cosmetics::items_of(cat).count() };
    let rows = n.div_ceil(cols);
    let view = Rect::new(gx - 4.0, 138.0, gw + 8.0, sz.y - 20.0 - 138.0);
    let content_h = 8.0 + rows as f32 * 162.0 - 12.0 + 8.0;
    let xf = ui.rise(28.0, 0.25, 0.7, Ease::SPRING);
    let check = &l.icons.check;
    ui.with_xf(xf, |ui| {
        widgets::scroll_view(ui, Id::new("wd-grid").with(ws.cat), view, content_h, |ui, off| {
            for i in 0..n {
                let (col, row) = (i % cols, i / cols);
                let r = Rect::new(gx + col as f32 * (tw + 12.0), 146.0 + row as f32 * 162.0 - off, tw, 150.0);
                if r.bottom() < view.y - 8.0 || r.y > view.bottom() + 8.0 {
                    continue;
                }
                let id = Id::new("wd-tile").with((ws.cat, i));
                let resp = ui.interact(id, r);
                let lift = ui.tween(id.with("lift"), if resp.hovered { -4.0 } else { 0.0 }, 0.2, Ease::SPRING);
                let (name, on) = if cat == Category::Emotes {
                    let e = &cosmetics::EMOTES[i];
                    if resp.clicked {
                        acts.push(Act::Emote(e.key));
                    }
                    (e.name, store.wheel().iter().any(|k| k == e.key))
                } else {
                    let it = cosmetics::items_of(cat).nth(i).expect("i < n");
                    if resp.clicked {
                        acts.push(Act::Item(i));
                    }
                    (it.name, store.equipped(cat).is_some_and(|w| w.id == it.id))
                };
                ui.with_xf(Xf::offset(0.0, lift), |ui| {
                    ui.rect(r, &style::glass(20.0));
                    if on {
                        ui.rect(r.inset(-2.0), &BoxStyle::solid(Color::TRANSPARENT).radius(22.0).border(2.0, WHITE));
                    }
                    let sw = Rect::new(r.x + (r.w - 52.0) * 0.5, r.y + 22.0, 52.0, 72.0);
                    if cat == Category::Emotes {
                        let e = &cosmetics::EMOTES[i];
                        let c = Rect::new(r.x + (r.w - 56.0) * 0.5, r.y + 30.0, 56.0, 56.0);
                        ui.rect(c, &grad(e.color, e.color).radius(28.0).highlight(0.5, 0.0).shadow(6.0, 16.0, Color::black(0.25)));
                        let order = store.wheel().iter().position(|k| k == e.key).map_or(String::new(), |p| (p + 1).to_string());
                        ui.text(c, &order, &TextStyle::new(20.0, WHITE).weight(600).align(Align::Center));
                    } else {
                        swatch(ui, cosmetics::items_of(cat).nth(i).expect("i < n"), sw);
                    }
                    ui.text(Rect::new(r.x + 8.0, r.bottom() - 14.0 - 19.0, r.w - 16.0, 19.0), name, &TextStyle::new(14.0, WHITE).weight(500).align(Align::Center).ellipsis());
                    if on {
                        let b = Rect::new(r.right() - 10.0 - 20.0, r.y + 10.0, 20.0, 20.0);
                        ui.rect(b, &BoxStyle::solid(hex(0x3D99F6)).radius(10.0));
                        ui.icon(check, b, 12.0, WHITE);
                    }
                });
            }
        });
    });

    // ---- apply
    for a in acts {
        apply(l, ui, a, cat, &pname);
    }
    shell::window_chrome(ui, tb);
    go
}

fn suffix(c: Category) -> &'static str {
    match c {
        Category::Capes => " cape",
        Category::Wings => " wings",
        Category::Hats => " hat",
        Category::Halos => " halo",
        Category::Pets => " pet",
        Category::Emotes => "",
    }
}

fn noun(c: Category) -> &'static str {
    match c {
        Category::Capes => "cape",
        Category::Wings => "wings",
        Category::Hats => "hat",
        Category::Halos => "halo",
        Category::Pets => "pet",
        Category::Emotes => "emotes",
    }
}

fn apply(l: &mut Launcher, ui: &mut Ui, a: Act, cat: Category, pname: &str) {
    let ws = &mut l.wardrobe;
    let say = |ws: &mut WardrobeState, t: String, err: bool| ws.msg = Some((t, err, None));
    let Some((_, store)) = ws.store.as_mut() else { return };
    match a {
        Act::Cat(i) => ws.cat = i,
        Act::Item(i) => {
            if let Some(it) = cosmetics::items_of(cat).nth(i)
                && let Err(e) = store.toggle(it)
            {
                say(ws, format!("Could not save: {e}"), true);
            }
        }
        Act::Emote(key) => {
            ws.picked = Some(key);
            match store.toggle_wheel(key) {
                Ok(true) => {}
                Ok(false) => say(ws, format!("The wheel is full ({WHEEL_SIZE}). Take one off first."), true),
                Err(e) => say(ws, format!("Could not save: {e}"), true),
            }
            ws.playing = Some((key, ui.time()));
        }
        Act::PlayEmote => {
            let wheel = store.wheel();
            let key = ws.picked.or_else(|| wheel.first().and_then(|k| cosmetics::emote(k)).map(|e| e.key)).unwrap_or("wave");
            ws.playing = Some((key, ui.time()));
            let name = cosmetics::emote(key).map_or(key, |e| e.name);
            say(ws, format!("Playing {name}. The preview only hops; the real animation plays in the game."), false);
        }
        Act::TakeOff => {
            if let Err(e) = store.take_all_off() {
                say(ws, format!("Could not save: {e}"), true);
            } else {
                say(ws, format!("Took everything off for {pname}. Emotes stay on the wheel."), false);
            }
        }
    }
}

// ---- drawing the cosmetics --------------------------------------------------------------------------------

/// Where the parts of the player are on screen (the figure's canvas was placed by the caller).
struct Geo {
    view: View,
    body_x0: f32,
    body_x1: f32,
    body_top: f32,
    head_x: f32,
    head_w: f32,
    head_y: f32,
}

impl Geo {
    /// Is the player's back toward the viewer?
    fn back(&self) -> bool {
        self.view == View::Back
    }
}

/// A cape hangs from the shoulders. Behind the body from the front and the sides, over the back from behind.
fn draw_cape(ui: &mut Ui, c: &Item, g: &Geo, over: bool) {
    if over != g.back() {
        return;
    }
    let h = 150.0;
    let r = match g.view {
        View::Front => Rect::new(g.body_x0 - 6.0, g.body_top + 4.0, g.body_x1 - g.body_x0 + 12.0, h),
        View::Back => Rect::new(g.body_x0 - 2.0, g.body_top, g.body_x1 - g.body_x0 + 4.0, h),
        // the back is on the viewer's left when seen from the right, on the right when seen from the left
        View::Right => Rect::new(g.body_x0 - 12.0, g.body_top + 2.0, 14.0, h),
        View::Left => Rect::new(g.body_x1 - 2.0, g.body_top + 2.0, 14.0, h),
    };
    ui.rect(r, &grad(c.light, c.dark).radius(3.0).shadow(4.0, 10.0, Color::black(0.2)));
    ui.rect(Rect::new(r.x, r.bottom() - 6.0, r.w, 6.0), &BoxStyle::solid(hex(c.accent).with_alpha(0.85)).radius(2.0));
}

fn draw_wings(ui: &mut Ui, w: &Item, g: &Geo) {
    // three feather bars per wing, longest on top, root at the shoulder
    let top = g.body_top - 14.0;
    let bar = |ui: &mut Ui, x: f32, y: f32, len: f32, left: bool| {
        let st = BoxStyle::gradient(if left { 270.0 } else { 90.0 }, hex(w.light), hex(w.dark)).radius(15.0).border(1.5, hex(w.accent).with_alpha(0.75)).shadow(3.0, 8.0, Color::black(0.18));
        ui.rect(Rect::new(if left { x - len } else { x }, y, len, 30.0), &st);
    };
    let bars = [(0.0, 78.0), (26.0, 66.0), (52.0, 50.0), (78.0, 34.0)];
    match g.view {
        View::Front | View::Back => {
            for (dy, len) in bars {
                bar(ui, g.body_x0 - 6.0, top + dy, len, true);
                bar(ui, g.body_x1 + 6.0, top + dy, len, false);
            }
        }
        View::Right => {
            for (dy, len) in bars {
                bar(ui, g.body_x0 + 4.0, top + dy, len * 0.45, true);
            }
        }
        View::Left => {
            for (dy, len) in bars {
                bar(ui, g.body_x1 - 4.0, top + dy, len * 0.45, false);
            }
        }
    }
}

fn draw_hat(ui: &mut Ui, h: &Item, g: &Geo) {
    let (x, y, w) = (g.head_x, g.head_y, g.head_w);
    let dome = |ui: &mut Ui, r: Rect, rad: f32| ui.rect(r, &grad(h.light, h.dark).radius(rad).highlight(0.35, 0.0));
    let accent = hex(h.accent);
    match h.id {
        "beanie" => {
            dome(ui, Rect::new(x - 3.0, y - 16.0, w + 6.0, 28.0), 14.0);
            ui.rect(Rect::new(x - 3.0, y + 2.0, w + 6.0, 10.0), &BoxStyle::solid(accent.with_alpha(0.9)).radius(3.0));
        }
        "top_hat" => {
            ui.rect(Rect::new(x - 9.0, y - 4.0, w + 18.0, 9.0), &grad(h.dark, h.dark).radius(4.0));
            dome(ui, Rect::new(x + 9.0, y - 46.0, w - 18.0, 44.0), 4.0);
            ui.rect(Rect::new(x + 9.0, y - 13.0, w - 18.0, 8.0), &BoxStyle::solid(accent));
        }
        "crown" => {
            dome(ui, Rect::new(x, y - 14.0, w, 16.0), 3.0);
            for (dx, hh) in [(2.0, 14.0), (w * 0.5 - 6.0, 20.0), (w - 14.0, 14.0)] {
                dome(ui, Rect::new(x + dx, y - 14.0 - hh, 12.0, hh + 4.0), 3.0);
            }
            for dx in [10.0, w * 0.5 - 4.0, w - 18.0] {
                ui.rect(Rect::new(x + dx, y - 10.0, 8.0, 8.0), &BoxStyle::solid(accent).radius(4.0));
            }
        }
        "cap" => {
            dome(ui, Rect::new(x - 3.0, y - 14.0, w + 6.0, 24.0), 12.0);
            ui.rect(Rect::new(x - 7.0, y + 6.0, w + 14.0, 7.0), &grad(h.dark, h.dark).radius(3.0));
            ui.rect(Rect::new(x + w * 0.5 - 5.0, y - 14.0, 10.0, 6.0), &BoxStyle::solid(accent).radius(3.0));
        }
        "party" => {
            for (i, ww) in [(0.0, 52.0), (1.0, 40.0), (2.0, 28.0), (3.0, 16.0)] {
                dome(ui, Rect::new(x + (w - ww) * 0.5, y - 10.0 - (i + 1.0) * 12.0 + 12.0, ww, 13.0), 3.0);
            }
            ui.rect(Rect::new(x + w * 0.5 - 6.0, y - 56.0, 12.0, 12.0), &BoxStyle::solid(accent).radius(6.0));
        }
        "headphones" => {
            ui.rect(Rect::new(x - 4.0, y - 10.0, w + 8.0, 9.0), &grad(h.light, h.dark).radius(4.5));
            for dx in [-12.0, w - 4.0] {
                ui.rect(Rect::new(x + dx, y + 10.0, 16.0, 30.0), &grad(h.light, h.dark).radius(7.0));
                ui.rect(Rect::new(x + dx + 4.0, y + 17.0, 8.0, 16.0), &BoxStyle::solid(accent).radius(4.0));
            }
        }
        _ => dome(ui, Rect::new(x, y - 14.0, w, 16.0), 4.0),
    }
}

fn draw_halo(ui: &mut Ui, h: &Item, g: &Geo, over_hat: bool) {
    let r = Rect::new(g.head_x + 4.0, g.head_y - 30.0 - if over_hat { 34.0 } else { 0.0 }, g.head_w - 8.0, 15.0);
    ui.rect(r, &BoxStyle::solid(Color::TRANSPARENT).radius(7.5).border(4.0, hex(h.light)).shadow(0.0, 18.0, hex(h.dark).with_alpha(0.7)));
}

fn draw_pet(ui: &mut Ui, p: &Item, x: f32, ground: f32) {
    let (w, h) = match p.id {
        "bee" => (36.0, 28.0),
        "axolotl" => (44.0, 26.0),
        _ => (36.0, 32.0),
    };
    let r = Rect::new(x, ground - h, w, h);
    ui.rect(Rect::new(x + 2.0, ground - 3.0, w - 4.0, 8.0), &BoxStyle::solid(Color::black(0.22)).radius(4.0));
    ui.rect(r, &grad(p.light, p.dark).radius(if p.id == "bee" { 14.0 } else { 11.0 }).highlight(0.4, 0.0));
    let eye = BoxStyle::solid(hex(p.accent)).radius(2.0);
    match p.id {
        "bee" => {
            for dx in [12.0, 22.0] {
                ui.rect(Rect::new(r.x + dx, r.y + 2.0, 5.0, h - 4.0), &BoxStyle::solid(hex(p.accent)));
            }
            ui.rect(Rect::new(r.x + 8.0, r.y - 8.0, 14.0, 10.0), &BoxStyle::solid(Color::white(0.6)).radius(5.0));
        }
        "axolotl" => {
            for dy in [4.0, 11.0] {
                ui.rect(Rect::new(r.x - 5.0, r.y + dy, 7.0, 4.0), &BoxStyle::solid(hex(p.accent)).radius(2.0));
                ui.rect(Rect::new(r.right() - 2.0, r.y + dy, 7.0, 4.0), &BoxStyle::solid(hex(p.accent)).radius(2.0));
            }
            ui.rect(Rect::new(r.x + 12.0, r.y + 9.0, 4.0, 4.0), &BoxStyle::solid(Color::hex(0x26262B)).radius(2.0));
            ui.rect(Rect::new(r.right() - 16.0, r.y + 9.0, 4.0, 4.0), &BoxStyle::solid(Color::hex(0x26262B)).radius(2.0));
        }
        _ => {
            ui.rect(Rect::new(r.x + 8.0, r.y + 9.0, 5.0, 6.0), &eye);
            ui.rect(Rect::new(r.right() - 13.0, r.y + 9.0, 5.0, 6.0), &eye);
        }
    }
}

/// The tile picture (the mock shows a gradient chip; each category gets a matching outline).
fn swatch(ui: &mut Ui, it: &Item, r: Rect) {
    let g = grad(it.light, it.dark).highlight(0.35, 0.0).shadow(6.0, 16.0, Color::black(0.25));
    match it.category {
        Category::Capes => ui.rect(r, &g.radius(4.0)),
        Category::Wings => {
            ui.rect(Rect::new(r.x - 8.0, r.y + 4.0, 34.0, 64.0), &BoxStyle::gradient(270.0, hex(it.light), hex(it.dark)).radius(16.0).border(1.5, hex(it.accent).with_alpha(0.7)));
            ui.rect(Rect::new(r.right() - 26.0, r.y + 4.0, 34.0, 64.0), &BoxStyle::gradient(90.0, hex(it.light), hex(it.dark)).radius(16.0).border(1.5, hex(it.accent).with_alpha(0.7)));
        }
        Category::Hats => {
            ui.rect(Rect::new(r.x - 4.0, r.y + 20.0, 60.0, 34.0), &g.radius(14.0));
            ui.rect(Rect::new(r.x - 4.0, r.y + 38.0, 60.0, 8.0), &BoxStyle::solid(hex(it.accent).with_alpha(0.9)).radius(3.0));
        }
        Category::Halos => ui.rect(Rect::new(r.x - 4.0, r.y + 26.0, 60.0, 20.0), &BoxStyle::solid(Color::TRANSPARENT).radius(10.0).border(5.0, hex(it.light)).shadow(0.0, 16.0, hex(it.dark).with_alpha(0.7))),
        Category::Pets => ui.rect(Rect::new(r.x + 2.0, r.y + 22.0, 48.0, 44.0), &g.radius(16.0)),
        Category::Emotes => {}
    }
}
