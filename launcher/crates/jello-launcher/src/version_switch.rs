//! Moving a profile to another Minecraft version, off the UI thread (see `jello_core::version_move`):
//! - [`How::Copy`] ("Make a 26.4.1 copy", the default): a new profile of that version gets a copy of the profile's
//!   folder, worlds included; the original is not touched.
//! - [`How::Backup`] ("Switch and keep a backup"): `saves/` is copied to `backups/` first, then the version changes.
//!
//! Either way the player's own jars that say they work on the new version can come along into its mods folder. The
//! move sheet (`screens::move_sheet`, boards V2 and V3) asks which, then shows the progress with Stop.
use crate::updater::AddonList;
use jello_core::{BUILTIN_MODS, Paths, Profile, version_move};
use std::path::PathBuf;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::mpsc::{Receiver, channel};
use std::time::Instant;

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
    stop: Arc<AtomicBool>,
    started: Instant,
    rx: Receiver<Result<Moved, jello_core::Error>>,
}

impl SwitchJob {
    /// Start moving `from` to Minecraft `to`. For [`How::Copy`], `copy` is the new profile
    /// (`ProfileStore::version_copy`). `bring` are the jars to bring along, `date` names a backup.
    pub fn start(paths: Paths, plan: &version_move::MovePlan, from: Profile, how: How, copy: Option<Profile>, bring: Vec<PathBuf>, date: String) -> SwitchJob {
        let (tx, rx) = channel();
        let done = Arc::new(AtomicU64::new(0));
        let stop = Arc::new(AtomicBool::new(false));
        let total = if how == How::Copy { plan.copy_bytes } else { plan.saves_bytes };
        let to = plan.to.clone();
        let (d, s, f, t, worlds) = (done.clone(), stop.clone(), from.clone(), to.clone(), plan.has_worlds());
        std::thread::spawn(move || {
            let mut progress = |n: u64| {
                d.store(n, Ordering::Relaxed);
                !s.load(Ordering::Relaxed)
            };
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
            let _ = tx.send(r);
        });
        SwitchJob { from, to, how, total, done, stop, started: Instant::now(), rx }
    }

    /// (bytes copied, bytes to copy).
    pub fn progress(&self) -> (u64, u64) {
        (self.done.load(Ordering::Relaxed).min(self.total), self.total)
    }

    /// Seconds to go at the speed so far, once that is known (two seconds in, something copied).
    pub fn seconds_left(&self) -> Option<f32> {
        let secs = self.started.elapsed().as_secs_f32();
        let (done, total) = self.progress();
        (secs >= 2.0 && done > 0).then(|| (total - done) as f32 * secs / done as f32)
    }

    /// "Stop": the copy stops after the file it is on and what it made is taken away again.
    pub fn stop(&self) {
        self.stop.store(true, Ordering::Relaxed);
    }

    pub fn stopping(&self) -> bool {
        self.stop.load(Ordering::Relaxed)
    }

    /// For `--demo`: a copy that stays at `done` of `total`, started 16 seconds ago, and never ends.
    pub fn sample(from: Profile, to: &str, how: How, done: u64, total: u64) -> SwitchJob {
        let (_tx, rx) = channel();
        let started = Instant::now() - std::time::Duration::from_secs(16);
        SwitchJob { from, to: to.into(), how, total, done: Arc::new(AtomicU64::new(done)), stop: Arc::default(), started, rx }
    }

    /// The result, once.
    pub fn poll(&self) -> Option<Result<Moved, jello_core::Error>> {
        self.rx.try_recv().ok()
    }
}

/// The add-ons `profile` has on that Minecraft `to`'s add-on list doesn't have yet, by name and sorted ("Baritone",
/// "Continuity"): its built-in switches that are on (`jello_core::BUILTIN_MODS`), and the add-ons without a switch in
/// its own version's list `from` (Baritone). Nothing while `to`'s list is unknown (not looked at yet, or offline).
pub fn not_out_yet(profile: &Profile, from: Option<&AddonList>, to: Option<&AddonList>) -> Vec<String> {
    let Some(to) = to else { return Vec::new() };
    let ships = |key: &str| to.mods.iter().any(|a| a.switch.as_deref() == Some(key));
    let mut names: Vec<String> = BUILTIN_MODS.iter().filter(|b| profile.builtin_enabled(b.key) && !ships(b.key)).map(|b| b.name.to_string()).collect();
    let always = from.into_iter().flat_map(|l| &l.mods).filter(|a| a.switch.is_none());
    names.extend(always.filter(|a| !to.mods.iter().any(|b| b.id == a.id)).map(|a| a.title.clone()));
    names.sort_by_key(|n| n.to_lowercase());
    names.dedup();
    names
}

/// One built-in switch's add-on is missing from the list of the profile's version (`list` known): the Mods row says
/// "Not out for 26.4.1 yet" in place of its switch (board V6).
pub fn switch_not_out(key: &str, list: Option<&AddonList>) -> bool {
    list.is_some_and(|l| !l.mods.iter().any(|a| a.switch.as_deref() == Some(key)))
}

