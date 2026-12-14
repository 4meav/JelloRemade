//! Draws a Minecraft skin as a flat figure, one coloured rectangle per run of equal pixels
//! (nearest neighbour by construction). The standard 64x64 layout (and the old 64x32 one) is used:
//! each body part is a box with four side faces unfolded in the texture; this picks the faces that
//! face the viewer. No GPU texture is needed, so a skin that was just added shows at once.
use jello_core::SkinModel;
use jello_ui::{BoxStyle, Color, Rect, Ui};
use std::path::Path;

/// Which side of the player is shown. Dragging the preview steps through them.
#[derive(Clone, Copy, PartialEq, Eq, Hash, Debug)]
pub enum View {
    Front,
    /// Seen from the player's right.
    Right,
    Back,
    /// Seen from the player's left.
    Left,
}

impl View {
    pub fn from_yaw(deg: f32) -> View {
        match ((deg / 90.0).round() as i32).rem_euclid(4) {
            0 => View::Front,
            1 => View::Right,
            2 => View::Back,
            _ => View::Left,
        }
    }
}

/// A decoded skin: RGBA8, 64 wide, 64 or 32 high.
pub struct SkinPixels {
    rgba: Vec<u8>,
    h: u32,
}

impl SkinPixels {
    pub fn load(path: &Path) -> Option<SkinPixels> {
        let img = image::open(path).ok()?.to_rgba8();
        let (w, h) = img.dimensions();
        (w == 64 && (h == 64 || h == 32)).then(|| SkinPixels { rgba: img.into_raw(), h })
    }

    fn px(&self, x: u32, y: u32) -> [u8; 4] {
        if x >= 64 || y >= self.h {
            return [0; 4];
        }
        let i = ((y * 64 + x) * 4) as usize;
        [self.rgba[i], self.rgba[i + 1], self.rgba[i + 2], self.rgba[i + 3]]
    }

    fn modern(&self) -> bool {
        self.h == 64
    }

    /// Slim ("Alex") skins leave the last two columns of the right arm's texture empty.
    pub fn looks_slim(&self) -> bool {
        self.modern() && self.px(55, 20)[3] == 0 && self.px(54, 20)[3] == 0
    }

    /// A stand-in used when no skin is worn: the colours of the mocks' placeholder player.
    pub fn placeholder() -> SkinPixels {
        let mut rgba = vec![0u8; 64 * 64 * 4];
        let mut fill = |x: u32, y: u32, w: u32, h: u32, c: u32| {
            for yy in y..y + h {
                for xx in x..x + w {
                    let i = ((yy * 64 + xx) * 4) as usize;
                    rgba[i..i + 4].copy_from_slice(&[(c >> 16) as u8, (c >> 8) as u8, c as u8, 255]);
                }
            }
        };
        let (skin, hair, shirt, pants) = (0xc99a74, 0x4a3222, 0x2e9aa8, 0x3d3f8f);
        fill(0, 0, 32, 16, skin);
        fill(0, 0, 32, 8, hair); // top and hat rows share the first 8 rows
        fill(8, 0, 16, 11, hair); // hair over the top, down to the forehead on the front
        fill(8, 8, 8, 8, skin);
        fill(8, 8, 8, 3, hair);
        fill(0, 8, 8, 3, hair);
        fill(16, 8, 8, 3, hair);
        fill(24, 8, 8, 3, hair);
        fill(16, 16, 24, 16, shirt);
        fill(40, 16, 16, 16, skin);
        fill(40, 20, 16, 3, shirt);
        fill(40, 16, 16, 4, shirt);
        fill(32, 48, 16, 16, skin);
        fill(32, 48, 16, 7, shirt);
        fill(0, 16, 16, 16, pants);
        fill(16, 48, 16, 16, 0x34367c);
        SkinPixels { rgba, h: 64 }
    }
}

/// One rectangle of one colour, in texels from the figure's top left.
#[derive(Clone, Copy, Debug)]
struct Run {
    x: i32,
    y: i32,
    w: i32,
    h: i32,
    c: [u8; 4],
}

/// A flattened figure: a few hundred runs at most.
pub struct Figure {
    pub w: i32,
    pub h: i32,
    runs: Vec<Run>,
}

impl Figure {
    /// Draw with the top left at `(x, y)` and `texel` logical px per skin pixel.
    pub fn draw(&self, ui: &mut Ui, x: f32, y: f32, texel: f32) {
        for r in &self.runs {
            let rect = Rect::new(x + r.x as f32 * texel, y + r.y as f32 * texel, r.w as f32 * texel, r.h as f32 * texel);
            ui.rect(rect, &BoxStyle::solid(Color::rgba(r.c[0], r.c[1], r.c[2], r.c[3] as f32 / 255.0)));
        }
    }
}

