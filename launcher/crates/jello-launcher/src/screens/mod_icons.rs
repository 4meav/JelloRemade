//! Icons for the "Built into Jello" rows. Jello ships none of them: each is the icon the mod's own jar names
//! (`jello_core::jar_icon`) once that jar is in the profile's mods folder, else the icon of its Modrinth project
//! (`BuiltinMod::modrinth`), fetched once. That needs no client release, so a switch the downloaded release does not
//! list yet still gets its icon. A copy is kept in `<Jello folder>/icons/mods/<key>.png`,
//! so an icon stays after its mod is switched off (which takes the jar away). Until one exists, the row keeps
//! its colour tile.
use crate::backend::Backend;
use jello_core::{BUILTIN_MODS, ModList, Paths};
use jello_ui::{Color, Image, Rect, Ui};
use std::collections::{HashMap, HashSet};
use std::path::{Path, PathBuf};
use std::sync::mpsc;

/// Uploaded size: twice the 30 px tile, so it stays sharp at 2x.
const SIDE: u32 = 64;
/// Largest icon file taken from Modrinth.
const MAX_BYTES: usize = 1 << 20;
const MODRINTH_CDN: &str = "https://cdn.modrinth.com/data/";

#[derive(Default)]
pub struct ModIcons {
    images: HashMap<&'static str, Image>,
    /// The file each image was made from, to notice a newer jar's icon.
    shown: HashMap<&'static str, Vec<u8>>,
    /// Decoded at `SIDE`, waiting to be uploaded at the next draw.
    ready: HashMap<&'static str, Vec<u8>>,
    /// Asked Modrinth already (once per run, answer or not).
    asked: HashSet<&'static str>,
    pending: Vec<(&'static str, mpsc::Receiver<Option<Vec<u8>>>)>,
    dir: PathBuf,
    /// The Jello plugins of the add-on list, by Fabric id: the icon their jar names, kept as `plugin-<id>.png`.
    plugins: HashMap<String, Image>,
    plugins_shown: HashMap<String, Vec<u8>>,
    plugins_ready: HashMap<String, Vec<u8>>,
}

impl ModIcons {
    /// After the mods folder was read: take each built-in mod's icon from its jar there and keep a copy, use the
    /// copies kept earlier, and (when `backend` is given) ask Modrinth for the ones still missing.
    pub fn refresh(&mut self, paths: &Paths, list: &ModList, backend: Option<&Backend>) {
        self.dir = paths.root().join("icons").join("mods");
        let mut missing = Vec::new();
        for m in BUILTIN_MODS.iter() {
            let file = self.dir.join(format!("{}.png", m.key));
            let from_jar = list.user.iter().filter(|u| u.id.as_deref() == Some(m.key)).find_map(|u| jello_core::jar_icon(&u.path));
            let png = match from_jar {
                Some(png) => {
                    if std::fs::read(&file).ok().as_deref() != Some(png.as_slice()) {
                        keep(&file, &png);
                    }
                    Some(png)
                }
                None => std::fs::read(&file).ok(),
            };
            match png {
                Some(png) => self.show(m.key, png),
                None => missing.push(m.key),
            }
        }
        let Some(backend) = backend else { return };
        missing.retain(|k| !self.asked.contains(k));
        if missing.is_empty() {
            return;
        }
        for m in BUILTIN_MODS.iter().filter(|m| missing.contains(&m.key)) {
            self.asked.insert(m.key);
            self.pending.push((m.key, backend.fetch(from_modrinth(m.modrinth.to_string()))));
        }
    }

    /// The add-on list's plugins (`ids`): the icon from the jar in the mods folder (Play put it there when switched
    /// on), else the copy kept from before. None until it was installed once: the row keeps its puzzle tile.
    pub fn refresh_plugins(&mut self, paths: &Paths, list: &ModList, ids: &[String]) {
        let dir = paths.root().join("icons").join("mods");
        for id in ids {
            let file = dir.join(format!("plugin-{id}.png"));
            let png = match list.user.iter().filter(|u| u.id.as_deref() == Some(id.as_str())).find_map(|u| jello_core::jar_icon(&u.path)) {
                Some(png) => {
                    if std::fs::read(&file).ok().as_deref() != Some(png.as_slice()) {
                        keep(&file, &png);
                    }
                    Some(png)
                }
                None => std::fs::read(&file).ok(),
            };
            if let Some(png) = png
                && self.plugins_shown.get(id) != Some(&png)
                && let Some(rgba) = decode(&png)
            {
                self.plugins_ready.insert(id.clone(), rgba);
                self.plugins_shown.insert(id.clone(), png);
            }
        }
    }

    /// A plugin's icon in a tile; `false` if there is none (draw the puzzle tile instead).
    pub fn draw_plugin(&mut self, ui: &mut Ui, id: &str, r: Rect, radius: f32) -> bool {
        if let Some(rgba) = self.plugins_ready.remove(id)
            && let Some(old) = self.plugins.insert(id.to_string(), ui.upload_image(rgba, SIDE, SIDE))
        {
            ui.free_image(old);
        }
        let Some(img) = self.plugins.get(id) else { return false };
        ui.image(*img, r, [0.0, 0.0, 1.0, 1.0], Color::WHITE, radius);
        true
    }

    fn show(&mut self, key: &'static str, png: Vec<u8>) {
        if self.shown.get(key) == Some(&png) {
            return;
        }
        if let Some(rgba) = decode(&png) {
            self.ready.insert(key, rgba);
            self.shown.insert(key, png);
        }
    }

