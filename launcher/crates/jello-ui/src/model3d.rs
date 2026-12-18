//! A small 3D widget: the Minecraft player model, drawn with real boxes, the standard 64x64 skin layout on all six
//! faces, an inflated second layer, a perspective camera, a depth buffer and soft lighting.
//!
//! The CPU builds the vertices of one model already in clip space (rotation, camera and projection are done here), so
//! the GPU side (`render.rs`) is one pipeline with a skin texture and nothing else. `Ui::player` records a
//! [`PlayerModel`]; the renderer draws it into its own off-screen target (4x MSAA + depth), and that target is
//! composited into the screen at the widget's rect. A model whose inputs did not change is not drawn again.
//!
//! Units are Minecraft model pixels: feet at y = 0, head top at y = 32, +x is the player's left, +z is the front.
use bytemuck::{Pod, Zeroable};
use std::hash::{DefaultHasher, Hash, Hasher};
use std::sync::Arc;

/// An RGBA8 texture for the model: a 64x64 skin (straight alpha; old 64x32 skins must be converted first, the
/// launcher does) or, for a cape, an image in the 64x32 cape layout at any whole multiple of that size.
pub struct SkinTexture {
    pub(crate) key: u64,
    pub(crate) w: u32,
    pub(crate) h: u32,
    pub(crate) rgba: Vec<u8>,
}

impl SkinTexture {
    /// `rgba` must be exactly 64 * 64 * 4 bytes.
    pub fn new(rgba: Vec<u8>) -> Arc<SkinTexture> {
        assert_eq!(rgba.len(), 64 * 64 * 4, "a skin texture is 64x64 RGBA");
        SkinTexture::image(64, 64, rgba)
    }

    /// Any size, e.g. a cape drawn at 256 x 128.
    pub fn image(w: u32, h: u32, rgba: Vec<u8>) -> Arc<SkinTexture> {
        assert_eq!(rgba.len(), (w * h * 4) as usize, "texture size does not match its pixels");
        let mut hs = DefaultHasher::new();
        (w, h).hash(&mut hs);
        rgba.hash(&mut hs);
        Arc::new(SkinTexture { key: hs.finish(), w, h, rgba })
    }
}

/// Where a [`ColorBox`] is attached: its `center` and `pivot` are relative to this point.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub enum Attach {
    /// Feet centre.
    World,
    /// Centre of the head (follows nothing else; the head does not move).
    Head,
    /// Centre of the body.
    Body,
}

/// A flat-coloured box with a top-to-bottom gradient: for capes, hats, wings, halos and pets.
#[derive(Clone, Copy, Debug)]
pub struct ColorBox {
    pub attach: Attach,
    pub center: [f32; 3],
    pub size: [f32; 3],
    /// Euler angles (x, y, z) in radians, applied about `pivot`.
    pub rot: [f32; 3],
    pub pivot: [f32; 3],
    pub top: [u8; 3],
    pub bottom: [u8; 3],
}

impl ColorBox {
    pub fn new(attach: Attach, center: [f32; 3], size: [f32; 3], top: [u8; 3], bottom: [u8; 3]) -> ColorBox {
        ColorBox { attach, center, size, rot: [0.0; 3], pivot: center, top, bottom }
    }
    pub fn rotated(mut self, rot: [f32; 3], pivot: [f32; 3]) -> ColorBox {
        self.rot = rot;
        self.pivot = pivot;
        self
    }
}

/// How a [`MeshPart`] is drawn over the rest of the model.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub enum MeshBlend {
    /// Opaque; texels under 10% alpha are cut out.
    Cutout,
    /// See-through, over what is behind it (drawn after everything opaque, without writing depth).
    Translucent,
    /// A glow: light added to what is behind it (drawn last, without writing depth).
    Additive,
}

/// One vertex of a [`MeshPart`]: model pixels around the part's origin (+y up, +z the player's front), texture
/// coordinates from 0 to 1, a unit normal, and a straight-alpha RGBA tint the texture is multiplied by.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct MeshVertex {
    pub pos: [f32; 3],
    pub uv: [f32; 2],
    pub normal: [f32; 3],
    pub color: [u8; 4],
}

/// A textured, lit triangle mesh beside the player, three vertices per triangle: models made of more than boxes, such
/// as the game's wings and halos. Drawn with its own texture after the player, the cape and the boxes.
#[derive(Clone)]
pub struct MeshPart {
    pub attach: Attach,
    pub texture: Arc<SkinTexture>,
    pub tris: Arc<[MeshVertex]>,
    /// Stands for `tris` when the model decides whether to draw again: the same triangles, the same key.
    pub key: u64,
    /// Where the mesh's origin sits, relative to `attach`.
    pub offset: [f32; 3],
    /// Euler angles (x, y, z) in radians about the mesh's origin, applied before `offset`.
    pub rot: [f32; 3],
    pub blend: MeshBlend,
    /// Lit by nothing: the colours as they are, whatever the light (the game's full-bright parts).
    pub full_bright: bool,
}

