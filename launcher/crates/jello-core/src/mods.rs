use std::fs::{self, File};
use std::io::Read;
use std::path::{Path, PathBuf};

use serde::Deserialize;
use serde_json::Value;

use crate::error::{Error, IoContext, Result};
use crate::paths::Paths;
use crate::plugins::{self, PluginApi, PluginMeta};
use crate::profile::Profile;
use crate::t;

/// A mod that ships inside Jello, as listed under "Built into Jello" on the Mods screen.
#[derive(Debug, PartialEq, Eq)]
pub struct BuiltinMod {
    /// Fabric mod id; the key for on/off in [`Profile::builtin_mods`].
    pub key: &'static str,
    pub name: &'static str,
    /// In English; [`BuiltinMod::describe`] gives it in the launcher's language.
    pub description: &'static str,
    /// Tile colour on the mock, `#rrggbb`.
    pub tile: &'static str,
    pub default_on: bool,
    /// Its Modrinth project, where the launcher gets the row's icon before the jar is installed.
    pub modrinth: &'static str,
}

pub const BUILTIN_MODS: [BuiltinMod; 9] = [
    BuiltinMod { key: "sodium", name: "Sodium", description: "Draws the world much faster", tile: "#3b8b5a", default_on: true, modrinth: "AANobbMI" },
    BuiltinMod { key: "lithium", name: "Lithium", description: "Faster game logic", tile: "#5aa9ff", default_on: true, modrinth: "gvQqBUqZ" },
    BuiltinMod { key: "ferritecore", name: "FerriteCore", description: "Uses less memory", tile: "#b07a4a", default_on: true, modrinth: "uXXizFIs" },
    BuiltinMod { key: "immediatelyfast", name: "ImmediatelyFast", description: "Faster HUD and text drawing", tile: "#d6456b", default_on: true, modrinth: "5ZwdcRci" },
    BuiltinMod { key: "continuity", name: "Continuity", description: "Connected textures", tile: "#7ee8c6", default_on: true, modrinth: "1IjD5062" },
    BuiltinMod { key: "entity_texture_features", name: "Entity Texture Features", description: "Random and glowing mob textures", tile: "#f5c542", default_on: false, modrinth: "BVzZfTc1" },
    BuiltinMod { key: "nuit", name: "Nuit", description: "Custom skies from resource packs", tile: "#5b4bb3", default_on: true, modrinth: "YBz7DOs8" },
    // Off by default: it changes how the game talks to every server, and it was never loaded before.
    BuiltinMod { key: "viafabricplus", name: "ViaFabricPlus", description: "Join servers on other Minecraft versions", tile: "#21618c", default_on: false, modrinth: "rIC2XJV4" },
    // Installs ViaVersion (older servers) and ViaBackwards (newer servers) with it. Never on together with ViaFabricPlus:
    // see EXCLUSIVE_MODS.
    BuiltinMod { key: "viafabric", name: "ViaFabric", description: "Join servers from 1.8 to 26.4", tile: "#084868", default_on: false, modrinth: "YlKdE5VK" },
];

impl BuiltinMod {
    /// The row's line under the name, in the launcher's language.
    pub fn describe(&self) -> &'static str {
        match self.key {
            "sodium" => t!("mods.builtin.sodium"),
            "lithium" => t!("mods.builtin.lithium"),
            "ferritecore" => t!("mods.builtin.ferritecore"),
            "immediatelyfast" => t!("mods.builtin.immediatelyfast"),
            "continuity" => t!("mods.builtin.continuity"),
            "entity_texture_features" => t!("mods.builtin.entity_texture_features"),
            "nuit" => t!("mods.builtin.nuit"),
            "viafabricplus" => t!("mods.builtin.viafabricplus"),
            "viafabric" => t!("mods.builtin.viafabric"),
            _ => self.description,
        }
    }
}

/// Built-in mods that refuse to load together (each one's `breaks` names the other): turning one on turns the other off.
pub const EXCLUSIVE_MODS: [(&str, &str); 1] = [("viafabricplus", "viafabric")];

/// The built-in mods that turning `key` on turns off.
pub fn excluded_by(key: &str) -> impl Iterator<Item = &'static str> + '_ {
    EXCLUSIVE_MODS.iter().filter_map(move |&(a, b)| if a == key { Some(b) } else if b == key { Some(a) } else { None })
}

#[derive(Debug)]
pub struct BuiltinModState {
    pub info: &'static BuiltinMod,
    pub enabled: bool,
}

