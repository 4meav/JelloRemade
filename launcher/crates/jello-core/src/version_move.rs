//! Moving a profile to another Minecraft version without losing a world.
//!
//! A world opened in a newer Minecraft is updated for good and won't open in the older one again. So a profile never
//! changes version on its own, and the version switch offers two ways that keep the worlds safe:
//! - **Make a copy** (the default): a new profile on the new version gets a copy of the profile's folder, worlds
//!   included ([`copy_profile`]). The original stays as it is.
//! - **Switch and keep a backup**: `saves/` is copied to `backups/saves-<old version>-<date>/` first
//!   ([`backup_saves`]), then the profile's version changes.
//!
//! Config, keybinds (stored by name) and resource packs carry over as they are. Mods don't: every Minecraft version
//! has its own mods folder ([`crate::versions`]), and only the player's own jars that say they work on the new
//! version are offered to come along ([`plan`], [`bring_mods`]).
//!
//! Settings › Storage lists the backups ([`world_backups`]) so they don't pile up unseen, and moves one to the system's
//! bin on request ([`remove_backup`]): the Recycle Bin on Windows, the Trash on macOS and Linux.

use std::fs;
use std::path::{Path, PathBuf};

use crate::error::{Error, IoContext, Result};
use crate::folder;
use crate::mods::{ModList, UserMod, minecraft_dependency};
use crate::paths::Paths;
use crate::profile::Profile;
use crate::versions;

/// What changing a profile to another Minecraft version means for its files.
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct MovePlan {
    pub from: String,
    pub to: String,
    /// The worlds in the profile's `saves/`. Without any, the version can simply change.
    pub worlds: Vec<String>,
    /// Bytes of `saves/`: what a backup copies.
    pub saves_bytes: u64,
    /// Bytes a copy of the profile copies (its folder without the skipped parts, see [`skipped_in_copy`]).
    pub copy_bytes: u64,
    /// The player's own jars in the old version's mods folder that say they work on the new version, or say
    /// nothing about it.
    pub mods_along: Vec<PathBuf>,
    /// The names of the player's own jars that say they don't.
    pub mods_not_for: Vec<String>,
}

impl MovePlan {
    /// Opening a world in the new version would update it for good: ask first.
    pub fn has_worlds(&self) -> bool {
        !self.worlds.is_empty()
    }
}

/// Top-level parts of a game folder a version copy leaves behind: every mods folder (each version has its own),
/// Fabric's cache of remapped jars (built per version), logs and crash reports of the old runs, screenshots (they
/// stay with the original, so Media doesn't show them twice) and earlier backups.
pub fn skipped_in_copy(name: &str) -> bool {
    let n = name.to_ascii_lowercase();
    n == "mods" || n.starts_with("mods-") || matches!(n.as_str(), ".fabric" | "logs" | "crash-reports" | "screenshots" | "backups")
}

/// Look at what moving `profile` to `to` would touch. `managed` says which jars Jello put in the mods folder
/// itself (Jello, Fabric API, the add-ons): those are never brought along, the new version gets its own.
pub fn plan(paths: &Paths, profile: &Profile, to: &str, managed: &dyn Fn(&UserMod) -> bool) -> MovePlan {
    let game = paths.profile_dir(&profile.id);
    let mut out = MovePlan {
        from: profile.version.clone(),
        to: to.to_string(),
        worlds: versions::worlds(&game),
        saves_bytes: tree_size(&game.join("saves"), &|_| false),
        copy_bytes: tree_size(&game, &skipped_in_copy),
        ..MovePlan::default()
    };
    let new_dir = paths.mods_dir_of(&profile.id, profile.mods, to);
    if new_dir == paths.mods_dir_for(profile) {
        return out;
    }
    if let Ok(list) = ModList::load(paths, profile) {
        for m in list.user.iter().filter(|m| !managed(m)) {
            match versions::accepts(minecraft_dependency(&m.path).as_ref(), to) {
                Some(false) => out.mods_not_for.push(m.name.clone()),
                _ => out.mods_along.push(m.path.clone()),
            }
        }
    }
    out
}