#[derive(Clone, Copy, PartialEq)]
enum Face {
    Right,
    Front,
    Left,
    Back,
}

/// A box in the texture: origin `(u, v)`, size `w x h x d`.
#[derive(Clone, Copy)]
struct Part {
    u: u32,
    v: u32,
    w: u32,
    h: u32,
    d: u32,
}

impl Part {
    /// The face's rectangle in the texture: x, y, width, height.
    fn face(self, f: Face) -> (u32, u32, u32, u32) {
        let (u, v, w, h, d) = (self.u, self.v, self.w, self.h, self.d);
        match f {
            Face::Right => (u, v + d, d, h),
            Face::Front => (u + d, v + d, w, h),
            Face::Left => (u + d + w, v + d, d, h),
            Face::Back => (u + d + w + d, v + d, w, h),
        }
    }
}

struct Canvas {
    w: i32,
    h: i32,
    px: Vec<[u8; 4]>,
}

impl Canvas {
    fn new(w: i32, h: i32) -> Canvas {
        Canvas { w, h, px: vec![[0; 4]; (w * h) as usize] }
    }

    /// Put `part`'s face at `(cx, cy)`. `mirror_of` draws a left limb from a right limb's texture (64x32 skins).
    fn blit(&mut self, s: &SkinPixels, part: Part, face: Face, cx: i32, cy: i32, mirror: bool) {
        // a mirrored limb takes the opposite side face of the right limb, flipped
        let src = match (mirror, face) {
            (true, Face::Right) => Face::Left,
            (true, Face::Left) => Face::Right,
            _ => face,
        };
        let (fx, fy, fw, fh) = part.face(src);
        for yy in 0..fh {
            for xx in 0..fw {
                let sx = if mirror { fx + fw - 1 - xx } else { fx + xx };
                let c = s.px(sx, fy + yy);
                let (dx, dy) = (cx + xx as i32, cy + yy as i32);
                if c[3] == 0 || dx < 0 || dy < 0 || dx >= self.w || dy >= self.h {
                    continue;
                }
                let d = &mut self.px[(dy * self.w + dx) as usize];
                *d = over(*d, c);
            }
        }
    }

    fn runs(&self) -> Vec<Run> {
        // row runs of equal colour, then stack identical runs of consecutive rows
        let mut rows: Vec<Run> = Vec::new();
        for y in 0..self.h {
            let mut x = 0;
            while x < self.w {
                let c = self.px[(y * self.w + x) as usize];
                if c[3] == 0 {
                    x += 1;
                    continue;
                }
                let mut e = x + 1;
                while e < self.w && self.px[(y * self.w + e) as usize] == c {
                    e += 1;
                }
                rows.push(Run { x, y, w: e - x, h: 1, c });
                x = e;
            }
        }
        let mut out: Vec<Run> = Vec::new();
        let mut open: Vec<usize> = Vec::new(); // indices in `out` that ended on the previous row
        let mut last_y = -1;
        for r in rows {
            if r.y != last_y {
                // runs that did not reach this row are no longer candidates
                open.retain(|&i| out[i].y + out[i].h == r.y);
                last_y = r.y;
            }
            if let Some(&i) = open.iter().find(|&&i| {
                let o = &out[i];
                o.x == r.x && o.w == r.w && o.c == r.c && o.y + o.h == r.y
            }) {
                out[i].h += 1;
            } else {
                out.push(r);
                open.push(out.len() - 1);
            }
        }
        out
    }
}

/// `src` over `dst`, straight alpha.
fn over(dst: [u8; 4], src: [u8; 4]) -> [u8; 4] {
    if src[3] == 255 || dst[3] == 0 {
        return src;
    }
    let (sa, da) = (src[3] as f32 / 255.0, dst[3] as f32 / 255.0);
    let oa = sa + da * (1.0 - sa);
    let ch = |s: u8, d: u8| ((s as f32 * sa + d as f32 * da * (1.0 - sa)) / oa).round() as u8;
    [ch(src[0], dst[0]), ch(src[1], dst[1]), ch(src[2], dst[2]), (oa * 255.0).round() as u8]
}

/// The body parts (base layer, outer layer) of a skin, left limbs as `mirror` flags.
struct Parts {
    head: (Part, Part),
    body: (Part, Part),
    r_arm: (Part, Part),
    l_arm: (Part, Part),
    r_leg: (Part, Part),
    l_leg: (Part, Part),
    /// 64x32 skin: the left limbs are the right limbs mirrored, and only the head has an outer layer.
    legacy: bool,
    arm_w: u32,
}

