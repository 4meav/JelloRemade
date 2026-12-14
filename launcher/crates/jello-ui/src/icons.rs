//! Vector icons: SVG path data is flattened once, rasterised on the CPU at the exact device size
//! into an R8 atlas, and drawn tinted. Analytic anti-aliasing, so icons stay crisp at any DPI.
use std::collections::HashMap;
use std::sync::atomic::{AtomicU32, Ordering};

static NEXT_ICON_ID: AtomicU32 = AtomicU32::new(1);

#[derive(Clone, Debug)]
struct Sub {
    pts: Vec<(f32, f32)>,
    closed: bool,
}

/// An icon built from SVG path data in a square `viewBox`.
#[derive(Clone, Debug)]
pub struct Icon {
    id: u32,
    subs: Vec<Sub>,
    vb: f32,
    stroke: f32,
    fill: bool,
}

impl Icon {
    /// Stroked outline icon (`fill="none" stroke-width=w`), like the nav icons in the mocks.
    pub fn stroke(vb: f32, width: f32, paths: &[&str]) -> Icon {
        Icon::build(vb, width, false, paths)
    }
    /// Filled icon (`fill="#fff"`), like the Play triangle.
    pub fn fill(vb: f32, paths: &[&str]) -> Icon {
        Icon::build(vb, 0.0, true, paths)
    }
    fn build(vb: f32, stroke: f32, fill: bool, paths: &[&str]) -> Icon {
        let mut subs = Vec::new();
        for d in paths {
            parse_path(d, &mut subs);
        }
        Icon { id: NEXT_ICON_ID.fetch_add(1, Ordering::Relaxed), subs, vb, stroke, fill }
    }

    fn raster(&self, px: u32) -> Vec<u8> {
        let n = px as usize;
        let k = px as f32 / self.vb; // viewBox units -> pixels
        let segs: Vec<[f32; 4]> = self
            .subs
            .iter()
            .flat_map(|s| {
                let mut v: Vec<[f32; 4]> = s
                    .pts
                    .windows(2)
                    .map(|w| [w[0].0 * k, w[0].1 * k, w[1].0 * k, w[1].1 * k])
                    .collect();
                if (s.closed || self.fill) && s.pts.len() > 2 {
                    let (a, b) = (s.pts[s.pts.len() - 1], s.pts[0]);
                    v.push([a.0 * k, a.1 * k, b.0 * k, b.1 * k]);
                }
                v
            })
            .collect();
        let mut out = vec![0u8; n * n];
        if self.fill {
            // 4x4 supersampled non-zero winding.
            for y in 0..n {
                for x in 0..n {
                    let mut hit = 0;
                    for sy in 0..4 {
                        for sx in 0..4 {
                            let p = (x as f32 + (sx as f32 + 0.5) / 4.0, y as f32 + (sy as f32 + 0.5) / 4.0);
                            if winding(&segs, p) != 0 {
                                hit += 1;
                            }
                        }
                    }
                    out[y * n + x] = (hit * 255 / 16) as u8;
                }
            }
        } else {
            let half = self.stroke * k * 0.5;
            for y in 0..n {
                for x in 0..n {
                    let p = (x as f32 + 0.5, y as f32 + 0.5);
                    let mut d = f32::MAX;
                    for s in &segs {
                        d = d.min(dist_seg(p, s));
                    }
                    out[y * n + x] = ((half - d + 0.5).clamp(0.0, 1.0) * 255.0) as u8;
                }
            }
        }
        out
    }
}

fn dist_seg(p: (f32, f32), s: &[f32; 4]) -> f32 {
    let (dx, dy) = (s[2] - s[0], s[3] - s[1]);
    let len2 = dx * dx + dy * dy;
    let t = if len2 < 1e-9 { 0.0 } else { (((p.0 - s[0]) * dx + (p.1 - s[1]) * dy) / len2).clamp(0.0, 1.0) };
    let (cx, cy) = (s[0] + dx * t, s[1] + dy * t);
    ((p.0 - cx).powi(2) + (p.1 - cy).powi(2)).sqrt()
}

