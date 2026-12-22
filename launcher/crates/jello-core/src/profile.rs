use std::collections::BTreeMap;
use std::fs;

use serde::{Deserialize, Serialize};
use serde_json::Value;

use crate::error::{Error, IoContext, Result};
use crate::folder;
use crate::fsutil::{
    copy_dir, is_safe_id, move_to_trash, read_json_lenient, slug, tolerant, write_json_atomic,
};
use crate::mods::BUILTIN_MODS;
use crate::paths::Paths;
use crate::settings::Settings;

/// Profile colours from the New profile mock.
pub const PALETTE: [&str; 6] = [
    "#5aa9ff", "#ff9a5a", "#7ee8c6", "#d6456b", "#f5c542", "#b39ddb",
];

/// Memory slider range on the New profile mock.
pub const MEMORY_MIN_MB: u32 = 2048;
pub const MEMORY_MAX_MB: u32 = 16384;
pub const MEMORY_STEP_MB: u32 = 512;
/// "Jello suggests 4-8 GB for this PC".
pub const MEMORY_SUGGEST_MIN_MB: u32 = 4096;
pub const MEMORY_SUGGEST_MAX_MB: u32 = 8192;

pub use crate::versions::{DEFAULT_VERSION, LEGACY_VERSION, MINECRAFT_VERSIONS};
const NAME_MAX_CHARS: usize = 32;

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Client {
    #[default]
    Jello,
    JelloLegit,
    /// Minecraft's own screens without Jello's modules. A launcher from before beta 5 reads it as Jello.
    NoAddons,
}

impl Client {
    pub const ALL: [Client; 3] = [Client::Jello, Client::JelloLegit, Client::NoAddons];

    pub fn label(self) -> &'static str {
        match self {
            Client::Jello => "Jello",
            Client::JelloLegit => "Jello Legit",
            Client::NoAddons => crate::t!("client.no_addons"),
        }
    }

    /// Its name in `profiles.json`, also how a party carries it.
    pub fn key(self) -> &'static str {
        match self {
            Client::Jello => "jello",
            Client::JelloLegit => "jello_legit",
            Client::NoAddons => "no_addons",
        }
    }

    /// The other way round. A name this launcher doesn't know is Jello.
    pub fn from_key(key: &str) -> Client {
        Client::ALL.into_iter().find(|c| c.key() == key).unwrap_or_default()
    }

    /// The game's name for the mode, as `-Djello.mode` passes it.
    pub fn mode(self) -> &'static str {
        match self {
            Client::Jello => "jello",
            Client::JelloLegit => "legit",
            Client::NoAddons => "noaddons",
        }
    }
}

/// The graphics backend a profile starts the game on, when it sets one.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Graphics {
    Vulkan,
    #[serde(rename = "opengl")]
    OpenGl,
}

impl Graphics {
    /// As `-Djello.graphics` passes it.
    pub fn arg(self) -> &'static str {
        match self {
            Graphics::Vulkan => "vulkan",
            Graphics::OpenGl => "opengl",
        }
    }
}

/// Mods / resource packs: use the shared folder, or this profile's own.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Sharing {
    #[default]
    Shared,
    Own,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct Profile {
    /// Stable, filesystem-safe. Names the profile's folders; never changes on rename.
    pub id: String,
    pub name: String,
    /// One of [`PALETTE`], as `#rrggbb`.
    pub colour: String,
    pub client: Client,
    pub mods: Sharing,
    pub packs: Sharing,
    /// Minecraft version.
    pub version: String,
    /// `None` uses the memory from Settings > Game.
    pub memory_mb: Option<u32>,
    /// Advanced: extra Java arguments for this profile.
    pub java_args: Option<String>,
    /// Advanced: window size `[width, height]` for this profile.
    pub window_size: Option<[u32; 2]>,
    /// `None` uses the choice in Jello Settings, in the game (then Minecraft's default).
    pub graphics: Option<Graphics>,
    /// Built-in mod on/off overrides by [`BuiltinMod::key`](crate::BuiltinMod); a mod
    /// not listed uses its default.
    pub builtin_mods: BTreeMap<String, bool>,
    /// Jello plugins from the add-on list switched on for this profile, by Fabric id. Off unless listed.
    #[serde(skip_serializing_if = "BTreeMap::is_empty")]
    pub plugins: BTreeMap<String, bool>,
}