fn parts(s: &SkinPixels, model: SkinModel) -> Parts {
    let aw = if model == SkinModel::Slim { 3 } else { 4 };
    let p = |u, v, w, h, d| Part { u, v, w, h, d };
    let r_arm = p(40, 16, aw, 12, 4);
    let r_leg = p(0, 16, 4, 12, 4);
    Parts {
        head: (p(0, 0, 8, 8, 8), p(32, 0, 8, 8, 8)),
        body: (p(16, 16, 8, 12, 4), p(16, 32, 8, 12, 4)),
        r_arm: (r_arm, p(40, 32, aw, 12, 4)),
        l_arm: if s.modern() { (p(32, 48, aw, 12, 4), p(48, 48, aw, 12, 4)) } else { (r_arm, r_arm) },
        r_leg: (r_leg, p(0, 32, 4, 12, 4)),
        l_leg: if s.modern() { (p(16, 48, 4, 12, 4), p(0, 48, 4, 12, 4)) } else { (r_leg, r_leg) },
        legacy: !s.modern(),
        arm_w: aw,
    }
}

/// The whole player from one side: 16 x 32 texels from the front or back, 8 x 32 from a side.
pub fn figure(s: &SkinPixels, model: SkinModel, view: View) -> Figure {
    let pt = parts(s, model);
    let side = matches!(view, View::Right | View::Left);
    let mut c = Canvas::new(if side { 8 } else { 16 }, 32);
    let aw = pt.arm_w as i32;
    let face = match view {
        View::Front => Face::Front,
        View::Back => Face::Back,
        View::Right => Face::Right,
        View::Left => Face::Left,
    };
    // (part, x, y, mirrored left limb of a legacy skin)
    let mut order: Vec<((Part, Part), i32, i32, bool)> = Vec::new();
    let leg_mirror = pt.legacy;
    match view {
        View::Front => {
            order.push((pt.r_leg, 4, 20, false));
            order.push((pt.l_leg, 8, 20, leg_mirror));
            order.push((pt.body, 4, 8, false));
            order.push((pt.r_arm, 4 - aw, 8, false));
            order.push((pt.l_arm, 12, 8, leg_mirror));
        }
        View::Back => {
            order.push((pt.l_leg, 4, 20, leg_mirror));
            order.push((pt.r_leg, 8, 20, false));
            order.push((pt.body, 4, 8, false));
            order.push((pt.l_arm, 4 - aw, 8, leg_mirror));
            order.push((pt.r_arm, 12, 8, false));
        }
        View::Right => {
            order.push((pt.r_leg, 2, 20, false));
            order.push((pt.body, 2, 8, false));
            order.push((pt.r_arm, 2, 8, false));
        }
        View::Left => {
            order.push((pt.l_leg, 2, 20, leg_mirror));
            order.push((pt.body, 2, 8, false));
            order.push((pt.l_arm, 2, 8, leg_mirror));
        }
    }
    let head_x = if side { 0 } else { 4 };
    order.push((pt.head, head_x, 0, false));
    for (part, x, y, mirror) in order {
        c.blit(s, part.0, face, x, y, mirror);
        // the outer layer exists on 64x64 skins (and as a hat on the head of any skin)
        if s.modern() || (part.0.u == 0 && part.0.v == 0 && part.1.u == 32) {
            c.blit(s, part.1, face, x, y, mirror);
        }
    }
    Figure { w: c.w, h: c.h, runs: c.runs() }
}

/// Just the face (with the hat layer over it), 8 x 8 texels: a library tile.
pub fn head(s: &SkinPixels) -> Figure {
    let mut c = Canvas::new(8, 8);
    let h = Part { u: 0, v: 0, w: 8, h: 8, d: 8 };
    let hat = Part { u: 32, v: 0, w: 8, h: 8, d: 8 };
    c.blit(s, h, Face::Front, 0, 0, false);
    c.blit(s, hat, Face::Front, 0, 0, false);
    Figure { w: 8, h: 8, runs: c.runs() }
}

/// "Drag to turn": horizontal dragging on the preview steps through the four sides.
#[derive(Default)]
pub struct Turn {
    yaw: f32,
    anchor: Option<(f32, f32)>,
}

impl Turn {
    /// `grabbed`: the pointer is pressed on the preview this frame. Returns the side to draw.
    pub fn update(&mut self, ui: &Ui, grabbed: bool) -> View {
        if grabbed && self.anchor.is_none() {
            self.anchor = Some((ui.input.mouse.x, self.yaw));
        }
        if let Some((x0, yaw0)) = self.anchor {
            if ui.input.down {
                self.yaw = yaw0 + (ui.input.mouse.x - x0) * 1.3;
            } else {
                self.yaw = (self.yaw / 90.0).round() * 90.0;
                self.anchor = None;
            }
        }
        View::from_yaw(self.yaw)
    }
}