fn winding(segs: &[[f32; 4]], p: (f32, f32)) -> i32 {
    let mut w = 0;
    for s in segs {
        let (x0, y0, x1, y1) = (s[0], s[1], s[2], s[3]);
        let left = (x1 - x0) * (p.1 - y0) - (p.0 - x0) * (y1 - y0);
        if y0 <= p.1 {
            if y1 > p.1 && left > 0.0 {
                w += 1;
            }
        } else if y1 <= p.1 && left < 0.0 {
            w -= 1;
        }
    }
    w
}

/// `<circle cx cy r>` as path data.
pub fn circle(cx: f32, cy: f32, r: f32) -> String {
    format!("M{} {}a{r} {r} 0 1 0 {} 0a{r} {r} 0 1 0 {} 0z", cx - r, cy, 2.0 * r, -2.0 * r)
}

/// `<rect x y width height rx>` as path data.
pub fn rounded_rect(x: f32, y: f32, w: f32, h: f32, r: f32) -> String {
    format!(
        "M{} {y}h{}a{r} {r} 0 0 1 {r} {r}v{}a{r} {r} 0 0 1 {} {r}h{}a{r} {r} 0 0 1 {} {}v{}a{r} {r} 0 0 1 {r} {}z",
        x + r,
        w - 2.0 * r,
        h - 2.0 * r,
        -r,
        -(w - 2.0 * r),
        -r,
        -r,
        -(h - 2.0 * r),
        -r
    )
}

// ---------------------------------------------------------------------------------------------
// SVG path parsing (M L H V C S Q T A Z, absolute and relative), flattened to polylines.

struct Lexer<'a> {
    s: &'a [u8],
    i: usize,
}

impl Lexer<'_> {
    fn skip(&mut self) {
        while self.i < self.s.len() && (self.s[self.i] == b' ' || self.s[self.i] == b',' || self.s[self.i] == b'\n' || self.s[self.i] == b'\t') {
            self.i += 1;
        }
    }
    fn peek_cmd(&mut self) -> Option<u8> {
        self.skip();
        self.s.get(self.i).copied().filter(|c| c.is_ascii_alphabetic())
    }
    fn at_number(&mut self) -> bool {
        self.skip();
        matches!(self.s.get(self.i), Some(c) if c.is_ascii_digit() || *c == b'-' || *c == b'+' || *c == b'.')
    }
    fn num(&mut self) -> f32 {
        self.skip();
        let st = self.i;
        if matches!(self.s.get(self.i), Some(b'-') | Some(b'+')) {
            self.i += 1;
        }
        let mut dot = false;
        while let Some(&c) = self.s.get(self.i) {
            if c.is_ascii_digit() {
                self.i += 1;
            } else if c == b'.' && !dot {
                dot = true;
                self.i += 1;
            } else if (c == b'e' || c == b'E') && self.i > st {
                self.i += 1;
                if matches!(self.s.get(self.i), Some(b'-') | Some(b'+')) {
                    self.i += 1;
                }
            } else {
                break;
            }
        }
        std::str::from_utf8(&self.s[st..self.i]).ok().and_then(|t| t.parse().ok()).unwrap_or(0.0)
    }
    /// Arc flags are single characters and may be glued to the next number ("0 01.7").
    fn flag(&mut self) -> bool {
        self.skip();
        let c = self.s.get(self.i).copied().unwrap_or(b'0');
        self.i += 1;
        c == b'1'
    }
}

