//! Wallpaper layers and logo, embedded in the binary and decoded on worker threads while the GPU
//! initialises.
use jello_ui::{Gfx, Image};
use std::thread::JoinHandle;

const BACKGROUND: &[u8] = include_bytes!("../assets/background.png");
const MIDDLE: &[u8] = include_bytes!("../assets/middle.png");
const FOREGROUND: &[u8] = include_bytes!("../assets/foreground.png");
const LOGO: &[u8] = include_bytes!("../assets/logo_large_2x.png");

type Decoded = (Vec<u8>, u32, u32);

pub struct Jobs(Vec<JoinHandle<Decoded>>);

fn decode(bytes: &'static [u8]) -> JoinHandle<Decoded> {
    std::thread::spawn(move || {
        let img = image::load_from_memory_with_format(bytes, image::ImageFormat::Png).expect("embedded png").to_rgba8();
        let (w, h) = img.dimensions();
        (img.into_raw(), w, h)
    })
}

pub fn spawn_decoders() -> Jobs {
    Jobs(vec![decode(BACKGROUND), decode(MIDDLE), decode(FOREGROUND), decode(LOGO)])
}

pub struct Assets {
    pub layers: [Image; 3],
    pub logo: Image,
}

impl Jobs {
    pub fn upload(self, gfx: &mut Gfx) -> Assets {
        let mut out = self.0.into_iter().enumerate().map(|(i, j)| {
            let (px, w, h) = j.join().expect("decode thread");
            gfx.load_image(&px, w, h, i == 3)
        });
        let layers = [out.next().unwrap(), out.next().unwrap(), out.next().unwrap()];
        Assets { layers, logo: out.next().unwrap() }
    }
}