impl MeshPart {
    /// A mesh at `attach` with no turn; `key` is worked out from the triangles, so make parts once and clone them.
    pub fn new(attach: Attach, texture: Arc<SkinTexture>, tris: Arc<[MeshVertex]>, blend: MeshBlend) -> MeshPart {
        let mut s = DefaultHasher::new();
        for v in tris.iter() {
            for f in v.pos.iter().chain(&v.uv).chain(&v.normal) {
                f.to_bits().hash(&mut s);
            }
            v.color.hash(&mut s);
        }
        MeshPart { attach, texture, tris, key: s.finish(), offset: [0.0; 3], rot: [0.0; 3], blend, full_bright: false }
    }
    pub fn placed(mut self, offset: [f32; 3], rot: [f32; 3]) -> MeshPart {
        self.offset = offset;
        self.rot = rot;
        self
    }
    pub fn full_bright(mut self, on: bool) -> MeshPart {
        self.full_bright = on;
        self
    }
}

#[derive(Clone)]
pub struct PlayerModel {
    pub skin: Arc<SkinTexture>,
    /// A cape, hanging from the shoulders like the game's (a box textured in the 64x32 cape layout).
    pub cape: Option<Arc<SkinTexture>>,
    /// 3 px arms instead of 4.
    pub slim: bool,
    /// Radians. 0 faces the camera, positive turns the front toward the viewer's right.
    pub yaw: f32,
    /// Radians. Positive looks down on the player a little.
    pub pitch: f32,
    /// Seconds, drives the game's idle arm sway (`HumanoidModel` idle: a slow breathing swing).
    pub sway: f32,
    pub boxes: Vec<ColorBox>,
    /// Textured triangle meshes, drawn after the boxes (opaque ones first, then see-through, then glows).
    pub meshes: Vec<MeshPart>,
    /// What the camera frames, in model units: lowest y, highest y, half the width.
    pub frame: [f32; 3],
}

impl PlayerModel {
    pub fn new(skin: Arc<SkinTexture>) -> PlayerModel {
        PlayerModel { skin, cape: None, slim: false, yaw: 0.0, pitch: 0.0, sway: 0.0, boxes: Vec::new(), meshes: Vec::new(), frame: [-0.5, 32.6, 11.0] }
    }

    pub(crate) fn hash(&self, w: u32, h: u32) -> u64 {
        let mut s = DefaultHasher::new();
        (self.skin.key, self.cape.as_ref().map(|c| c.key), self.slim, w, h).hash(&mut s);
        for f in [self.yaw, self.pitch, self.sway, self.frame[0], self.frame[1], self.frame[2]] {
            f.to_bits().hash(&mut s);
        }
        for b in &self.boxes {
            b.attach.hash(&mut s);
            for f in b.center.iter().chain(&b.size).chain(&b.rot).chain(&b.pivot) {
                f.to_bits().hash(&mut s);
            }
            (b.top, b.bottom).hash(&mut s);
        }
        for m in &self.meshes {
            (m.key, m.texture.key, m.attach, m.blend, m.full_bright).hash(&mut s);
            for f in m.offset.iter().chain(&m.rot) {
                f.to_bits().hash(&mut s);
            }
        }
        s.finish()
    }
}

/// One vertex, already in clip space. `color.a` is 0 to sample the skin, 1 to use `color.rgb`.
#[repr(C)]
#[derive(Clone, Copy, Pod, Zeroable)]
pub(crate) struct Vertex {
    pub pos: [f32; 4],
    pub uv: [f32; 2],
    pub color: [f32; 4],
    pub shade: f32,
}

// ---- small matrix helpers ------------------------------------------------------------------------------

type V3 = [f32; 3];
type M3 = [[f32; 3]; 3];

fn mul(a: &M3, b: &M3) -> M3 {
    let mut o = [[0.0; 3]; 3];
    for (i, row) in o.iter_mut().enumerate() {
        for (j, c) in row.iter_mut().enumerate() {
            *c = (0..3).map(|k| a[i][k] * b[k][j]).sum();
        }
    }
    o
}

fn apply(m: &M3, p: V3) -> V3 {
    [0, 1, 2].map(|i| m[i][0] * p[0] + m[i][1] * p[1] + m[i][2] * p[2])
}