fn parse_path(d: &str, out: &mut Vec<Sub>) {
    let mut lx = Lexer { s: d.as_bytes(), i: 0 };
    let (mut cx, mut cy) = (0.0f32, 0.0f32);
    let (mut sx, mut sy) = (0.0f32, 0.0f32);
    let mut last_ctrl: Option<(f32, f32)> = None;
    let mut cmd = b'M';
    let mut cur: Option<Sub> = None;
    let finish = |cur: &mut Option<Sub>, out: &mut Vec<Sub>| {
        if let Some(s) = cur.take()
            && s.pts.len() > 1 {
                out.push(s);
            }
    };
    loop {
        if let Some(c) = lx.peek_cmd() {
            cmd = c;
            lx.i += 1;
        } else if !lx.at_number() {
            break;
        }
        let rel = cmd.is_ascii_lowercase();
        let (ox, oy) = if rel { (cx, cy) } else { (0.0, 0.0) };
        match cmd.to_ascii_uppercase() {
            b'M' => {
                finish(&mut cur, out);
                let (x, y) = (lx.num() + ox, lx.num() + oy);
                (cx, cy, sx, sy) = (x, y, x, y);
                cur = Some(Sub { pts: vec![(x, y)], closed: false });
                cmd = if rel { b'l' } else { b'L' };
                last_ctrl = None;
            }
            b'L' => {
                let (x, y) = (lx.num() + ox, lx.num() + oy);
                push(&mut cur, x, y);
                (cx, cy) = (x, y);
                last_ctrl = None;
            }
            b'H' => {
                let x = lx.num() + ox;
                push(&mut cur, x, cy);
                cx = x;
                last_ctrl = None;
            }
            b'V' => {
                let y = lx.num() + oy;
                push(&mut cur, cx, y);
                cy = y;
                last_ctrl = None;
            }
            b'C' => {
                let (x1, y1) = (lx.num() + ox, lx.num() + oy);
                let (x2, y2) = (lx.num() + ox, lx.num() + oy);
                let (x, y) = (lx.num() + ox, lx.num() + oy);
                cubic(&mut cur, (cx, cy), (x1, y1), (x2, y2), (x, y));
                last_ctrl = Some((x2, y2));
                (cx, cy) = (x, y);
            }
            b'S' => {
                let (x1, y1) = match last_ctrl {
                    Some((px, py)) => (2.0 * cx - px, 2.0 * cy - py),
                    None => (cx, cy),
                };
                let (x2, y2) = (lx.num() + ox, lx.num() + oy);
                let (x, y) = (lx.num() + ox, lx.num() + oy);
                cubic(&mut cur, (cx, cy), (x1, y1), (x2, y2), (x, y));
                last_ctrl = Some((x2, y2));
                (cx, cy) = (x, y);
            }
            b'Q' => {
                let (x1, y1) = (lx.num() + ox, lx.num() + oy);
                let (x, y) = (lx.num() + ox, lx.num() + oy);
                let c1 = (cx + 2.0 / 3.0 * (x1 - cx), cy + 2.0 / 3.0 * (y1 - cy));
                let c2 = (x + 2.0 / 3.0 * (x1 - x), y + 2.0 / 3.0 * (y1 - y));
                cubic(&mut cur, (cx, cy), c1, c2, (x, y));
                (cx, cy) = (x, y);
                last_ctrl = None;
            }
            b'A' => {
                let (rx, ry, rot) = (lx.num(), lx.num(), lx.num());
                let (large, sweep) = (lx.flag(), lx.flag());
                let (x, y) = (lx.num() + ox, lx.num() + oy);
                arc(&mut cur, (cx, cy), rx, ry, rot, large, sweep, (x, y));
                (cx, cy) = (x, y);
                last_ctrl = None;
            }
            b'Z' => {
                if let Some(s) = cur.as_mut() {
                    s.closed = true;
                }
                finish(&mut cur, out);
                (cx, cy) = (sx, sy);
                cur = Some(Sub { pts: vec![(sx, sy)], closed: false });
                last_ctrl = None;
            }
            _ => break,
        }
    }
    finish(&mut cur, out);
}

fn push(cur: &mut Option<Sub>, x: f32, y: f32) {
    if let Some(s) = cur.as_mut() {
        s.pts.push((x, y));
    }
}

fn cubic(cur: &mut Option<Sub>, p0: (f32, f32), p1: (f32, f32), p2: (f32, f32), p3: (f32, f32)) {
    const N: usize = 16;
    for i in 1..=N {
        let t = i as f32 / N as f32;
        let u = 1.0 - t;
        let x = u * u * u * p0.0 + 3.0 * u * u * t * p1.0 + 3.0 * u * t * t * p2.0 + t * t * t * p3.0;
        let y = u * u * u * p0.1 + 3.0 * u * u * t * p1.1 + 3.0 * u * t * t * p2.1 + t * t * t * p3.1;
        push(cur, x, y);
    }
}