/// Bytes under `dir`, leaving out the top-level entries `skip` names.
pub fn tree_size(dir: &Path, skip: &dyn Fn(&str) -> bool) -> u64 {
    let Ok(rd) = fs::read_dir(dir) else { return 0 };
    rd.flatten()
        .filter(|e| !skip(&e.file_name().to_string_lossy()))
        .map(|e| match e.metadata() {
            Ok(m) if m.is_dir() => tree_size(&e.path(), &|_| false),
            Ok(m) => m.len(),
            Err(_) => 0,
        })
        .sum()
}

/// Copy `src` into `dst` (which must not exist yet), leaving out the top-level entries `skip` names. `progress` gets
/// the bytes copied so far after each file and says whether to go on: false stops the copy with [`Error::Stopped`].
pub fn copy_tree(src: &Path, dst: &Path, skip: &dyn Fn(&str) -> bool, progress: &mut dyn FnMut(u64) -> bool) -> Result<u64> {
    if dst.exists() {
        return Err(Error::Invalid(format!("{} is there already", dst.display())));
    }
    let mut done = 0;
    copy_into(src, dst, skip, &mut done, progress)?;
    Ok(done)
}

fn copy_into(src: &Path, dst: &Path, skip: &dyn Fn(&str) -> bool, done: &mut u64, progress: &mut dyn FnMut(u64) -> bool) -> Result<()> {
    fs::create_dir_all(dst).at(dst)?;
    if !src.is_dir() {
        return Ok(());
    }
    for entry in fs::read_dir(src).at(src)? {
        let entry = entry.at(src)?;
        if skip(&entry.file_name().to_string_lossy()) {
            continue;
        }
        let to = dst.join(entry.file_name());
        let kind = entry.file_type().at(&entry.path())?;
        if kind.is_dir() {
            copy_into(&entry.path(), &to, &|_| false, done, progress)?;
        } else if kind.is_file() {
            *done += fs::copy(entry.path(), &to).at(&to)?;
            if !progress(*done) {
                return Err(Error::Stopped);
            }
        }
        // links are left out: a copy never follows one out of the folder
    }
    Ok(())
}

/// "Make a copy": copy the game folder of `from` into that of the new profile `to` (from
/// [`ProfileStore::version_copy`](crate::ProfileStore::version_copy)), worlds, config and keybinds included. If the
/// copy fails part way or is stopped (`progress` as in [`copy_tree`]), what was copied is taken away again and the
/// original is untouched. Jello's folder gets the name the new version uses ([`folder::change_version`]).
pub fn copy_profile(paths: &Paths, from: &Profile, to: &Profile, progress: &mut dyn FnMut(u64) -> bool) -> Result<u64> {
    let dst = paths.profile_dir(&to.id);
    let r = copy_tree(&paths.profile_dir(&from.id), &dst, &skipped_in_copy, progress)
        .and_then(|done| folder::change_version(&dst, Some(&from.version), &to.version).at(&dst).map(|_| done));
    if r.is_err() && dst.exists() {
        let _ = fs::remove_dir_all(&dst);
    }
    r
}

/// "Switch and keep a backup": copy the profile's `saves/` to `backups/saves-<its version>-<date>/` in its own folder
/// (`-2`, `-3` … when one of that name exists). `date` is `YYYY-MM-DD`. Returns the backup folder. A backup that fails
/// or is stopped is taken away again.
pub fn backup_saves(paths: &Paths, profile: &Profile, date: &str, progress: &mut dyn FnMut(u64) -> bool) -> Result<PathBuf> {
    let game = paths.profile_dir(&profile.id);
    let backups = game.join("backups");
    let base = format!("saves-{}-{date}", profile.version);
    let dst = (1..)
        .map(|n| backups.join(if n == 1 { base.clone() } else { format!("{base}-{n}") }))
        .find(|p| !p.exists())
        .expect("a free name");
    let r = copy_tree(&game.join("saves"), &dst, &|_| false, progress);
    if r.is_err() && dst.exists() {
        let _ = fs::remove_dir_all(&dst);
    }
    r.map(|_| dst)
}

