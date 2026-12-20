//! The in-game Wardrobe's catalogue and its save file, so the launcher and the game share one choice.
//!
//! The game keeps what you wear in `<game dir>/jello/cosmetics.json` (`CosmeticStore` in the client:
//! `{"version":1,"equipped":{"capes":"sunset",..},"wheel":["wave",..]}`). The launcher starts the game with
//! `--gameDir <profile folder>`, so the file for a profile is `<profile folder>/jello/cosmetics.json`.
//! The game reads it once when it starts: a change made here shows the next time the game is started.
//!
//! The catalogue itself is Java code (`Cosmetic.java`, `Emote.java`), not a data file, so the table below
//! is a copy of it: ids, names and the three colours the client draws every model and cape from. Ids the
//! table does not know are left alone in the file (the game ignores ids it does not know).
use jello_core::t;
use jello_ui::{Attach, MeshBlend, MeshPart, MeshVertex, SkinTexture};
use serde_json::{Map, Value, json};
use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::sync::{Arc, OnceLock};

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Category {
    Capes,
    Wings,
    Hats,
    Halos,
    Pets,
    Emotes,
}

pub const CATEGORIES: [Category; 6] = [Category::Capes, Category::Wings, Category::Hats, Category::Halos, Category::Pets, Category::Emotes];

impl Category {
    pub fn title(self) -> &'static str {
        match self {
            Category::Capes => t!("wardrobe.category.capes"),
            Category::Wings => t!("wardrobe.category.wings"),
            Category::Hats => t!("wardrobe.category.hats"),
            Category::Halos => t!("wardrobe.category.halos"),
            Category::Pets => t!("wardrobe.category.pets"),
            Category::Emotes => t!("wardrobe.category.emotes"),
        }
    }
    /// The key in `cosmetics.json` (`CosmeticCategory.key()` in the client).
    pub fn key(self) -> &'static str {
        match self {
            Category::Capes => "capes",
            Category::Wings => "wings",
            Category::Hats => "hats",
            Category::Halos => "halos",
            Category::Pets => "pets",
            Category::Emotes => "emotes",
        }
    }
    pub fn hint(self) -> &'static str {
        match self {
            Category::Capes => t!("wardrobe.hint.capes"),
            Category::Wings => t!("wardrobe.hint.wings"),
            Category::Hats => t!("wardrobe.hint.hats"),
            Category::Halos => t!("wardrobe.hint.halos"),
            Category::Pets => t!("wardrobe.hint.pets"),
            Category::Emotes => t!("wardrobe.hint.emotes"),
        }
    }
}

/// One wearable cosmetic. `light`/`dark` are the ends of its gradient (top to bottom of a cape, root to tip of a
/// wing); `accent` is a detail colour. 0xRRGGBB.
pub struct Item {
    pub id: &'static str,
    pub name: &'static str,
    pub category: Category,
    pub light: u32,
    pub dark: u32,
    pub accent: u32,
}

const fn it(id: &'static str, name: &'static str, category: Category, light: u32, dark: u32, accent: u32) -> Item {
    Item { id, name, category, light, dark, accent }
}