impl Default for Profile {
    fn default() -> Self {
        Profile {
            id: String::new(),
            name: String::new(),
            colour: PALETTE[0].to_string(),
            client: Client::Jello,
            mods: Sharing::Shared,
            packs: Sharing::Shared,
            // the newest Minecraft version Jello plays (built in, or found since)
            version: crate::versions::newest(),
            memory_mb: None,
            java_args: None,
            window_size: None,
            graphics: None,
            builtin_mods: BTreeMap::new(),
            plugins: BTreeMap::new(),
        }
    }
}

impl Profile {
    /// Memory this profile starts the game with.
    pub fn effective_memory_mb(&self, settings: &Settings) -> u32 {
        self.memory_mb.unwrap_or(settings.game.memory_mb)
    }

    /// Is the built-in mod `key` on for this profile?
    pub fn builtin_enabled(&self, key: &str) -> bool {
        match self.builtin_mods.get(key) {
            Some(on) => *on,
            None => BUILTIN_MODS
                .iter()
                .find(|m| m.key == key)
                .is_some_and(|m| m.default_on),
        }
    }

    /// Is the Jello plugin `id` from the add-on list on for this profile? Off until switched on.
    pub fn plugin_enabled(&self, id: &str) -> bool {
        self.plugins.get(id).copied().unwrap_or(false)
    }

    /// Bring every field into range. Called after every change.
    fn normalize(&mut self) {
        if !PALETTE.contains(&self.colour.as_str()) {
            self.colour = PALETTE[0].to_string();
        }
        if let Some(mb) = self.memory_mb {
            self.memory_mb = Some(snap_memory(mb));
        }
        if self.version.trim().is_empty() {
            self.version = crate::versions::newest();
        }
        if let Some(a) = &self.java_args {
            let a = a.trim().to_string();
            self.java_args = if a.is_empty() { None } else { Some(a) };
        }
        if let Some([w, h]) = self.window_size {
            self.window_size = Some([w.clamp(320, 16384), h.clamp(320, 16384)]);
        }
        self.builtin_mods
            .retain(|k, _| BUILTIN_MODS.iter().any(|m| m.key == k));
    }
}

/// Clamp to the slider range and round to its step.
pub fn snap_memory(mb: u32) -> u32 {
    let clamped = mb.clamp(MEMORY_MIN_MB, MEMORY_MAX_MB);
    let steps = (clamped - MEMORY_MIN_MB + MEMORY_STEP_MB / 2) / MEMORY_STEP_MB;
    (MEMORY_MIN_MB + steps * MEMORY_STEP_MB).min(MEMORY_MAX_MB)
}

fn clean_name(name: &str) -> Result<String> {
    let name: String = name.trim().chars().take(NAME_MAX_CHARS).collect();
    let name = name.trim().to_string();
    if name.is_empty() {
        Err(Error::Invalid("a profile needs a name".into()))
    } else {
        Ok(name)
    }
}

#[derive(Default, Serialize, Deserialize)]
#[serde(default)]
struct StoreFile {
    selected: String,
    profiles: Vec<Value>,
}

/// The profile list, its order and the selected profile, saved to `profiles.json`.
/// Every change is written straight away.
pub struct ProfileStore {
    paths: Paths,
    profiles: Vec<Profile>,
    selected: String,
}