/// A backup "Switch and keep a backup" made: `<profile folder>/backups/saves-<version>-<date>[-n]`.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct WorldBackup {
    pub profile_id: String,
    pub dir: PathBuf,
    /// The Minecraft version the worlds were last played on, from the folder's name.
    pub version: String,
    /// `YYYY-MM-DD`, from the folder's name.
    pub date: String,
    pub worlds: usize,
    pub bytes: u64,
}

/// Read `saves-<version>-<YYYY-MM-DD>` or `saves-<version>-<YYYY-MM-DD>-<n>` into the version and the date.
fn backup_name(name: &str) -> Option<(String, String)> {
    let rest = name.strip_prefix("saves-")?;
    let is_date = |d: &str| {
        let b = d.as_bytes();
        b.len() == 10 && b[4] == b'-' && b[7] == b'-' && b.iter().enumerate().all(|(i, c)| i == 4 || i == 7 || c.is_ascii_digit())
    };
    // the date is the last `-YYYY-MM-DD`, before an optional `-<n>`
    let body = match rest.rsplit_once('-') {
        Some((b, n)) if !n.is_empty() && n.len() <= 3 && n.bytes().all(|c| c.is_ascii_digit()) && b.len() > 11 && is_date(&b[b.len() - 10..]) => b,
        _ => rest,
    };
    if body.len() < 12 || !is_date(&body[body.len() - 10..]) || body.as_bytes()[body.len() - 11] != b'-' {
        return None;
    }
    let version = &body[..body.len() - 11];
    (!version.is_empty()).then(|| (version.to_string(), body[body.len() - 10..].to_string()))
}

/// Every world backup in `profiles`' folders, newest first (profile order among the same date).
pub fn world_backups(paths: &Paths, profiles: &[Profile]) -> Vec<WorldBackup> {
    let mut out = Vec::new();
    for p in profiles {
        let Ok(rd) = fs::read_dir(paths.profile_dir(&p.id).join("backups")) else { continue };
        let mut dirs: Vec<_> = rd.flatten().filter(|e| e.file_type().is_ok_and(|t| t.is_dir())).collect();
        dirs.sort_by_key(|e| e.file_name());
        for e in dirs {
            let name = e.file_name().to_string_lossy().into_owned();
            let Some((version, date)) = backup_name(&name) else { continue };
            let dir = e.path();
            out.push(WorldBackup { profile_id: p.id.clone(), worlds: versions::worlds_in(&dir).len(), bytes: tree_size(&dir, &|_| false), dir, version, date });
        }
    }
    // stable: the same date keeps profile order
    out.sort_by(|a, b| b.date.cmp(&a.date));
    out
}

/// Move a backup [`world_backups`] listed to the system's bin with `to_bin` (the launcher's, for each OS). Anything
/// that isn't a `backups/saves-*` folder of that profile is refused before `to_bin` sees it.
pub fn remove_backup(paths: &Paths, b: &WorldBackup, to_bin: impl FnOnce(&Path) -> std::io::Result<()>) -> Result<()> {
    let parent = paths.profile_dir(&b.profile_id).join("backups");
    let name = b.dir.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or_default();
    if b.dir.parent() != Some(parent.as_path()) || backup_name(&name).is_none() || !b.dir.is_dir() {
        return Err(Error::Invalid(format!("{} is not a world backup", b.dir.display())));
    }
    to_bin(&b.dir).at(&b.dir)
}

/// Copy the jars `files` into `dir` (the new version's mods folder). A jar of the same name there stays as it is.
/// Returns how many were copied.
pub fn bring_mods(files: &[PathBuf], dir: &Path) -> Result<usize> {
    fs::create_dir_all(dir).at(dir)?;
    let mut n = 0;
    for f in files {
        let Some(name) = f.file_name() else { continue };
        let to = dir.join(name);
        let base = name.to_string_lossy();
        let twin = dir.join(base.strip_suffix(".disabled").map_or_else(|| format!("{base}.disabled"), str::to_string));
        if to.exists() || twin.exists() {
            continue;
        }
        fs::copy(f, &to).at(&to)?;
        n += 1;
    }
    Ok(n)
}
