//! Wardrobe (board 03 of b5-wardrobe): capes, wings, hats, halos, pets and emotes. Reads and writes the same
//! `jello/cosmetics.json` the game does, for the selected profile (see `cosmetics.rs`), so what you pick here is what
//! the game shows the next time it starts.
//!
//! The preview is the 3D player wearing the skin from the Skins library and the game's own models: wings, halos, hats
//! and pets are the client's meshes (`cosmetics::models`) placed where the game puts them, drawn as jello-ui mesh
//! parts; the cape is the launcher's cape texture on the player's cape box. The tiles are the client's thumbnails of the
//! same models. Under the preview, the Wearing row shows the five slots: × takes one off, a click opens its tab.
use crate::cape_tex;
use crate::cosmetics::{self, CATEGORIES, Category, EmoteInfo, Item, Pose, WHEEL_SIZE, Wardrobe};
use crate::launcher::{Launcher, Screen};
use crate::shell::{self, Wall};
use jello_core::t;
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets::{self, ButtonKind};
use jello_ui::{Align, Color, Ease, Id, Image, MeshPart, Rect, SkinTexture, TextStyle, Ui, Xf};
use std::collections::HashMap;
use std::f32::consts::{FRAC_PI_2, PI, TAU};
use std::path::PathBuf;
use std::sync::Arc;

const WHITE: Color = Color::WHITE;
/// The dark ink on white pills, badges and ticks.
const INK: u32 = 0x12304A;
/// Front, side and back as the preview's yaw.
const VIEWS: [f32; 3] = [0.0, FRAC_PI_2, PI];
/// Looking down on the player a little, so a halo reads as a ring.
const PITCH: f32 = 0.22;
/// The five things you can wear, in the Wearing row (the same order as `CATEGORIES`).
const SLOTS: [Category; 5] = [Category::Capes, Category::Wings, Category::Hats, Category::Halos, Category::Pets];

