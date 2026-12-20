//! What Cloud sync carries, and how two copies are compared and merged.
//!
//! Each [`Kind`] is one blob: a zip of the matching files of every profile, with entries such as
//! `default/jello/hud.json`. The zip is deterministic (sorted entries, fixed timestamps, canonical
//! JSON), so equal content gives an equal SHA-256. Keybinds live inside `config.json` in the game, so
//! they are split out into their own entry (`<profile>/keybinds.json`) and put back on the way down.
//!
//! Nothing that can run is ever written from the cloud: only the names listed in [`allowed`], and a
//! profile's Java arguments stay as they are on this PC.
use super::types::Kind;
use jello_core::{JELLO_DIR, LEGACY_VERSION, OLD_JELLO_DIR, Paths, folder, t};
use serde_json::{Map, Value};
use std::collections::{BTreeMap, BTreeSet};
use std::io::{Cursor, Read, Write};
use std::path::{Path, PathBuf};
use zip::write::SimpleFileOptions;
use zip::{CompressionMethod, ZipArchive, ZipWriter};

/// Entry path -> contents.
pub type Files = BTreeMap<String, Vec<u8>>;

const MAX_ENTRY: u64 = 32 * 1024 * 1024;
const MAX_TOTAL: u64 = 128 * 1024 * 1024;
const MAX_ENTRIES: usize = 20_000;
/// The settings files beside `config.json`. `alts.json` is deliberately not here.
const SETTINGS_FILES: [&str; 6] = ["macros.json", "pathing.json", "routines.json", "ux.json", "cosmetics.json", "performance-mods.json"];

/// Jello's folder of each profile on this PC. Entries always say `jello/`; a profile on 26.3 keeps the old folder
/// ([`folder::keeps_old`]).
struct Folders<'a> {
    paths: &'a Paths,
    versions: BTreeMap<String, String>,
}

impl Folders<'_> {
    fn open(paths: &Paths) -> Folders<'_> {
        let list = read_json(&paths.profiles_file());
        let profiles = list.as_ref().and_then(|v| v.get("profiles")).and_then(Value::as_array);
        let versions = profiles.into_iter().flatten().filter_map(|p| Some((p.get("id")?.as_str()?.to_string(), version_of(p.as_object()?)))).collect();
        Folders { paths, versions }
    }

    fn of(&self, id: &str) -> PathBuf {
        let dir = self.paths.profile_dir(id);
        if let Some(v) = self.versions.get(id) {
            return folder::jello_dir(&dir, v);
        }
        // Its settings came before the profile list did. The old folder is right for 26.3, and any newer version
        // moves it as soon as the profile is in the list.
        let now = dir.join(JELLO_DIR);
        if now.join("config.json").exists() { now } else { dir.join(OLD_JELLO_DIR) }
    }

    /// Where an entry lives on this PC.
    fn target(&self, entry: &str) -> Option<PathBuf> {
        let mut parts = entry.split('/').peekable();
        let id = parts.next()?;
        let mut p = if parts.next_if_eq(&JELLO_DIR).is_some() { self.of(id) } else { self.paths.profile_dir(id) };
        p.extend(parts);
        Some(p)
    }
}

/// A profile saved without a version is on 26.3, as `ProfileStore::open` reads it.
fn version_of(profile: &Map<String, Value>) -> String {
    let v = profile.get("version").and_then(Value::as_str).unwrap_or_default().trim();
    if v.is_empty() { LEGACY_VERSION.into() } else { v.into() }
}

pub fn sha256_hex(data: &[u8]) -> String {
    ring::digest::digest(&ring::digest::SHA256, data).as_ref().iter().map(|b| format!("{b:02x}")).collect()
}

fn profile_ids(paths: &Paths) -> Vec<String> {
    let mut ids: Vec<String> = std::fs::read_dir(paths.profiles_dir())
        .into_iter()
        .flatten()
        .flatten()
        .filter(|e| e.path().is_dir())
        .filter_map(|e| e.file_name().into_string().ok())
        .filter(|n| safe_segment(n))
        .collect();
    ids.sort();
    ids
}