#[allow(clippy::too_many_arguments)]
fn arc(cur: &mut Option<Sub>, p0: (f32, f32), rx: f32, ry: f32, rot_deg: f32, large: bool, sweep: bool, p1: (f32, f32)) {
    if p0 == p1 {
        return;
    }
    let (mut rx, mut ry) = (rx.abs(), ry.abs());
    if rx < 1e-6 || ry < 1e-6 {
        push(cur, p1.0, p1.1);
        return;
    }
    let phi = rot_deg.to_radians();
    let (sp, cp) = phi.sin_cos();
    let (dx, dy) = ((p0.0 - p1.0) / 2.0, (p0.1 - p1.1) / 2.0);
    let (x1p, y1p) = (cp * dx + sp * dy, -sp * dx + cp * dy);
    let lam = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry);
    if lam > 1.0 {
        let s = lam.sqrt();
        rx *= s;
        ry *= s;
    }
    let num = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p;
    let den = rx * rx * y1p * y1p + ry * ry * x1p * x1p;
    let mut co = if den.abs() < 1e-12 { 0.0 } else { (num / den).max(0.0).sqrt() };
    if large == sweep {
        co = -co;
    }
    let (cxp, cyp) = (co * rx * y1p / ry, -co * ry * x1p / rx);
    let (cx, cy) = (cp * cxp - sp * cyp + (p0.0 + p1.0) / 2.0, sp * cxp + cp * cyp + (p0.1 + p1.1) / 2.0);
    let ang = |ux: f32, uy: f32, vx: f32, vy: f32| (ux * vy - uy * vx).atan2(ux * vx + uy * vy);
    let th1 = ang(1.0, 0.0, (x1p - cxp) / rx, (y1p - cyp) / ry);
    let mut dth = ang((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry);
    if !sweep && dth > 0.0 {
        dth -= std::f32::consts::TAU;
    } else if sweep && dth < 0.0 {
        dth += std::f32::consts::TAU;
    }
    let n = ((dth.abs() / std::f32::consts::FRAC_PI_2) * 8.0).ceil().max(4.0) as usize;
    for i in 1..=n {
        let t = th1 + dth * i as f32 / n as f32;
        let (st, ct) = t.sin_cos();
        push(cur, cp * rx * ct - sp * ry * st + cx, sp * rx * ct + cp * ry * st + cy);
    }
}

// ---------------------------------------------------------------------------------------------
// Atlas

pub const ATLAS_SIZE: u32 = 1024;

pub struct Upload {
    pub x: u32,
    pub y: u32,
    pub size: u32,
    pub data: Vec<u8>,
}

/// Shelf-packed R8 atlas plus the queue of rasters waiting to be uploaded to the GPU.
pub struct IconCache {
    map: HashMap<(u32, u32), (u32, u32)>,
    shelf_x: u32,
    shelf_y: u32,
    shelf_h: u32,
    pub(crate) pending: Vec<Upload>,
}

impl IconCache {
    pub fn new() -> Self {
        IconCache { map: HashMap::new(), shelf_x: 0, shelf_y: 0, shelf_h: 0, pending: Vec::new() }
    }

    /// Atlas origin (in texels) of `icon` rasterised at `px` x `px`, rasterising it on first use.
    pub fn get(&mut self, icon: &Icon, px: u32) -> Option<(u32, u32)> {
        if let Some(p) = self.map.get(&(icon.id, px)) {
            return Some(*p);
        }
        if self.shelf_x + px > ATLAS_SIZE {
            self.shelf_x = 0;
            self.shelf_y += self.shelf_h + 1;
            self.shelf_h = 0;
        }
        if self.shelf_y + px > ATLAS_SIZE {
            return None;
        }
        let pos = (self.shelf_x, self.shelf_y);
        self.shelf_x += px + 1;
        self.shelf_h = self.shelf_h.max(px);
        self.pending.push(Upload { x: pos.0, y: pos.1, size: px, data: icon.raster(px) });
        self.map.insert((icon.id, px), pos);
        Some(pos)
    }
}

impl Default for IconCache {
    fn default() -> Self {
        Self::new()
    }
}