/// Sample add-on lists for `--demo`: every built-in switch and Baritone on 26.3; 26.4.1 without Baritone, Continuity
/// and ViaFabric (with its ViaVersion and ViaBackwards), as on boards V2 and V6.
pub fn sample_lists() -> Vec<crate::updater::ClientRelease> {
    let addon = |id: &str, title: &str, switch: Option<&str>| crate::updater::Addon {
        id: id.into(),
        title: title.into(),
        version: "1.0.0".into(),
        file: format!("{id}-1.0.0.jar"),
        url: format!("https://cdn.modrinth.com/data/sample/{id}-1.0.0.jar"),
        sha256: String::new(),
        size: 1 << 20,
        license: None,
        page: None,
        switch: switch.map(String::from),
        description: None,
    };
    let not_on_26_4 = ["continuity", "viafabric", "viaversion", "viabackwards", "baritone"];
    jello_core::MINECRAFT_VERSIONS
        .iter()
        .map(|mc| {
            let mut mods: Vec<_> = BUILTIN_MODS.iter().map(|b| addon(b.key, b.name, Some(b.key))).collect();
            mods.push(addon("viaversion", "ViaVersion", Some("viafabric")));
            mods.push(addon("viabackwards", "ViaBackwards", Some("viafabric")));
            mods.push(addon("baritone", "Baritone", None));
            if *mc != "26.3" {
                mods.retain(|a| !not_on_26_4.contains(&a.id.as_str()));
            }
            let mut r = crate::updater::FakeSource::client_release();
            r.manifest.minecraft = mc.to_string();
            // Seed Cracker, a Jello plugin, is out for 26.4.1 only (board P1)
            let plugins = if *mc == "26.3" {
                Vec::new()
            } else {
                let mut p = addon("jello-seedcracker", "Seed Cracker", None);
                p.description = Some("Finds the server's world seed as you explore".into());
                vec![p]
            };
            r.addons = Some(AddonList { schema: "jello-addons/1".into(), minecraft: mc.to_string(), mods, libraries: Vec::new(), plugins });
            r
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use jello_core::{ProfileStore, Sharing};
    use std::time::Duration;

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

    #[test]
    fn stop_takes_the_half_made_copy_away_and_changes_nothing() {
        let root = std::env::temp_dir().join(format!("jello-switch-stop-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&root);
        let paths = Paths::new(root.join("Jello"));
        let mut store = ProfileStore::open(&paths).unwrap();
        store.update("default", |p| p.version = "26.3".into()).unwrap();
        let p = store.get("default").unwrap().clone();
        let region = paths.profile_dir("default").join("saves/Home/region");
        std::fs::create_dir_all(&region).unwrap();
        for i in 0..300 {
            std::fs::write(region.join(format!("r.{i}.0.mca")), [7u8; 4096]).unwrap();
        }
        let plan = version_move::plan(&paths, &p, "26.4.1", &|_| false);
        let copy = store.version_copy("default", "26.4.1").unwrap();
        let job = SwitchJob::start(paths.clone(), &plan, p.clone(), How::Copy, Some(copy.clone()), Vec::new(), "2026-12-17".into());
        job.stop();
        assert!(job.stopping());
        let t = Instant::now();
        let r = loop {
            if let Some(r) = job.poll() {
                break r;
            }
            assert!(t.elapsed() < Duration::from_secs(20), "the stop never came");
            std::thread::sleep(Duration::from_millis(5));
        };
        assert!(matches!(r, Err(jello_core::Error::Stopped)), "{r:?}");
        assert!(!paths.profile_dir(&copy.id).exists(), "the half-made copy is gone");
        assert_eq!(std::fs::read_dir(&region).unwrap().count(), 300, "the original is only read");
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn the_sheet_and_mods_name_the_add_ons_not_out_for_a_version_yet() {
        let lists = sample_lists();
        let of = |mc: &str| lists.iter().find(|r| r.manifest.minecraft == mc).and_then(|r| r.addons.as_ref());
        let mut p = Profile { version: "26.3".into(), ..Profile::default() };
        // Continuity is on by default; ViaFabric only once the player turns it on; Baritone has no switch
        assert_eq!(not_out_yet(&p, of("26.3"), of("26.4.1")), ["Baritone", "Continuity"]);
        p.builtin_mods.insert("viafabric".into(), true);
        p.builtin_mods.insert("continuity".into(), false);
        assert_eq!(not_out_yet(&p, of("26.3"), of("26.4.1")), ["Baritone", "ViaFabric"]);
        // nothing is said while the new version's list is unknown, nor going back to a version that has it all
        assert!(not_out_yet(&p, of("26.3"), None).is_empty());
        assert!(not_out_yet(&p, of("26.4.1"), of("26.3")).is_empty());
        // the Mods rows: only a switch missing from a list that is known
        assert!(switch_not_out("continuity", of("26.4.1")));
        assert!(!switch_not_out("sodium", of("26.4.1")));
        assert!(!switch_not_out("continuity", of("26.3")));
        assert!(!switch_not_out("continuity", None));
    }
}
