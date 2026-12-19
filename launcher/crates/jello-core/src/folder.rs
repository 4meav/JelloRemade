//! Jello's data folder inside a profile's game folder: `jello/`.
//!
//! Until Jello 6 beta 5 most of it was in `sigma5/`, while maps, Studio, proxies and plugin data were already in
//! `jello/`. The launcher moves the old folder of every profile when it starts ([`settle`]), before it reads anything;
//! the client does the same when it starts (`JelloFolder` there), so whichever runs first moves it.
use std::fs;
use std::io;
use std::path::{Path, PathBuf};

/// Jello's folder inside the game dir.
pub const JELLO_DIR: &str = "jello";
/// Its old name, for the move and for cloud copies made before it.
pub const OLD_JELLO_DIR: &str = "sigma5";
/// Moved last, so a `jello/` with it has everything, and an old folder that turns up again is left alone.
const MARKER: &str = "config.json";

/// Where Jello's files of this profile are: `jello/`, or the old folder while it has not been moved. Only looks.
pub fn jello_dir(profile_dir: &Path) -> PathBuf {
    let (old, now) = (profile_dir.join(OLD_JELLO_DIR), profile_dir.join(JELLO_DIR));
    if old.is_dir() && !now.join(MARKER).exists() { old } else { now }
}

/// Move the profile's old folder to `jello/` and return the folder to use. Renames only, never copies.
///
/// - No `jello/`: the old folder is renamed.
/// - `jello/` has `config.json`: it is used, and the old folder is left untouched.
/// - `jello/` without it has only what Jello 6 always kept there: the old folder's files are renamed into it. A file
///   both have stays where it is.
/// - A rename fails (a file in use): what moved goes back, and the old folder is used. The next start tries again.
pub fn settle(profile_dir: &Path) -> PathBuf {
    let (old, now) = (profile_dir.join(OLD_JELLO_DIR), profile_dir.join(JELLO_DIR));
    if !old.is_dir() || now.join(MARKER).exists() {
        return now;
    }
    let mut moved = Vec::new();
    if let Err(e) = move_into(&old, &now, &mut moved) {
        for (from, to) in moved.iter().rev() {
            // one that cannot go back stays in jello/, where the next start's move expects it
            let _ = fs::rename(to, from);
        }
        eprintln!("could not move {} to {}, using the old folder this time: {e}", old.display(), now.display());
        return old;
    }
    remove_empty(&old);
    now
}

/// Rename `from` to `to`, or its entries into `to` when both are folders.
fn move_into(from: &Path, to: &Path, moved: &mut Vec<(PathBuf, PathBuf)>) -> io::Result<()> {
    if !to.exists() {
        fs::rename(from, to)?;
        moved.push((from.to_path_buf(), to.to_path_buf()));
        return Ok(());
    }
    if !from.is_dir() || !to.is_dir() {
        return Ok(());
    }
    let mut names = fs::read_dir(from)?.map(|e| e.map(|e| e.file_name())).collect::<io::Result<Vec<_>>>()?;
    names.sort_by_key(|n| n == MARKER);
    names.iter().try_for_each(|n| move_into(&from.join(n), &to.join(n), moved))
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
        assert_eq!(jello_dir(d.path()), old);

        assert_eq!(settle(d.path()), now);
        assert_eq!(jello_dir(d.path()), now);
        assert!(!old.exists());
        assert_eq!(text(now.join("config.json")), "mine");
        assert_eq!(text(now.join("profiles").join("Default.profile")), "p");
    }

    #[test]
    fn only_the_new_folder_or_neither_is_left_alone() {
        let d = tempfile::tempdir().unwrap();
        let now = d.path().join(JELLO_DIR);
        assert_eq!(settle(d.path()), now);
        assert!(!now.exists());

        put(now.join("config.json"), "mine");
        assert_eq!(settle(d.path()), now);
        assert_eq!(jello_dir(d.path()), now);
        assert_eq!(text(now.join("config.json")), "mine");
    }

    #[test]
    fn both_keeps_the_new_one_and_never_touches_the_old() {
        let d = tempfile::tempdir().unwrap();
        let (old, now) = (d.path().join(OLD_JELLO_DIR), d.path().join(JELLO_DIR));
        put(now.join("config.json"), "new");
        put(old.join("config.json"), "old");
        put(old.join("hud.json"), "old hud");

        assert_eq!(settle(d.path()), now);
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

        assert_eq!(settle(d.path()), now);
        assert_eq!(text(now.join("config.json")), "mine");
        assert_eq!(text(now.join("atlas").join("w").join("r.bin")), "region");
        assert_eq!(text(now.join("maps").join("tile.png")), "tile");
        assert_eq!(text(now.join("plugins").join("b.json")), "b");
        // a file both have: neither is lost
        assert_eq!(text(now.join("plugins").join("a.json")), "new a");
        assert_eq!(text(old.join("plugins").join("a.json")), "old a");
        assert!(!old.join("atlas").exists() && !old.join("config.json").exists());
        assert_eq!(settle(d.path()), now);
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
            assert_eq!(settle(d.path()), old);
            assert_eq!(jello_dir(d.path()), old);
            for left in ["config.json", "hud.json", "atlas/r.bin"] {
                assert!(old.join(left).is_file(), "{left} is still in the old folder");
            }
            drop(open);

            assert_eq!(settle(d.path()), now);
            assert!(!old.exists());
            assert_eq!(text(now.join("atlas").join("r.bin")), "region");
        }
    }
}
