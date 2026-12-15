//! Player heads for friends and party members: the real head from the player's skin once it has been
//! fetched, an 8x8 pixel face until then (the boards' faces for the boards' names).
use crate::backend::Backend;
use crate::mojang::Fetched;
use jello_ui::{Color, Image, Rect, Ui};
use std::collections::{HashMap, VecDeque};
use std::sync::mpsc;

const SIDE: u32 = 88;
const IN_FLIGHT: usize = 3;

#[derive(Default)]
pub struct Faces {
    images: HashMap<String, Image>,
    /// Heads cut from fetched skins, waiting to be uploaded on the next draw.
    arrived: HashMap<String, Vec<u8>>,
    queue: VecDeque<(String, String)>,
    asked: std::collections::HashSet<String>,
    pending: Vec<(String, mpsc::Receiver<Result<Fetched, String>>)>,
}

impl Faces {
    /// Ask for a player's real head (only ever for people Jello Network showed this account).
    pub fn want(&mut self, uuid: &str, name: &str) {
        if self.asked.insert(uuid.to_string()) {
            self.queue.push_back((uuid.to_string(), name.to_string()));
        }
    }

    /// Move skin lookups along.
    pub fn pump(&mut self, backend: &Backend) {
        while self.pending.len() < IN_FLIGHT {
            let Some((uuid, name)) = self.queue.pop_front() else { break };
            self.pending.push((uuid, backend.lookup_skin(name)));
        }
        let arrived = &mut self.arrived;
        self.pending.retain(|(uuid, rx)| match rx.try_recv() {
            Ok(Ok(skin)) => {
                if let Some(head) = head_from_skin(&skin.png) {
                    arrived.insert(uuid.clone(), head);
                }
                false
            }
            Ok(Err(_)) | Err(mpsc::TryRecvError::Disconnected) => false,
            Err(mpsc::TryRecvError::Empty) => true,
        });
    }

    pub fn draw(&mut self, ui: &mut Ui, r: Rect, radius: f32, uuid: &str, name: &str) {
        if let Some(head) = self.arrived.remove(uuid) {
            if let Some(old) = self.images.insert(uuid.to_string(), ui.upload_image(head, SIDE, SIDE)) {
                ui.free_image(old);
            }
        }
        let img = *self.images.entry(uuid.to_string()).or_insert_with(|| ui.upload_image(upscale(&made(uuid, name)), SIDE, SIDE));
        ui.image(img, r, [0.0, 0.0, 1.0, 1.0], Color::WHITE, radius);
    }
}

type Grid = [[[u8; 4]; 8]; 8];

fn rgb(c: u32) -> [u8; 4] {
    [(c >> 16) as u8, (c >> 8) as u8, c as u8, 255]
}

fn shade(c: [u8; 4], k: f32) -> [u8; 4] {
    let f = |v: u8| (v as f32 * (1.0 - k)) as u8;
    [f(c[0]), f(c[1]), f(c[2]), 255]
}

/// The boards' face: skin, hair, eyes, mouth and a shaded chin.
fn made(uuid: &str, name: &str) -> Grid {
    let (skin, hair, eyes, long) = match name {
        "Nova_K" => (0xc99a74, 0x4a3222, 0x3b5bdb, false),
        "Mira_Fox" => (0xf0cfa8, 0xb5532a, 0x2e7d4f, true),
        "KaitoDev" => (0xe0b48a, 0x1f1f24, 0x5a3a22, false),
        "Juno_Ray" => (0xa56f4b, 0xd9a441, 0x2e7d4f, true),
        _ => {
            const SKIN: [u32; 5] = [0xc99a74, 0xf0cfa8, 0xe0b48a, 0xa56f4b, 0xb98363];
            const HAIR: [u32; 6] = [0x4a3222, 0xb5532a, 0x1f1f24, 0xd9a441, 0x2a1c14, 0x7a4a2a];
            const EYES: [u32; 3] = [0x3b5bdb, 0x2e7d4f, 0x5a3a22];
            let h = uuid.bytes().fold(7u32, |a, b| a.wrapping_mul(31).wrapping_add(b as u32)) as usize;
            (SKIN[h % 5], HAIR[(h / 5) % 6], EYES[(h / 30) % 3], h / 90 % 2 == 0)
        }
    };
    let (skin, hair) = (rgb(skin), rgb(hair));
    let mut g: Grid = [[skin; 8]; 8];
    let mut put = |x: usize, y: usize, w: usize, h: usize, c: [u8; 4]| {
        for row in g.iter_mut().skip(y).take(h) {
            for px in row.iter_mut().skip(x).take(w) {
                *px = c;
            }
        }
    };
    put(0, 0, 8, 2, hair);
    if long {
        put(0, 2, 4, 1, hair);
        put(7, 2, 1, 2, hair);
        put(0, 3, 1, 3, hair);
    } else {
        put(0, 2, 2, 1, hair);
        put(6, 2, 2, 1, hair);
        put(0, 3, 1, 2, hair);
        put(7, 3, 1, 2, hair);
    }
    put(1, 4, 2, 1, rgb(0xffffff));
    put(5, 4, 2, 1, rgb(0xffffff));
    put(2, 4, 1, 1, rgb(eyes));
    put(5, 4, 1, 1, rgb(eyes));
    put(3, 6, 2, 1, shade(skin, 0.28));
    for px in g[7].iter_mut() {
        *px = shade(*px, 0.08);
    }
    g
}

fn upscale(g: &Grid) -> Vec<u8> {
    let cell = SIDE / 8;
    let mut out = Vec::with_capacity((SIDE * SIDE * 4) as usize);
    for y in 0..SIDE {
        for x in 0..SIDE {
            out.extend_from_slice(&g[(y / cell) as usize][(x / cell) as usize]);
        }
    }
    out
}

/// The face plus the hat layer of a 64-wide skin.
fn head_from_skin(png: &[u8]) -> Option<Vec<u8>> {
    let img = image::load_from_memory(png).ok()?.to_rgba8();
    if img.width() != 64 || !(img.height() == 64 || img.height() == 32) {
        return None;
    }
    let px = |x: u32, y: u32| img.get_pixel(x, y).0;
    // old skins fill the unused hat area with one opaque colour: not a hat
    let first = px(40, 8);
    let flat_hat = first[3] == 255 && (0..64).all(|i| px(40 + i % 8, 8 + i / 8) == first);
    let mut g: Grid = [[[0; 4]; 8]; 8];
    for (y, row) in g.iter_mut().enumerate() {
        for (x, out) in row.iter_mut().enumerate() {
            let face = px(8 + x as u32, 8 + y as u32);
            let hat = px(40 + x as u32, 8 + y as u32);
            *out = if hat[3] > 127 && !flat_hat { [hat[0], hat[1], hat[2], 255] } else { [face[0], face[1], face[2], 255] };
        }
    }
    Some(upscale(&g))
}