/// One path segment that cannot climb out of its folder or name a device.
fn safe_segment(s: &str) -> bool {
    !s.is_empty()
        && s.len() <= 120
        && s != "."
        && s != ".."
        && !s.ends_with(['.', ' '])
        && !s.chars().any(|c| c.is_control() || "<>:\"/\\|?*".contains(c))
        && !matches!(s.split('.').next().unwrap_or("").to_ascii_uppercase().as_str(), "CON" | "PRN" | "AUX" | "NUL" | "COM1" | "COM2" | "COM3" | "COM4" | "LPT1" | "LPT2" | "LPT3")
}

/// Whether a blob of `kind` may carry (and write) `entry`.
pub fn allowed(kind: Kind, entry: &str) -> bool {
    if kind == Kind::Profiles {
        return entry == "profiles.json";
    }
    let parts: Vec<&str> = entry.split('/').collect();
    if !parts.iter().all(|p| safe_segment(p)) {
        return false;
    }
    let data_file = |name: &str| {
        let ext = name.rsplit_once('.').map(|(_, e)| e.to_ascii_lowercase()).unwrap_or_default();
        matches!(ext.as_str(), "json" | "bin" | "dat" | "txt" | "png" | "profile")
    };
    match (kind, parts.as_slice()) {
        (Kind::Keybinds, [_, "keybinds.json"]) => true,
        (Kind::Settings, [_, JELLO_DIR, name]) => *name == "config.json" || SETTINGS_FILES.contains(name),
        (Kind::Settings, [_, JELLO_DIR, "profiles", name]) => name.ends_with(".profile"),
        (Kind::Hud, [_, JELLO_DIR, "hud.json"]) => true,
        (Kind::Waypoints, [_, JELLO_DIR, "waypoints.json"]) => true,
        (Kind::Waypoints, [_, JELLO_DIR, "waypoints", name]) => name.ends_with(".json"),
        (Kind::Atlas, [_, JELLO_DIR, "atlas", rest @ ..]) => rest.last().is_some_and(|n| data_file(n)),
        _ => false,
    }
}

/// Keys sorted, pretty printed: the same content always gives the same bytes.
fn canonical(data: &[u8]) -> Vec<u8> {
    let text = data.strip_prefix(&[0xEF, 0xBB, 0xBF]).unwrap_or(data);
    match serde_json::from_slice::<Value>(text) {
        Ok(v) => serde_json::to_vec_pretty(&v).unwrap_or_else(|_| data.to_vec()),
        Err(_) => data.to_vec(),
    }
}

fn read_json(path: &Path) -> Option<Value> {
    let data = std::fs::read(path).ok()?;
    serde_json::from_slice(data.strip_prefix(&[0xEF, 0xBB, 0xBF]).unwrap_or(&data)).ok()
}

/// A profile's settings that belong to the PC, not the player: Java arguments and the graphics backend (one PC's
/// GPU may want OpenGL where another's runs Vulkan). Cloud sync never carries them.
const THIS_PC_ONLY: [&str; 2] = ["java_args", "graphics"];

/// Profiles as they are shared: without the settings that stay on their own PC ([`THIS_PC_ONLY`]).
fn shareable_profiles(mut v: Value) -> Value {
    for p in v.get_mut("profiles").and_then(Value::as_array_mut).into_iter().flatten() {
        if let Some(o) = p.as_object_mut() {
            for k in THIS_PC_ONLY {
                o.remove(k);
            }
        }
    }
    if let Some(o) = v.as_object_mut() {
        o.remove("selected");
    }
    v
}

fn walk(dir: &Path, prefix: &str, out: &mut Vec<(String, PathBuf)>, depth: usize) {
    for e in std::fs::read_dir(dir).into_iter().flatten().flatten() {
        let Ok(name) = e.file_name().into_string() else { continue };
        let Ok(kind) = e.file_type() else { continue };
        let entry = format!("{prefix}/{name}");
        if kind.is_file() {
            out.push((entry, e.path()));
        } else if kind.is_dir() && depth < 6 {
            walk(&e.path(), &entry, out, depth + 1);
        }
    }
}

