//! Wardrobe: capes, wings, hats, halos, pets and emotes. Reads and writes the same `sigma5/cosmetics.json` the game
//! does, for the selected profile (see `cosmetics.rs`), so what you pick here is what the game shows next time it starts.
//!
//! The preview is the 3D player widget wearing the skin from the Skins library, with each cosmetic as boxes in its
//! colours; the game draws its own models, so the shapes here are close, not identical.
use crate::cape_tex;
use crate::cosmetics::{self, CATEGORIES, Category, Item, Wardrobe, WHEEL_SIZE};
use crate::launcher::{Launcher, Screen};
use crate::shell::{self, Wall};
use crate::skin_view::Turn;
use std::collections::HashMap;
use std::sync::Arc;
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets::{self, ButtonKind};
use jello_ui::{SkinTexture, Align, Attach, Color, ColorBox, Ease, Id, Rect, TextStyle, Ui, Xf};

const WHITE: Color = Color::WHITE;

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
    /// Drawn cape textures by item id.
    capes: HashMap<&'static str, Arc<SkinTexture>>,
}

impl WardrobeState {
    pub fn new() -> WardrobeState {
        WardrobeState { cat: 0, store: None, turn: Turn::default(), msg: None, playing: None, picked: None, capes: HashMap::new() }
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
    // the Minecraft account's own skin, read as on the Skins screen
    crate::screens::skins::sync(l, ui);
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
        let area = Rect::new(card.x, card.y + 40.0, card.w, 340.0);
        let grabbed = ui.interact(Id::new("wd-turn"), area).held;
        let (mut yaw, pitch) = ws.turn.update(ui, grabbed);
        // a little shuffle while an emote plays on the preview
        if let Some((_, t0)) = playing {
            yaw += ((now - t0) * 7.0).sin() * 0.3;
        }
        let mut model = l.skins.model(worn.as_ref().map(|s| s.id.as_str()), yaw, pitch, now);
        model.boxes = cosmetic_boxes(store);
        model.cape = store.equipped(Category::Capes).map(|c| ws.capes.entry(c.id).or_insert_with(|| cape_tex::cape_texture(c)).clone());
        if store.equipped(Category::Pets).is_some() {
            model.frame[2] = 16.0;
        }
        if store.equipped(Category::Halos).is_some() {
            model.frame[1] = 28.0 + halo_height(store.equipped(Category::Hats)) + 2.0;
        } else if store.equipped(Category::Hats).is_some_and(|h| matches!(h.id, "top_hat" | "party")) {
            model.frame[1] = 28.0 + 15.0;
        }
        let rect = Rect::new(card.x + 10.0, card.y + 44.0, card.w - 20.0, 330.0);
        ui.rect(Rect::new(cx - 46.0, rect.bottom() - 28.0, 92.0, 8.0), &BoxStyle::solid(Color::black(0.18)).radius(4.0).shadow(0.0, 18.0, Color::black(0.4)));
        ui.player(Id::new("wd-player"), rect, &model);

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

// ---- the cosmetics as 3D boxes ----------------------------------------------------------------------------------

fn rgb(c: u32) -> [u8; 3] {
    [(c >> 16) as u8, (c >> 8) as u8, c as u8]
}

/// A box in the item's colours, light on top to dark below.
fn tone(at: Attach, centre: [f32; 3], size: [f32; 3], it: &Item) -> ColorBox {
    ColorBox::new(at, centre, size, rgb(it.light), rgb(it.dark))
}

/// A box in the item's accent colour.
fn accent(at: Attach, centre: [f32; 3], size: [f32; 3], it: &Item) -> ColorBox {
    ColorBox::new(at, centre, size, rgb(it.accent), rgb(it.accent))
}

/// How high above the head's centre the halo floats: over the top of whatever hat is worn.
fn halo_height(hat: Option<&Item>) -> f32 {
    match hat.map(|h| h.id) {
        None => 8.2,
        Some("top_hat" | "party") => 15.6,
        Some(_) => 10.8,
    }
}

/// Everything equipped, as boxes around the player (the game draws its own models; these are the same shapes in
/// the same colours, blockier).
fn cosmetic_boxes(store: &Wardrobe) -> Vec<ColorBox> {
    let mut v = Vec::new();
    if let Some(w) = store.equipped(Category::Wings) {
        for side in [-1.0f32, 1.0] {
            for (i, len) in [12.0f32, 10.0, 8.0, 6.0].into_iter().enumerate() {
                let y = 6.0 - i as f32 * 2.7;
                let root = [side * 1.8, y, -4.0];
                let lift = side * (0.5 - i as f32 * 0.14);
                v.push(tone(Attach::Body, [side * (1.8 + len * 0.5), y, -4.0], [len, 2.5, 0.8], w).rotated([0.0, 0.0, lift], root));
                v.push(accent(Attach::Body, [side * (1.8 + len * 0.5), y - 1.2, -4.0], [len, 0.5, 0.9], w).rotated([0.0, 0.0, lift], root));
            }
        }
    }
    let hat = store.equipped(Category::Hats);
    if let Some(h) = hat {
        let a = Attach::Head;
        match h.id {
            "beanie" => {
                v.push(accent(a, [0.0, 2.6, 0.0], [9.4, 2.4, 9.4], h));
                v.push(tone(a, [0.0, 4.8, 0.0], [8.8, 2.4, 8.8], h));
                v.push(accent(a, [0.0, 6.4, 0.0], [2.0, 1.2, 2.0], h));
            }
            "top_hat" => {
                v.push(tone(a, [0.0, 4.4, 0.0], [13.0, 0.8, 13.0], h));
                v.push(tone(a, [0.0, 9.0, 0.0], [8.0, 8.4, 8.0], h));
                v.push(accent(a, [0.0, 5.9, 0.0], [8.2, 1.6, 8.2], h));
            }
            "crown" => {
                v.push(tone(a, [0.0, 4.9, 0.0], [9.4, 2.2, 9.4], h));
                for (x, z) in [(-3.7, -3.7), (3.7, -3.7), (-3.7, 3.7), (3.7, 3.7), (0.0, 3.9)] {
                    v.push(tone(a, [x, 7.0, z], [1.8, 3.2, 1.8], h));
                }
                v.push(accent(a, [0.0, 4.9, 4.8], [1.8, 1.8, 0.5], h));
            }
            "cap" => {
                v.push(tone(a, [0.0, 4.4, 0.0], [9.2, 3.2, 9.2], h));
                v.push(ColorBox::new(a, [0.0, 3.2, 6.2], [8.0, 0.6, 4.6], rgb(h.dark), rgb(h.dark)));
                v.push(accent(a, [0.0, 6.2, 0.0], [1.6, 0.8, 1.6], h));
            }
            "party" => {
                for (i, w) in [6.4f32, 5.0, 3.6, 2.2].into_iter().enumerate() {
                    v.push(tone(a, [0.0, 5.0 + i as f32 * 2.0, 0.0], [w, 2.0, w], h));
                }
                v.push(accent(a, [0.0, 13.3, 0.0], [1.8, 1.8, 1.8], h));
            }
            "headphones" => {
                v.push(tone(a, [0.0, 4.9, 0.0], [9.8, 1.0, 1.8], h));
                for s in [-1.0f32, 1.0] {
                    v.push(tone(a, [s * 4.9, 2.6, 0.0], [1.0, 5.0, 1.8], h));
                    v.push(tone(a, [s * 5.3, 0.0, 0.0], [2.2, 5.0, 4.4], h));
                    v.push(accent(a, [s * 4.1, 0.0, 0.0], [0.6, 3.4, 3.0], h));
                }
            }
            _ => v.push(tone(a, [0.0, 4.6, 0.0], [9.2, 2.4, 9.2], h)),
        }
    }
    if let Some(h) = store.equipped(Category::Halos) {
        // a ring of twelve short bars above the head (higher when a hat is worn)
        let y = halo_height(hat);
        for k in 0..12 {
            let phi = k as f32 * std::f32::consts::TAU / 12.0;
            let r = 5.3;
            let at = [r * phi.sin(), y, r * phi.cos()];
            v.push(ColorBox::new(Attach::Head, at, [2.9, 0.8, 1.0], rgb(h.light), rgb(h.light)).rotated([0.0, phi, 0.0], at));
        }
    }
    if let Some(p) = store.equipped(Category::Pets) {
        let w = Attach::World;
        match p.id {
            "bee" => {
                v.push(tone(w, [10.0, 8.0, 2.0], [3.4, 3.4, 4.6], p));
                for dz in [-0.6, 1.0] {
                    v.push(accent(w, [10.0, 8.0, 2.0 + dz], [3.5, 3.5, 0.8], p));
                }
                v.push(ColorBox::new(w, [10.0, 10.2, 2.0], [0.4, 0.2, 3.0], [235, 240, 248], [235, 240, 248]));
                v.push(ColorBox::new(w, [12.0, 10.2, 2.0], [0.4, 0.2, 3.0], [235, 240, 248], [235, 240, 248]));
            }
            "axolotl" => {
                v.push(tone(w, [10.0, 1.4, 2.0], [4.4, 2.8, 7.0], p));
                v.push(tone(w, [10.0, 2.4, 6.0], [5.0, 3.6, 3.6], p));
                for s in [-1.0f32, 1.0] {
                    for dy in [0.6, 1.6, 2.6] {
                        v.push(accent(w, [10.0 + s * 3.0, 2.0 + dy, 5.6], [1.6, 0.5, 0.5], p));
                    }
                    v.push(ColorBox::new(w, [10.0 + s * 1.2, 3.2, 7.9], [0.7, 0.7, 0.3], [38, 38, 43], [38, 38, 43]));
                }
            }
            _ => {
                v.push(tone(w, [10.0, 2.5, 2.0], [5.0, 5.0, 5.0], p));
                for s in [-1.0f32, 1.0] {
                    v.push(accent(w, [10.0 + s * 1.2, 3.3, 4.55], [0.9, 1.1, 0.2], p));
                }
            }
        }
    }
    v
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
