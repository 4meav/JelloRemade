//! Easing curves and the CSS `cubic-bezier()` solver.

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Ease {
    Linear,
    /// CSS `cubic-bezier(x1, y1, x2, y2)`
    Bezier(f32, f32, f32, f32),
}

impl Ease {
    /// The client's overshoot curve used for `jIn` / `jUp`: `cubic-bezier(0.34, 1.56, 0.64, 1)`.
    pub const SPRING: Ease = Ease::Bezier(0.34, 1.56, 0.64, 1.0);
    /// `cubic-bezier(0.22, 1, 0.36, 1)`, used for slides and parallax.
    pub const OUT: Ease = Ease::Bezier(0.22, 1.0, 0.36, 1.0);
    /// CSS `ease`.
    pub const EASE: Ease = Ease::Bezier(0.25, 0.1, 0.25, 1.0);

    pub fn apply(self, t: f32) -> f32 {
        let t = t.clamp(0.0, 1.0);
        match self {
            Ease::Linear => t,
            Ease::Bezier(x1, y1, x2, y2) => {
                let bez = |a: f32, b: f32, s: f32| {
                    let u = 1.0 - s;
                    3.0 * u * u * s * a + 3.0 * u * s * s * b + s * s * s
                };
                // Solve x(s) = t. Newton first, bisection as the safety net.
                let mut s = t;
                for _ in 0..8 {
                    let x = bez(x1, x2, s) - t;
                    let dx = {
                        let u = 1.0 - s;
                        3.0 * u * u * x1 + 6.0 * u * s * (x2 - x1) + 3.0 * s * s * (1.0 - x2)
                    };
                    if x.abs() < 1e-5 {
                        return bez(y1, y2, s);
                    }
                    if dx.abs() < 1e-6 {
                        break;
                    }
                    s -= x / dx;
                }
                let (mut lo, mut hi) = (0.0f32, 1.0f32);
                s = t;
                for _ in 0..24 {
                    let x = bez(x1, x2, s);
                    if (x - t).abs() < 1e-5 {
                        break;
                    }
                    if x < t {
                        lo = s;
                    } else {
                        hi = s;
                    }
                    s = (lo + hi) * 0.5;
                }
                bez(y1, y2, s)
            }
        }
    }
}

/// A value that eases towards a target.
#[derive(Clone, Copy, Debug)]
pub struct Tween {
    pub from: f32,
    pub to: f32,
    pub start: f32,
    pub dur: f32,
    pub ease: Ease,
}

impl Tween {
    pub fn at(&self, now: f32) -> f32 {
        if self.dur <= 0.0 {
            return self.to;
        }
        let p = ((now - self.start) / self.dur).clamp(0.0, 1.0);
        self.from + (self.to - self.from) * self.ease.apply(p)
    }
    pub fn done(&self, now: f32) -> bool {
        now - self.start >= self.dur
    }
}