/// This PC's files of one kind.
pub fn collect(paths: &Paths, kind: Kind) -> Files {
    let mut out = Files::new();
    if kind == Kind::Profiles {
        if let Some(v) = read_json(&paths.profiles_file()) {
            out.insert("profiles.json".into(), serde_json::to_vec_pretty(&shareable_profiles(v)).unwrap_or_default());
        }
        return out;
    }
    let mut total = 0u64;
    let folders = Folders::open(paths);
    for id in profile_ids(paths) {
        let jello = folders.of(&id);
        let config = jello.join("config.json");
        match kind {
            Kind::Keybinds => {
                if let Some(keys) = read_json(&config).and_then(|mut v| v.as_object_mut()?.remove("keybinds")) {
                    out.insert(format!("{id}/keybinds.json"), serde_json::to_vec_pretty(&keys).unwrap_or_default());
                }
                continue;
            }
            Kind::Settings => {
                if let Some(mut v) = read_json(&config) {
                    if let Some(o) = v.as_object_mut() {
                        o.remove("keybinds");
                    }
                    out.insert(format!("{id}/{JELLO_DIR}/config.json"), serde_json::to_vec_pretty(&v).unwrap_or_default());
                }
            }
            _ => {}
        }
        let mut found: Vec<(String, PathBuf)> = Vec::new();
        let base = format!("{id}/{JELLO_DIR}");
        match kind {
            Kind::Settings => {
                found.extend(SETTINGS_FILES.iter().map(|n| (format!("{base}/{n}"), jello.join(n))));
                walk(&jello.join("profiles"), &format!("{base}/profiles"), &mut found, 1);
            }
            Kind::Hud => found.push((format!("{base}/hud.json"), jello.join("hud.json"))),
            Kind::Waypoints => {
                found.push((format!("{base}/waypoints.json"), jello.join("waypoints.json")));
                walk(&jello.join("waypoints"), &format!("{base}/waypoints"), &mut found, 1);
            }
            Kind::Atlas => walk(&jello.join("atlas"), &format!("{base}/atlas"), &mut found, 0),
            Kind::Keybinds | Kind::Profiles => {}
        }
        for (entry, path) in found {
            if out.len() >= MAX_ENTRIES || !allowed(kind, &entry) {
                continue;
            }
            let Ok(meta) = std::fs::metadata(&path) else { continue };
            if !meta.is_file() || meta.len() > MAX_ENTRY || total + meta.len() > MAX_TOTAL {
                continue;
            }
            let Ok(data) = std::fs::read(&path) else { continue };
            total += data.len() as u64;
            let data = if entry.ends_with(".json") || entry.ends_with(".profile") { canonical(&data) } else { data };
            out.insert(entry, data);
        }
    }
    out
}

pub fn bytes(files: &Files) -> u64 {
    files.values().map(|v| v.len() as u64).sum()
}

pub fn bundle(files: &Files) -> std::io::Result<Vec<u8>> {
    let mut zip = ZipWriter::new(Cursor::new(Vec::new()));
    // a fixed timestamp keeps the bytes the same from run to run
    let options = SimpleFileOptions::default().compression_method(CompressionMethod::Deflated).last_modified_time(zip::DateTime::default());
    for (name, data) in files {
        zip.start_file(name.as_str(), options)?;
        zip.write_all(data)?;
    }
    Ok(zip.finish()?.into_inner())
}

/// A copy made before beta 5 has the folder's old name: the same entry as it is called now.
fn current(name: &str) -> String {
    match name.split('/').collect::<Vec<_>>().as_slice() {
        [id, dir, rest @ ..] if *dir == OLD_JELLO_DIR && !rest.is_empty() => format!("{id}/{JELLO_DIR}/{}", rest.join("/")),
        _ => name.to_string(),
    }
}

fn is_config(entry: &str) -> bool {
    entry.split('/').skip(1).eq([JELLO_DIR, "config.json"])
}