/// Copy of `Cosmetic.java`'s static block, in the same (Wardrobe) order.
pub static ITEMS: [Item; 24] = [
    it("jello_blue", "Jello Blue", Category::Capes, 0x5AA9FF, 0x2F6FD6, 0xFFFFFF),
    it("sunset", "Sunset", Category::Capes, 0xFF9A5A, 0xD6456B, 0xFFE3B0),
    it("mint", "Mint", Category::Capes, 0x7EE8C6, 0x2AA58A, 0xFFFFFF),
    it("night_sky", "Night Sky", Category::Capes, 0x22264A, 0x5B4BB3, 0xFFF4C8),
    it("snow", "Snow", Category::Capes, 0xFFFFFF, 0xCFD8E3, 0x8FB8E8),
    it("ember", "Ember", Category::Capes, 0xFFCF5A, 0xE0492B, 0xFFF1B8),
    it("feather", "Feather", Category::Wings, 0xFBFCFE, 0xD9E0EA, 0xE9EEF4),
    it("dragon", "Dragon", Category::Wings, 0x5B4BB3, 0x22264A, 0x2A2540),
    it("butterfly", "Butterfly", Category::Wings, 0xFF9A5A, 0x3D99F6, 0x26262B),
    it("frost", "Frost", Category::Wings, 0xCFEFFF, 0x6FB7FF, 0xFFFFFF),
    it("ember_wings", "Ember", Category::Wings, 0xFFCF5A, 0xE0492B, 0x7A2414),
    it("leaf", "Leaf", Category::Wings, 0xA6E36B, 0x3E8F3A, 0x2D6B2A),
    it("beanie", "Beanie", Category::Hats, 0x3D99F6, 0x2A78D0, 0xFFFFFF),
    it("top_hat", "Top Hat", Category::Hats, 0x2E2E34, 0x1C1C21, 0xD6456B),
    it("crown", "Crown", Category::Hats, 0xF5C542, 0xD9A21E, 0xD6456B),
    it("cap", "Cap", Category::Hats, 0xD6456B, 0xB13456, 0xFFFFFF),
    it("party", "Party", Category::Hats, 0xFF9A5A, 0xD6456B, 0xFFE066),
    it("headphones", "Headphones", Category::Hats, 0x55555C, 0x2A2A2E, 0x3D99F6),
    it("gold", "Gold", Category::Halos, 0xFFE08A, 0xF5C542, 0xFFF6D6),
    it("ice", "Ice", Category::Halos, 0xD2F0FF, 0x8FD3FF, 0xFFFFFF),
    it("rose", "Rose", Category::Halos, 0xFFC2D4, 0xFF8FB1, 0xFFFFFF),
    it("slime", "Slime", Category::Pets, 0x9CF0A6, 0x5BC46A, 0x2F6B37),
    it("bee", "Bee", Category::Pets, 0xF5C542, 0xE0A526, 0x2A2A2E),
    it("axolotl", "Axolotl", Category::Pets, 0xFFC2D2, 0xFF9AB8, 0xD94C86),
];

pub fn items_of(c: Category) -> impl Iterator<Item = &'static Item> {
    ITEMS.iter().filter(move |i| i.category == c)
}

pub fn item(c: Category, id: &str) -> Option<&'static Item> {
    items_of(c).find(|i| i.id == id)
}

/// An emote: `key` is `Emote.key()` (the lower-case enum name), `color` its tile colour.
pub struct EmoteInfo {
    pub key: &'static str,
    pub name: &'static str,
    pub color: u32,
    /// Seconds it runs; 0 loops until the player moves.
    pub seconds: f32,
}

/// Copy of the `Emote` enum, in order (the first eight are the wheel's first page).
pub static EMOTES: [EmoteInfo; 16] = [
    EmoteInfo { key: "wave", name: "Wave", color: 0x3D99F6, seconds: 3.0 },
    EmoteInfo { key: "clap", name: "Clap", color: 0xFF9A5A, seconds: 3.0 },
    EmoteInfo { key: "dab", name: "Dab", color: 0x7EE8C6, seconds: 2.0 },
    EmoteInfo { key: "bow", name: "Bow", color: 0x5B4BB3, seconds: 2.2 },
    EmoteInfo { key: "floss", name: "Floss", color: 0xD6456B, seconds: 0.0 },
    EmoteInfo { key: "sit", name: "Sit", color: 0x26262B, seconds: 0.0 },
    EmoteInfo { key: "point", name: "Point", color: 0x2AA58A, seconds: 2.5 },
    EmoteInfo { key: "facepalm", name: "Facepalm", color: 0xF5A623, seconds: 2.6 },
    EmoteInfo { key: "cheer", name: "Cheer", color: 0xF5C542, seconds: 3.0 },
    EmoteInfo { key: "shrug", name: "Shrug", color: 0x8E9AAF, seconds: 2.2 },
    EmoteInfo { key: "salute", name: "Salute", color: 0x3E6FD8, seconds: 2.5 },
    EmoteInfo { key: "think", name: "Think", color: 0x9B7BE0, seconds: 3.5 },
    EmoteInfo { key: "groove", name: "Groove", color: 0xFF6FA8, seconds: 0.0 },
    EmoteInfo { key: "spin", name: "Spin", color: 0x4FC3F7, seconds: 2.4 },
    EmoteInfo { key: "zombie", name: "Zombie", color: 0x5E8C4A, seconds: 0.0 },
    EmoteInfo { key: "laugh", name: "Laugh", color: 0xFF8A65, seconds: 3.0 },
];

pub fn emote(key: &str) -> Option<&'static EmoteInfo> {
    EMOTES.iter().find(|e| e.key == key)
}

