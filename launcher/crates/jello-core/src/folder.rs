//! Jello's data folder inside a profile's game folder: `jello/`.
//!
//! Until Jello 6 beta 5 most of it was in `sigma5/`, while maps, Studio, proxies and plugin data were already in
//! `jello/`. The launcher moves the old folder of a profile when it reads the profile list, before it reads anything
//! of Jello's ([`settle`]); the client does the same when it starts (`JelloFolder` there), so whichever runs first
//! moves it.
//!
//! Profiles on Minecraft 26.3 keep the old folder for good ([`keeps_old`]): they stay on client beta 2, which knows no
//! other. Their folder moves when they, or a copy of them, go to a newer version, and back when one goes down to 26.3
//! ([`change_version`]).
use std::ffi::OsString;
use std::fs;
use std::io;
use std::path::{Path, PathBuf};

use crate::versions::{LEGACY_VERSION, line_of};

/// Jello's folder inside the game dir.
pub const JELLO_DIR: &str = "jello";
/// Its old name, for the move and for cloud copies made before it.
pub const OLD_JELLO_DIR: &str = "sigma5";
/// Moved last, so a `jello/` with it has everything, and an old folder that turns up again is left alone.
const MARKER: &str = "config.json";
/// What was in `jello/` all along, and stays there on every version.
const STAYS: [&str; 4] = ["maps", "studio", "plugins", "proxies.json"];

/// Does Jello on Minecraft `version` use the old folder? On 26.3 it does.
pub fn keeps_old(version: &str) -> bool {
    line_of(version) == line_of(LEGACY_VERSION)
}

/// Where Jello's files of a profile on Minecraft `version` are: `jello/`, or the old folder while it has not been
/// moved, and always on 26.3. Only looks.
pub fn jello_dir(profile_dir: &Path, version: &str) -> PathBuf {
    let (old, now) = (profile_dir.join(OLD_JELLO_DIR), profile_dir.join(JELLO_DIR));
    if keeps_old(version) || old.is_dir() && !now.join(MARKER).exists() { old } else { now }
}

/// Move the old folder of a profile on Minecraft `version` to `jello/` and return the folder to use. Renames only,
/// never copies.
///
/// - On 26.3 nothing moves.
/// - No `jello/`: the old folder is renamed.
/// - `jello/` has `config.json`: it is used, and the old folder is left untouched.
/// - `jello/` without it has only what Jello 6 always kept there: the old folder's files are renamed into it. A file
///   both have stays where it is.
/// - A rename fails (a file in use): what moved goes back, and the old folder is used. The next start tries again.
pub fn settle(profile_dir: &Path, version: &str) -> PathBuf {
    let (old, now) = (profile_dir.join(OLD_JELLO_DIR), profile_dir.join(JELLO_DIR));
    if keeps_old(version) {
        return old;
    }
    if !old.is_dir() || now.join(MARKER).exists() {
        return now;
    }
    if let Err(e) = all_or_none(|moved| move_into(&old, &now, moved)) {
        eprintln!("could not move {} to {}, using the old folder this time: {e}", old.display(), now.display());
        return old;
    }
    remove_empty(&old);
    now
}

/// A profile goes from Minecraft `from` (`None`: not known) to `to`: Jello's folder gets the name that version uses.
/// Going up, a move that fails is tried again at the next start. Going down to 26.3 it has to work, or that Jello
/// would start without its settings; an old folder that already has a `config.json` is used as it is.
pub fn change_version(profile_dir: &Path, from: Option<&str>, to: &str) -> io::Result<()> {
    if from.is_some_and(|f| keeps_old(f) == keeps_old(to)) {
        return Ok(());
    }
    if !keeps_old(to) {
        settle(profile_dir, to);
        return Ok(());
    }
    let (old, now) = (profile_dir.join(OLD_JELLO_DIR), profile_dir.join(JELLO_DIR));
    if !now.is_dir() || old.join(MARKER).exists() {
        return Ok(());
    }
    let names: Vec<OsString> = names_in(&now)?.into_iter().filter(|n| !STAYS.iter().any(|s| n == s)).collect();
    if names.is_empty() {
        return Ok(());
    }
    fs::create_dir_all(&old)?;
    let r = all_or_none(|moved| names.iter().try_for_each(|n| move_into(&now.join(n), &old.join(n), moved)));
    // whichever of the two is empty now
    let _ = fs::remove_dir(if r.is_ok() { &now } else { &old });
    r
}