fn rot_x(a: f32) -> M3 {
    let (s, c) = a.sin_cos();
    [[1.0, 0.0, 0.0], [0.0, c, -s], [0.0, s, c]]
}
fn rot_y(a: f32) -> M3 {
    let (s, c) = a.sin_cos();
    [[c, 0.0, s], [0.0, 1.0, 0.0], [-s, 0.0, c]]
}
fn rot_z(a: f32) -> M3 {
    let (s, c) = a.sin_cos();
    [[c, -s, 0.0], [s, c, 0.0], [0.0, 0.0, 1.0]]
}
/// Z * Y * X, the order the game's model parts use.
fn euler(r: V3) -> M3 {
    mul(&rot_z(r[2]), &mul(&rot_y(r[1]), &rot_x(r[0])))
}

fn add(a: V3, b: V3) -> V3 {
    [a[0] + b[0], a[1] + b[1], a[2] + b[2]]
}
fn sub(a: V3, b: V3) -> V3 {
    [a[0] - b[0], a[1] - b[1], a[2] - b[2]]
}

/// Camera and projection.
struct Cam {
    view: M3,
    centre: V3,
    dist: f32,
    f: f32,
    aspect: f32,
}

const NEAR: f32 = 10.0;
const FAR: f32 = 600.0;
const FOV_Y: f32 = 26.0 * std::f32::consts::PI / 180.0;

impl Cam {
    fn new(m: &PlayerModel, aspect: f32) -> Cam {
        let [y0, y1, half_w] = m.frame;
        let t = (FOV_Y * 0.5).tan();
        let dist = ((y1 - y0) * 0.5 / t).max(half_w / (t * aspect)) * 1.03;
        Cam { view: mul(&rot_x(m.pitch), &rot_y(m.yaw)), centre: [0.0, (y0 + y1) * 0.5, 0.0], dist, f: 1.0 / t, aspect }
    }
    /// Model space -> eye space (camera at the origin looking down -z).
    fn eye(&self, p: V3) -> V3 {
        let v = apply(&self.view, sub(p, self.centre));
        [v[0], v[1], v[2] - self.dist]
    }
    fn clip(&self, e: V3) -> [f32; 4] {
        let z = e[2];
        [e[0] * self.f / self.aspect, e[1] * self.f, z * (FAR / (NEAR - FAR)) + NEAR * FAR / (NEAR - FAR), -z]
    }
}

/// Soft key light from the upper left in front, plus a strong ambient floor, so faces keep close to the skin's own
/// colours (front about 0.97, top 1, sides 0.7 to 0.85, underside 0.7) the way skin viewers show them.
fn shade(n_eye: V3) -> f32 {
    let l = [-0.3f32, 0.78, 0.55];
    let len = (l[0] * l[0] + l[1] * l[1] + l[2] * l[2]).sqrt();
    let d = (n_eye[0] * l[0] + n_eye[1] * l[1] + n_eye[2] * l[2]) / len;
    (0.70 + 0.45 * d.max(0.0)).min(1.0)
}

struct Builder<'a> {
    cam: &'a Cam,
    out: Vec<Vertex>,
}

/// How one box is coloured.
enum Paint {
    /// Skin layout: origin `(u, v)` and the box size `w x h x d` in texels.
    Skin { u: f32, v: f32, w: f32, h: f32, d: f32, tex: [f32; 2] },
    Gradient { top: [u8; 3], bottom: [u8; 3] },
}