    /// The icon in a tile; `false` if there is none yet (draw the colour tile instead).
    pub fn draw(&mut self, ui: &mut Ui, key: &'static str, r: Rect, radius: f32) -> bool {
        let mut arrived = Vec::new();
        self.pending.retain(|(k, rx)| match rx.try_recv() {
            Ok(got) => {
                arrived.extend(got.map(|png| (*k, png)));
                false
            }
            Err(mpsc::TryRecvError::Disconnected) => false,
            Err(mpsc::TryRecvError::Empty) => true,
        });
        for (k, png) in arrived {
            keep(&self.dir.join(format!("{k}.png")), &png);
            self.show(k, png);
        }
        if let Some(rgba) = self.ready.remove(key) {
            if let Some(old) = self.images.insert(key, ui.upload_image(rgba, SIDE, SIDE)) {
                ui.free_image(old);
            }
        }
        let Some(img) = self.images.get(key) else { return false };
        ui.image(*img, r, [0.0, 0.0, 1.0, 1.0], Color::WHITE, radius);
        true
    }
}

/// Write next to the place first, then move it there.
fn keep(file: &Path, png: &[u8]) {
    let Some(dir) = file.parent() else { return };
    let tmp = file.with_extension("png.tmp");
    let _ = std::fs::create_dir_all(dir).and_then(|_| std::fs::write(&tmp, png)).and_then(|_| std::fs::rename(&tmp, file));
}

/// RGBA at `SIDE` x `SIDE`: pixel art (smaller icons) stays crisp, larger ones are scaled smoothly.
fn decode(bytes: &[u8]) -> Option<Vec<u8>> {
    use image::imageops::FilterType;
    let img = image::load_from_memory(bytes).ok()?.to_rgba8();
    let filter = if img.width() < SIDE || img.height() < SIDE { FilterType::Nearest } else { FilterType::Lanczos3 };
    Some(image::imageops::resize(&img, SIDE, SIDE, filter).into_raw())
}

/// The project's icon from Modrinth: its `icon_url`, only from Modrinth's own file host, and only if it decodes.
async fn from_modrinth(project: String) -> Option<Vec<u8>> {
    let c = reqwest::Client::builder()
        .user_agent(concat!("jello-launcher/", env!("CARGO_PKG_VERSION")))
        .timeout(std::time::Duration::from_secs(15))
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .ok()?;
    let v: serde_json::Value = c.get(format!("https://api.modrinth.com/v2/project/{project}")).send().await.ok()?.error_for_status().ok()?.json().await.ok()?;
    let url = v.get("icon_url")?.as_str()?;
    if !url.starts_with(MODRINTH_CDN) {
        return None;
    }
    let r = c.get(url).send().await.ok()?.error_for_status().ok()?;
    if r.content_length().is_some_and(|n| n as usize > MAX_BYTES) {
        return None;
    }
    let b = r.bytes().await.ok()?;
    // kept as a PNG whatever Modrinth served (often WebP), so the copy is read like a jar's
    let img = image::load_from_memory(&b).ok().filter(|_| b.len() <= MAX_BYTES)?;
    let mut png = Vec::new();
    img.write_to(&mut std::io::Cursor::new(&mut png), image::ImageFormat::Png).ok()?;
    Some(png)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn addon_sources() -> serde_json::Value {
        serde_json::from_str(&std::fs::read_to_string(concat!(env!("CARGO_MANIFEST_DIR"), "/../../release/addon-sources.json")).unwrap()).unwrap()
    }

    /// The icon comes from the same Modrinth project the release downloads the mod from.
    #[test]
    fn icon_projects_match_the_add_on_sources() {
        let sources = addon_sources();
        for m in BUILTIN_MODS.iter() {
            assert_eq!(sources["mods"][m.key]["modrinth"][0].as_str(), Some(m.modrinth), "{}", m.key);
        }
    }

    /// Live: every built-in mod's icon from Modrinth, the way the Mods screen fetches it. `cargo test -p jello-launcher -- --ignored modrinth_icons_live`;
    /// `JELLO_ICON_KEEP=<folder>` keeps them as `<key>.png` there (a Jello folder's `icons/mods`).
    #[test]
    #[ignore = "network: fetches from Modrinth"]
    fn modrinth_icons_live() {
        let rt = tokio::runtime::Builder::new_current_thread().enable_all().build().unwrap();
        let keep_in = std::env::var_os("JELLO_ICON_KEEP").map(PathBuf::from);
        for m in BUILTIN_MODS.iter() {
            let png = rt.block_on(from_modrinth(m.modrinth.to_string())).unwrap_or_else(|| panic!("no icon for {}", m.key));
            assert!(decode(&png).is_some(), "{} does not decode", m.key);
            if let Some(dir) = &keep_in {
                keep(&dir.join(format!("{}.png", m.key)), &png);
            }
        }
    }

    #[test]
    fn icons_are_kept_and_scaled() {
        let t = std::env::temp_dir().join(format!("jello-mod-icons-{}", std::process::id()));
        let file = t.join("icons").join("mods").join("sodium.png");
        let mut png = Vec::new();
        image::RgbaImage::from_pixel(16, 16, image::Rgba([1, 2, 3, 255])).write_to(&mut std::io::Cursor::new(&mut png), image::ImageFormat::Png).unwrap();
        keep(&file, &png);
        assert_eq!(std::fs::read(&file).unwrap(), png);
        let rgba = decode(&png).unwrap();
        assert_eq!(rgba.len(), (SIDE * SIDE * 4) as usize);
        assert_eq!(&rgba[..4], &[1, 2, 3, 255]);
        assert!(decode(b"not an image").is_none());
        let _ = std::fs::remove_dir_all(&t);
    }
}