type Moved = Vec<(PathBuf, PathBuf)>;

/// Run renames that list themselves; when one fails, those before it go back. One that cannot go back stays where the
/// next move expects it.
fn all_or_none(renames: impl FnOnce(&mut Moved) -> io::Result<()>) -> io::Result<()> {
    let mut moved = Moved::new();
    renames(&mut moved).inspect_err(|_| {
        for (from, to) in moved.iter().rev() {
            let _ = fs::rename(to, from);
        }
    })
}

/// The entries of a folder by name, `config.json` last, so every system moves them in the same order.
fn names_in(dir: &Path) -> io::Result<Vec<OsString>> {
    let mut names = fs::read_dir(dir)?.map(|e| e.map(|e| e.file_name())).collect::<io::Result<Vec<_>>>()?;
    names.sort_by(|a, b| (a == MARKER, a).cmp(&(b == MARKER, b)));
    Ok(names)
}

/// Rename `from` to `to`, or its entries into `to` when both are folders.
fn move_into(from: &Path, to: &Path, moved: &mut Moved) -> io::Result<()> {
    if !to.exists() {
        fs::rename(from, to)?;
        moved.push((from.to_path_buf(), to.to_path_buf()));
        return Ok(());
    }
    if !from.is_dir() || !to.is_dir() {
        return Ok(());
    }
    names_in(from)?.iter().try_for_each(|n| move_into(&from.join(n), &to.join(n), moved))
}

/// A merge leaves folders with nothing in them behind; one with a file left stays.
fn remove_empty(dir: &Path) {
    for e in fs::read_dir(dir).into_iter().flatten().flatten() {
        if e.file_type().is_ok_and(|t| t.is_dir()) {
            remove_empty(&e.path());
        }
    }
    let _ = fs::remove_dir(dir);
}

#[cfg(test)]
mod tests {
    use super::*;

    const NEW: &str = "26.4.1";

    fn put(path: PathBuf, text: &str) {
        fs::create_dir_all(path.parent().unwrap()).unwrap();
        fs::write(path, text).unwrap();
    }

    fn text(path: PathBuf) -> String {
        fs::read_to_string(path).unwrap()
    }

    #[test]
    fn only_the_old_folder_is_renamed() {
        let d = tempfile::tempdir().unwrap();
        let (old, now) = (d.path().join(OLD_JELLO_DIR), d.path().join(JELLO_DIR));
        put(old.join("config.json"), "mine");
        put(old.join("profiles").join("Default.profile"), "p");
        assert_eq!(jello_dir(d.path(), NEW), old);

        assert_eq!(settle(d.path(), NEW), now);
        assert_eq!(jello_dir(d.path(), NEW), now);
        assert!(!old.exists());
        assert_eq!(text(now.join("config.json")), "mine");
        assert_eq!(text(now.join("profiles").join("Default.profile")), "p");
    }

    #[test]
    fn only_the_new_folder_or_neither_is_left_alone() {
        let d = tempfile::tempdir().unwrap();
        let now = d.path().join(JELLO_DIR);
        assert_eq!(settle(d.path(), NEW), now);
        assert!(!now.exists());

        put(now.join("config.json"), "mine");
        assert_eq!(settle(d.path(), NEW), now);
        assert_eq!(jello_dir(d.path(), NEW), now);
        assert_eq!(text(now.join("config.json")), "mine");
    }

    #[test]
    fn both_keeps_the_new_one_and_never_touches_the_old() {
        let d = tempfile::tempdir().unwrap();
        let (old, now) = (d.path().join(OLD_JELLO_DIR), d.path().join(JELLO_DIR));
        put(now.join("config.json"), "new");
        put(old.join("config.json"), "old");
        put(old.join("hud.json"), "old hud");

        assert_eq!(settle(d.path(), NEW), now);
        assert_eq!(text(now.join("config.json")), "new");
        assert_eq!(text(old.join("config.json")), "old");
        assert!(old.join("hud.json").is_file() && !now.join("hud.json").exists());
    }

