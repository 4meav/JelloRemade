//! The white panels of the Jello Network screens: ink colours, switches, pills and links.
use jello_ui::style::BoxStyle;
use jello_ui::{Align, Color, Ease, Id, Rect, TextStyle, Ui};

pub fn ink() -> Color {
    Color::hex(0x1d1d1f)
}
pub fn ink2() -> Color {
    Color::hex(0x3a3a40)
}
pub fn muted() -> Color {
    Color::hex(0x5b5b63)
}
pub fn soft() -> Color {
    Color::hex(0xf4f5f7)
}
pub fn line() -> Color {
    Color::hex(0xe6e8ec)
}
pub fn blue() -> Color {
    Color::hex(0x1b74d6)
}
pub fn link_blue() -> Color {
    Color::hex(0x1869c8)
}
pub fn green() -> Color {
    Color::hex(0x1f7a4c)
}
pub fn red() -> Color {
    Color::hex(0x9a2b1f)
}

/// The white sheet itself.
pub fn sheet(ui: &mut Ui, r: Rect) {
    ui.rect(r, &BoxStyle::solid(Color::WHITE).radius(20.0).shadow(20.0, 60.0, Color::rgba(0, 20, 40, 0.35)));
}

pub fn fill(ui: &mut Ui, r: Rect, color: Color, radius: f32) {
    ui.rect(r, &BoxStyle::solid(color).radius(radius));
}

/// A small uppercase heading.
pub fn heading(ui: &mut Ui, r: Rect, s: &str) {
    ui.text(r, s, &TextStyle::new(12.0, muted()).weight(600).spacing(0.6));
}

/// The boards' 46x28 switch. Returns true when it was flipped.
pub fn switch(ui: &mut Ui, id: Id, x: f32, y: f32, on: bool) -> bool {
    let r = Rect::new(x, y, 46.0, 28.0);
    let resp = ui.interact(id, r);
    let t = ui.tween(id.with("on"), if on { 1.0 } else { 0.0 }, 0.18, Ease::EASE);
    ui.rect(r, &BoxStyle::solid(Color::hex(0x8a919e).lerp(Color::hex(0x2f86e4), t)).radius(14.0));
    let knob = Rect::new(r.x + 3.0 + 18.0 * t, r.y + 3.0, 22.0, 22.0);
    ui.rect(knob, &BoxStyle::solid(Color::WHITE).radius(11.0).shadow(1.0, 3.0, Color::black(0.3)));
    resp.clicked
}

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Pill {
    /// Filled blue.
    Primary,
    /// White with a grey border.
    Outline,
    /// White with red text.
    Danger,
}

pub fn pill_width(ui: &mut Ui, label: &str, size: f32, pad: f32) -> f32 {
    ui.measure(label, &TextStyle::new(size, Color::WHITE).weight(500)).ceil() + pad * 2.0
}

/// A pill button. `enabled: false` draws it faded and ignores clicks.
pub fn pill(ui: &mut Ui, id: Id, r: Rect, label: &str, size: f32, kind: Pill, enabled: bool) -> bool {
    let resp = if enabled { Some(ui.interact(id, r)) } else { None };
    let h = ui.hover_t(id, resp.as_ref().is_some_and(|x| x.hovered));
    let radius = r.h * 0.5;
    let (bg, fg, border) = match kind {
        Pill::Primary => (blue(), Color::WHITE, None),
        Pill::Outline => (Color::WHITE, ink(), Some(Color::hex(0xc9d2de))),
        Pill::Danger => (Color::WHITE, red(), Some(Color::hex(0xe8c4bf))),
    };
    let alpha = if enabled { 1.0 } else { 0.45 };
    let mut st = BoxStyle::solid(bg.mul_alpha(alpha)).radius(radius);
    if let Some(b) = border {
        st = st.border(1.0, b.mul_alpha(alpha));
    }
    ui.rect(r, &st);
    if h > 0.001 {
        ui.rect(r, &BoxStyle::solid(if kind == Pill::Primary { Color::white(0.14 * h) } else { Color::black(0.04 * h) }).radius(radius));
    }
    let weight = if kind == Pill::Outline { 400 } else { 500 };
    ui.text(r, label, &TextStyle::new(size, fg.mul_alpha(alpha)).weight(weight).align(Align::Center));
    resp.is_some_and(|x| x.clicked)
}

/// A text link; returns true when clicked. `x` is its left edge.
pub fn link(ui: &mut Ui, id: Id, x: f32, y: f32, label: &str, size: f32, color: Color) -> bool {
    let w = ui.measure(label, &TextStyle::new(size, color).weight(500)).ceil() + 2.0;
    let r = Rect::new(x, y, w, size + 6.0);
    let resp = ui.interact(id, r);
    let h = ui.hover_t(id, resp.hovered);
    ui.text(r, label, &TextStyle::new(size, color).weight(500));
    if h > 0.001 {
        ui.rect(Rect::new(r.x, r.bottom() - 1.0, w - 2.0, 1.0), &BoxStyle::solid(color.mul_alpha(h)));
    }
    resp.clicked
}

/// A small label pill ("This PC", "Needs a choice").
pub fn tag(ui: &mut Ui, x: f32, cy: f32, label: &str, bg: Color, fg: Color) -> f32 {
    let ts = TextStyle::new(12.0, fg).weight(500);
    let w = ui.measure(label, &ts).ceil() + 16.0;
    let r = Rect::new(x, cy - 10.0, w, 20.0);
    ui.rect(r, &BoxStyle::solid(bg).radius(10.0));
    ui.text(r, label, &ts.align(Align::Center));
    w
}