impl ProfileStore {
    /// Load `profiles.json`. Missing or unreadable gives a single Default profile.
    /// Entries that are broken beyond repair (no usable id) are dropped; the rest keep
    /// every field that is valid. Moves Jello's folder of each profile to its new name ([`folder::settle`]).
    pub fn open(paths: &Paths) -> Result<Self> {
        paths.ensure_layout()?;
        let file: StoreFile = read_json_lenient(&paths.profiles_file())
            .map(|v| tolerant(&v))
            .unwrap_or_default();
        let mut profiles: Vec<Profile> = Vec::new();
        for raw in &file.profiles {
            let mut p: Profile = tolerant(raw);
            // saved before profiles had a version: they played the only one there was, and stay on it
            if raw.get("version").and_then(Value::as_str).is_none_or(|v| v.trim().is_empty()) {
                p.version = LEGACY_VERSION.to_string();
            }
            p.normalize();
            if !is_safe_id(&p.id) || profiles.iter().any(|q| q.id == p.id) {
                continue;
            }
            if p.name.trim().is_empty() {
                p.name = p.id.clone();
            }
            profiles.push(p);
        }
        let created = profiles.is_empty();
        if created {
            profiles.push(Profile {
                id: "default".into(),
                name: "Default".into(),
                ..Profile::default()
            });
        }
        let selected = if profiles.iter().any(|p| p.id == file.selected) {
            file.selected
        } else {
            profiles[0].id.clone()
        };
        let store = ProfileStore {
            paths: paths.clone(),
            profiles,
            selected,
        };
        for p in &store.profiles {
            store.ensure_dirs(p)?;
            folder::settle(&paths.profile_dir(&p.id), &p.version);
        }
        if created {
            store.save()?;
        }
        Ok(store)
    }

    fn ensure_dirs(&self, p: &Profile) -> Result<()> {
        let screenshots = self.paths.profile_screenshots_dir(&p.id);
        fs::create_dir_all(&screenshots).at(&screenshots)?;
        let mods = self.paths.mods_dir_for(p);
        fs::create_dir_all(&mods).at(&mods)?;
        let packs = self.paths.packs_dir_for(p);
        fs::create_dir_all(&packs).at(&packs)?;
        Ok(())
    }

    fn save(&self) -> Result<()> {
        let file = StoreFile {
            selected: self.selected.clone(),
            profiles: self
                .profiles
                .iter()
                .map(|p| serde_json::to_value(p).unwrap_or(Value::Null))
                .collect(),
        };
        write_json_atomic(&self.paths.profiles_file(), &file)
    }

    /// In display order.
    pub fn list(&self) -> &[Profile] {
        &self.profiles
    }

    pub fn get(&self, id: &str) -> Option<&Profile> {
        self.profiles.iter().find(|p| p.id == id)
    }

    pub fn selected(&self) -> &Profile {
        self.get(&self.selected).unwrap_or(&self.profiles[0])
    }

    pub fn select(&mut self, id: &str) -> Result<()> {
        self.index_of(id)?;
        self.selected = id.to_string();
        self.save()
    }

    fn index_of(&self, id: &str) -> Result<usize> {
        self.profiles
            .iter()
            .position(|p| p.id == id)
            .ok_or_else(|| Error::NotFound(format!("profile {id}")))
    }

    fn fresh_id(&self, name: &str) -> String {
        let base = slug(name, "profile");
        let taken = |id: &str| {
            self.profiles.iter().any(|p| p.id == id)
                || self.paths.profile_dir(id).exists()
                || self.paths.profile_logs_dir(id).exists()
        };
        if !taken(&base) {
            return base;
        }
        (2..)
            .map(|n| format!("{base}-{n}"))
            .find(|id| !taken(id))
            .unwrap_or(base)
    }

    /// Add a profile with default options; the colour cycles through [`PALETTE`].
    /// Change anything else afterwards with [`update`](Self::update).
    pub fn create(&mut self, name: &str) -> Result<&Profile> {
        let name = clean_name(name)?;
        let p = Profile {
            id: self.fresh_id(&name),
            name,
            colour: PALETTE[self.profiles.len() % PALETTE.len()].to_string(),
            ..Profile::default()
        };
        self.ensure_dirs(&p)?;
        self.profiles.push(p);
        self.save()?;
        Ok(self.profiles.last().expect("just pushed"))
    }

