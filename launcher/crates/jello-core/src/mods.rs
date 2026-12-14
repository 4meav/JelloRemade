use std::fs::{self, File};
use std::io::Read;
use std::path::{Path, PathBuf};

use serde::Deserialize;

use crate::error::{Error, IoContext, Result};
use crate::paths::Paths;
use crate::profile::Profile;

/// A mod that ships inside Jello, as listed under "Built into Jello" on the Mods screen.
#[derive(Debug, PartialEq, Eq)]
pub struct BuiltinMod {
    /// Fabric mod id; the key for on/off in [`Profile::builtin_mods`].
    pub key: &'static str,
    pub name: &'static str,
    pub description: &'static str,
    /// Tile colour on the mock, `#rrggbb`.
    pub tile: &'static str,
    pub default_on: bool,
}

pub const BUILTIN_MODS: [BuiltinMod; 7] = [
    BuiltinMod { key: "sodium", name: "Sodium", description: "Draws the world much faster", tile: "#3b8b5a", default_on: true },
    BuiltinMod { key: "lithium", name: "Lithium", description: "Faster game logic", tile: "#5aa9ff", default_on: true },
    BuiltinMod { key: "ferritecore", name: "FerriteCore", description: "Uses less memory", tile: "#b07a4a", default_on: true },
    BuiltinMod { key: "immediatelyfast", name: "ImmediatelyFast", description: "Faster HUD and text drawing", tile: "#d6456b", default_on: true },
    BuiltinMod { key: "continuity", name: "Continuity", description: "Connected textures", tile: "#7ee8c6", default_on: true },
    BuiltinMod { key: "entity_texture_features", name: "Entity Texture Features", description: "Random and glowing mob textures", tile: "#f5c542", default_on: false },
    BuiltinMod { key: "nuit", name: "Nuit", description: "Custom skies from resource packs", tile: "#5b4bb3", default_on: true },
];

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
            return Err(Error::NotFound(format!("mod file {file_name}")));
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
            return Err(Error::Invalid(format!("{new_name} already exists")));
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
            return Err(Error::Invalid("a mod file ends in .jar".into()));
        }
        let file = File::open(src).at(src)?;
        if zip::ZipArchive::new(file).is_err() {
            return Err(Error::Invalid(format!("{name} is not a valid jar")));
        }
        let dir = paths.mods_dir_for(profile);
        fs::create_dir_all(&dir).at(&dir)?;
        let dest = dir.join(&name);
        if dest.exists() || dir.join(format!("{name}{DISABLED_SUFFIX}")).exists() {
            return Err(Error::Invalid(format!("{name} is already in the mods folder")));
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
    let (id, name, version) = match meta {
        Some(m) => {
            let id = m.id.filter(|s| !s.trim().is_empty());
            let name = m
                .name
                .filter(|s| !s.trim().is_empty())
                .or_else(|| id.clone())
                .unwrap_or_else(|| stem.clone());
            (id, name, m.version.filter(|s| !s.trim().is_empty()))
        }
        None => (None, stem, None),
    };
    UserMod {
        file_name,
        path,
        enabled,
        id,
        name,
        version,
        size_bytes,
    }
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
    serde_json::from_str(text.trim_start_matches('\u{feff}')).ok()
}