/// Read a downloaded blob. Entries this kind may not carry are refused, as is anything oversized.
pub fn unbundle(kind: Kind, blob: &[u8]) -> std::io::Result<Files> {
    let bad = |what: &str| std::io::Error::new(std::io::ErrorKind::InvalidData, what.to_string());
    let mut zip = ZipArchive::new(Cursor::new(blob))?;
    if zip.len() > MAX_ENTRIES {
        return Err(bad("too many files"));
    }
    let mut out = Files::new();
    let mut total = 0u64;
    for i in 0..zip.len() {
        let entry = zip.by_index(i)?;
        if entry.is_dir() {
            continue;
        }
        let name = current(&entry.name()?);
        if !allowed(kind, &name) {
            return Err(bad("unexpected file in the cloud copy"));
        }
        let mut data = Vec::new();
        entry.take(MAX_ENTRY + 1).read_to_end(&mut data)?;
        total += data.len() as u64;
        if data.len() as u64 > MAX_ENTRY || total > MAX_TOTAL {
            return Err(bad("cloud copy too large"));
        }
        out.insert(name, data);
    }
    Ok(out)
}

fn backup(path: &Path, backup_dir: &Path, entry: &str) -> std::io::Result<()> {
    if !path.is_file() {
        return Ok(());
    }
    let to = entry.split('/').fold(backup_dir.to_path_buf(), |p, s| p.join(s));
    if let Some(d) = to.parent() {
        std::fs::create_dir_all(d)?;
    }
    std::fs::copy(path, to)?;
    Ok(())
}

fn write_file(path: &Path, backup_dir: &Path, entry: &str, data: &[u8]) -> std::io::Result<()> {
    if std::fs::read(path).is_ok_and(|old| old == data) {
        return Ok(());
    }
    backup(path, backup_dir, entry)?;
    super::config::write_atomic(path, data)
}

/// Put `files` (a cloud or merged copy) on this PC. Everything replaced or removed is copied into
/// `backup_dir` first. Profiles the copy knows nothing about are left alone.
pub fn apply(paths: &Paths, kind: Kind, files: &Files, backup_dir: &Path) -> std::io::Result<()> {
    let have = collect(paths, kind);
    let folders = Folders::open(paths);
    match kind {
        Kind::Profiles => {
            let Some(data) = files.get("profiles.json") else { return Ok(()) };
            apply_profiles(paths, data, backup_dir)
        }
        Kind::Keybinds => {
            for (entry, data) in files {
                let Some(id) = entry.split('/').next() else { continue };
                let path = folders.of(id).join("config.json");
                let mut config = read_json(&path).filter(Value::is_object).unwrap_or_else(|| Value::Object(Map::new()));
                let Ok(keys) = serde_json::from_slice::<Value>(data) else { continue };
                if config.get("keybinds") == Some(&keys) {
                    continue;
                }
                config["keybinds"] = keys;
                write_file(&path, backup_dir, &format!("{id}/{JELLO_DIR}/config.json"), &serde_json::to_vec_pretty(&config)?)?;
            }
            Ok(())
        }
        _ => {
            for (entry, data) in files {
                let Some(path) = folders.target(entry) else { continue };
                if kind == Kind::Settings && is_config(entry) {
                    // the keybinds in this PC's file belong to the Keybinds kind: keep them
                    let mut incoming: Value = serde_json::from_slice(data)?;
                    if let (Some(keys), Some(o)) = (read_json(&path).and_then(|v| v.get("keybinds").cloned()), incoming.as_object_mut()) {
                        o.insert("keybinds".into(), keys);
                    }
                    if have.get(entry).is_some_and(|h| h == data) {
                        continue;
                    }
                    write_file(&path, backup_dir, entry, &serde_json::to_vec_pretty(&incoming)?)?;
                } else {
                    write_file(&path, backup_dir, entry, data)?;
                }
            }
            // files deleted on the other PC, within profiles the copy does cover
            let covered: BTreeSet<&str> = files.keys().filter_map(|e| e.split('/').next()).collect();
            for entry in have.keys().filter(|e| !files.contains_key(*e)) {
                if is_config(entry) || !entry.split('/').next().is_some_and(|id| covered.contains(id)) {
                    continue;
                }
                if let Some(path) = folders.target(entry) {
                    backup(&path, backup_dir, entry)?;
                    let _ = std::fs::remove_file(path);
                }
            }
            Ok(())
        }
    }
}