impl Builder<'_> {
    /// A box from `min` to `max` in model space, rotated about `pivot` by `rot`, painted by `paint`.
    fn cuboid(&mut self, min: V3, max: V3, rot: V3, pivot: V3, paint: &Paint) {
        let r = euler(rot);
        let pose = |p: V3| add(apply(&r, sub(p, pivot)), pivot);
        // corners per face as (left-bottom, right-bottom, right-top, left-top) seen from outside, plus normal
        let (x0, y0, z0, x1, y1, z1) = (min[0], min[1], min[2], max[0], max[1], max[2]);
        let faces: [([V3; 4], V3); 6] = [
            // front (+z)
            ([[x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1]], [0.0, 0.0, 1.0]),
            // back (-z)
            ([[x1, y0, z0], [x0, y0, z0], [x0, y1, z0], [x1, y1, z0]], [0.0, 0.0, -1.0]),
            // the player's right (-x)
            ([[x0, y0, z0], [x0, y0, z1], [x0, y1, z1], [x0, y1, z0]], [-1.0, 0.0, 0.0]),
            // the player's left (+x)
            ([[x1, y0, z1], [x1, y0, z0], [x1, y1, z0], [x1, y1, z1]], [1.0, 0.0, 0.0]),
            // top (+y): the picture's lower edge is the front
            ([[x0, y1, z1], [x1, y1, z1], [x1, y1, z0], [x0, y1, z0]], [0.0, 1.0, 0.0]),
            // bottom (-y)
            ([[x0, y0, z0], [x1, y0, z0], [x1, y0, z1], [x0, y0, z1]], [0.0, -1.0, 0.0]),
        ];
        for (i, (corners, n)) in faces.iter().enumerate() {
            let uv: [[f32; 2]; 4] = match paint {
                Paint::Skin { u, v, w, h, d, tex } => {
                    // texture rect of this face: x, y, width, height
                    let (fx, fy, fw, fh) = match i {
                        0 => (u + d, v + d, *w, *h),
                        1 => (u + d + w + d, v + d, *w, *h),
                        2 => (*u, v + d, *d, *h),
                        3 => (u + d + w, v + d, *d, *h),
                        4 => (u + d, *v, *w, *d),
                        _ => (u + d + w, *v, *w, *d),
                    };
                    let e = 0.01;
                    let (u0, u1, v0, v1) = ((fx + e) / tex[0], (fx + fw - e) / tex[0], (fy + e) / tex[1], (fy + fh - e) / tex[1]);
                    [[u0, v1], [u1, v1], [u1, v0], [u0, v0]]
                }
                Paint::Gradient { .. } => [[0.0; 2]; 4],
            };
            let nr = apply(&r, *n);
            let ne = apply(&self.cam.view, nr);
            let sh = shade(ne);
            let mut vs = [Vertex { pos: [0.0; 4], uv: [0.0; 2], color: [0.0; 4], shade: sh }; 4];
            for k in 0..4 {
                let p = pose(corners[k]);
                vs[k].pos = self.cam.clip(self.cam.eye(p));
                vs[k].uv = uv[k];
                if let Paint::Gradient { top, bottom } = paint {
                    let c = if corners[k][1] >= (y0 + y1) * 0.5 { top } else { bottom };
                    vs[k].color = [c[0] as f32 / 255.0, c[1] as f32 / 255.0, c[2] as f32 / 255.0, 1.0];
                }
            }
            self.out.extend_from_slice(&[vs[0], vs[1], vs[2], vs[0], vs[2], vs[3]]);
        }
    }
}

/// All triangles of a player (and its extra boxes) for a target of `aspect` = width / height.
/// Triangles of the player (and extra boxes) and of the cape, which has its own texture.
pub(crate) struct Built {
    pub body: Vec<Vertex>,
    pub cape: Vec<Vertex>,
    /// Each mesh part's triangles, by its index in `PlayerModel::meshes`.
    pub meshes: Vec<Vec<Vertex>>,
}

/// Where an attach point is on the model.
fn attach_origin(a: Attach) -> V3 {
    match a {
        Attach::World => [0.0, 0.0, 0.0],
        Attach::Head => [0.0, 28.0, 0.0],
        Attach::Body => [0.0, 18.0, 0.0],
    }
}

/// A mesh part's triangles in clip space. A face turned away from the camera is lit as its other side would be (thin
/// wings are seen from both sides).
fn mesh_vertices(cam: &Cam, part: &MeshPart) -> Vec<Vertex> {
    let r = euler(part.rot);
    let base = add(attach_origin(part.attach), part.offset);
    part.tris
        .iter()
        .map(|v| {
            let p = add(apply(&r, v.pos), base);
            let e = cam.eye(p);
            let mut n = apply(&cam.view, apply(&r, v.normal));
            // the camera looks down -z from the origin: a face is seen from behind when its normal points away from it
            if n[0] * e[0] + n[1] * e[1] + n[2] * e[2] > 0.0 {
                n = [-n[0], -n[1], -n[2]];
            }
            let sh = if part.full_bright { 1.0 } else { shade(n) };
            Vertex { pos: cam.clip(e), uv: v.uv, color: v.color.map(|c| c as f32 / 255.0), shade: sh }
        })
        .collect()
}