/// `CosmeticStore.WHEEL_SIZE`.
pub const WHEEL_SIZE: usize = 16;

/// A profile's `jello/cosmetics.json`, kept as JSON so fields this launcher does not know survive a save.
pub struct Wardrobe {
    path: PathBuf,
    root: Map<String, Value>,
}

impl Wardrobe {
    /// `jello` is Jello's folder of the profile (`Paths::jello_dir_for`).
    pub fn open(jello: &Path) -> Wardrobe {
        let path = jello.join("cosmetics.json");
        let root = match std::fs::read_to_string(&path) {
            Ok(text) => match serde_json::from_str::<Value>(&text) {
                Ok(Value::Object(m)) => m,
                _ => {
                    // not what the game writes: keep it aside and start empty, like the game does
                    let _ = std::fs::rename(&path, path.with_extension("json.bad"));
                    Map::new()
                }
            },
            Err(_) => Map::new(),
        };
        Wardrobe { path, root }
    }

    /// The id worn in a category (only ids this launcher knows, like the game does for its own).
    pub fn equipped(&self, c: Category) -> Option<&'static Item> {
        let id = self.root.get("equipped")?.get(c.key())?.as_str()?;
        item(c, id)
    }

    pub fn equipped_count(&self) -> usize {
        CATEGORIES.iter().filter(|c| self.equipped(**c).is_some()).count()
    }

    /// Wear it, or take it off if it is already on (one per category).
    pub fn toggle(&mut self, it: &Item) -> std::io::Result<()> {
        let worn = self.equipped(it.category).is_some_and(|w| w.id == it.id);
        let eq = self.equipped_map();
        if worn {
            eq.remove(it.category.key());
        } else {
            eq.insert(it.category.key().into(), json!(it.id));
        }
        self.save()
    }

    /// Nothing worn in `c`.
    pub fn take_off(&mut self, c: Category) -> std::io::Result<()> {
        if self.equipped_map().remove(c.key()).is_some() {
            return self.save();
        }
        Ok(())
    }

    /// "Take it all off": nothing worn. The emote wheel stays.
    pub fn take_all_off(&mut self) -> std::io::Result<()> {
        self.equipped_map().clear();
        self.save()
    }

    /// Emote keys on the wheel, in order.
    pub fn wheel(&self) -> Vec<String> {
        let mut out: Vec<String> = Vec::new();
        if let Some(Value::Array(a)) = self.root.get("wheel") {
            for k in a.iter().filter_map(Value::as_str) {
                if emote(k).is_some() && !out.iter().any(|o| o == k) && out.len() < WHEEL_SIZE {
                    out.push(k.to_string());
                }
            }
        }
        out
    }

    /// Put an emote on the wheel's first free slot, or take it off. False when the wheel is full.
    pub fn toggle_wheel(&mut self, key: &str) -> std::io::Result<bool> {
        let mut w = self.wheel();
        if let Some(i) = w.iter().position(|k| k == key) {
            w.remove(i);
        } else if w.len() >= WHEEL_SIZE {
            return Ok(false);
        } else {
            w.push(key.to_string());
        }
        self.root.insert("wheel".into(), json!(w));
        self.save().map(|_| true)
    }

    fn equipped_map(&mut self) -> &mut Map<String, Value> {
        let e = self.root.entry("equipped").or_insert_with(|| Value::Object(Map::new()));
        if !e.is_object() {
            *e = Value::Object(Map::new());
        }
        e.as_object_mut().expect("just made an object")
    }

    fn save(&mut self) -> std::io::Result<()> {
        self.root.entry("version").or_insert(json!(1));
        self.root.entry("equipped").or_insert_with(|| Value::Object(Map::new()));
        self.root.entry("wheel").or_insert_with(|| json!([]));
        if let Some(dir) = self.path.parent() {
            std::fs::create_dir_all(dir)?;
        }
        let tmp = self.path.with_file_name("cosmetics.json.tmp");
        let text = serde_json::to_string_pretty(&Value::Object(self.root.clone())).map_err(std::io::Error::other)?;
        std::fs::write(&tmp, text)?;
        std::fs::rename(&tmp, &self.path)
    }
}

// ---- the game's own models and pictures ------------------------------------------------------------------------