/// A jar in the profile's mods folder.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct UserMod {
    /// File name as on disk, `x.jar` or `x.jar.disabled`.
    pub file_name: String,
    pub path: PathBuf,
    pub enabled: bool,
    /// Fabric mod id from `fabric.mod.json`, if the jar has one.
    pub id: Option<String>,
    /// Display name: `name`, else `id`, else the file name without extensions.
    pub name: String,
    pub version: Option<String>,
    pub size_bytes: u64,
    pub description: Option<String>,
    pub authors: Vec<String>,
    /// Set when the jar is a Jello plugin (`entrypoints.jello`).
    pub plugin: Option<PluginMeta>,
    /// Jello's own jar: the plugin APIs it runs (`custom."jello:pluginApi"`).
    pub plugin_api: Option<PluginApi>,
}

#[derive(Debug)]
pub struct ModList {
    pub builtin: Vec<BuiltinModState>,
    /// Sorted by name.
    pub user: Vec<UserMod>,
}

#[derive(Deserialize)]
struct FabricModJson {
    id: Option<String>,
    name: Option<String>,
    version: Option<String>,
    description: Option<String>,
    /// Strings or `{"name": ...}` objects.
    authors: Option<Vec<Value>>,
    entrypoints: Option<Value>,
    custom: Option<Value>,
    depends: Option<Value>,
}

const DISABLED_SUFFIX: &str = ".disabled";

impl ModList {
    /// Built-in mods with this profile's on/off, plus the jars in the profile's mods
    /// folder (the shared folder or its own, per its Mods setting).
    pub fn load(paths: &Paths, profile: &Profile) -> Result<ModList> {
        let builtin = BUILTIN_MODS
            .iter()
            .map(|info| BuiltinModState {
                info,
                enabled: profile.builtin_enabled(info.key),
            })
            .collect();
        let dir = paths.mods_dir_for(profile);
        let mut user = Vec::new();
        if dir.is_dir() {
            for entry in fs::read_dir(&dir).at(&dir)? {
                let entry = entry.at(&dir)?;
                let file_name = entry.file_name().to_string_lossy().into_owned();
                let lower = file_name.to_ascii_lowercase();
                let enabled = if lower.ends_with(".jar") {
                    true
                } else if lower.ends_with(&format!(".jar{DISABLED_SUFFIX}")) {
                    false
                } else {
                    continue;
                };
                if !entry.file_type().at(&dir)?.is_file() {
                    continue;
                }
                user.push(read_user_mod(entry.path(), file_name, enabled));
            }
        }
        user.sort_by_key(|m| m.name.to_lowercase());
        Ok(ModList { builtin, user })
    }

    /// Enable or disable a jar by renaming it to or from `.jar.disabled`.
    pub fn set_user_enabled(
        paths: &Paths,
        profile: &Profile,
        file_name: &str,
        enabled: bool,
    ) -> Result<()> {
        let dir = paths.mods_dir_for(profile);
        check_file_name(file_name)?;
        let from = dir.join(file_name);
        if !from.is_file() {
            return Err(Error::Invalid(t!("mods.error.missing", file = file_name)));
        }
        let currently_on = !file_name.to_ascii_lowercase().ends_with(DISABLED_SUFFIX);
        if currently_on == enabled {
            return Ok(());
        }
        let new_name = if enabled {
            file_name[..file_name.len() - DISABLED_SUFFIX.len()].to_string()
        } else {
            format!("{file_name}{DISABLED_SUFFIX}")
        };
        let to = dir.join(&new_name);
        if to.exists() {
            return Err(Error::Invalid(t!("mods.error.exists", file = new_name)));
        }
        fs::rename(&from, &to).at(&from)
    }

    /// "Add a mod file": copy a `.jar` into the profile's mods folder. Returns the new
    /// path. An existing file of the same name is not overwritten.
    pub fn add_user_mod(paths: &Paths, profile: &Profile, src: &Path) -> Result<PathBuf> {
        let name = src
            .file_name()
            .map(|n| n.to_string_lossy().into_owned())
            .unwrap_or_default();
        if !name.to_ascii_lowercase().ends_with(".jar") {
            return Err(Error::Invalid(t!("mods.error.not_jar").into()));
        }
        let file = File::open(src).at(src)?;
        if zip::ZipArchive::new(file).is_err() {
            return Err(Error::Invalid(t!("mods.error.bad_jar", file = name)));
        }
        let dir = paths.mods_dir_for(profile);
        fs::create_dir_all(&dir).at(&dir)?;
        let dest = dir.join(&name);
        if dest.exists() || dir.join(format!("{name}{DISABLED_SUFFIX}")).exists() {
            return Err(Error::Invalid(t!("mods.error.already_added", file = name)));
        }
        fs::copy(src, &dest).at(&dest)?;
        Ok(dest)
    }
}

