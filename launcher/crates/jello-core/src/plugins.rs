//! Jello plugins as the launcher sees them. No plugin code ever runs here:
//!
//! - **Metadata** comes from the jar's top-level `fabric.mod.json` only (read in [`crate::mods`]): a jar with an
//!   `entrypoints.jello` entry is a plugin, and `custom."jello:plugin"` holds `api`, `legitSafe`, `needsRestart` and
//!   `minJello`. Jello's own jar says which plugin API it runs in `custom."jello:pluginApi"`.
//! - **What happened last run** comes from `<game dir>/sigma5/plugins-state.json`, which Jello writes.
//! - **On/off** lives in `<game dir>/sigma5/config.json` → `plugins.<id>` → `enabled` / `legit`, the keys Jello's
//!   `PluginManager` reads. The launcher writes it only while that profile's game is closed (Jello keeps the file in
//!   memory and rewrites all of it when it closes), changes only those keys, writes a temp file and renames it over,
//!   and gives up if the file changed after it was read. It never creates `config.json`: a missing one tells Jello it
//!   is starting for the first time. A choice that cannot be written yet waits in [`PendingChanges`].
use std::cmp::Ordering;
use std::collections::BTreeMap;
use std::fs;
use std::path::{Path, PathBuf};
use std::time::SystemTime;

use serde::{Deserialize, Serialize};
use serde_json::{Map, Value};

use crate::error::{Error, Result};
use crate::fsutil::{load_tolerant, write_atomic, write_json_atomic};
use crate::mods::ModList;
use crate::paths::Paths;
use crate::profile::Profile;

/// Jello's folder inside the game dir.
pub const JELLO_DIR: &str = "sigma5";

/// The `jello:plugin` block of a plugin's `fabric.mod.json`. Missing values read as Jello reads them.
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct PluginMeta {
    /// Plugin API it was built for; 0 when it does not say.
    pub api: i64,
    pub legit_safe: bool,
    pub needs_restart: bool,
    pub min_jello: Option<String>,
}

/// `custom."jello:pluginApi"` in Jello's own `fabric.mod.json`: the plugin APIs this Jello runs.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct PluginApi {
    pub version: i64,
    pub min_supported: i64,
}

/// A plugin when the jar has a `jello` entrypoint (what Jello's discovery looks for).
pub(crate) fn plugin_meta(entrypoints: Option<&Value>, custom: Option<&Value>) -> Option<PluginMeta> {
    entrypoints?.as_object()?.get("jello")?;
    let block = custom.and_then(|c| c.get("jello:plugin")).and_then(Value::as_object);
    let flag = |k: &str| block.and_then(|b| b.get(k)).and_then(Value::as_bool).unwrap_or(false);
    Some(PluginMeta {
        api: block.and_then(|b| b.get("api")).and_then(Value::as_f64).map_or(0, |n| n as i64),
        legit_safe: flag("legitSafe"),
        needs_restart: flag("needsRestart"),
        min_jello: block.and_then(|b| b.get("minJello")).and_then(Value::as_str).map(str::to_string),
    })
}

pub(crate) fn plugin_api(custom: Option<&Value>) -> Option<PluginApi> {
    let b = custom?.get("jello:pluginApi")?.as_object()?;
    let version = b.get("version")?.as_f64()? as i64;
    let min_supported = b.get("minSupported").and_then(Value::as_f64).map_or(1, |n| n as i64);
    Some(PluginApi { version, min_supported })
}

/// Why a plugin cannot run on this Jello. `newer_jello` = a Jello update fixes it.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Incompatible {
    pub newer_jello: bool,
    pub reason: String,
}

