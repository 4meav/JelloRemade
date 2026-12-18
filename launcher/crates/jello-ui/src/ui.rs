//! The `Ui` object: one per window. Screens call its drawing methods every frame (immediate mode);
//! it records instances and text for the renderer and keeps animation / focus state between frames.
use crate::anim::{Ease, Tween};
use crate::geom::{Color, Rect, Vec2, vec2};
use crate::icons::{ATLAS_SIZE, Icon, IconCache};
use crate::input::Input;
use crate::model3d::PlayerModel;
use crate::style::BoxStyle;
use crate::text::{Align, TextStyle, TextSys, VAlign};
use bytemuck::{Pod, Zeroable};
use std::collections::HashMap;
use std::hash::{DefaultHasher, Hash, Hasher};

/// Texture handle inside the renderer. 0 and 1 are reserved (white, icon atlas).
pub type Tex = u32;
pub const TEX_WHITE: Tex = 0;
pub const TEX_ICONS: Tex = 1;
/// Handles at or above this are "virtual": made by [`Ui::upload_image`] and mapped to a real texture
/// when the frame is rendered.
pub const TEX_VIRTUAL: Tex = 0x4000_0000;

/// An image queued by [`Ui::upload_image`], created on the GPU at the start of the next render.
pub(crate) struct ImageUpload {
    pub tex: Tex,
    pub rgba: Vec<u8>,
    pub w: u32,
    pub h: u32,
}