fn check_file_name(name: &str) -> Result<()> {
    if name.is_empty() || name.contains(['/', '\\']) || name == ".." || name == "." {
        return Err(Error::Invalid(format!("bad file name {name:?}")));
    }
    Ok(())
}

fn read_user_mod(path: PathBuf, file_name: String, enabled: bool) -> UserMod {
    let size_bytes = fs::metadata(&path).map(|m| m.len()).unwrap_or(0);
    let meta = read_fabric_json(&path);
    let stem = file_name
        .trim_end_matches(DISABLED_SUFFIX)
        .trim_end_matches(".jar")
        .to_string();
    let mut m = UserMod {
        file_name,
        path,
        enabled,
        id: None,
        name: stem,
        version: None,
        size_bytes,
        description: None,
        authors: Vec::new(),
        plugin: None,
        plugin_api: None,
    };
    if let Some(j) = meta {
        let some = |s: Option<String>| s.map(|s| s.trim().to_string()).filter(|s| !s.is_empty());
        m.id = some(j.id);
        if let Some(n) = some(j.name).or_else(|| m.id.clone()) {
            m.name = n;
        }
        m.version = some(j.version);
        m.description = some(j.description);
        m.authors = j
            .authors
            .unwrap_or_default()
            .iter()
            .filter_map(|a| a.as_str().or_else(|| a.get("name").and_then(Value::as_str)))
            .map(str::to_string)
            .collect();
        m.plugin = plugins::plugin_meta(j.entrypoints.as_ref(), j.custom.as_ref());
        m.plugin_api = plugins::plugin_api(j.custom.as_ref());
    }
    m
}

/// The icon a mod's own jar names in `fabric.mod.json` ("icon": a path, or sizes to paths, the largest taken), as
/// PNG bytes. `None` if the jar names none, or the file is missing, over 1 MiB or not a PNG.
pub fn jar_icon(path: &Path) -> Option<Vec<u8>> {
    let mut zip = zip::ZipArchive::new(File::open(path).ok()?).ok()?;
    let json: Value = {
        let mut entry = zip.by_name("fabric.mod.json").ok()?;
        if entry.size() > 4 * 1024 * 1024 {
            return None;
        }
        let mut text = String::new();
        entry.read_to_string(&mut text).ok()?;
        parse_fabric_json(&text)?
    };
    let name = match json.get("icon")? {
        Value::String(s) => s.clone(),
        Value::Object(sizes) => sizes.iter().filter_map(|(k, v)| Some((k.parse::<u32>().ok()?, v.as_str()?))).max_by_key(|(k, _)| *k)?.1.to_string(),
        _ => return None,
    };
    let mut entry = zip.by_name(name.trim_start_matches('/')).ok()?;
    if entry.size() > 1024 * 1024 {
        return None;
    }
    let mut png = Vec::new();
    entry.read_to_end(&mut png).ok()?;
    png.starts_with(b"\x89PNG\r\n\x1a\n").then_some(png)
}

/// What a jar's `fabric.mod.json` says about Minecraft (`depends.minecraft`): a predicate string or a list of them,
/// for [`crate::versions::accepts`]. `None` when it says nothing or can't be read.
pub fn minecraft_dependency(path: &Path) -> Option<Value> {
    read_fabric_json(path)?.depends?.get("minecraft").cloned()
}

/// `fabric.mod.json` from inside the jar; `None` if it is not a jar, has none, or has
/// unreadable JSON.
fn read_fabric_json(path: &Path) -> Option<FabricModJson> {
    let mut zip = zip::ZipArchive::new(File::open(path).ok()?).ok()?;
    let mut entry = zip.by_name("fabric.mod.json").ok()?;
    if entry.size() > 4 * 1024 * 1024 {
        return None;
    }
    let mut text = String::new();
    entry.read_to_string(&mut text).ok()?;
    parse_fabric_json(&text)
}

/// Fabric reads `fabric.mod.json` leniently, and some mods ship raw line breaks or tabs inside its strings
/// (Entity Texture Features does). Those are escaped before a second try.
fn parse_fabric_json<T: serde::de::DeserializeOwned>(text: &str) -> Option<T> {
    let text = text.trim_start_matches('\u{feff}');
    if let Ok(v) = serde_json::from_str(text) {
        return Some(v);
    }
    let (mut out, mut in_str, mut escaped) = (String::with_capacity(text.len()), false, false);
    for c in text.chars() {
        match c {
            _ if escaped => escaped = false,
            '\\' if in_str => escaped = true,
            '"' => in_str = !in_str,
            c if in_str && (c as u32) < 0x20 => {
                out.push_str(&format!("\\u{:04x}", c as u32));
                continue;
            }
            _ => {}
        }
        out.push(c);
    }
    serde_json::from_str(&out).ok()
}
