//! Wallpaper layers, logo and the Jello icon mark, embedded in the binary and decoded on worker threads while
//! the GPU initialises.
use jello_ui::{Gfx, Image};
use std::thread::JoinHandle;

const BACKGROUND: &[u8] = include_bytes!("../assets/background.png");
const MIDDLE: &[u8] = include_bytes!("../assets/middle.png");
const FOREGROUND: &[u8] = include_bytes!("../assets/foreground.png");
const LOGO: &[u8] = include_bytes!("../assets/logo_large_2x.png");
/// The launcher icon's pixel J for the sidebar, drawn per size: 16, 20, 24 and 32 px.
const MARK: [&[u8]; 4] = [
    include_bytes!("../assets/icon/icon_16.png"),
    include_bytes!("../assets/icon/icon_20.png"),
    include_bytes!("../assets/icon/icon_24.png"),
    include_bytes!("../assets/icon/icon_32.png"),
];

/// Id of the exe's icon resource (`assets/icon/jello-launcher.ico`, embedded by build.rs).
pub const ICON_RESOURCE: u16 = 1;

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
    let mut jobs = vec![decode(BACKGROUND), decode(MIDDLE), decode(FOREGROUND), decode(LOGO)];
    jobs.extend(MARK.map(decode));
    Jobs(jobs)
}

pub struct Assets {
    pub layers: [Image; 3],
    pub logo: Image,
    /// The sidebar mark at 16, 20, 24 and 32 px; see [`Assets::mark`].
    marks: [Image; 4],
}

impl Assets {
    /// The sidebar mark drawn for a 16 px slot at this display scale: the smallest one that covers it.
    pub fn mark(&self, scale: f32) -> Image {
        let want = 16.0 * scale - 0.5;
        self.marks.iter().copied().find(|m| m.w >= want).unwrap_or(self.marks[3])
    }
}

impl Jobs {
    pub fn upload(self, gfx: &mut Gfx) -> Assets {
        let mut out = self.0.into_iter().enumerate().map(|(i, j)| {
            let (px, w, h) = j.join().expect("decode thread");
            gfx.load_image(&px, w, h, i == 3)
        });
        let layers = [out.next().unwrap(), out.next().unwrap(), out.next().unwrap()];
        let logo = out.next().unwrap();
        let marks = [out.next().unwrap(), out.next().unwrap(), out.next().unwrap(), out.next().unwrap()];
        Assets { layers, logo, marks }
    }
}
