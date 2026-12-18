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

use std::fs;
use std::path::{Path, PathBuf};

use crate::error::{Error, IoContext, Result};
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
/// the bytes copied so far.
pub fn copy_tree(src: &Path, dst: &Path, skip: &dyn Fn(&str) -> bool, progress: &mut dyn FnMut(u64)) -> Result<u64> {
    if dst.exists() {
        return Err(Error::Invalid(format!("{} is there already", dst.display())));
    }
    let mut done = 0;
    copy_into(src, dst, skip, &mut done, progress)?;
    Ok(done)
}

fn copy_into(src: &Path, dst: &Path, skip: &dyn Fn(&str) -> bool, done: &mut u64, progress: &mut dyn FnMut(u64)) -> Result<()> {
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
            progress(*done);
        }
        // links are left out: a copy never follows one out of the folder
    }
    Ok(())
}

/// "Make a copy": copy the game folder of `from` into that of the new profile `to` (from
/// [`ProfileStore::version_copy`](crate::ProfileStore::version_copy)), worlds, config and keybinds included. If the
/// copy fails part way, what was copied is taken away again and the original is untouched.
pub fn copy_profile(paths: &Paths, from: &Profile, to: &Profile, progress: &mut dyn FnMut(u64)) -> Result<u64> {
    let dst = paths.profile_dir(&to.id);
    let r = copy_tree(&paths.profile_dir(&from.id), &dst, &skipped_in_copy, progress);
    if r.is_err() && dst.exists() {
        let _ = fs::remove_dir_all(&dst);
    }
    r
}

/// "Switch and keep a backup": copy the profile's `saves/` to `backups/saves-<its version>-<date>/` in its own folder
/// (`-2`, `-3` … when one of that name exists). `date` is `YYYY-MM-DD`. Returns the backup folder.
pub fn backup_saves(paths: &Paths, profile: &Profile, date: &str, progress: &mut dyn FnMut(u64)) -> Result<PathBuf> {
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
