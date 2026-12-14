//! The game's cape texture, drawn the same way `CosmeticTextures.drawCape` does (vanilla 64x32 cape layout at 4x:
//! height gradient everywhere, then a motif and a darker rim on the two 10 x 16 faces), so the preview's cape is the
//! one the game shows. Keep in step with the Java by hand.
use crate::cosmetics::Item;
use jello_ui::SkinTexture;
use std::sync::Arc;

const S: i32 = 4;

fn rgb(c: u32) -> [f32; 3] {
    [(c >> 16 & 0xFF) as f32, (c >> 8 & 0xFF) as f32, (c & 0xFF) as f32]
}

fn mix(a: [f32; 3], b: [f32; 3], t: f32) -> [f32; 3] {
    let k = t.clamp(0.0, 1.0);
    [0, 1, 2].map(|i| (a[i] + (b[i] - a[i]) * k).round())
}

/// A sparse, stable pattern: true for about one texel in `one_in` (Java's `long` arithmetic).
fn star(x: i32, y: i32, seed: i64, one_in: i64) -> bool {
    let mut h: i64 = (seed.wrapping_mul(31).wrapping_add((x as i64).wrapping_mul(73856093))) ^ (y as i64).wrapping_mul(19349663);
    h ^= ((h as u64) >> 13) as i64;
    h = h.wrapping_mul(0x5bd1e995);
    h ^= ((h as u64) >> 15) as i64;
    h.rem_euclid(one_in) == 0
}

/// Java's `String.hashCode` (the seed).
fn java_hash(s: &str) -> i64 {
    let mut h: i32 = 0;
    for u in s.encode_utf16() {
        h = h.wrapping_mul(31).wrapping_add(u as i32);
    }
    h as i64
}

fn motif(cape: &Item, color: [f32; 3], u: f32, v: f32, x: i32, y: i32, seed: i64) -> [f32; 3] {
    let accent = rgb(cape.accent);
    match cape.id {
        "jello_blue" => {
            let dx = (u - 0.5) / 0.26;
            let dy = (v - 0.42) / 0.2;
            let r = dx * dx + dy * dy - (-dy).max(0.0) * 0.35 * dx.abs();
            mix(color, accent, ((1.0 - r) * 3.0).clamp(0.0, 1.0) * 0.55)
        }
        "sunset" => {
            let dx = (u - 0.5) / 0.32;
            let dy = (v - 0.72) / 0.2;
            let sun = ((1.0 - (dx * dx + dy * dy)) * 4.0).clamp(0.0, 1.0);
            let band = (v - 0.74).abs() < 0.012 || (v - 0.8).abs() < 0.01;
            mix(color, accent, if band { sun * 0.25 } else { sun * 0.7 })
        }
        "mint" => {
            let stripe = (u * 1.6 + v) * 5.0;
            let s = stripe - stripe.floor();
            mix(color, accent, if s < 0.18 { 0.22 } else { 0.0 })
        }
        "night_sky" => {
            if star(x, y, seed, 70) {
                mix(color, accent, 0.95)
            } else if star(x - 1, y, seed, 300) || star(x + 1, y, seed, 300) || star(x, y - 1, seed, 300) || star(x, y + 1, seed, 300) {
                mix(color, accent, 0.4)
            } else if star(x, y, seed, 300) {
                accent
            } else {
                color
            }
        }
        "snow" => {
            if star(x, y, seed, if v > 0.6 { 45 } else { 90 }) { mix(color, accent, 0.75) } else { color }
        }
        "ember" => {
            if star(x, y, seed, if v > 0.55 { 40 } else { 160 }) { mix(color, accent, 0.9) } else { color }
        }
        _ => color,
    }
}

/// The 256 x 128 texture of a cape.
pub fn cape_texture(cape: &Item) -> Arc<SkinTexture> {
    let (w, h) = (64 * S, 32 * S);
    let mut px = vec![0u8; (w * h * 4) as usize];
    let (light, dark) = (rgb(cape.light), rgb(cape.dark));
    let put = |px: &mut [u8], x: i32, y: i32, c: [f32; 3]| {
        let i = ((y * w + x) * 4) as usize;
        px[i..i + 4].copy_from_slice(&[c[0] as u8, c[1] as u8, c[2] as u8, 255]);
    };
    for y in 0..h {
        let c = mix(light, dark, y as f32 / (h - 1) as f32);
        for x in 0..w {
            put(&mut px, x, y, c);
        }
    }
    let seed = java_hash(cape.id);
    for x0 in [S, 12 * S] {
        let (fw, fh) = (10 * S, 16 * S);
        for y in 0..fh {
            let v = y as f32 / (fh - 1) as f32;
            for x in 0..fw {
                let u = x as f32 / (fw - 1) as f32;
                let mut c = motif(cape, mix(light, dark, v), u, v, x, y, seed);
                let edge = x.min(fw - 1 - x).min(y.min(fh - 1 - y));
                if edge < 2 {
                    c = mix(c, [0.0; 3], if edge == 0 { 0.22 } else { 0.1 });
                }
                put(&mut px, x0 + x, S + y, c);
            }
        }
    }
    SkinTexture::image(w as u32, h as u32, px)
}