/// Merge the cloud's profile list into this PC's: the cloud's profiles replace or add to the local ones,
/// local-only profiles stay, and each profile keeps this PC's Java arguments and graphics ([`THIS_PC_ONLY`]). One that
/// moves to or from 26.3 takes Jello's folder along first.
fn apply_profiles(paths: &Paths, data: &[u8], backup_dir: &Path) -> std::io::Result<()> {
    let incoming: Value = serde_json::from_slice(data)?;
    let path = paths.profiles_file();
    let mut local = read_json(&path).filter(Value::is_object).unwrap_or_else(|| Value::Object(Map::new()));
    let mut list: Vec<Value> = local.get("profiles").and_then(Value::as_array).cloned().unwrap_or_default();
    let folders = Folders::open(paths);
    for p in incoming.get("profiles").and_then(Value::as_array).into_iter().flatten() {
        let Some(mut p) = p.as_object().cloned() else { continue };
        let Some(id) = p.get("id").and_then(Value::as_str).map(str::to_string) else { continue };
        // the version ends up in file paths and download addresses
        let version_ok = p.get("version").and_then(Value::as_str).is_none_or(super::safe_version);
        if !safe_segment(&id) || !version_ok {
            continue;
        }
        for k in THIS_PC_ONLY {
            p.remove(k);
        }
        folder::change_version(&paths.profile_dir(&id), folders.versions.get(&id).map(String::as_str), &version_of(&p))?;
        match list.iter_mut().find(|q| q.get("id").and_then(Value::as_str) == Some(id.as_str())) {
            Some(q) => {
                for k in THIS_PC_ONLY {
                    if let Some(a) = q.get(k).cloned() {
                        p.insert(k.into(), a);
                    }
                }
                *q = Value::Object(p);
            }
            None => list.push(Value::Object(p)),
        }
    }
    local["profiles"] = Value::Array(list);
    write_file(&path, backup_dir, "profiles.json", &serde_json::to_vec_pretty(&local)?)
}

// ---- merging -------------------------------------------------------------------------------------

/// Three-way choice: the side that changed wins; when both did, `this PC` wins.
fn pick<T: PartialEq + Clone>(base: Option<&T>, local: Option<&T>, remote: Option<&T>) -> Option<T> {
    if local == remote {
        local.cloned()
    } else if local == base {
        remote.cloned()
    } else {
        local.cloned()
    }
}

fn merge_json(base: Option<&Value>, local: Option<&Value>, remote: Option<&Value>) -> Option<Value> {
    if let (Some(Value::Object(l)), Some(Value::Object(r))) = (local, remote) {
        let b = base.and_then(Value::as_object);
        let keys: BTreeSet<&String> = l.keys().chain(r.keys()).collect();
        let out: Map<String, Value> = keys
            .into_iter()
            .filter_map(|k| merge_json(b.and_then(|b| b.get(k)), l.get(k), r.get(k)).map(|v| (k.clone(), v)))
            .collect();
        return Some(Value::Object(out));
    }
    pick(base, local, remote)
}

/// One keybind list as `(type, target) -> entry`.
fn binds(data: Option<&Vec<u8>>) -> BTreeMap<(String, String), Value> {
    let list: Vec<Value> = data.and_then(|d| serde_json::from_slice(d).ok()).unwrap_or_default();
    list.into_iter()
        .filter_map(|v| {
            let kind = v.get("type")?.as_str()?.to_string();
            let target = v.get("target")?.as_str()?.to_string();
            Some(((kind, target), v))
        })
        .collect()
}