/// A decoded image living on the GPU. `w`/`h` are source pixels.
#[derive(Clone, Copy, Debug)]
pub struct Image {
    pub tex: Tex,
    pub w: f32,
    pub h: f32,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Platform {
    Windows,
    Mac,
    /// GNOME, KDE and the rest: Jello draws round window buttons on the right.
    Linux,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Cursor {
    Default,
    Pointer,
    Text,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum WindowCmd {
    Minimize,
    ToggleMaximize,
    Close,
    DragMove,
    /// Un-minimise, show and focus the window (used when the game ends and the launcher was hidden).
    Restore,
}

#[derive(Clone, Copy, PartialEq, Eq, Hash, Debug)]
pub struct Id(pub u64);

impl Id {
    pub fn new(s: &str) -> Id {
        let mut h = DefaultHasher::new();
        s.hash(&mut h);
        Id(h.finish())
    }
    pub fn with<T: Hash>(self, t: T) -> Id {
        let mut h = DefaultHasher::new();
        self.0.hash(&mut h);
        t.hash(&mut h);
        Id(h.finish())
    }
}

/// What a widget reports about the pointer this frame.
#[derive(Clone, Copy, Debug, Default)]
pub struct Response {
    pub hovered: bool,
    /// Held down (pressed inside and still down).
    pub held: bool,
    pub clicked: bool,
}

#[repr(C)]
#[derive(Clone, Copy, Pod, Zeroable, Default)]
pub struct Inst {
    pub rect: [f32; 4],
    pub clip: [f32; 4],
    pub c0: [f32; 4],
    pub c1: [f32; 4],
    pub c2: [f32; 4],
    pub border: [f32; 4],
    pub shadow: [f32; 4],
    pub uv: [f32; 4],
    pub p0: [f32; 4],
    pub p1: [f32; 4],
    pub p2: [f32; 4],
}

pub(crate) struct Cmd {
    pub tex: Tex,
    pub start: u32,
    pub count: u32,
}

pub(crate) struct TextItem {
    pub key: u64,
    pub x: f32,
    pub y: f32,
    pub clip: [i32; 4],
    pub color: [u8; 4],
}

#[derive(Default)]
pub(crate) struct Layer {
    pub insts: Vec<Inst>,
    pub cmds: Vec<Cmd>,
    pub texts: Vec<TextItem>,
}

impl Layer {
    fn push(&mut self, inst: Inst, tex: Tex) {
        let i = self.insts.len() as u32;
        self.insts.push(inst);
        match self.cmds.last_mut() {
            Some(c) if c.tex == tex => c.count += 1,
            _ => self.cmds.push(Cmd { tex, start: i, count: 1 }),
        }
    }
}

#[derive(Default)]
pub(crate) struct FrameData {
    pub backdrop: Layer,
    pub layers: Vec<Layer>,
    /// 3D player models to draw off-screen before the main pass; the layers refer to them by `MODEL_TEX_BASE + index`.
    pub models: Vec<ModelJob>,
}

/// Texture ids at or above this are not textures but off-screen models (`FrameData::models`).
// Above the virtual image range (`TEX_VIRTUAL`, 0x4000_0000 up) that `Ui::upload_image` hands out.
pub(crate) const MODEL_TEX_BASE: Tex = 0x6000_0000;

pub(crate) struct ModelJob {
    pub key: u64,
    pub w: u32,
    pub h: u32,
    pub hash: u64,
    pub model: PlayerModel,
}

/// A transform applied to everything drawn inside `Ui::with_xf`: scale about `origin`, then move by
/// `offset`, and fade by `alpha`. This is what `jIn`, `jUp` and `jSide` are built from.
#[derive(Clone, Copy, Debug)]
pub struct Xf {
    pub origin: Vec2,
    pub scale: f32,
    pub offset: Vec2,
    pub alpha: f32,
}

impl Xf {
    pub const IDENTITY: Xf = Xf { origin: vec2(0.0, 0.0), scale: 1.0, offset: vec2(0.0, 0.0), alpha: 1.0 };
    pub fn offset(dx: f32, dy: f32) -> Xf {
        Xf { offset: vec2(dx, dy), ..Xf::IDENTITY }
    }
    pub fn fade(alpha: f32) -> Xf {
        Xf { alpha, ..Xf::IDENTITY }
    }
    pub fn scale_about(origin: Vec2, scale: f32) -> Xf {
        Xf { origin, scale, ..Xf::IDENTITY }
    }
}

#[derive(Clone, Copy)]
struct Aff {
    s: f32,
    tx: f32,
    ty: f32,
    a: f32,
}

#[derive(Default, Clone, Copy)]
pub(crate) struct ScrollState {
    pub offset: f32,
    pub target: f32,
    pub drag: Option<f32>,
}

pub struct Ui {
    // frame context
    size: Vec2,
    scale: f32,
    time: f32,
    dt: f32,
    screen_t0: f32,
    pub input: Input,
    pub platform: Platform,
    pub maximized: bool,
    reduced_motion: bool,

    // output
    frame: FrameData,
    cur: usize,
    in_backdrop: bool,
    pub(crate) text: TextSys,
    pub(crate) icons: IconCache,

    // stacks
    aff: Aff,
    aff_stack: Vec<Aff>,
    clips: Vec<[f32; 4]>,

    // persistent state
    tweens: HashMap<Id, Tween>,
    pub(crate) scrolls: HashMap<Id, ScrollState>,
    pub(crate) active: Option<Id>,
    pub focus: Option<Id>,
    pub(crate) fields: HashMap<Id, usize>,
    animating: bool,
    wake_in: Option<f32>,
    pub(crate) cursor: Cursor,
    pub(crate) cmds: Vec<WindowCmd>,
    pub(crate) clipboard_req: Option<String>,
    pub(crate) image_uploads: Vec<ImageUpload>,
    pub(crate) image_frees: Vec<Tex>,
    next_virtual: Tex,
    last_time: f32,
    /// [`Ui::tip`]: the label waiting to be drawn above everything, and the widget the pointer rests on.
    tip: Option<(String, Rect, f32)>,
    tip_hover: Option<(Id, f32)>,
    /// `JELLO_TEXT_OVERFLOW=1`: report text that does not fit its box (see `check_overflow`).
    overflow_check: bool,
    overflow_seen: std::collections::HashSet<String>,
}

impl Ui {
    pub fn new(platform: Platform) -> Ui {
        Ui {
            size: vec2(1280.0, 800.0),
            scale: 1.0,
            time: 0.0,
            dt: 0.016,
            screen_t0: 0.0,
            input: Input::default(),
            platform,
            maximized: false,
            reduced_motion: false,
            frame: FrameData::default(),
            cur: 0,
            in_backdrop: false,
            text: TextSys::new(),
            icons: IconCache::new(),
            aff: Aff { s: 1.0, tx: 0.0, ty: 0.0, a: 1.0 },
            aff_stack: Vec::new(),
            clips: Vec::new(),
            tweens: HashMap::new(),
            scrolls: HashMap::new(),
            active: None,
            focus: None,
            fields: HashMap::new(),
            animating: false,
            wake_in: None,
            cursor: Cursor::Default,
            cmds: Vec::new(),
            clipboard_req: None,
            image_uploads: Vec::new(),
            image_frees: Vec::new(),
            next_virtual: TEX_VIRTUAL,
            last_time: 0.0,
            tip: None,
            tip_hover: None,
            overflow_check: std::env::var_os("JELLO_TEXT_OVERFLOW").is_some_and(|v| v == "1"),
            overflow_seen: std::collections::HashSet::new(),
        }
    }

    // ---- frame lifecycle (called by the window loop / snapshot code) --------------------------

    pub fn begin_frame(&mut self, size: Vec2, scale: f32, time: f32, input: Input, maximized: bool) {
        self.size = size;
        self.scale = scale;
        self.dt = (time - self.last_time).clamp(0.0, 0.1);
        self.last_time = time;
        self.time = time;
        self.input = input;
        self.maximized = maximized;
        if !self.input.down && !self.input.released {
            self.active = None;
        }
        self.frame = FrameData { backdrop: Layer::default(), layers: vec![Layer::default()], models: Vec::new() };
        self.cur = 0;
        self.in_backdrop = false;
        self.aff = Aff { s: 1.0, tx: 0.0, ty: 0.0, a: 1.0 };
        self.aff_stack.clear();
        self.clips.clear();
        self.clips.push([0.0, 0.0, size.x * scale, size.y * scale]);
        self.animating = false;
        self.wake_in = None;
        self.cursor = Cursor::Default;
        self.cmds.clear();
        self.text.begin_frame();
    }

    /// True if something is mid-animation and the next frame should be drawn straight away.
    pub fn animating(&self) -> bool {
        self.animating
    }
    /// Seconds until the next frame is needed even without input (e.g. a pulsing dot), if any.
    pub fn wake_in(&self) -> Option<f32> {
        self.wake_in
    }
    pub fn cursor(&self) -> Cursor {
        self.cursor
    }
    pub fn take_window_cmds(&mut self) -> Vec<WindowCmd> {
        std::mem::take(&mut self.cmds)
    }
    pub fn take_clipboard_request(&mut self) -> Option<String> {
        self.clipboard_req.take()
    }
    pub(crate) fn take_frame(&mut self) -> FrameData {
        if let Some((text, anchor, k)) = self.tip.take() {
            self.draw_tip(&text, anchor, k);
        }
        std::mem::take(&mut self.frame)
    }

    // ---- context -------------------------------------------------------------------------------

    /// Window size in logical px.
    pub fn size(&self) -> Vec2 {
        self.size
    }
    pub fn scale(&self) -> f32 {
        self.scale
    }
    pub fn time(&self) -> f32 {
        self.time
    }
    pub fn dt(&self) -> f32 {
        self.dt
    }
    pub fn font_names(&self) -> (&str, &str) {
        (&self.text.sans_name, &self.text.mono_name)
    }
    /// Restart the entrance animations (call when switching screens).
    pub fn restart_entrance(&mut self) {
        self.screen_t0 = self.time;
    }
    /// Seconds since `restart_entrance` (or since start).
    pub fn screen_time(&self) -> f32 {
        self.time - self.screen_t0
    }
    pub fn set_reduced_motion(&mut self, on: bool) {
        self.reduced_motion = on;
    }
    pub fn reduced_motion(&self) -> bool {
        self.reduced_motion
    }
    pub fn request_frame_in(&mut self, secs: f32) {
        self.wake_in = Some(self.wake_in.map_or(secs, |w| w.min(secs)));
    }
    pub fn window_cmd(&mut self, c: WindowCmd) {
        self.cmds.push(c);
    }
    pub fn set_cursor(&mut self, c: Cursor) {
        self.cursor = c;
    }
    pub fn copy_to_clipboard(&mut self, s: String) {
        self.clipboard_req = Some(s);
    }

    /// Hand the renderer an RGBA8 image (straight alpha, no mips) from inside a frame. The returned
    /// handle can be drawn right away, in this same frame; the pixels reach the GPU when it renders.
    /// Use [`Ui::free_image`] when it is no longer needed (nothing frees it by itself).
    pub fn upload_image(&mut self, rgba: Vec<u8>, w: u32, h: u32) -> Image {
        let tex = self.next_virtual;
        self.next_virtual += 1;
        self.image_uploads.push(ImageUpload { tex, rgba, w, h });
        Image { tex, w: w as f32, h: h as f32 }
    }

    /// Release an image made by [`Ui::upload_image`]. Drawing it afterwards shows a blank box.
    pub fn free_image(&mut self, img: Image) {
        if img.tex >= TEX_VIRTUAL {
            self.image_frees.push(img.tex);
        }
    }

    // ---- animation -----------------------------------------------------------------------------

    /// Ease a value towards `target`. The first call returns `target` immediately.
    pub fn tween(&mut self, id: Id, target: f32, dur: f32, ease: Ease) -> f32 {
        let now = self.time;
        let dur = if self.reduced_motion { 0.0 } else { dur };
        let tw = self.tweens.entry(id).or_insert(Tween { from: target, to: target, start: now, dur: 0.0, ease });
        if (tw.to - target).abs() > 1e-6 {
            *tw = Tween { from: tw.at(now), to: target, start: now, dur, ease };
        }
        let v = tw.at(now);
        if !tw.done(now) {
            self.animating = true;
        }
        v
    }

    /// 0..1 hover amount with the standard 140 ms transition.
    pub fn hover_t(&mut self, id: Id, hovered: bool) -> f32 {
        self.tween(id.with("hov"), if hovered { 1.0 } else { 0.0 }, 0.14, Ease::EASE)
    }

    /// Progress of an entrance animation that started `delay` s after the screen appeared.
    /// Returns the eased value (can overshoot 1 with `Ease::SPRING`); 1 when finished.
    pub fn enter(&mut self, delay: f32, dur: f32, ease: Ease) -> f32 {
        self.progress(self.screen_t0, delay, dur, ease)
    }

    /// Like [`enter`](Self::enter) but relative to an arbitrary start time (e.g. when a list was rebuilt).
    pub fn progress(&mut self, since: f32, delay: f32, dur: f32, ease: Ease) -> f32 {
        if self.reduced_motion {
            return 1.0;
        }
        let t = self.time - since - delay;
        if t < dur {
            self.animating = true;
        }
        if t >= dur {
            return 1.0;
        }
        ease.apply((t / dur).max(0.0)) * if t < 0.0 { 0.0 } else { 1.0 }
    }

    /// `jIn`: scale 0.93 -> 1 about `origin` (usually the element centre) with a fade.
    pub fn pop(&mut self, origin: Vec2, delay: f32, dur: f32) -> Xf {
        let e = self.enter(delay, dur, Ease::SPRING);
        Xf { origin, scale: 0.93 + 0.07 * e, offset: vec2(0.0, 0.0), alpha: e.clamp(0.0, 1.0) }
    }
    /// `jUp`: rise `px` while fading in.
    pub fn rise(&mut self, px: f32, delay: f32, dur: f32, ease: Ease) -> Xf {
        let e = self.enter(delay, dur, ease);
        Xf { origin: vec2(0.0, 0.0), scale: 1.0, offset: vec2(0.0, px * (1.0 - e)), alpha: e.clamp(0.0, 1.0) }
    }
    /// `rise` relative to a custom start time.
    pub fn rise_since(&mut self, since: f32, px: f32, delay: f32, dur: f32, ease: Ease) -> Xf {
        let e = self.progress(since, delay, dur, ease);
        Xf { origin: vec2(0.0, 0.0), scale: 1.0, offset: vec2(0.0, px * (1.0 - e)), alpha: e.clamp(0.0, 1.0) }
    }
    /// `jSide`: slide in from the left by `px` while fading in.
    pub fn side(&mut self, px: f32, delay: f32, dur: f32, ease: Ease) -> Xf {
        let e = self.enter(delay, dur, ease);
        Xf { origin: vec2(0.0, 0.0), scale: 1.0, offset: vec2(-px * (1.0 - e), 0.0), alpha: e.clamp(0.0, 1.0) }
    }

    pub fn with_xf(&mut self, xf: Xf, f: impl FnOnce(&mut Ui)) {
        self.aff_stack.push(self.aff);
        let p = self.aff;
        self.aff = Aff {
            s: p.s * xf.scale,
            tx: p.s * (xf.origin.x * (1.0 - xf.scale) + xf.offset.x) + p.tx,
            ty: p.s * (xf.origin.y * (1.0 - xf.scale) + xf.offset.y) + p.ty,
            a: p.a * xf.alpha,
        };
        f(self);
        self.aff = self.aff_stack.pop().unwrap();
    }

    pub fn with_clip(&mut self, r: Rect, f: impl FnOnce(&mut Ui)) {
        let (pr, _) = self.map_rect(r, false);
        let top = *self.clips.last().unwrap();
        let c = [pr.x.max(top[0]), pr.y.max(top[1]), pr.right().min(top[2]), pr.bottom().min(top[3])];
        self.clips.push(c);
        f(self);
        self.clips.pop();
    }

    // ---- layers --------------------------------------------------------------------------------

    /// Start a new layer: everything drawn after this (boxes and text) is above everything before.
    pub fn layer(&mut self) {
        self.frame.layers.push(Layer::default());
        self.cur = self.frame.layers.len() - 1;
    }

    /// Draw into the backdrop: the wallpaper that glass panels blur. Boxes and images only.
    pub fn backdrop(&mut self, f: impl FnOnce(&mut Ui)) {
        let was = self.in_backdrop;
        self.in_backdrop = true;
        f(self);
        self.in_backdrop = was;
    }

    fn target(&mut self) -> &mut Layer {
        if self.in_backdrop { &mut self.frame.backdrop } else { &mut self.frame.layers[self.cur] }
    }

    // ---- coordinate helpers --------------------------------------------------------------------

    /// Logical rect -> physical px rect after the current transform, plus accumulated alpha.
    fn map_rect(&self, r: Rect, snap: bool) -> (Rect, f32) {
        let a = self.aff;
        let k = self.scale;
        let (mut x0, mut y0, mut x1, mut y1) = ((r.x * a.s + a.tx) * k, (r.y * a.s + a.ty) * k, ((r.x + r.w) * a.s + a.tx) * k, ((r.y + r.h) * a.s + a.ty) * k);
        if snap && (a.s - 1.0).abs() < 1e-4 {
            x0 = x0.round();
            y0 = y0.round();
            x1 = x1.round();
            y1 = y1.round();
        }
        (Rect::new(x0, y0, x1 - x0, y1 - y0), a.a)
    }

    /// Pointer position in the local (transformed) logical space.
    pub fn mouse(&self) -> Vec2 {
        let a = self.aff;
        vec2((self.input.mouse.x - a.tx) / a.s, (self.input.mouse.y - a.ty) / a.s)
    }

    /// Is the pointer over `r` (in current local coordinates) and inside the current clip?
    pub fn hovered(&self, r: Rect) -> bool {
        if !self.input.mouse_inside {
            return false;
        }
        let c = self.clips.last().unwrap();
        let m = self.input.mouse * self.scale;
        if m.x < c[0] || m.y < c[1] || m.x >= c[2] || m.y >= c[3] {
            return false;
        }
        r.contains(self.mouse())
    }

    /// Standard press/click logic for a rectangular widget.
    pub fn interact(&mut self, id: Id, r: Rect) -> Response {
        let hov = self.hovered(r);
        if hov && self.input.pressed {
            self.active = Some(id);
            self.focus = None;
        }
        let mine = self.active == Some(id);
        let held = mine && self.input.down && hov;
        let clicked = mine && self.input.released && hov;
        if hov {
            self.cursor = Cursor::Pointer;
        }
        Response { hovered: hov, held, clicked }
    }

    // ---- drawing -------------------------------------------------------------------------------

    fn clip_now(&self) -> [f32; 4] {
        *self.clips.last().unwrap()
    }

    /// Draw a styled rounded box.
    pub fn rect(&mut self, r: Rect, s: &BoxStyle) {
        let (pr, a) = self.map_rect(r, true);
        if a <= 0.001 || pr.w <= 0.0 || pr.h <= 0.0 {
            return;
        }
        let k = self.scale * self.aff.s;
        let inst = Inst {
            rect: [pr.x, pr.y, pr.w, pr.h],
            clip: self.clip_now(),
            c0: s.fill[0].0,
            c1: s.fill[1].0,
            c2: s.fill[2].0,
            border: s.border.0,
            shadow: s.shadow.0,
            uv: [0.0; 4],
            p0: [s.radius * k, s.border_w * self.scale, 0.0, a],
            p1: [s.angle.to_radians(), s.mid, s.shadow_blur * 0.5 * k, s.shadow_dy * k],
            p2: [s.hi_top, s.hi_bot, s.backdrop_sat, self.scale],
        };
        self.target().push(inst, TEX_WHITE);
    }

    /// Draw (part of) an image into `dst`. `uv` is `[u0, v0, u1, v1]` in 0..1.
    pub fn image(&mut self, img: Image, dst: Rect, uv: [f32; 4], tint: Color, radius: f32) {
        let (pr, a) = self.map_rect(dst, true);
        if a <= 0.001 || pr.w <= 0.0 || pr.h <= 0.0 {
            return;
        }
        let k = self.scale * self.aff.s;
        let inst = Inst {
            rect: [pr.x, pr.y, pr.w, pr.h],
            clip: self.clip_now(),
            c0: tint.0,
            uv,
            p0: [radius * k, 0.0, 1.0, a],
            ..Default::default()
        };
        self.target().push(inst, img.tex);
    }

    /// Draw a 3D player model into `rect`. `id` names the off-screen target (one per model on screen), which is
    /// only drawn again when the model, its size or the skin changes.
    pub fn player(&mut self, id: Id, rect: Rect, m: &PlayerModel) {
        let (pr, a) = self.map_rect(rect, true);
        if a <= 0.001 || self.in_backdrop {
            return;
        }
        let (w, h) = (pr.w.round() as u32, pr.h.round() as u32);
        if w < 4 || h < 4 {
            return;
        }
        let tex = MODEL_TEX_BASE + self.frame.models.len() as Tex;
        self.frame.models.push(ModelJob { key: id.0, w, h, hash: m.hash(w, h), model: m.clone() });
        let inst = Inst { rect: [pr.x.round(), pr.y.round(), w as f32, h as f32], clip: self.clip_now(), c0: Color::WHITE.0, uv: [0.0, 0.0, 1.0, 1.0], p0: [0.0, 0.0, 3.0, a], ..Default::default() };
        self.target().push(inst, tex);
    }

    /// Draw the whole image stretched into `dst`.
    pub fn image_fit(&mut self, img: Image, dst: Rect) {
        self.image(img, dst, [0.0, 0.0, 1.0, 1.0], Color::WHITE, 0.0);
    }

    /// Draw a vector icon, `size` logical px square, centred in `r`.
    pub fn icon(&mut self, icon: &Icon, r: Rect, size: f32, color: Color) {
        let a = self.aff;
        let px = ((size * a.s * self.scale).round() as u32).max(1);
        let c = r.center();
        let cx = (c.x * a.s + a.tx) * self.scale;
        let cy = (c.y * a.s + a.ty) * self.scale;
        let (x, y) = ((cx - px as f32 * 0.5).round(), (cy - px as f32 * 0.5).round());
        let Some((ax, ay)) = self.icons.get(icon, px) else { return };
        if a.a <= 0.001 {
            return;
        }
        let n = ATLAS_SIZE as f32;
        let inst = Inst {
            rect: [x, y, px as f32, px as f32],
            clip: self.clip_now(),
            c0: color.0,
            uv: [ax as f32 / n, ay as f32 / n, (ax + px) as f32 / n, (ay + px) as f32 / n],
            p0: [0.0, 0.0, 2.0, a.a],
            ..Default::default()
        };
        self.target().push(inst, TEX_ICONS);
    }

    /// Draw text inside `r`, aligned per the style. Returns the text width in logical px.
    /// Text is drawn after (above) the boxes of the same layer. It follows the current transform's
    /// position and fade but is not resized by it, to keep glyphs sharp.
    pub fn text(&mut self, r: Rect, s: &str, st: &TextStyle) -> f32 {
        if s.is_empty() {
            return 0.0;
        }
        let k = self.scale;
        let (key, w, h) = self.text.layout(s, st, k, r.w);
        if self.overflow_check {
            self.check_overflow(r, s, st, w / k, h / k);
        }
        let a = self.aff;
        let dx = match st.align {
            Align::Left => 0.0,
            Align::Center => (r.w * k - w) * 0.5,
            Align::Right => r.w * k - w,
        };
        let dy = match st.valign {
            VAlign::Top => 0.0,
            VAlign::Middle => (r.h * k - h) * 0.5,
        };
        let mut x = (r.x * a.s + a.tx) * k + dx * a.s;
        let mut y = (r.y * a.s + a.ty) * k + dy * a.s;
        if (a.s - 1.0).abs() < 1e-4 {
            x = x.round();
            y = y.round();
        }
        let clip = self.clip_now();
        let alpha = st.color.0[3] * a.a;
        if alpha <= 0.002 || self.in_backdrop {
            return w / k;
        }
        let c = st.color.0;
        let item = TextItem {
            key,
            x,
            y,
            clip: [clip[0].floor() as i32, clip[1].floor() as i32, clip[2].ceil() as i32, clip[3].ceil() as i32],
            color: [(c[0] * 255.0) as u8, (c[1] * 255.0) as u8, (c[2] * 255.0) as u8, (alpha * 255.0) as u8],
        };
        self.frame.layers[self.cur].texts.push(item);
        w / k
    }

    /// Prints, once per run, each text that is wider than its box ("wide"), wraps taller than its box ("tall") or ends
    /// in "…" ("cut"): the check that longer translations fit (plan §3.6). Snapshots with `JELLO_TEXT_OVERFLOW=1` list
    /// them on stderr.
    fn check_overflow(&mut self, r: Rect, s: &str, st: &TextStyle, w: f32, h: f32) {
        if r.w <= 1.0 {
            return;
        }
        let (what, need_w, need_h) = if st.ellipsis {
            let full = self.measure(s, &TextStyle { ellipsis: false, ..*st });
            ("cut", full, h)
        } else if st.lines > 0 {
            // the line limit hides some: reported as "cut"
            let full = self.text_height(s, &TextStyle { lines: 0, ..*st }, r.w).1;
            if full > h + 1.0 && self.overflow_seen.insert(format!("cut{s}")) {
                eprintln!("text cut: {s:?} needs {full:.0} px, more than {} lines, box {:.0}x{:.0} at ({:.0}, {:.0})", st.lines, r.w, r.h, r.x, r.y);
            }
            return;
        } else if st.wrap {
            ("tall", w, h)
        } else {
            ("wide", w, h)
        };
        let over = match what {
            "tall" => r.h > 1.0 && need_h > r.h + 1.0,
            _ => need_w > r.w + 0.5,
        };
        if over {
            let line = format!("text {what}: {s:?} needs {need_w:.0}x{need_h:.0}, box {:.0}x{:.0} at ({:.0}, {:.0})", r.w, r.h, r.x, r.y);
            if self.overflow_seen.insert(format!("{what}{s}")) {
                eprintln!("{line}");
            }
        }
    }

    /// Width and height in logical px of `s` laid out in `max_w` (use with a wrapping style).
    pub fn text_height(&mut self, s: &str, st: &TextStyle, max_w: f32) -> (f32, f32) {
        let (_, w, h) = self.text.layout(s, st, self.scale, max_w);
        (w / self.scale, h / self.scale)
    }

    /// The whole text of a label that ends in "…", shown beside `anchor` once the pointer has rested on it for a
    /// moment, above everything else (board L3: long translations in the sidebar).
    pub fn tip(&mut self, id: Id, anchor: Rect, hovered: bool, text: &str) {
        const DELAY: f32 = 0.45;
        if !hovered {
            if self.tip_hover.is_some_and(|(h, _)| h == id) {
                self.tip_hover = None;
            }
            return;
        }
        let since = match self.tip_hover {
            Some((h, t)) if h == id => t,
            _ => {
                self.tip_hover = Some((id, self.time));
                self.time
            }
        };
        let waited = self.time - since;
        if waited < DELAY {
            self.request_frame_in(DELAY - waited);
            return;
        }
        let k = ((waited - DELAY) / 0.12).min(1.0);
        if k < 1.0 {
            self.animating = true;
        }
        let a = self.aff;
        let g = Rect::new(anchor.x * a.s + a.tx, anchor.y * a.s + a.ty, anchor.w * a.s, anchor.h * a.s);
        self.tip = Some((text.to_string(), g, k));
    }

    fn draw_tip(&mut self, text: &str, anchor: Rect, k: f32) {
        self.layer();
        self.aff = Aff { s: 1.0, tx: 0.0, ty: 0.0, a: k };
        self.clips.truncate(1);
        let ts = TextStyle::new(13.0, Color::WHITE).align(Align::Center);
        let (w, h) = (self.measure(text, &ts).ceil() + 20.0, 28.0);
        let mut x = anchor.right() + 8.0;
        if x + w > self.size.x - 8.0 {
            x = (anchor.x - 8.0 - w).max(8.0);
        }
        let y = (anchor.y + (anchor.h - h) * 0.5).clamp(8.0, (self.size.y - h - 8.0).max(8.0));
        let r = Rect::new(x, y, w, h);
        self.rect(r, &BoxStyle::solid(Color::rgba(22, 26, 34, 0.92)).radius(8.0).border(1.0, Color::white(0.14)));
        self.text(r, text, &ts);
    }

    /// Width in logical px of single-line `s`.
    pub fn measure(&mut self, s: &str, st: &TextStyle) -> f32 {
        self.text.measure(s, st, self.scale)
    }

    /// The UI language's locale for the font system ("en-US", "ja", "zh-CN", "ko"): it picks the Han shapes
    /// and gives Chinese, Japanese and Korean taller lines. Cheap to call every frame.
    pub fn set_text_locale(&mut self, locale: &str) {
        self.text.set_locale(locale);
    }

    /// True when this computer has a font for `c` (Linux needs Noto Sans CJK or similar installed).
    pub fn has_cjk_font(&mut self, c: crate::text::Cjk) -> bool {
        self.text.has_cjk(c)
    }

    /// Draw with the font in `data` from now on, as `role` says (see [`crate::text::TextSys::add_font`]). Text is
    /// shaped again on the next frame.
    pub fn add_font(&mut self, role: crate::text::FontRole, data: Vec<u8>) -> bool {
        self.text.add_font(role, data)
    }
}