/// The same checks as `PluginManager.checkCompatible`, from what the jars say. `jello_version` and `api` are the
/// installed Jello's; a check whose number is unknown is skipped (the game still makes it).
pub fn check(meta: &PluginMeta, jello_version: Option<&str>, api: Option<PluginApi>) -> Option<Incompatible> {
    if meta.api <= 0 {
        return Some(Incompatible { newer_jello: false, reason: "It does not say which plugin API it was built for.".into() });
    }
    if let Some(a) = api {
        if meta.api > a.version {
            return Some(Incompatible { newer_jello: true, reason: format!("Built for plugin API {}; this Jello has API {}.", meta.api, a.version) });
        }
        if meta.api < a.min_supported {
            return Some(Incompatible { newer_jello: false, reason: format!("Built for plugin API {}, which this Jello no longer runs. Ask its author for an update.", meta.api) });
        }
    }
    if let Some(min) = &meta.min_jello {
        if parse_version(min).is_none() {
            return Some(Incompatible { newer_jello: false, reason: format!("Its minimum Jello version \"{min}\" is not a version number.") });
        }
        if let Some(have) = jello_version
            && compare_versions(have, min) == Some(Ordering::Less)
        {
            return Some(Incompatible { newer_jello: true, reason: format!("Made for Jello {min}, you have {have}.") });
        }
    }
    None
}

/// `1.2.3`, `1.2.3-beta.1`, `1.2.3+build`: the numbers, and whether there is a pre-release part.
fn parse_version(v: &str) -> Option<(Vec<u64>, bool)> {
    let core = v.trim().split('+').next()?;
    let (nums, pre) = match core.split_once('-') {
        Some((n, _)) => (n, true),
        None => (core, false),
    };
    let parts: Option<Vec<u64>> = nums.split('.').map(|p| p.parse().ok()).collect();
    parts.filter(|p| !p.is_empty()).map(|p| (p, pre))
}

/// Semantic-version order; `None` when either is not a version number.
pub fn compare_versions(a: &str, b: &str) -> Option<Ordering> {
    let (pa, pre_a) = parse_version(a)?;
    let (pb, pre_b) = parse_version(b)?;
    let n = pa.len().max(pb.len());
    for i in 0..n {
        let (x, y) = (pa.get(i).copied().unwrap_or(0), pb.get(i).copied().unwrap_or(0));
        if x != y {
            return Some(x.cmp(&y));
        }
    }
    // 1.0.0-beta comes before 1.0.0
    Some(pre_b.cmp(&pre_a))
}

