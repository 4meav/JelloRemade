//! The in-game Wardrobe's catalogue and its save file, so the launcher and the game share one choice.
//!
//! The game keeps what you wear in `<game dir>/sigma5/cosmetics.json` (`CosmeticStore` in the client:
//! `{"version":1,"equipped":{"capes":"sunset",..},"wheel":["wave",..]}`). The launcher starts the game with
//! `--gameDir <profile folder>`, so the file for a profile is `<profile folder>/sigma5/cosmetics.json`.
//! The game reads it once when it starts: a change made here shows the next time the game is started.
//!
//! The catalogue itself is Java code (`Cosmetic.java`, `Emote.java`), not a data file, so the table below
//! is a copy of it: ids, names and the three colours the client draws every model and cape from. Ids the
//! table does not know are left alone in the file (the game ignores ids it does not know).
use serde_json::{Map, Value, json};
use std::path::{Path, PathBuf};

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
            Category::Capes => "Capes",
            Category::Wings => "Wings",
            Category::Hats => "Hats",
            Category::Halos => "Halos",
            Category::Pets => "Pets",
            Category::Emotes => "Emotes",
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
            Category::Capes => "Shown on your back. One at a time.",
            Category::Wings => "Fold while you walk, open when you jump.",
            Category::Hats => "Sit on your head over the skin layer.",
            Category::Halos => "A soft ring that floats above you.",
            Category::Pets => "Follow you around. Hidden in PvP.",
            Category::Emotes => "Hold B in game to open the wheel. Pick up to 16, 8 to a page.",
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
    it("feather", "Feather", Category::Wings, 0xF7F8FB, 0xC9D2DE, 0xE6EBF2),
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

/// A profile's `sigma5/cosmetics.json`, kept as JSON so fields this launcher does not know survive a save.
pub struct Wardrobe {
    path: PathBuf,
    root: Map<String, Value>,
}

impl Wardrobe {
    /// `profile_dir` is the folder the game runs in (`Paths::profile_dir(id)`).
    pub fn open(profile_dir: &Path) -> Wardrobe {
        let path = profile_dir.join("sigma5").join("cosmetics.json");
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