/// "Merge": every change from both sides; where both changed the same thing, this PC wins.
pub fn merge(kind: Kind, base: &Files, local: &Files, remote: &Files) -> Files {
    let names: BTreeSet<&String> = local.keys().chain(remote.keys()).collect();
    let mut out = Files::new();
    for name in names {
        let (b, l, r) = (base.get(name), local.get(name), remote.get(name));
        if kind == Kind::Keybinds {
            let (b, l, r) = (binds(b), binds(l), binds(r));
            let keys: BTreeSet<&(String, String)> = l.keys().chain(r.keys()).collect();
            let list: Vec<Value> = keys.into_iter().filter_map(|k| pick(b.get(k), l.get(k), r.get(k))).collect();
            out.insert(name.clone(), serde_json::to_vec_pretty(&list).unwrap_or_default());
            continue;
        }
        let json = |d: Option<&Vec<u8>>| d.and_then(|d| serde_json::from_slice::<Value>(d).ok());
        let merged = match (json(l), json(r)) {
            (Some(lv), Some(rv)) => merge_json(json(b).as_ref(), Some(&lv), Some(&rv)).map(|v| serde_json::to_vec_pretty(&v).unwrap_or_default()),
            // added or binary: keep whatever either side has, newest edit of this PC first
            _ => pick(b, l, r).or_else(|| l.or(r).cloned()),
        };
        if let Some(m) = merged {
            out.insert(name.clone(), m);
        }
    }
    out
}

// ---- describing differences ----------------------------------------------------------------------

/// "key.keyboard.r" -> "R"; "ctrl+key.keyboard.left.shift" -> "Ctrl+Left Shift".
pub fn key_label(name: &str) -> String {
    name.split('+')
        .map(|part| {
            let bare = part.strip_prefix("key.keyboard.").or_else(|| part.strip_prefix("key.")).unwrap_or(part);
            match bare {
                "unknown" | "" => t!("network.sync.unbound").to_string(),
                "grave.accent" => "`".to_string(),
                other => other
                    .split(['.', '_'])
                    .map(|w| {
                        let mut c = w.chars();
                        c.next().map(|f| f.to_uppercase().chain(c).collect::<String>()).unwrap_or_default()
                    })
                    .collect::<Vec<_>>()
                    .join(" "),
            }
        })
        .collect::<Vec<_>>()
        .join("+")
}

/// "ToggleSprint" -> "Toggle Sprint".
pub fn spaced(name: &str) -> String {
    let mut out = String::new();
    let mut last_lower = false;
    for c in name.rsplit([':', '.', '/']).next().unwrap_or(name).chars() {
        if c.is_uppercase() && last_lower {
            out.push(' ');
        }
        last_lower = c.is_lowercase();
        out.push(c);
    }
    out
}

fn bind_label(v: Option<&Value>) -> String {
    match v.and_then(|v| v.get("keyName")).and_then(Value::as_str) {
        Some(n) => key_label(n),
        None => t!("network.sync.unbound").into(),
    }
}

/// One line of a conflict card: what differs, its value here and its value in the cloud.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Diff {
    pub what: String,
    pub here: String,
    pub cloud: String,
}

pub fn differences(kind: Kind, local: &Files, remote: &Files) -> Vec<Diff> {
    let names: BTreeSet<&String> = local.keys().chain(remote.keys()).collect();
    let mut out = Vec::new();
    for name in names {
        let (l, r) = (local.get(name), remote.get(name));
        if l == r {
            continue;
        }
        if kind == Kind::Keybinds {
            let (l, r) = (binds(l), binds(r));
            let keys: BTreeSet<&(String, String)> = l.keys().chain(r.keys()).collect();
            for k in keys {
                let (here, cloud) = (bind_label(l.get(k)), bind_label(r.get(k)));
                if here != cloud {
                    let what = if k.0 == "mod" { spaced(&k.1) } else { t!("network.sync.open", name = spaced(&k.1)) };
                    out.push(Diff { what, here, cloud });
                }
            }
        } else {
            let mut parts = name.split('/');
            let profile = parts.next().unwrap_or_default();
            let file = name.rsplit('/').next().unwrap_or(name);
            let side = |d: Option<&Vec<u8>>| if d.is_some() { t!("network.sync.changed").to_string() } else { t!("network.sync.missing").to_string() };
            let what = if name == "profiles.json" { t!("network.sync.profile_list").to_string() } else { format!("{profile} · {file}") };
            out.push(Diff { what, here: side(l), cloud: side(r) });
        }
    }
    out
}

