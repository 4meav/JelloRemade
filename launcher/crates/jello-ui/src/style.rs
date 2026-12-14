//! Box styles and the glass presets taken from the mocks' `.glass` class.
use crate::geom::Color;

/// Everything one rounded box can have, matching the CSS the mocks use:
/// fill / linear-gradient, 1 px border, inset top/bottom highlights, drop shadow, backdrop blur.
#[derive(Clone, Copy, Debug)]
pub struct BoxStyle {
    pub radius: f32,
    pub fill: [Color; 3],
    /// Position of the middle gradient stop (0..1); the other stops sit at 0 and 1.
    pub mid: f32,
    /// CSS gradient angle in degrees (180 = top to bottom, 135 = top-left to bottom-right).
    pub angle: f32,
    pub border_w: f32,
    pub border: Color,
    pub shadow: Color,
    /// CSS blur radius of the shadow in px (sigma is half of it).
    pub shadow_blur: f32,
    pub shadow_dy: f32,
    /// Alpha of `inset 0 1px 0 white` and `inset 0 -1px 0 white`.
    pub hi_top: f32,
    pub hi_bot: f32,
    /// Blur the wallpaper behind and boost saturation by this factor (0 = no backdrop).
    pub backdrop_sat: f32,
}

impl BoxStyle {
    pub fn solid(c: Color) -> Self {
        BoxStyle {
            radius: 0.0,
            fill: [c, c, c],
            mid: 0.5,
            angle: 180.0,
            border_w: 0.0,
            border: Color::TRANSPARENT,
            shadow: Color::TRANSPARENT,
            shadow_blur: 0.0,
            shadow_dy: 0.0,
            hi_top: 0.0,
            hi_bot: 0.0,
            backdrop_sat: 0.0,
        }
    }
    pub fn gradient(angle: f32, a: Color, b: Color) -> Self {
        let mut s = Self::solid(a);
        s.fill = [a, b, b];
        s.mid = 1.0;
        s.angle = angle;
        s
    }
    pub fn gradient3(angle: f32, a: Color, mid: f32, b: Color, c: Color) -> Self {
        let mut s = Self::solid(a);
        s.fill = [a, b, c];
        s.mid = mid;
        s.angle = angle;
        s
    }
    /// Hard colour split at `at` (0..1) along the gradient, like `linear-gradient(180deg, a 0 52%, b 52% 100%)`.
    pub fn split(angle: f32, a: Color, b: Color, at: f32) -> Self {
        let mut s = Self::solid(a);
        s.fill = [a, b, b];
        s.mid = -at;
        s.angle = angle;
        s
    }
    pub fn radius(mut self, r: f32) -> Self {
        self.radius = r;
        self
    }
    pub fn border(mut self, w: f32, c: Color) -> Self {
        self.border_w = w;
        self.border = c;
        self
    }
    pub fn shadow(mut self, dy: f32, blur: f32, c: Color) -> Self {
        self.shadow_dy = dy;
        self.shadow_blur = blur;
        self.shadow = c;
        self
    }
    pub fn highlight(mut self, top: f32, bottom: f32) -> Self {
        self.hi_top = top;
        self.hi_bot = bottom;
        self
    }
    pub fn backdrop(mut self, saturate: f32) -> Self {
        self.backdrop_sat = saturate;
        self
    }
    pub fn mul_alpha(mut self, k: f32) -> Self {
        for c in &mut self.fill {
            *c = c.mul_alpha(k);
        }
        self.border = self.border.mul_alpha(k);
        self.shadow = self.shadow.mul_alpha(k);
        self.hi_top *= k;
        self.hi_bot *= k;
        self
    }
}

/// The mocks' `.glass` class: 135deg white gradient over blurred, saturated wallpaper, 1 px border,
/// inset top highlight, soft shadow.
pub fn glass(radius: f32) -> BoxStyle {
    BoxStyle::gradient3(135.0, Color::white(0.26), 0.4, Color::white(0.10), Color::white(0.06))
        .radius(radius)
        .border(1.0, Color::white(0.32))
        .highlight(0.55, 0.08)
        .shadow(10.0, 40.0, Color::rgba(0, 20, 40, 0.28))
        .backdrop(1.7)
}

/// A pill-shaped control on the glass (same look as `.glass`, used for chips and segmented groups).
pub fn glass_pill(h: f32) -> BoxStyle {
    glass(h * 0.5)
}

/// The dark panel used for the log view: translucent navy over a blurred wallpaper.
pub fn dark_panel(radius: f32) -> BoxStyle {
    BoxStyle::solid(Color::rgba(4, 14, 22, 0.66))
        .radius(radius)
        .border(1.0, Color::white(0.22))
        .highlight(0.18, 0.0)
        .shadow(10.0, 40.0, Color::rgba(0, 20, 40, 0.28))
        .backdrop(1.5)
}

/// The primary blue button from the Play mock.
pub fn primary(radius: f32) -> BoxStyle {
    BoxStyle::gradient(180.0, Color::rgba(92, 170, 255, 0.92), Color::rgba(51, 138, 236, 0.92))
        .radius(radius)
        .border(1.0, Color::white(0.45))
        .highlight(0.6, 0.0)
        .shadow(12.0, 34.0, Color::rgba(20, 90, 180, 0.45))
}