    #[test]
    fn a_new_folder_with_only_maps_and_studio_takes_the_old_files_in() {
        let d = tempfile::tempdir().unwrap();
        let (old, now) = (d.path().join(OLD_JELLO_DIR), d.path().join(JELLO_DIR));
        put(now.join("maps").join("tile.png"), "tile");
        put(now.join("plugins").join("a.json"), "new a");
        put(old.join("config.json"), "mine");
        put(old.join("atlas").join("w").join("r.bin"), "region");
        put(old.join("plugins").join("a.json"), "old a");
        put(old.join("plugins").join("b.json"), "b");

        assert_eq!(settle(d.path(), NEW), now);
        assert_eq!(text(now.join("config.json")), "mine");
        assert_eq!(text(now.join("atlas").join("w").join("r.bin")), "region");
        assert_eq!(text(now.join("maps").join("tile.png")), "tile");
        assert_eq!(text(now.join("plugins").join("b.json")), "b");
        // a file both have: neither is lost
        assert_eq!(text(now.join("plugins").join("a.json")), "new a");
        assert_eq!(text(old.join("plugins").join("a.json")), "old a");
        assert!(!old.join("atlas").exists() && !old.join("config.json").exists());
        assert_eq!(settle(d.path(), NEW), now);
    }

    #[test]
    fn on_26_3_the_old_folder_stays() {
        let d = tempfile::tempdir().unwrap();
        let (old, now) = (d.path().join(OLD_JELLO_DIR), d.path().join(JELLO_DIR));
        // a new profile has no folder yet
        assert_eq!(jello_dir(d.path(), "26.3"), old);
        assert_eq!(settle(d.path(), "26.3"), old);
        assert!(!old.exists());

        put(old.join("config.json"), "mine");
        put(now.join("maps").join("tile.png"), "tile");
        assert_eq!(settle(d.path(), "26.3"), old);
        assert_eq!(text(old.join("config.json")), "mine");
        assert!(!now.join("config.json").exists());
    }

    #[test]
    fn the_folder_follows_the_version_up_and_down() {
        let d = tempfile::tempdir().unwrap();
        let (old, now) = (d.path().join(OLD_JELLO_DIR), d.path().join(JELLO_DIR));
        put(old.join("config.json"), "mine");
        put(old.join("atlas").join("r.bin"), "region");
        put(now.join("maps").join("tile.png"), "tile");
        put(now.join("studio").join("media.json"), "media");
        change_version(d.path(), Some("26.3"), "26.3").unwrap();
        assert!(old.join("config.json").is_file());

        change_version(d.path(), Some("26.3"), NEW).unwrap();
        assert!(!old.exists());
        assert_eq!(text(now.join("config.json")), "mine");

        change_version(d.path(), Some(NEW), "26.3").unwrap();
        assert_eq!(text(old.join("config.json")), "mine");
        assert_eq!(text(old.join("atlas").join("r.bin")), "region");
        assert_eq!(names_in(&now).unwrap(), ["maps", "studio"], "what 26.3 keeps there too");

        // an old folder with settings of its own is used as it is
        put(now.join("config.json"), "newer");
        change_version(d.path(), Some(NEW), "26.3").unwrap();
        assert_eq!((text(old.join("config.json")), text(now.join("config.json"))), ("mine".into(), "newer".into()));
    }

    /// Windows refuses to rename a folder while a file in it is open.
    #[cfg(windows)]
    #[test]
    fn a_failed_move_uses_the_old_folder_and_the_next_start_tries_again() {
        for both in [false, true] {
            let d = tempfile::tempdir().unwrap();
            let (old, now) = (d.path().join(OLD_JELLO_DIR), d.path().join(JELLO_DIR));
            put(old.join("config.json"), "mine");
            put(old.join("atlas").join("r.bin"), "region");
            put(old.join("hud.json"), "hud");
            if both {
                put(now.join("maps").join("tile.png"), "tile");
            }

            let open = fs::File::open(old.join("atlas").join("r.bin")).unwrap();
            assert_eq!(settle(d.path(), NEW), old);
            assert_eq!(jello_dir(d.path(), NEW), old);
            for left in ["config.json", "hud.json", "atlas/r.bin"] {
                assert!(old.join(left).is_file(), "{left} is still in the old folder");
            }
            drop(open);

            assert_eq!(settle(d.path(), NEW), now);
            assert!(!old.exists());
            assert_eq!(text(now.join("atlas").join("r.bin")), "region");
        }
    }
}