/// How many things `now` changed since `base` (keys for keybinds, files otherwise).
pub fn changes(kind: Kind, base: &Files, now: &Files) -> usize {
    differences(kind, now, base).len()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn keys(list: &[(&str, &str)]) -> Files {
        let v: Vec<Value> = list.iter().map(|(t, k)| serde_json::json!({"type": "mod", "target": t, "keyName": k})).collect();
        Files::from([("default/keybinds.json".to_string(), serde_json::to_vec_pretty(&v).unwrap())])
    }

    #[test]
    fn merge_takes_both_sides_and_this_pc_wins_a_tie() {
        let base = keys(&[("A", "key.keyboard.a"), ("B", "key.keyboard.b")]);
        let local = keys(&[("A", "key.keyboard.r"), ("B", "key.keyboard.b")]);
        let remote = keys(&[("A", "key.keyboard.g"), ("B", "key.keyboard.v")]);
        let merged = binds(merge(Kind::Keybinds, &base, &local, &remote).get("default/keybinds.json"));
        assert_eq!(bind_label(merged.get(&("mod".into(), "A".into()))), "R");
        assert_eq!(bind_label(merged.get(&("mod".into(), "B".into()))), "V");
    }

    #[test]
    fn only_listed_names_are_accepted() {
        assert!(allowed(Kind::Settings, "default/jello/config.json"));
        assert!(!allowed(Kind::Settings, "default/jello/alts.json"));
        assert!(!allowed(Kind::Settings, "default/mods/evil.jar"));
        assert!(!allowed(Kind::Atlas, "default/jello/atlas/../../x.json"));
        assert!(!allowed(Kind::Hud, "../jello/hud.json"));
    }

    /// This PC with these profiles and versions.
    fn pc(profiles: &[(&str, &str)]) -> (tempfile::TempDir, Paths) {
        let d = tempfile::tempdir().unwrap();
        let paths = Paths::new(d.path());
        std::fs::write(paths.profiles_file(), cloud_list(profiles)).unwrap();
        (d, paths)
    }

    fn cloud_list(profiles: &[(&str, &str)]) -> Vec<u8> {
        let list: Vec<Value> = profiles.iter().map(|(id, v)| serde_json::json!({"id": id, "name": id, "version": v})).collect();
        serde_json::to_vec(&serde_json::json!({"profiles": list})).unwrap()
    }

    /// A copy from a 26.4.1 PC, on a PC where one of its profiles is on 26.3.
    #[test]
    fn a_copy_lands_in_the_folder_each_profiles_client_reads() {
        let (d, paths) = pc(&[("old", "26.3"), ("new", "26.4.1")]);
        let copy: Files = ["old", "new"].iter().map(|id| (format!("{id}/jello/config.json"), b"{\n  \"volume\": 1\n}".to_vec())).collect();
        apply(&paths, Kind::Settings, &copy, &d.path().join("backup")).unwrap();
        let file = |id: &str, dir: &str| paths.profile_dir(id).join(dir).join("config.json");
        assert!(file("old", OLD_JELLO_DIR).is_file() && !file("old", "jello").exists());
        assert!(file("new", "jello").is_file() && !file("new", OLD_JELLO_DIR).exists());
        assert_eq!(collect(&paths, Kind::Settings), copy, "and goes up under the new name");

        let keys = Files::from([("old/keybinds.json".to_string(), b"[]".to_vec())]);
        apply(&paths, Kind::Keybinds, &keys, &d.path().join("backup")).unwrap();
        assert!(!file("old", "jello").exists());
        assert_eq!(collect(&paths, Kind::Keybinds), keys);
    }

    /// The settings come down before the profile list: a new PC has no "survival" yet, and its "default" is on 26.4.1.
    #[test]
    fn settings_follow_when_the_profile_list_comes_later() {
        for version in ["26.3", "26.4.1"] {
            let (d, paths) = pc(&[("default", "26.4.1")]);
            let backup = d.path().join("backup");
            let copy: Files = ["default", "survival"].iter().map(|id| (format!("{id}/jello/config.json"), b"{\n  \"volume\": 1\n}".to_vec())).collect();
            apply(&paths, Kind::Settings, &copy, &backup).unwrap();
            assert_eq!(collect(&paths, Kind::Settings), copy);
            let list = Files::from([("profiles.json".to_string(), cloud_list(&[("default", version), ("survival", version)]))]);
            apply(&paths, Kind::Profiles, &list, &backup).unwrap();
            let dir = if version == "26.3" { OLD_JELLO_DIR } else { JELLO_DIR };
            for id in ["default", "survival"] {
                assert!(paths.profile_dir(id).join(dir).join("config.json").is_file(), "{id} on {version}");
            }
            assert_eq!(collect(&paths, Kind::Settings), copy, "nothing to send up");
        }
    }

    /// A copy another PC made before the folder was renamed lands in the folder of today.
    #[test]
    fn an_older_copy_goes_into_the_renamed_folder() {
        let (d, paths) = pc(&[("default", "26.4.1")]);
        let old = Files::from([(format!("default/{OLD_JELLO_DIR}/hud.json"), b"{}".to_vec())]);
        let files = unbundle(Kind::Hud, &bundle(&old).unwrap()).unwrap();
        assert_eq!(files.keys().collect::<Vec<_>>(), ["default/jello/hud.json"]);
        apply(&paths, Kind::Hud, &files, &d.path().join("backup")).unwrap();
        assert!(paths.profile_dir("default").join("jello").join("hud.json").is_file());
        assert!(!paths.profile_dir("default").join(OLD_JELLO_DIR).exists());
        assert_eq!(collect(&paths, Kind::Hud), files);
    }

    #[test]
    fn java_arguments_and_graphics_stay_on_each_pc() {
        let profile = |name: &str, java: Option<&str>, graphics: Option<&str>| {
            let mut p = serde_json::json!({"id": "survival", "name": name, "version": "26.4.1"});
            if let Some(j) = java {
                p["java_args"] = j.into();
            }
            if let Some(g) = graphics {
                p["graphics"] = g.into();
            }
            p
        };
        // what this PC shares leaves both out
        let shared = shareable_profiles(serde_json::json!({"selected": "survival", "profiles": [profile("Survival", Some("-Xss4m"), Some("opengl"))]}));
        assert_eq!(shared, serde_json::json!({"profiles": [profile("Survival", None, None)]}));

        // what comes in keeps this PC's own, and a profile new to this PC starts with neither
        let root = std::env::temp_dir().join(format!("jello-sync-pc-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&root);
        let paths = Paths::new(&root);
        std::fs::create_dir_all(&root).unwrap();
        let here = serde_json::json!({"selected": "survival", "profiles": [profile("Survival", Some("-Xss4m"), Some("opengl"))]});
        std::fs::write(paths.profiles_file(), serde_json::to_vec_pretty(&here).unwrap()).unwrap();
        let mut new = profile("Hardcore", Some("-Xmx2G"), Some("vulkan"));
        new["id"] = "hardcore".into();
        let cloud = serde_json::json!({"profiles": [profile("Survival 2", Some("-Xmx8G"), Some("vulkan")), new]});
        apply_profiles(&paths, &serde_json::to_vec(&cloud).unwrap(), &root.join("backup")).unwrap();
        let got: Value = serde_json::from_slice(&std::fs::read(paths.profiles_file()).unwrap()).unwrap();
        let mut hardcore = profile("Hardcore", None, None);
        hardcore["id"] = "hardcore".into();
        assert_eq!(got["profiles"], serde_json::json!([profile("Survival 2", Some("-Xss4m"), Some("opengl")), hardcore]));
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn a_bundle_is_deterministic_and_round_trips() {
        let f = keys(&[("A", "key.keyboard.a")]);
        let a = bundle(&f).unwrap();
        assert_eq!(a, bundle(&f).unwrap());
        assert_eq!(unbundle(Kind::Keybinds, &a).unwrap(), f);
    }
}