/// The game's wing, halo, hat and pet models and the atlas they sample, written by the client's `CosmeticExport`
/// (`COSMETICS_EXPORT=1 ./gradlew test --tests '*CosmeticModelsTest*'`; that test fails when these are out of date).
const MODELS: &[u8] = include_bytes!("../assets/cosmetics/models.bin");
const ATLAS: &[u8] = include_bytes!("../assets/cosmetics/atlas.png");

macro_rules! thumbnails {
    ($($id:literal),* $(,)?) => {
        &[$(($id, include_bytes!(concat!("../../../../src/main/resources/assets/sigma/gui/jello/cosmetics/", $id, ".png")))),*]
    };
}

/// The tile pictures: the client's own thumbnails, baked from the same models.
static THUMBNAILS: &[(&str, &[u8])] = thumbnails!(
    "jello_blue", "sunset", "mint", "night_sky", "snow", "ember", "feather", "dragon", "butterfly", "frost", "ember_wings", "leaf",
    "beanie", "top_hat", "crown", "cap", "party", "headphones", "gold", "ice", "rose", "slime", "bee", "axolotl",
);

/// The PNG of an item's tile picture.
pub fn thumbnail(id: &str) -> Option<&'static [u8]> {
    THUMBNAILS.iter().find(|(k, _)| *k == id).map(|(_, b)| *b)
}

/// When a part of a model shows.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Pose {
    Always,
    /// Wings folded on the back.
    Ground,
    /// Wings open.
    Air,
}

/// One run of a model's triangles (one pose, blend and lighting), around the model's own origin; `lo`/`hi` bound it.
pub struct Section {
    pub pose: Pose,
    pub part: MeshPart,
    pub lo: [f32; 3],
    pub hi: [f32; 3],
}

/// Every model by item id.
pub struct Models {
    by_id: HashMap<String, Vec<Section>>,
}

impl Models {
    pub fn of(&self, id: &str) -> &[Section] {
        self.by_id.get(id).map_or(&[], Vec::as_slice)
    }
}

/// The models, read once.
pub fn models() -> &'static Models {
    static MODELS_ONCE: OnceLock<Models> = OnceLock::new();
    MODELS_ONCE.get_or_init(|| {
        let atlas = image::load_from_memory_with_format(ATLAS, image::ImageFormat::Png).expect("embedded atlas").to_rgba8();
        let (w, h) = atlas.dimensions();
        parse_models(MODELS, &SkinTexture::image(w, h, atlas.into_raw())).expect("embedded models")
    })
}

struct Reader<'a> {
    b: &'a [u8],
    at: usize,
}

impl<'a> Reader<'a> {
    fn take(&mut self, n: usize) -> Option<&'a [u8]> {
        let s = self.b.get(self.at..self.at + n)?;
        self.at += n;
        Some(s)
    }
    fn u8(&mut self) -> Option<u8> {
        Some(self.take(1)?[0])
    }
    fn u16(&mut self) -> Option<u16> {
        Some(u16::from_le_bytes(self.take(2)?.try_into().ok()?))
    }
    fn i16(&mut self) -> Option<i16> {
        Some(i16::from_le_bytes(self.take(2)?.try_into().ok()?))
    }
    fn u32(&mut self) -> Option<u32> {
        Some(u32::from_le_bytes(self.take(4)?.try_into().ok()?))
    }
    /// 18 bytes: position in 1/64 px, uv in 1/65535, normal in 1/127, a spare byte, RGBA.
    fn vertex(&mut self) -> Option<MeshVertex> {
        let pos = [self.i16()?, self.i16()?, self.i16()?].map(|v| v as f32 / 64.0);
        let uv = [self.u16()?, self.u16()?].map(|v| v as f32 / 65535.0);
        let n = self.take(4)?;
        let normal = [n[0], n[1], n[2]].map(|v| (v as i8) as f32 / 127.0);
        let c = self.take(4)?;
        Some(MeshVertex { pos, uv, normal, color: [c[0], c[1], c[2], c[3]] })
    }
}