pub struct WardrobeState {
    cat: usize,
    /// Jello's folder the file was loaded from: another profile, or this one on another version, has another.
    store: Option<(PathBuf, Wardrobe)>,
    /// The preview's turn, and where a drag started (pointer x, yaw).
    yaw: f32,
    drag: Option<(f32, f32)>,
    /// Front, side or back; none after a drag.
    view: Option<usize>,
    /// Wings open (in the air) or folded (on the ground).
    air: bool,
    msg: Option<(String, bool, Option<f32>)>,
    /// The emote the preview plays: key and the time it started.
    playing: Option<(&'static str, f32)>,
    /// Emote last clicked (what "Play an emote" plays).
    picked: Option<&'static str>,
    /// Drawn cape textures by item id.
    capes: HashMap<&'static str, Arc<SkinTexture>>,
    /// Tile pictures by item id, uploaded when first shown.
    thumbs: HashMap<&'static str, Option<Image>>,
}

impl WardrobeState {
    pub fn new() -> WardrobeState {
        WardrobeState {
            cat: 1,
            store: None,
            yaw: PI,
            drag: None,
            view: Some(2),
            air: true,
            msg: None,
            playing: None,
            picked: None,
            capes: HashMap::new(),
            thumbs: HashMap::new(),
        }
    }
}

enum Act {
    Cat(usize),
    Item(&'static Item),
    TakeOff(Category),
    Emote(&'static str),
    PlayEmote,
    TakeAllOff,
}

#[derive(Clone, Copy)]
enum Tile {
    None,
    Item(&'static Item),
    Emote(&'static EmoteInfo),
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    l.skins.ensure(&l.paths);
    // the Minecraft account's own skin, read as on the Skins screen
    crate::screens::skins::sync(l, ui);
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Flat);
    let mut go = l.sidebar(ui, Some(1), false, true);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);
    shell::page_title(ui, t!("wardrobe.title"), t!("wardrobe.subtitle"));

    // the selected profile's file
    let (folder, pname) = {
        let p = l.profiles.selected();
        (l.paths.jello_dir_for(p), p.name.clone())
    };
    let ws = &mut l.wardrobe;
    if ws.store.as_ref().is_none_or(|(from, _)| *from != folder) {
        let store = Wardrobe::open(&folder);
        ws.store = Some((folder, store));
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
    // the skin's idle sway, the halo's turn and the pets move
    ui.request_frame_in(1.0 / 30.0);
    let cat = CATEGORIES[ws.cat];
    let icons = &l.icons;
    let mut acts: Vec<Act> = Vec::new();
    let sz = ui.size();
    let store = &ws.store.as_ref().expect("loaded above").1;

    // ---- category pills (a dot where something is worn; the hovered one's line beside them)
    let xf = ui.rise(28.0, 0.1, 0.6, Ease::SPRING);
    ui.with_xf(xf, |ui| {
        let mut x = 262.0;
        let mut hint = None;
        for (i, c) in CATEGORIES.iter().enumerate() {
            let on = i == ws.cat;
            let worn = match c {
                Category::Emotes => !store.wheel().is_empty(),
                _ => store.equipped(*c).is_some(),
            };
            let ts = TextStyle::new(14.0, if on { Color::hex(INK) } else { WHITE }).weight(500);
            let tw = ui.measure(c.title(), &ts).ceil();
            let r = Rect::new(x, 96.0, tw + 32.0 + if worn { 13.0 } else { 0.0 }, 34.0);
            let id = Id::new("wd-cat").with(i);
            let resp = ui.interact(id, r);
            let h = ui.hover_t(id.with("h"), resp.hovered && !on);
            let fill = if on { Color::white(0.88) } else { Color::rgba(10, 28, 46, 0.42).lerp(Color::white(0.18), h) };
            ui.rect(r, &BoxStyle::solid(fill).radius(17.0).border(1.0, Color::white(0.38)));
            ui.text(Rect::new(x + 16.0, 96.0, tw + 1.0, 34.0), c.title(), &ts);
            if worn {
                let dot = if on { Color::hex(0x3D99F6) } else { Color::hex(0x6FB3FF) };
                ui.rect(Rect::new(x + 16.0 + tw + 7.0, 110.0, 6.0, 6.0), &BoxStyle::solid(dot).radius(3.0));
            }
            if resp.hovered {
                hint = Some(c.hint());
            }
            if resp.clicked {
                acts.push(Act::Cat(i));
            }
            x += r.w + 8.0;
        }
        if let Some(h) = hint {
            ui.text(Rect::new(x + 8.0, 96.0, (sz.x - 28.0 - x).max(0.0), 34.0), h, &TextStyle::new(12.0, Color::white(0.75)).ellipsis());
        }
    });

    // ---- left card: the player wearing everything
    let card = Rect::new(262.0, 146.0, 340.0, sz.y - 146.0 - 14.0);
    let cx = card.x + card.w * 0.5;
    let worn = l.skins.worn();
    let playing = ws.playing.filter(|(k, t0)| {
        let secs = cosmetics::emote(k).map_or(0.0, |e| e.seconds);
        now - t0 < if secs > 0.0 { secs } else { 3.0 }
    });
    if ws.playing.is_some() && playing.is_none() {
        ws.playing = None;
    }
    let xf = ui.rise(28.0, 0.15, 0.7, Ease::SPRING);
    ui.with_xf(xf, |ui| {
        ui.rect(card, &style::glass(18.0));
        let views = [t!("wardrobe.view.front"), t!("wardrobe.view.side"), t!("wardrobe.view.back")];
        if let Some(v) = segments(ui, Id::new("wd-view"), card.x + 14.0, card.y + 14.0, false, &views, ws.view) {
            ws.view = Some(v);
        }
        let poses = [t!("wardrobe.pose.ground"), t!("wardrobe.pose.air")];
        if let Some(p) = segments(ui, Id::new("wd-pose"), card.right() - 14.0, card.y + 14.0, true, &poses, Some(ws.air as usize)) {
            ws.air = p == 1;
        }

        // drag anywhere on the player to turn it; Front / Side / Back ease to that side
        let grab = ui.interact(Id::new("wd-turn"), Rect::new(card.x, card.y + 50.0, card.w, 360.0));
        if grab.held && ws.drag.is_none() {
            ws.drag = Some((ui.input.mouse.x, ws.yaw));
        }
        if let Some((x0, yaw0)) = ws.drag {
            if ui.input.down {
                ws.yaw = yaw0 + (ui.input.mouse.x - x0) * 0.012;
                ws.view = None;
            } else {
                ws.drag = None;
            }
        } else if let Some(v) = ws.view {
            let target = VIEWS[v] + ((ws.yaw - VIEWS[v]) / TAU).round() * TAU;
            ws.yaw += (target - ws.yaw) * (1.0 - (-ui.dt().min(0.1) * 9.0).exp());
        }
        let mut yaw = ws.yaw;
        // a little shuffle while an emote plays on the preview
        if let Some((_, t0)) = playing {
            yaw += ((now - t0) * 7.0).sin() * 0.3;
        }

        let mut model = l.skins.model(worn.as_ref().map(|s| s.id.as_str()), yaw, PITCH, now);
        model.cape = store.equipped(Category::Capes).map(|c| ws.capes.entry(c.id).or_insert_with(|| cape_tex::cape_texture(c)).clone());
        let (meshes, frame) = place(store, ws.air, now, model.cape.is_some());
        model.meshes = meshes;
        model.frame = frame;
        let art = Rect::new(card.x + 10.0, card.y + 52.0, card.w - 20.0, 320.0);

        // the turntable under the feet, its handle where the player faces (behind the player when it faces away)
        let fy = feet_y(frame, art);
        let (rx, ry) = (100.0, 22.0);
        ui.rect(Rect::new(cx - 46.0, fy - 4.0, 92.0, 8.0), &BoxStyle::solid(Color::black(0.16)).radius(4.0).shadow(0.0, 18.0, Color::black(0.35)));
        for k in 0..44 {
            let a = k as f32 / 44.0 * TAU;
            ui.rect(Rect::new(cx + a.cos() * rx - 1.5, fy + a.sin() * ry - 1.5, 3.0, 3.0), &BoxStyle::solid(Color::white(0.55)).radius(1.5));
        }
        let handle = Rect::new(cx + yaw.sin() * rx - 8.0, fy + yaw.cos() * ry - 8.0, 16.0, 16.0);
        let knob = BoxStyle::solid(WHITE).radius(8.0).shadow(1.0, 6.0, Color::black(0.3));
        if yaw.cos() < 0.0 {
            ui.rect(handle, &knob);
        }
        ui.player(Id::new("wd-player"), art, &model);
        if yaw.cos() >= 0.0 {
            ui.rect(handle, &knob);
        }
        ui.text(Rect::new(card.x, card.y + 398.0, card.w, 18.0), t!("wardrobe.drag"), &TextStyle::new(12.0, Color::white(0.75)).align(Align::Center));

        // what is worn: × takes it off, a click opens its tab
        let (bw, top) = (54.0, card.y + 432.0);
        let gap = (card.w - 32.0 - bw * SLOTS.len() as f32) / (SLOTS.len() - 1) as f32;
        let labels = [t!("wardrobe.slot.cape"), t!("wardrobe.slot.wings"), t!("wardrobe.slot.hat"), t!("wardrobe.slot.halo"), t!("wardrobe.slot.pet")];
        for (i, c) in SLOTS.iter().enumerate() {
            let b = Rect::new(card.x + 16.0 + i as f32 * (bw + gap), top, bw, bw);
            let id = Id::new("wd-slot").with(i);
            let resp = ui.interact(id, b);
            let h = ui.hover_t(id.with("h"), resp.hovered);
            let mut took_off = false;
            match store.equipped(*c) {
                Some(it) => {
                    ui.rect(b, &BoxStyle::solid(Color::white(0.88 + 0.1 * h)).radius(12.0));
                    if let Some(img) = thumbnail(&mut ws.thumbs, ui, it.id) {
                        ui.image(img, b.inset(2.0), [0.0, 0.0, 1.0, 1.0], WHITE, 10.0);
                    }
                    if resp.hovered || *c == cat {
                        let x = Rect::new(b.right() - 12.0, b.y - 6.0, 18.0, 18.0);
                        let xr = ui.interact(id.with("x"), x);
                        ui.rect(x, &BoxStyle::solid(Color::hex(INK)).radius(9.0));
                        ui.icon(&icons.close, x, 10.0, WHITE);
                        if xr.clicked {
                            acts.push(Act::TakeOff(*c));
                            took_off = true;
                        }
                    }
                }
                None => {
                    ui.rect(b, &BoxStyle::solid(Color::white(0.08 * h)).radius(12.0).border(2.0, Color::white(0.45)));
                    ui.text(b, "+", &TextStyle::new(20.0, Color::white(0.7)).align(Align::Center));
                }
            }
            if resp.clicked && !took_off {
                acts.push(Act::Cat(i));
            }
            ui.text(Rect::new(b.x - 12.0, b.bottom() + 4.0, bw + 24.0, 15.0), labels[i], &TextStyle::new(11.0, Color::white(0.8)).weight(500).align(Align::Center));
        }

        // where it is saved and when it shows, or what just happened
        let meta = card.y + 522.0;
        match &ws.msg {
            Some((m, err, _)) => {
                let c = if *err { Color::rgba(255, 205, 195, 1.0) } else { Color::white(0.85) };
                ui.text(Rect::new(card.x + 20.0, meta, card.w - 40.0, 40.0), m, &TextStyle::new(12.0, c).align(Align::Center).wrap().line(18.0));
            }
            None => {
                let small = TextStyle::new(12.0, Color::white(0.78)).align(Align::Center).ellipsis();
                ui.text(Rect::new(card.x + 20.0, meta, card.w - 40.0, 18.0), &t!("wardrobe.worn", count = store.equipped_count(), profile = pname.as_str()), &small);
                ui.text(Rect::new(card.x + 20.0, meta + 19.0, card.w - 40.0, 18.0), t!("wardrobe.next_start"), &small);
            }
        }

        let by = card.bottom() - 18.0 - 34.0;
        let (a, b) = (t!("wardrobe.play_emote"), t!("wardrobe.take_all_off"));
        let (wa, wb) = (widgets::button_width(ui, a, 16.0), widgets::button_width(ui, b, 16.0));
        let x0 = cx - (wa + wb + 10.0) * 0.5;
        if widgets::button(ui, Id::new("wd-play"), Rect::new(x0, by, wa, 34.0), a, ButtonKind::Glass).clicked {
            acts.push(Act::PlayEmote);
        }
        if widgets::button(ui, Id::new("wd-off"), Rect::new(x0 + wa + 10.0, by, wb, 34.0), b, ButtonKind::Glass).clicked {
            acts.push(Act::TakeAllOff);
        }
    });

    // ---- grid: "None" first, then the pictures of the real models (emotes: their colour and wheel slot)
    let gx = 618.0;
    let gw = sz.x - 20.0 - gx;
    let cols = 4usize;
    let tw = ((gw - 12.0 * (cols as f32 - 1.0)) / cols as f32).floor();
    let th = tw + 18.0;
    let tiles: Vec<Tile> = match cat {
        Category::Emotes => cosmetics::EMOTES.iter().map(Tile::Emote).collect(),
        _ => std::iter::once(Tile::None).chain(cosmetics::items_of(cat).map(Tile::Item)).collect(),
    };
    let rows = tiles.len().div_ceil(cols);
    let view = Rect::new(gx - 4.0, 138.0, gw + 8.0, sz.y - 20.0 - 138.0);
    let content_h = 8.0 + rows as f32 * (th + 12.0) - 12.0 + 8.0;
    let xf = ui.rise(28.0, 0.25, 0.7, Ease::SPRING);
    let wheel = store.wheel();
    ui.with_xf(xf, |ui| {
        widgets::scroll_view(ui, Id::new("wd-grid").with(ws.cat), view, content_h, |ui, off| {
            for (i, tile) in tiles.iter().enumerate() {
                let (col, row) = (i % cols, i / cols);
                let r = Rect::new(gx + col as f32 * (tw + 12.0), 146.0 + row as f32 * (th + 12.0) - off, tw, th);
                if r.bottom() < view.y - 8.0 || r.y > view.bottom() + 8.0 {
                    continue;
                }
                let id = Id::new("wd-tile").with((ws.cat, i));
                let resp = ui.interact(id, r);
                let (name, on) = match tile {
                    Tile::None => (t!("wardrobe.none"), store.equipped(cat).is_none()),
                    Tile::Item(it) => (it.name, store.equipped(cat).is_some_and(|w| w.id == it.id)),
                    Tile::Emote(e) => (e.name, wheel.iter().any(|k| k == e.key)),
                };
                let lift = ui.tween(id.with("lift"), if resp.hovered && !on { -4.0 } else { 0.0 }, 0.2, Ease::SPRING);
                if resp.clicked {
                    acts.push(match tile {
                        Tile::None => Act::TakeOff(cat),
                        Tile::Item(it) => Act::Item(it),
                        Tile::Emote(e) => Act::Emote(e.key),
                    });
                }
                ui.with_xf(Xf::offset(0.0, lift), |ui| {
                    if on {
                        ui.rect(r, &BoxStyle::solid(Color::white(0.3)).radius(16.0).border(2.0, WHITE));
                    } else {
                        ui.rect(r, &style::glass(16.0));
                    }
                    let side = tw - 26.0;
                    let pic = Rect::new(r.x + 13.0, r.y + 4.0, side, side);
                    match tile {
                        Tile::None => none_mark(ui, pic),
                        Tile::Item(it) => {
                            if let Some(img) = thumbnail(&mut ws.thumbs, ui, it.id) {
                                ui.image(img, pic, [0.0, 0.0, 1.0, 1.0], WHITE, 0.0);
                            }
                        }
                        Tile::Emote(e) => {
                            let c = Rect::new(r.x + (r.w - 64.0) * 0.5, pic.y + (side - 64.0) * 0.5, 64.0, 64.0);
                            ui.rect(c, &BoxStyle::gradient(180.0, Color::hex(e.color), Color::hex(e.color)).radius(32.0).highlight(0.5, 0.0).shadow(6.0, 16.0, Color::black(0.25)));
                            let order = wheel.iter().position(|k| k == e.key).map_or(String::new(), |p| (p + 1).to_string());
                            ui.text(c, &order, &TextStyle::new(22.0, WHITE).weight(600).align(Align::Center));
                        }
                    }
                    ui.text(Rect::new(r.x + 8.0, r.bottom() - 14.0 - 19.0, r.w - 16.0, 19.0), name, &TextStyle::new(14.0, WHITE).weight(500).align(Align::Center).ellipsis());
                    if on {
                        let b = Rect::new(r.right() - 10.0 - 22.0, r.y + 10.0, 22.0, 22.0);
                        ui.rect(b, &BoxStyle::solid(WHITE).radius(11.0));
                        ui.icon(&icons.check, b, 12.0, Color::hex(INK));
                    }
                });
            }
        });
    });

    // ---- apply
    for a in acts {
        apply(l, ui, a, &pname);
    }
    shell::window_chrome(ui, tb);
    go
}

/// A tile's picture, decoded and uploaded the first time it shows.
fn thumbnail(thumbs: &mut HashMap<&'static str, Option<Image>>, ui: &mut Ui, id: &'static str) -> Option<Image> {
    *thumbs.entry(id).or_insert_with(|| {
        let img = image::load_from_memory_with_format(cosmetics::thumbnail(id)?, image::ImageFormat::Png).ok()?.to_rgba8();
        let (w, h) = img.dimensions();
        Some(ui.upload_image(img.into_raw(), w, h))
    })
}

/// "None": a circle with a slash through it.
fn none_mark(ui: &mut Ui, pic: Rect) {
    let (cx, cy, r) = (pic.x + pic.w * 0.5, pic.y + pic.h * 0.5, pic.w * 0.19);
    let ink = Color::white(0.6);
    ui.rect(Rect::new(cx - r, cy - r, r * 2.0, r * 2.0), &BoxStyle::solid(Color::TRANSPARENT).radius(r).border(3.0, ink));
    let steps = (r * 1.4) as i32;
    for k in -steps..=steps {
        let d = k as f32 / steps as f32 * r * 0.707;
        ui.rect(Rect::new(cx + d - 1.5, cy - d - 1.5, 3.0, 3.0), &BoxStyle::solid(ink).radius(1.5));
    }
}

/// A small segmented control on glass: `x` is its left edge, or its right edge when `right`. Returns the index clicked.
fn segments(ui: &mut Ui, id: Id, x: f32, y: f32, right: bool, opts: &[&str], sel: Option<usize>) -> Option<usize> {
    let measure = TextStyle::new(12.0, WHITE).weight(500);
    let widths: Vec<f32> = opts.iter().map(|o| ui.measure(o, &measure).ceil() + 22.0).collect();
    let total = widths.iter().sum::<f32>() + 2.0 * (opts.len() as f32 - 1.0) + 6.0;
    let x0 = if right { x - total } else { x };
    ui.rect(Rect::new(x0, y, total, 32.0), &BoxStyle::solid(Color::white(0.14)).radius(16.0).border(1.0, Color::white(0.25)));
    let mut at = x0 + 3.0;
    let mut out = None;
    for (i, o) in opts.iter().enumerate() {
        let r = Rect::new(at, y + 3.0, widths[i], 26.0);
        let resp = ui.interact(id.with(i), r);
        let on = sel == Some(i);
        let h = ui.hover_t(id.with(("h", i)), resp.hovered && !on);
        if on {
            ui.rect(r, &BoxStyle::solid(Color::white(0.9)).radius(13.0));
        } else if h > 0.001 {
            ui.rect(r, &BoxStyle::solid(Color::white(0.12 * h)).radius(13.0));
        }
        let color = if on { Color::hex(INK) } else { Color::white(0.85) };
        ui.text(r, o, &TextStyle::new(12.0, color).weight(500).align(Align::Center));
        if resp.clicked {
            out = Some(i);
        }
        at += widths[i] + 2.0;
    }
    out
}

/// Where the feet (model y 0) are on screen in `art` for a model framed by `frame` (see `model3d::Cam`).
fn feet_y(frame: [f32; 3], art: Rect) -> f32 {
    let t = 13.0f32.to_radians().tan();
    let [y0, y1, half_w] = frame;
    let dist = ((y1 - y0) * 0.5 / t).max(half_w / (t * art.w / art.h)) * 1.03;
    let centre = (y0 + y1) * 0.5;
    art.y + art.h * 0.5 + centre * PITCH.cos() / (t * dist) * art.h * 0.5
}

/// The worn models where the game puts them (`CosmeticsLayer` in the client) at `time` seconds, and the camera frame
/// (lowest y, highest y, half the width) that holds them.
fn place(store: &Wardrobe, air: bool, time: f32, cape: bool) -> (Vec<MeshPart>, [f32; 3]) {
    let models = cosmetics::models();
    let mut out = Vec::new();
    let mut frame = [-0.5f32, 32.6, 11.0];
    let mut put = |id: &str, offset: [f32; 3], rot: [f32; 3]| {
        for s in models.of(id) {
            if s.pose != Pose::Always && (s.pose == Pose::Air) != air {
                continue;
            }
            out.push(s.part.clone().placed(offset, rot));
            // a turn about y keeps the reach from the middle; the frame takes the widest reach either way
            let reach = s.hi[0].max(-s.lo[0]).max(s.hi[2]).max(-s.lo[2]);
            frame[0] = frame[0].min(offset[1] + s.lo[1] - 0.5);
            frame[1] = frame[1].max(offset[1] + s.hi[1] + 1.0);
            frame[2] = frame[2].max(offset[0].abs() + reach + 1.0);
        }
    };
    let hat = store.equipped(Category::Hats);
    // wings and hats hang from the neck; wings sit further back over a cape
    if let Some(w) = store.equipped(Category::Wings) {
        put(w.id, [0.0, 24.0, if cape { -1.1 } else { 0.0 }], [0.0; 3]);
    }
    if let Some(h) = hat {
        put(h.id, [0.0, 24.0, 0.0], [0.0; 3]);
    }
    // the halo above the head (higher over a hat), bobbing, turning slowly and tipped a little
    if let Some(h) = store.equipped(Category::Halos) {
        let up = cosmetics::halo_height(hat) - (time * 2.2).sin() * 0.55;
        put(h.id, [0.0, 24.0 + up, 0.0], [0.12, -time * 0.6, 0.0]);
    }
    // the pet beside the feet: the slime hops, the bee hovers
    if let Some(p) = store.equipped(Category::Pets) {
        let hop = if p.id == "slime" { (time * 2.6).sin().abs() * 2.2 } else { 0.0 };
        let hover = if cosmetics::flies(p) { 9.0 + (time * 2.0).sin() * 1.2 } else { 0.0 };
        put(p.id, [-12.5, hop + hover, -4.0], [0.0, -0.45, 0.0]);
    }
    (out, frame)
}

fn apply(l: &mut Launcher, ui: &mut Ui, a: Act, pname: &str) {
    let ws = &mut l.wardrobe;
    let say = |ws: &mut WardrobeState, t: String, err: bool| ws.msg = Some((t, err, None));
    let failed = |e: std::io::Error| t!("wardrobe.save_failed", error = e.to_string());
    let Some((_, store)) = ws.store.as_mut() else { return };
    match a {
        Act::Cat(i) => ws.cat = i,
        Act::Item(it) => {
            let wearing = store.equipped(it.category).is_none_or(|w| w.id != it.id);
            if let Err(e) = store.toggle(it) {
                say(ws, failed(e), true);
            } else if wearing && it.category == Category::Wings {
                // show them open, from behind
                ws.air = true;
                if ws.view == Some(0) {
                    ws.view = Some(2);
                }
            }
        }
        Act::TakeOff(c) => {
            if let Err(e) = store.take_off(c) {
                say(ws, failed(e), true);
            }
        }
        Act::Emote(key) => {
            ws.picked = Some(key);
            match store.toggle_wheel(key) {
                Ok(true) => {}
                Ok(false) => say(ws, t!("wardrobe.wheel_full", size = WHEEL_SIZE), true),
                Err(e) => say(ws, failed(e), true),
            }
            ws.playing = Some((key, ui.time()));
        }
        Act::PlayEmote => {
            let wheel = store.wheel();
            let key = ws.picked.or_else(|| wheel.first().and_then(|k| cosmetics::emote(k)).map(|e| e.key)).unwrap_or("wave");
            ws.playing = Some((key, ui.time()));
            let name = cosmetics::emote(key).map_or(key, |e| e.name);
            say(ws, t!("wardrobe.playing", name = name), false);
        }
        Act::TakeAllOff => {
            if let Err(e) = store.take_all_off() {
                say(ws, failed(e), true);
            } else {
                say(ws, t!("wardrobe.took_all_off", profile = pname), false);
            }
        }
    }
}
