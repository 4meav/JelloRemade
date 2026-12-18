//! Jello UI: a small GPU UI engine for the Jello launcher.
//!
//! See README.md for how to build a screen. In short: implement [`App`], draw with [`Ui`] and the
//! functions in [`widgets`], and hand it to [`run`] (or [`snapshot`] to render a PNG with no window).

pub mod anim;
pub mod app;
pub mod chrome;
pub mod geom;
pub mod icons;
pub mod input;
pub mod model3d;
pub mod platform;
pub mod render;
pub mod style;
pub mod text;
pub mod ui;
pub mod widgets;

pub use anim::Ease;
pub use app::{App, Config, SnapEvent, Waker, run, snapshot};
pub use geom::{Color, Rect, Vec2, vec2};
pub use icons::Icon;
pub use input::{Input, Key};
pub use model3d::{Attach, ColorBox, MeshBlend, MeshPart, MeshVertex, PlayerModel, SkinTexture};
pub use render::Gfx;
pub use style::BoxStyle;
pub use text::{Align, Cjk, FontRole, TextStyle};
pub use ui::{Id, Image, Platform, Response, Ui, WindowCmd, Xf};