// ---- plugins-state.json ------------------------------------------------------------------------

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum RunState {
    Running,
    Off,
    Failed,
    Incompatible,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct PluginRun {
    pub state: RunState,
    /// One line, for failed or incompatible.
    pub error: Option<String>,
}

/// What Jello reported for its last (or current) run of this profile.
#[derive(Clone, Debug, Default)]
pub struct StateFile {
    pub plugin_api: Option<i64>,
    pub plugins: BTreeMap<String, PluginRun>,
    /// When Jello wrote it; a jar changed after this was not part of that run.
    pub written: Option<SystemTime>,
}

pub fn state_file(profile_dir: &Path) -> PathBuf {
    profile_dir.join(JELLO_DIR).join("plugins-state.json")
}

/// `None` when Jello has not written one (an older Jello, or no run yet) or it cannot be read.
pub fn read_state(profile_dir: &Path) -> Option<StateFile> {
    let path = state_file(profile_dir);
    let bytes = fs::read(&path).ok()?;
    let v: Value = serde_json::from_slice(&bytes).ok()?;
    let mut out = StateFile {
        plugin_api: v.get("pluginApi").and_then(Value::as_f64).map(|n| n as i64),
        plugins: BTreeMap::new(),
        written: fs::metadata(&path).and_then(|m| m.modified()).ok(),
    };
    for (id, p) in v.get("plugins").and_then(Value::as_object).into_iter().flatten() {
        let state = match p.get("state").and_then(Value::as_str) {
            Some("running") => RunState::Running,
            Some("off") => RunState::Off,
            Some("failed") => RunState::Failed,
            Some("incompatible") => RunState::Incompatible,
            _ => continue,
        };
        let error = p.get("error").and_then(Value::as_str).map(|e| e.lines().next().unwrap_or("").trim().to_string()).filter(|e| !e.is_empty());
        out.plugins.insert(id.clone(), PluginRun { state, error });
    }
    Some(out)
}

// ---- config.json -------------------------------------------------------------------------------

/// A plugin's switches. `None` = not set (Jello's defaults: enabled on, legit off).
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct Choice {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub enabled: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub legit: Option<bool>,
}

impl Choice {
    pub fn is_empty(&self) -> bool {
        self.enabled.is_none() && self.legit.is_none()
    }
    pub fn enabled(&self) -> bool {
        self.enabled.unwrap_or(true)
    }
    pub fn legit(&self) -> bool {
        self.legit.unwrap_or(false)
    }
    /// `self`, with `over`'s set values on top.
    pub fn with(self, over: Choice) -> Choice {
        Choice { enabled: over.enabled.or(self.enabled), legit: over.legit.or(self.legit) }
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum ConfigRead {
    /// Jello has not run on this profile yet.
    Missing,
    /// There, but not a JSON object; Jello moves a broken one aside itself.
    Unreadable,
    Read(BTreeMap<String, Choice>),
}

pub fn config_file(profile_dir: &Path) -> PathBuf {
    profile_dir.join(JELLO_DIR).join("config.json")
}

fn choices_of(root: &Map<String, Value>) -> BTreeMap<String, Choice> {
    let mut out = BTreeMap::new();
    for (id, p) in root.get("plugins").and_then(Value::as_object).into_iter().flatten() {
        let c = Choice { enabled: p.get("enabled").and_then(Value::as_bool), legit: p.get("legit").and_then(Value::as_bool) };
        out.insert(id.clone(), c);
    }
    out
}

/// A JSON object read from disk, and the file's modified time when it was read.
type Read = (Map<String, Value>, Option<SystemTime>);

/// `Ok(None)`: no such file. `Err(())`: there, but not a readable JSON object.
fn read_object(path: &Path) -> std::result::Result<Option<Read>, ()> {
    let modified = fs::metadata(path).and_then(|m| m.modified()).ok();
    let bytes = match fs::read(path) {
        Ok(b) => b,
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(None),
        Err(_) => return Err(()),
    };
    let text = String::from_utf8_lossy(&bytes);
    match serde_json::from_str::<Value>(text.trim_start_matches('\u{feff}')) {
        Ok(Value::Object(m)) => Ok(Some((m, modified))),
        _ => Err(()),
    }
}

pub fn read_config(profile_dir: &Path) -> ConfigRead {
    match read_object(&config_file(profile_dir)) {
        Ok(None) => ConfigRead::Missing,
        Err(()) => ConfigRead::Unreadable,
        Ok(Some((m, _))) => ConfigRead::Read(choices_of(&m)),
    }
}

/// Why a write did not happen. Every one keeps the change pending.
#[derive(Debug)]
pub enum WriteError {
    Missing,
    Unreadable,
    /// Something (Jello) wrote the file after it was read.
    ChangedMeanwhile,
    Io(Error),
}

/// Set `plugins.<id>.enabled` / `.legit` for each change, keeping every other key and value of the file.
pub fn write_choices(profile_dir: &Path, changes: &BTreeMap<String, Choice>) -> std::result::Result<(), WriteError> {
    let path = config_file(profile_dir);
    let (mut root, read_at) = match read_object(&path) {
        Ok(Some(x)) => x,
        Ok(None) => return Err(WriteError::Missing),
        Err(()) => return Err(WriteError::Unreadable),
    };
    if !root.get("plugins").is_some_and(Value::is_object) {
        root.insert("plugins".into(), Value::Object(Map::new()));
    }
    let plugins = root.get_mut("plugins").and_then(Value::as_object_mut).expect("just made an object");
    for (id, c) in changes {
        if !plugins.get(id).is_some_and(Value::is_object) {
            plugins.insert(id.clone(), Value::Object(Map::new()));
        }
        let own = plugins.get_mut(id).and_then(Value::as_object_mut).expect("just made an object");
        if let Some(on) = c.enabled {
            own.insert("enabled".into(), Value::Bool(on));
        }
        if let Some(on) = c.legit {
            own.insert("legit".into(), Value::Bool(on));
        }
    }
    let bytes = serde_json::to_vec_pretty(&Value::Object(root)).map_err(|source| WriteError::Io(Error::Json { path: path.clone(), source }))?;
    // the last moment to notice Jello writing the file
    let now = fs::metadata(&path).and_then(|m| m.modified()).ok();
    if now != read_at || !path.is_file() {
        return Err(WriteError::ChangedMeanwhile);
    }
    write_atomic(&path, &bytes).map_err(WriteError::Io)
}

// ---- changes that wait -------------------------------------------------------------------------

/// What one profile is waiting to have written.
#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct ProfileChanges {
    /// Plugin id → the switches to write into config.json.
    pub plugins: BTreeMap<String, Choice>,
    /// Mod file name without `.disabled` → should it load.
    pub files: BTreeMap<String, bool>,
}

impl ProfileChanges {
    pub fn is_empty(&self) -> bool {
        self.plugins.is_empty() && self.files.is_empty()
    }
    pub fn count(&self) -> usize {
        self.plugins.len() + self.files.len()
    }
}

/// What must not be touched right now for a profile.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct Hold {
    /// The profile's game is running: Jello owns config.json.
    pub config: bool,
    /// A running game loaded this mods folder.
    pub files: bool,
}

/// Switches flipped while they could not be written: kept in `<root>/plugin-changes.json`, made at the next chance.
pub struct PendingChanges {
    path: PathBuf,
    profiles: BTreeMap<String, ProfileChanges>,
}

impl PendingChanges {
    pub fn open(paths: &Paths) -> PendingChanges {
        let path = paths.root().join("plugin-changes.json");
        let mut profiles: BTreeMap<String, ProfileChanges> = load_tolerant(&path);
        profiles.retain(|_, c| !c.is_empty());
        PendingChanges { path, profiles }
    }

    fn save(&self) -> Result<()> {
        if self.profiles.is_empty() && !self.path.exists() {
            return Ok(());
        }
        write_json_atomic(&self.path, &self.profiles)
    }

    pub fn of(&self, profile_id: &str) -> Option<&ProfileChanges> {
        self.profiles.get(profile_id).filter(|c| !c.is_empty())
    }

    /// Flip a plugin's switches. `config` is what config.json says now; a change back to it is dropped.
    pub fn set_plugin(&mut self, profile_id: &str, plugin_id: &str, change: Choice, config: Choice) -> Result<()> {
        let entry = self.profiles.entry(profile_id.to_string()).or_default();
        let mut c = entry.plugins.get(plugin_id).copied().unwrap_or_default().with(change);
        if c.enabled.is_some_and(|v| v == config.enabled()) {
            c.enabled = None;
        }
        if c.legit.is_some_and(|v| v == config.legit()) {
            c.legit = None;
        }
        if c.is_empty() {
            entry.plugins.remove(plugin_id);
        } else {
            entry.plugins.insert(plugin_id.to_string(), c);
        }
        self.tidy(profile_id);
        self.save()
    }

    /// Load or stop loading a mod file. `on_disk` = it loads now; a change back to that is dropped.
    pub fn set_file(&mut self, profile_id: &str, file_name: &str, load: bool, on_disk: bool) -> Result<()> {
        let base = file_name.strip_suffix(".disabled").unwrap_or(file_name).to_string();
        let entry = self.profiles.entry(profile_id.to_string()).or_default();
        if load == on_disk {
            entry.files.remove(&base);
        } else {
            entry.files.insert(base, load);
        }
        self.tidy(profile_id);
        self.save()
    }

    pub fn undo_all(&mut self, profile_id: &str) -> Result<()> {
        self.profiles.remove(profile_id);
        self.save()
    }

    fn tidy(&mut self, profile_id: &str) {
        if self.profiles.get(profile_id).is_some_and(ProfileChanges::is_empty) {
            self.profiles.remove(profile_id);
        }
    }

    /// Plugin ids switched off before the profile's first run: `-Djello.plugins.off=` for a profile with no
    /// config.json (a Fabric id is `[a-z][a-z0-9_-]*`; anything else is left out).
    pub fn off_list(&self, profile_id: &str) -> Vec<String> {
        let Some(c) = self.of(profile_id) else { return Vec::new() };
        c.plugins
            .iter()
            .filter(|(id, ch)| ch.enabled == Some(false) && is_fabric_id(id))
            .map(|(id, _)| id.clone())
            .collect()
    }

    /// Make what can be made for one profile now. Returns why plugin switches still wait, if they do.
    pub fn apply(&mut self, paths: &Paths, profile: &Profile, hold: Hold) -> Option<WriteError> {
        let c = self.profiles.get(&profile.id).cloned()?;
        let mut left = c.clone();
        let mut why = None;
        if !hold.config && !c.plugins.is_empty() {
            match write_choices(&paths.profile_dir(&profile.id), &c.plugins) {
                Ok(()) => left.plugins.clear(),
                Err(e) => why = Some(e),
            }
        }
        if !hold.files {
            let dir = paths.mods_dir_for(profile);
            for (base, load) in &c.files {
                let disabled = format!("{base}.disabled");
                let now = if dir.join(base).is_file() {
                    Some(base.as_str())
                } else if dir.join(&disabled).is_file() {
                    Some(disabled.as_str())
                } else {
                    None
                };
                match now {
                    // gone from the folder: nothing left to do
                    None => {
                        left.files.remove(base);
                    }
                    Some(name) => {
                        if ModList::set_user_enabled(paths, profile, name, *load).is_ok() {
                            left.files.remove(base);
                        }
                    }
                }
            }
        }
        if left != c {
            if left.is_empty() {
                self.profiles.remove(&profile.id);
            } else {
                self.profiles.insert(profile.id.clone(), left);
            }
            let _ = self.save();
        }
        why
    }

    pub fn profile_ids(&self) -> Vec<String> {
        self.profiles.keys().cloned().collect()
    }
}

pub fn is_fabric_id(id: &str) -> bool {
    let mut ch = id.chars();
    ch.next().is_some_and(|c| c.is_ascii_lowercase())
        && ch.all(|c| c.is_ascii_lowercase() || c.is_ascii_digit() || c == '_' || c == '-')
        && id.len() <= 64
}

/// The `-D` options a launch adds: safe mode, and the off-list for a profile Jello has not run yet.
pub fn launch_args(paths: &Paths, profile: &Profile, pending: &PendingChanges, safe_mode: bool) -> Vec<String> {
    let mut out = Vec::new();
    if safe_mode {
        out.push("-Djello.safeMode=true".to_string());
    }
    if read_config(&paths.profile_dir(&profile.id)) == ConfigRead::Missing {
        let off = pending.off_list(&profile.id);
        if !off.is_empty() {
            out.push(format!("-Djello.plugins.off={}", off.join(",")));
        }
    }
    out
}

/// The installed Jello's version and plugin API, from its jar in the profile's mods folder.
pub fn jello_of(list: &ModList) -> (Option<String>, Option<PluginApi>) {
    match list.user.iter().find(|m| m.enabled && matches!(m.id.as_deref(), Some("sigma" | "jello"))) {
        Some(m) => (m.version.clone(), m.plugin_api),
        None => (None, None),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn meta(api: i64, min: Option<&str>) -> PluginMeta {
        PluginMeta { api, min_jello: min.map(str::to_string), ..Default::default() }
    }

    #[test]
    fn a_plugin_needs_the_jello_entrypoint() {
        let e = json!({"jello": ["x.Plugin"]});
        let c = json!({"jello:plugin": {"api": 1, "legitSafe": true, "minJello": "6.0.0"}});
        let m = plugin_meta(Some(&e), Some(&c)).unwrap();
        assert_eq!(m, PluginMeta { api: 1, legit_safe: true, needs_restart: false, min_jello: Some("6.0.0".into()) });
        assert_eq!(plugin_meta(Some(&json!({"client": []})), Some(&c)), None);
        assert_eq!(plugin_meta(None, Some(&c)), None);
        // entrypoint without the block: a plugin that does not say its API
        assert_eq!(plugin_meta(Some(&e), None).unwrap().api, 0);
    }

    #[test]
    fn compatibility_matches_the_game() {
        let api = Some(PluginApi { version: 1, min_supported: 1 });
        assert_eq!(check(&meta(1, Some("6.0.0")), Some("6.0.0"), api), None);
        assert!(check(&meta(1, Some("6.2.0")), Some("6.0.0"), api).unwrap().newer_jello);
        assert!(check(&meta(2, None), Some("6.0.0"), api).unwrap().newer_jello);
        assert!(!check(&meta(0, None), Some("6.0.0"), api).unwrap().newer_jello);
        assert!(!check(&meta(1, Some("six")), Some("6.0.0"), api).unwrap().newer_jello);
        let old = Some(PluginApi { version: 3, min_supported: 2 });
        assert!(!check(&meta(1, None), None, old).unwrap().newer_jello);
        // unknown numbers are not guessed
        assert_eq!(check(&meta(5, Some("9.0.0")), None, None), None);
    }

    #[test]
    fn versions_compare_like_semver() {
        assert_eq!(compare_versions("6.0.0", "6.2.0"), Some(Ordering::Less));
        assert_eq!(compare_versions("6.10", "6.2.0"), Some(Ordering::Greater));
        assert_eq!(compare_versions("6.0.0-beta.1", "6.0.0"), Some(Ordering::Less));
        assert_eq!(compare_versions("6.0.0+build.4", "6.0.0"), Some(Ordering::Equal));
        assert_eq!(compare_versions("x", "6.0.0"), None);
    }

    #[test]
    fn state_file_is_read() {
        let d = tempfile::tempdir().unwrap();
        fs::create_dir_all(d.path().join(JELLO_DIR)).unwrap();
        fs::write(
            state_file(d.path()),
            r#"{"pluginApi":1,"plugins":{"a":{"state":"running"},"b":{"state":"failed","error":"boom\nat x"},"c":{"state":"?"}}}"#,
        )
        .unwrap();
        let s = read_state(d.path()).unwrap();
        assert_eq!(s.plugin_api, Some(1));
        assert_eq!(s.plugins["a"].state, RunState::Running);
        assert_eq!(s.plugins["b"], PluginRun { state: RunState::Failed, error: Some("boom".into()) });
        assert!(!s.plugins.contains_key("c"));
        assert!(read_state(&d.path().join("nope")).is_none());
    }

    #[test]
    fn config_write_keeps_everything_else_and_never_creates() {
        let d = tempfile::tempdir().unwrap();
        let mut ch = BTreeMap::new();
        ch.insert("waypoints".to_string(), Choice { enabled: Some(false), legit: None });
        assert!(matches!(write_choices(d.path(), &ch), Err(WriteError::Missing)));
        assert!(!config_file(d.path()).exists());

        fs::create_dir_all(d.path().join(JELLO_DIR)).unwrap();
        fs::write(config_file(d.path()), "{ not json").unwrap();
        assert!(matches!(write_choices(d.path(), &ch), Err(WriteError::Unreadable)));
        assert_eq!(fs::read_to_string(config_file(d.path())).unwrap(), "{ not json");

        let before = json!({"modules": [{"name": "Fly", "enabled": true}], "volume": 0.35, "plugins": {"waypoints": {"enabled": true, "settings": [{"name": "Range", "value": 64}]}, "other": {"legit": true}}});
        fs::write(config_file(d.path()), serde_json::to_vec(&before).unwrap()).unwrap();
        ch.insert("new".to_string(), Choice { enabled: None, legit: Some(true) });
        write_choices(d.path(), &ch).unwrap();
        let after: Value = serde_json::from_slice(&fs::read(config_file(d.path())).unwrap()).unwrap();
        let mut want = before.clone();
        want["plugins"]["waypoints"]["enabled"] = json!(false);
        want["plugins"]["new"] = json!({"legit": true});
        assert_eq!(after, want);
        assert_eq!(read_config(d.path()), ConfigRead::Read(choices_of(after.as_object().unwrap())));
        // no temp file left behind
        assert_eq!(fs::read_dir(d.path().join(JELLO_DIR)).unwrap().count(), 1);
    }

    #[test]
    fn pending_changes_drop_a_change_back_and_survive_a_restart() {
        let d = tempfile::tempdir().unwrap();
        let paths = Paths::new(d.path());
        paths.ensure_layout().unwrap();
        let profile = Profile { id: "p".into(), name: "P".into(), ..Profile::default() };
        let mut p = PendingChanges::open(&paths);
        p.set_plugin("p", "a", Choice { enabled: Some(false), legit: None }, Choice::default()).unwrap();
        p.set_plugin("p", "b", Choice { enabled: Some(false), legit: None }, Choice::default()).unwrap();
        p.set_plugin("p", "b", Choice { enabled: Some(true), legit: None }, Choice::default()).unwrap();
        p.set_plugin("p", "Bad Id", Choice { enabled: Some(false), legit: None }, Choice::default()).unwrap();
        assert_eq!(p.of("p").unwrap().count(), 2);
        let p = PendingChanges::open(&paths);
        assert_eq!(p.off_list("p"), vec!["a".to_string()]);
        // no config.json yet: the launch carries the off-list instead
        assert_eq!(launch_args(&paths, &profile, &p, true), vec!["-Djello.safeMode=true".to_string(), "-Djello.plugins.off=a".to_string()]);
    }

    #[test]
    fn apply_waits_while_held_then_writes() {
        let d = tempfile::tempdir().unwrap();
        let paths = Paths::new(d.path());
        paths.ensure_layout().unwrap();
        let profile = Profile { id: "p".into(), name: "P".into(), ..Profile::default() };
        let game = paths.profile_dir("p");
        let mods = paths.mods_dir_for(&profile);
        fs::create_dir_all(&mods).unwrap();
        fs::write(mods.join("zoom.jar"), b"jar").unwrap();
        let mut p = PendingChanges::open(&paths);
        p.set_plugin("p", "a", Choice { enabled: Some(false), legit: None }, Choice::default()).unwrap();
        p.set_file("p", "zoom.jar", false, true).unwrap();

        let held = Hold { config: true, files: true };
        assert!(p.apply(&paths, &profile, held).is_none());
        assert_eq!(p.of("p").unwrap().count(), 2);
        assert!(mods.join("zoom.jar").exists());

        // first run not done: the file is renamed, the switch keeps waiting
        assert!(matches!(p.apply(&paths, &profile, Hold::default()), Some(WriteError::Missing)));
        assert!(mods.join("zoom.jar.disabled").exists());
        assert_eq!(p.of("p").unwrap().count(), 1);

        fs::create_dir_all(game.join(JELLO_DIR)).unwrap();
        fs::write(config_file(&game), "{}").unwrap();
        assert!(p.apply(&paths, &profile, Hold::default()).is_none());
        assert!(p.of("p").is_none());
        assert_eq!(read_config(&game), ConfigRead::Read(BTreeMap::from([("a".to_string(), Choice { enabled: Some(false), legit: None })])));
        assert!(launch_args(&paths, &profile, &p, false).is_empty());
    }
}