    /// Change a profile's fields. The id cannot change; colour, memory and the rest are
    /// brought back into range afterwards (a colour outside the palette is reverted).
    pub fn update(&mut self, id: &str, change: impl FnOnce(&mut Profile)) -> Result<&Profile> {
        let i = self.index_of(id)?;
        let before = self.profiles[i].clone();
        let mut p = before.clone();
        change(&mut p);
        p.id = before.id.clone();
        if !PALETTE.contains(&p.colour.as_str()) {
            p.colour = before.colour.clone();
        }
        p.name = clean_name(&p.name).unwrap_or(before.name.clone());
        p.normalize();
        let dir = self.paths.profile_dir(id);
        folder::change_version(&dir, Some(&before.version), &p.version).at(&dir)?;
        self.profiles[i] = p;
        // Own/Shared may have changed which folders are in use.
        self.ensure_dirs(&self.profiles[i])?;
        self.save()?;
        Ok(&self.profiles[i])
    }

    pub fn rename(&mut self, id: &str, name: &str) -> Result<&Profile> {
        let name = clean_name(name)?;
        self.update(id, |p| p.name = name)
    }

    /// Turn a built-in mod on or off for one profile. Turning one on turns off those it cannot load with
    /// ([`crate::mods::EXCLUSIVE_MODS`]).
    pub fn set_builtin_mod(&mut self, id: &str, key: &str, enabled: bool) -> Result<()> {
        if !BUILTIN_MODS.iter().any(|m| m.key == key) {
            return Err(Error::NotFound(format!("built-in mod {key}")));
        }
        self.update(id, |p| {
            p.builtin_mods.insert(key.to_string(), enabled);
            if enabled {
                for other in crate::mods::excluded_by(key) {
                    p.builtin_mods.insert(other.to_string(), false);
                }
            }
        })?;
        Ok(())
    }

    /// Switch a Jello plugin from the add-on list on or off for one profile (`id`: its Fabric id).
    pub fn set_plugin(&mut self, id: &str, plugin: &str, enabled: bool) -> Result<()> {
        if plugin.is_empty() || !plugin.chars().all(|c| c.is_ascii_alphanumeric() || matches!(c, '-' | '_' | '.')) {
            return Err(Error::NotFound(format!("plugin {plugin}")));
        }
        self.update(id, |p| {
            if enabled {
                p.plugins.insert(plugin.to_string(), true);
            } else {
                p.plugins.remove(plugin);
            }
        })?;
        Ok(())
    }

    /// Copy a profile's options as "<name> copy" and select nothing new. A profile with
    /// its own mods or packs gets a copy of those folders and of `options.txt`; worlds,
    /// screenshots and logs are not copied.
    pub fn duplicate(&mut self, id: &str) -> Result<&Profile> {
        let src = self.get(id).cloned().ok_or_else(|| Error::NotFound(format!("profile {id}")))?;
        let mut name = clean_name(&format!("{} copy", src.name))?;
        let mut n = 2;
        while self.profiles.iter().any(|p| p.name == name) {
            name = clean_name(&format!("{} copy {n}", src.name))?;
            n += 1;
        }
        let copy = Profile {
            id: self.fresh_id(&name),
            name,
            ..src.clone()
        };
        self.ensure_dirs(&copy)?;
        if src.mods == Sharing::Own {
            copy_dir(&self.paths.mods_dir_for(&src), &self.paths.mods_dir_for(&copy))?;
        }
        if src.packs == Sharing::Own {
            copy_dir(&self.paths.packs_dir_for(&src), &self.paths.packs_dir_for(&copy))?;
        }
        let options = self.paths.profile_dir(&src.id).join("options.txt");
        if options.is_file() {
            let to = self.paths.profile_dir(&copy.id).join("options.txt");
            fs::copy(&options, &to).at(&to)?;
        }
        let at = self.index_of(id)? + 1;
        self.profiles.insert(at, copy);
        self.save()?;
        Ok(&self.profiles[at])
    }

