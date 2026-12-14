//! Skin pixels for the 3D player widget (`jello_ui::PlayerModel`), and the drag-to-turn control.
//! Old 64x32 skins are converted to the 64x64 layout here (left limbs are the right limbs mirrored), so the
//! widget only ever sees one layout.
use jello_ui::{PlayerModel, SkinTexture, Ui};
use std::path::Path;
use std::sync::Arc;

/// A decoded skin, ready for the GPU.
pub struct SkinPixels {
    tex: Arc<SkinTexture>,
    slim: bool,
}

/// Where the 3D preview comes to rest: a little turned and looking down slightly, like the game's inventory.
pub const REST_YAW: f32 = -0.45;
pub const REST_PITCH: f32 = 0.12;

impl SkinPixels {
    pub fn load(path: &Path) -> Option<SkinPixels> {
        let img = image::open(path).ok()?.to_rgba8();
        let (w, h) = img.dimensions();
        (w == 64 && (h == 64 || h == 32)).then(|| SkinPixels::from_rgba(img.into_raw(), h))
    }

    fn from_rgba(raw: Vec<u8>, h: u32) -> SkinPixels {
        let mut rgba = vec![0u8; 64 * 64 * 4];
        rgba[..raw.len()].copy_from_slice(&raw);
        let legacy = h == 32;
        if legacy {
            // the right leg (0,16) and right arm (40,16) become the left ones at (16,48) and (32,48)
            for (sx, sy, dx, dy) in [(0, 16, 16, 48), (40, 16, 32, 48)] {
                mirror_box(&mut rgba, (sx, sy), (dx, dy), 4, 12, 4);
            }
        }
        // Slim ("Alex") skins leave the last two columns of the right arm's texture empty.
        let alpha = |x: usize, y: usize| rgba[(y * 64 + x) * 4 + 3];
        let slim = !legacy && alpha(55, 20) == 0 && alpha(54, 20) == 0;
        SkinPixels { tex: SkinTexture::new(rgba), slim }
    }

    pub fn looks_slim(&self) -> bool {
        self.slim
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
        SkinPixels { tex: SkinTexture::new(rgba), slim: false }
    }

    /// The model to draw for this skin.
    pub fn model(&self, slim: bool, yaw: f32, pitch: f32, sway: f32) -> PlayerModel {
        let mut m = PlayerModel::new(self.tex.clone());
        m.slim = slim;
        m.yaw = yaw;
        m.pitch = pitch;
        m.sway = sway;
        m
    }
}

/// Copy a box's whole texture area to `dst`, mirrored left to right (what the game does for old skins).
fn mirror_box(rgba: &mut [u8], src: (usize, usize), dst: (usize, usize), w: usize, h: usize, d: usize) {
    // faces as (x, y, width, height) inside the box's area, and which source face each one comes from
    let faces = [
        ((d, 0, w, d), (d, 0)),         // top
        ((d + w, 0, w, d), (d + w, 0)), // bottom
        ((0, d, d, h), (d + w, d)),     // right <- left
        ((d, d, w, h), (d, d)),         // front
        ((d + w, d, d, h), (0, d)),     // left <- right
        ((d + w + d, d, w, h), (d + w + d, d)),
    ];
    for ((fx, fy, fw, fh), (sx, sy)) in faces {
        for y in 0..fh {
            for x in 0..fw {
                let from = ((src.1 + sy + y) * 64 + src.0 + sx + (fw - 1 - x)) * 4;
                let to = ((dst.1 + fy + y) * 64 + dst.0 + fx + x) * 4;
                let px: [u8; 4] = rgba[from..from + 4].try_into().unwrap();
                rgba[to..to + 4].copy_from_slice(&px);
            }
        }
    }
}

/// Drag to turn the preview: yaw and a little pitch follow the pointer; a few seconds after letting go it eases
/// back to rest.
pub struct Turn {
    yaw: f32,
    pitch: f32,
    anchor: Option<[f32; 4]>,
    idle: f32,
}

impl Default for Turn {
    fn default() -> Turn {
        Turn { yaw: REST_YAW, pitch: REST_PITCH, anchor: None, idle: 0.0 }
    }
}

impl Turn {
    /// `grabbed`: the pointer is pressed on the preview this frame. Returns `(yaw, pitch)` to draw.
    pub fn update(&mut self, ui: &mut Ui, grabbed: bool) -> (f32, f32) {
        let dt = ui.dt().min(0.1);
        if grabbed && self.anchor.is_none() {
            let m = ui.input.mouse;
            self.anchor = Some([m.x, m.y, self.yaw, self.pitch]);
        }
        if let Some([x0, y0, yaw0, pitch0]) = self.anchor {
            if ui.input.down {
                let m = ui.input.mouse;
                self.yaw = yaw0 + (m.x - x0) * 0.012;
                self.pitch = (pitch0 + (m.y - y0) * 0.006).clamp(-0.25, 0.55);
                self.idle = 0.0;
            } else {
                self.anchor = None;
            }
        } else {
            self.idle += dt;
            if self.idle > 2.5 {
                // nearest equivalent of the rest angle, so it never spins the long way round
                let tau = std::f32::consts::TAU;
                let target = REST_YAW + ((self.yaw - REST_YAW) / tau).round() * tau;
                let k = 1.0 - (-dt * 5.0).exp();
                self.yaw += (target - self.yaw) * k;
                self.pitch += (REST_PITCH - self.pitch) * k;
            }
        }
        // the idle sway needs a steady trickle of frames
        ui.request_frame_in(1.0 / 30.0);
        (self.yaw, self.pitch)
    }
}
