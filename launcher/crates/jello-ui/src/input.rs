//! Per-frame input, filled in by the window loop (or by tests / snapshot scripts).
use crate::geom::Vec2;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Key {
    Backspace,
    Delete,
    Left,
    Right,
    Up,
    Down,
    Home,
    End,
    PageUp,
    PageDown,
    Enter,
    Escape,
    Tab,
    A,
    C,
    V,
    X,
}

#[derive(Clone, Debug, Default)]
pub struct Input {
    /// Pointer position in logical pixels.
    pub mouse: Vec2,
    pub mouse_inside: bool,
    /// Left button is held.
    pub down: bool,
    /// Left button went down this frame.
    pub pressed: bool,
    /// Left button went up this frame.
    pub released: bool,
    pub double_click: bool,
    /// Scroll this frame in logical pixels; positive scrolls the content up (reads further down).
    pub wheel: f32,
    /// Characters typed this frame.
    pub text: String,
    /// Key presses this frame (including repeats).
    pub keys: Vec<Key>,
    pub ctrl: bool,
    pub shift: bool,
}

impl Input {
    /// Clears the one-frame events, keeping pointer position and held state.
    pub fn end_frame(&mut self) {
        self.pressed = false;
        self.released = false;
        self.double_click = false;
        self.wheel = 0.0;
        self.text.clear();
        self.keys.clear();
    }
}