/// `models.bin` (format in `CosmeticExport.java`): quads, turned into two triangles each.
fn parse_models(b: &[u8], atlas: &Arc<SkinTexture>) -> Option<Models> {
    let mut r = Reader { b, at: 0 };
    if r.take(4)? != b"JCM1" {
        return None;
    }
    let mut by_id = HashMap::new();
    for _ in 0..r.u16()? {
        let len = r.u8()? as usize;
        let id = std::str::from_utf8(r.take(len)?).ok()?.to_string();
        let mut sections = Vec::new();
        for _ in 0..r.u8()? {
            let pose = match r.u8()? {
                1 => Pose::Ground,
                2 => Pose::Air,
                _ => Pose::Always,
            };
            let blend = match r.u8()? {
                1 => MeshBlend::Translucent,
                2 => MeshBlend::Additive,
                _ => MeshBlend::Cutout,
            };
            let bright = r.u8()? != 0;
            let quads = r.u32()? as usize;
            let mut tris = Vec::with_capacity(quads * 6);
            let (mut lo, mut hi) = ([f32::MAX; 3], [f32::MIN; 3]);
            for _ in 0..quads {
                let q = [r.vertex()?, r.vertex()?, r.vertex()?, r.vertex()?];
                for v in &q {
                    for k in 0..3 {
                        lo[k] = lo[k].min(v.pos[k]);
                        hi[k] = hi[k].max(v.pos[k]);
                    }
                }
                tris.extend_from_slice(&[q[0], q[1], q[2], q[0], q[2], q[3]]);
            }
            let part = MeshPart::new(Attach::World, atlas.clone(), tris.into(), blend).full_bright(bright);
            sections.push(Section { pose, part, lo, hi });
        }
        by_id.insert(id, sections);
    }
    (r.at == b.len()).then_some(Models { by_id })
}

/// The highest point of a hat above the neck, in model pixels (`CosmeticModels.hatTop` in the client, y flipped).
pub fn hat_top(hat: &Item) -> f32 {
    match hat.id {
        "beanie" => 12.5,
        "top_hat" => 16.4,
        "crown" => 13.3,
        "cap" => 10.4,
        "party" => 19.5,
        "headphones" => 10.2,
        _ => 8.0,
    }
}

/// How high above the neck the halo floats: clear of the hat (`CosmeticsLayer.haloHeight` in the client).
pub fn halo_height(hat: Option<&Item>) -> f32 {
    hat.map_or(12.6, |h| (hat_top(h) + 2.6).max(12.6))
}

/// True for pets that fly (`CosmeticModels.flies`).
pub fn flies(pet: &Item) -> bool {
    pet.id == "bee"
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn every_model_and_picture_is_there() {
        let m = models();
        for it in ITEMS.iter() {
            assert!(thumbnail(it.id).is_some(), "no picture for {}", it.id);
            if it.category != Category::Capes {
                assert!(!m.of(it.id).is_empty(), "no model for {}", it.id);
            }
        }
        // wings fold and open; halos have a ring and a glow
        for it in items_of(Category::Wings) {
            assert!(m.of(it.id).iter().any(|s| s.pose == Pose::Ground));
            assert!(m.of(it.id).iter().any(|s| s.pose == Pose::Air));
        }
        for it in items_of(Category::Halos) {
            assert!(m.of(it.id).iter().any(|s| s.part.blend == MeshBlend::Additive && s.part.full_bright));
        }
    }

    /// The client of 26.3 reads the old folder, also when the profile has none yet.
    #[test]
    fn what_you_pick_goes_where_the_profiles_client_reads_it() {
        let d = tempfile::tempdir().unwrap();
        let paths = jello_core::Paths::new(d.path());
        for (version, dir) in [("26.3", jello_core::OLD_JELLO_DIR), ("26.4.1", jello_core::JELLO_DIR)] {
            let profile = jello_core::Profile { id: version.replace('.', "-"), version: version.into(), ..Default::default() };
            let it = &ITEMS[0];
            Wardrobe::open(&paths.jello_dir_for(&profile)).toggle(it).unwrap();
            let game = paths.profile_dir(&profile.id);
            assert!(game.join(dir).join("cosmetics.json").is_file(), "{version}");
            assert_eq!(std::fs::read_dir(&game).unwrap().count(), 1, "{version}: only that folder");
            assert_eq!(Wardrobe::open(&paths.jello_dir_for(&profile)).equipped(it.category).map(|w| w.id), Some(it.id));
        }
    }

    #[test]
    fn open_wings_spread_wider_than_folded_ones() {
        let m = models();
        let span = |id: &str, pose: Pose| m.of(id).iter().filter(|s| s.pose == pose).map(|s| s.hi[0].max(-s.lo[0])).fold(0.0f32, f32::max);
        for it in items_of(Category::Wings) {
            assert!(span(it.id, Pose::Air) > span(it.id, Pose::Ground) + 4.0, "{}", it.id);
        }
    }
}