pub(crate) fn build(m: &PlayerModel, aspect: f32) -> Built {
    let cam = Cam::new(m, aspect);
    let mut b = Builder { cam: &cam, out: Vec::with_capacity(36 * 24) };
    let aw = if m.slim { 3.0 } else { 4.0 };
    let s = m.sway;
    // the game's idle sway: arms hang a little away from the body and breathe
    let breathe = ((s * 1.8).cos() * 0.05 + 0.05) * 0.6;
    let swing = (s * 1.34).sin() * 0.05 * 0.6;
    let r_arm_pose = [swing, 0.0, breathe];
    let l_arm_pose = [-swing, 0.0, -breathe];
    let skin = |u: f32, v: f32, w: f32, h: f32, d: f32| Paint::Skin { u, v, w, h, d, tex: [64.0, 64.0] };
    // (min, max, rot, pivot, base layer origin (u, v), outer layer origin, width)
    struct P {
        min: V3,
        max: V3,
        rot: V3,
        pivot: V3,
        base: (f32, f32),
        outer: (f32, f32),
        w: f32,
        h: f32,
        d: f32,
        grow: f32,
    }
    let parts = [
        P { min: [-4.0, 12.0, -2.0], max: [4.0, 24.0, 2.0], rot: [0.0; 3], pivot: [0.0; 3], base: (16.0, 16.0), outer: (16.0, 32.0), w: 8.0, h: 12.0, d: 4.0, grow: 0.25 },
        P { min: [-4.0 - aw, 12.0, -2.0], max: [-4.0, 24.0, 2.0], rot: r_arm_pose, pivot: [-4.0 - aw * 0.5, 22.0, 0.0], base: (40.0, 16.0), outer: (40.0, 32.0), w: aw, h: 12.0, d: 4.0, grow: 0.25 },
        P { min: [4.0, 12.0, -2.0], max: [4.0 + aw, 24.0, 2.0], rot: l_arm_pose, pivot: [4.0 + aw * 0.5, 22.0, 0.0], base: (32.0, 48.0), outer: (48.0, 48.0), w: aw, h: 12.0, d: 4.0, grow: 0.25 },
        P { min: [-4.0, 0.0, -2.0], max: [0.0, 12.0, 2.0], rot: [0.0; 3], pivot: [-2.0, 12.0, 0.0], base: (0.0, 16.0), outer: (0.0, 32.0), w: 4.0, h: 12.0, d: 4.0, grow: 0.25 },
        P { min: [0.0, 0.0, -2.0], max: [4.0, 12.0, 2.0], rot: [0.0; 3], pivot: [2.0, 12.0, 0.0], base: (16.0, 48.0), outer: (0.0, 48.0), w: 4.0, h: 12.0, d: 4.0, grow: 0.25 },
        P { min: [-4.0, 24.0, -4.0], max: [4.0, 32.0, 4.0], rot: [0.0; 3], pivot: [0.0; 3], base: (0.0, 0.0), outer: (32.0, 0.0), w: 8.0, h: 8.0, d: 8.0, grow: 0.5 },
    ];
    for p in &parts {
        b.cuboid(p.min, p.max, p.rot, p.pivot, &skin(p.base.0, p.base.1, p.w, p.h, p.d));
    }
    // outer layer after the base layer, slightly larger (alpha cut-out happens in the shader)
    for p in &parts {
        let g = p.grow;
        b.cuboid(sub(p.min, [g; 3]), add(p.max, [g; 3]), p.rot, p.pivot, &skin(p.outer.0, p.outer.1, p.w, p.h, p.d));
    }
    for c in &m.boxes {
        let origin = match c.attach {
            Attach::World => [0.0, 0.0, 0.0],
            Attach::Head => [0.0, 28.0, 0.0],
            Attach::Body => [0.0, 18.0, 0.0],
        };
        let h = [c.size[0] * 0.5, c.size[1] * 0.5, c.size[2] * 0.5];
        let ctr = add(origin, c.center);
        b.cuboid(sub(ctr, h), add(ctr, h), c.rot, add(origin, c.pivot), &Paint::Gradient { top: c.top, bottom: c.bottom });
    }
    let body = b.out;
    let mut cape = Builder { cam: &cam, out: Vec::new() };
    if m.cape.is_some() {
        // vanilla: a 10 x 16 x 1 box hanging from the shoulders against the back, leaning out 6 degrees, with a little
        // flutter from the same clock as the arm sway
        let lean = 6.0f32.to_radians() + (s * 1.1).sin() * 0.02;
        cape.cuboid([-5.0, 8.0, -3.0], [5.0, 24.0, -2.0], [lean, 0.0, 0.0], [0.0, 24.0, -2.0], &Paint::Skin { u: 0.0, v: 0.0, w: 10.0, h: 16.0, d: 1.0, tex: [64.0, 32.0] });
    }
    let meshes = m.meshes.iter().map(|part| mesh_vertices(&cam, part)).collect();
    Built { body, cape: cape.out, meshes }
}
