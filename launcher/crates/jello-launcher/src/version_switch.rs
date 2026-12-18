//! Moving a profile to another Minecraft version, off the UI thread (see `jello_core::version_move`):
//! - [`How::Copy`] ("Make a 26.4.1 copy", the default): a new profile of that version gets a copy of the profile's
//!   folder, worlds included; the original is not touched.
//! - [`How::Backup`] ("Switch and keep a backup"): `saves/` is copied to `backups/` first, then the version changes.
//!
//! Either way the player's own jars that say they work on the new version can come along into its mods folder.
//!
//! Until the version switch sheet is approved (board V2), the version menu always makes a copy and nothing shows the
//! progress or the jars brought along: the parts only the sheet uses are allowed to wait unused.
#![allow(dead_code)]
use jello_core::{Paths, Profile, version_move};
use std::path::PathBuf;
use std::sync::Arc;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::mpsc::{Receiver, channel};

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum How {
    Copy,
    Backup,
}

/// What a finished switch did.
#[derive(Debug)]
pub enum Moved {
    /// The new profile (not in the list yet: the launcher adds it after the original) and the jars brought along.
    Copied { profile: Profile, mods: usize },
    /// The worlds' backup (none when there were no worlds) and the jars brought along; the launcher changes the
    /// version.
    Switched { backup: Option<PathBuf>, mods: usize },
}

pub struct SwitchJob {
    /// The profile as it was when the switch started.
    pub from: Profile,
    pub to: String,
    pub how: How,
    /// Bytes to copy.
    pub total: u64,
    done: Arc<AtomicU64>,
    rx: Receiver<Result<Moved, String>>,
}

impl SwitchJob {
    /// Start moving `from` to Minecraft `to`. For [`How::Copy`], `copy` is the new profile
    /// (`ProfileStore::version_copy`). `bring` are the jars to bring along, `date` names a backup.
    pub fn start(paths: Paths, plan: &version_move::MovePlan, from: Profile, how: How, copy: Option<Profile>, bring: Vec<PathBuf>, date: String) -> SwitchJob {
        let (tx, rx) = channel();
        let done = Arc::new(AtomicU64::new(0));
        let total = if how == How::Copy { plan.copy_bytes } else { plan.saves_bytes };
        let to = plan.to.clone();
        let (d, f, t, worlds) = (done.clone(), from.clone(), to.clone(), plan.has_worlds());
        std::thread::spawn(move || {
            let mut progress = |n: u64| d.store(n, Ordering::Relaxed);
            let r = match (how, copy) {
                (How::Copy, Some(new)) => version_move::copy_profile(&paths, &f, &new, &mut progress).and_then(|_| {
                    let mods = version_move::bring_mods(&bring, &paths.mods_dir_for(&new))?;
                    Ok(Moved::Copied { profile: new, mods })
                }),
                (How::Copy, None) => Err(jello_core::Error::NotFound("the new profile".into())),
                (How::Backup, _) => {
                    let backup = if worlds { Some(version_move::backup_saves(&paths, &f, &date, &mut progress)) } else { None };
                    backup.transpose().and_then(|backup| {
                        let mods = version_move::bring_mods(&bring, &paths.mods_dir_of(&f.id, f.mods, &t))?;
                        Ok(Moved::Switched { backup, mods })
                    })
                }
            };
            let _ = tx.send(r.map_err(|e| e.to_string()));
        });
        SwitchJob { from, to, how, total, done, rx }
    }

    /// (bytes copied, bytes to copy).
    pub fn progress(&self) -> (u64, u64) {
        (self.done.load(Ordering::Relaxed).min(self.total), self.total)
    }

    /// The result, once.
    pub fn poll(&self) -> Option<Result<Moved, String>> {
        self.rx.try_recv().ok()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use jello_core::{ProfileStore, Sharing};
    use std::time::{Duration, Instant};

    fn wait(job: &SwitchJob) -> Moved {
        let t = Instant::now();
        loop {
            if let Some(r) = job.poll() {
                return r.unwrap();
            }
            assert!(t.elapsed() < Duration::from_secs(20), "the switch never finished");
            std::thread::sleep(Duration::from_millis(10));
        }
    }

    #[test]
    fn a_switch_copies_or_backs_up_the_worlds_off_the_ui_thread() {
        let root = std::env::temp_dir().join(format!("jello-switch-test-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&root);
        let paths = Paths::new(root.join("Jello"));
        let mut store = ProfileStore::open(&paths).unwrap();
        store.update("default", |p| {
            p.version = "26.3".into();
            p.mods = Sharing::Own;
        })
        .unwrap();
        let p = store.get("default").unwrap().clone();
        let game = paths.profile_dir("default");
        std::fs::create_dir_all(game.join("saves/Home")).unwrap();
        std::fs::write(game.join("saves/Home/level.dat"), b"home").unwrap();
        let mine = paths.mods_dir_for(&p).join("mine.jar");
        std::fs::create_dir_all(mine.parent().unwrap()).unwrap();
        std::fs::write(&mine, b"jar").unwrap();
        let plan = version_move::plan(&paths, &p, "26.4.1", &|_| false);
        assert!(plan.has_worlds());

        // a copy: a new profile with the worlds and the jar, the original as it was
        let copy = store.version_copy("default", "26.4.1").unwrap();
        let job = SwitchJob::start(paths.clone(), &plan, p.clone(), How::Copy, Some(copy), plan.mods_along.clone(), "2026-12-17".into());
        let Moved::Copied { profile, mods } = wait(&job) else { panic!("not a copy") };
        assert_eq!((profile.version.as_str(), mods), ("26.4.1", 1));
        assert_eq!(std::fs::read(paths.profile_dir(&profile.id).join("saves/Home/level.dat")).unwrap(), b"home");
        assert!(paths.mods_dir_for(&profile).join("mine.jar").is_file());
        assert_eq!(job.progress().0, job.total);

        // a switch with a backup: the worlds copied under backups/, the jar into the 26.4 folder
        let job = SwitchJob::start(paths.clone(), &plan, p.clone(), How::Backup, None, plan.mods_along.clone(), "2026-12-17".into());
        let Moved::Switched { backup, mods } = wait(&job) else { panic!("not a switch") };
        assert_eq!(backup.as_deref(), Some(game.join("backups/saves-26.3-2026-12-17").as_path()));
        assert_eq!(std::fs::read(game.join("backups/saves-26.3-2026-12-17/Home/level.dat")).unwrap(), b"home");
        assert_eq!(mods, 1);
        assert!(paths.mods_dir_of("default", Sharing::Own, "26.4.1").join("mine.jar").is_file());
        assert!(mine.is_file(), "the 26.3 folder keeps its jar");
        let _ = std::fs::remove_dir_all(&root);
    }
}