    /// "Make a 26.4.1 copy": a profile like `id` on Minecraft `version`, named "<name> <version>", with a new id. It
    /// is not in the list yet: copy its files first ([`crate::version_move::copy_profile`]), then add it with
    /// [`insert_after`](Self::insert_after). The original is never changed.
    pub fn version_copy(&self, id: &str, version: &str) -> Result<Profile> {
        let src = self.get(id).cloned().ok_or_else(|| Error::NotFound(format!("profile {id}")))?;
        let name = self.versioned_name(&src.name, version)?;
        Ok(Profile { id: self.fresh_id(&name), name, version: version.to_string(), ..src })
    }

    /// "<base> <version>", or "<base> <version> 2" and on when a profile has that name, cut to fit.
    pub fn versioned_name(&self, base: &str, version: &str) -> Result<String> {
        let keep = NAME_MAX_CHARS.saturating_sub(version.chars().count() + 1).max(1);
        let base: String = base.trim().chars().take(keep).collect();
        let base = base.trim();
        let mut name = clean_name(&format!("{base} {version}"))?;
        let mut n = 2;
        while self.profiles.iter().any(|p| p.name == name) {
            let suffix = format!(" {version} {n}");
            let base: String = base.chars().take(NAME_MAX_CHARS.saturating_sub(suffix.chars().count()).max(1)).collect();
            name = clean_name(&format!("{}{suffix}", base.trim()))?;
            n += 1;
        }
        Ok(name)
    }

    /// "Make a 26.4.1 profile for this party": a new profile on Minecraft `version` with that client, named like a
    /// version copy of `base` (the party's profile name) and otherwise fresh: no worlds, Jello's own mods. Added at
    /// the end; the other profiles don't change. Only for a version Jello plays.
    pub fn create_for_version(&mut self, base: &str, version: &str, client: Client) -> Result<&Profile> {
        if !crate::versions::plays(version) {
            return Err(Error::Invalid(format!("Jello doesn't play Minecraft {version}")));
        }
        let name = self.versioned_name(base, version)?;
        let id = self.create(&name)?.id.clone();
        self.update(&id, |p| {
            p.version = version.to_string();
            p.client = client;
        })
    }

    /// Add a profile made by [`version_copy`](Self::version_copy) right after `after` (at the end if that one is gone).
    pub fn insert_after(&mut self, after: &str, mut p: Profile) -> Result<&Profile> {
        p.normalize();
        if !is_safe_id(&p.id) || self.profiles.iter().any(|q| q.id == p.id) {
            return Err(Error::Invalid(format!("profile id {} is taken", p.id)));
        }
        self.ensure_dirs(&p)?;
        let at = self.index_of(after).map_or(self.profiles.len(), |i| i + 1);
        self.profiles.insert(at, p);
        self.save()?;
        Ok(&self.profiles[at])
    }

    /// Move the profile's folder into `trash/profiles/` and drop it from the list. The
    /// last remaining profile cannot be deleted. If it was selected, the first profile
    /// becomes selected.
    pub fn delete(&mut self, id: &str) -> Result<()> {
        let i = self.index_of(id)?;
        if self.profiles.len() == 1 {
            return Err(Error::LastProfile);
        }
        let dir = self.paths.profile_dir(id);
        if dir.exists() {
            move_to_trash(&self.paths, &dir, "profiles")?;
        }
        self.profiles.remove(i);
        if self.selected == id {
            self.selected = self.profiles[0].id.clone();
        }
        self.save()
    }

    /// Move a profile to position `to` (0 = top); out-of-range goes to the end.
    pub fn reorder(&mut self, id: &str, to: usize) -> Result<()> {
        let from = self.index_of(id)?;
        let p = self.profiles.remove(from);
        let to = to.min(self.profiles.len());
        self.profiles.insert(to, p);
        self.save()
    }
}
