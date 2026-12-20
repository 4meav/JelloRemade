mod common;

use jello_core::version_move::{self, backup_saves, bring_mods, copy_profile};
use jello_core::*;

fn world(paths: &Paths, id: &str, name: &str, bytes: &[u8]) {
    let w = paths.profile_dir(id).join("saves").join(name);
    std::fs::create_dir_all(w.join("region")).unwrap();
    std::fs::write(w.join("level.dat"), bytes).unwrap();
    std::fs::write(w.join("region").join("r.0.0.mca"), bytes).unwrap();
}

#[test]
fn profiles_saved_without_a_version_stay_on_26_3_and_new_ones_start_on_26_4_1() {
    let (_t, paths) = common::temp_paths();
    paths.ensure_layout().unwrap();
    let file = serde_json::json!({
        "selected": "old",
        "profiles": [
            { "id": "old", "name": "Old" },
            { "id": "kept", "name": "Kept", "version": "26.3" },
            { "id": "blank", "name": "Blank", "version": "  " },
            { "id": "odd", "name": "Odd", "version": 7 }
        ]
    });
    std::fs::write(paths.profiles_file(), file.to_string()).unwrap();
    let mut store = ProfileStore::open(&paths).unwrap();
    for id in ["old", "kept", "blank", "odd"] {
        assert_eq!(store.get(id).unwrap().version, "26.3", "{id}");
    }
    // and nothing moved: their mods are where they were
    assert_eq!(paths.mods_dir_for(store.get("old").unwrap()), paths.shared_mods_dir());
    let new = store.create("Fresh").unwrap().clone();
    assert_eq!(new.version, "26.4.1");
    assert!(paths.mods_dir_for(&new).is_dir(), "a new profile's mods folder is made with it");
    let again = ProfileStore::open(&paths).unwrap();
    assert_eq!(again.get("old").unwrap().version, "26.3");
    assert_eq!(again.get("fresh").unwrap().version, "26.4.1");
}

#[test]
fn a_version_copy_takes_the_worlds_and_leaves_the_original_alone() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.update("default", |p| {
        p.version = "26.3".into();
        p.mods = Sharing::Own;
        p.client = Client::JelloLegit;
    })
    .unwrap();
    store.set_builtin_mod("default", "sodium", false).unwrap();
    let game = paths.profile_dir("default");
    world(&paths, "default", "Survival", b"survival");
    world(&paths, "default", "Creative", b"creative!");
    std::fs::write(game.join("options.txt"), "key_key.jump:key.keyboard.space").unwrap();
    std::fs::create_dir_all(game.join(jello_core::OLD_JELLO_DIR)).unwrap();
    std::fs::write(game.join(jello_core::OLD_JELLO_DIR).join("config.json"), "mine").unwrap();
    common::write_jar(&game.join("mods").join("mine.jar"), None);
    std::fs::create_dir_all(game.join("logs")).unwrap();
    std::fs::write(game.join("logs").join("latest.log"), "old run").unwrap();
    std::fs::write(game.join("screenshots").join("a.png"), "png").unwrap();
    std::fs::create_dir_all(game.join(".fabric").join("processedMods")).unwrap();
    std::fs::write(game.join(".fabric").join("processedMods").join("x.jar"), "remapped for 26.3").unwrap();

    let before = std::fs::read(game.join("saves/Survival/level.dat")).unwrap();
    let original = store.get("default").unwrap().clone();
    let plan = version_move::plan(&paths, &original, "26.4.1", &|_| false);
    assert_eq!(plan.worlds, ["Creative", "Survival"]);
    assert!(plan.has_worlds());
    assert_eq!(plan.saves_bytes, 2 * (8 + 9));
    let copy = store.version_copy("default", "26.4.1").unwrap();
    assert_eq!((copy.name.as_str(), copy.version.as_str()), ("Default 26.4.1", "26.4.1"));
    assert_eq!(copy.client, Client::JelloLegit);
    assert!(!copy.builtin_enabled("sodium"));
    assert!(store.get(&copy.id).is_none(), "not in the list until its files are there");
    let mut seen = Vec::new();
    let copied = copy_profile(&paths, &original, &copy, &mut |b| {
        seen.push(b);
        true
    }).unwrap();
    assert_eq!(copied, plan.copy_bytes);
    assert_eq!(seen.last().copied(), Some(copied));
    store.insert_after("default", copy.clone()).unwrap();

    let to = paths.profile_dir(&copy.id);
    assert_eq!(std::fs::read(to.join("saves/Survival/level.dat")).unwrap(), before);
    assert!(to.join("saves/Creative/region/r.0.0.mca").is_file());
    assert_eq!(std::fs::read_to_string(to.join("options.txt")).unwrap(), "key_key.jump:key.keyboard.space");
    assert_eq!(std::fs::read_to_string(to.join("jello/config.json")).unwrap(), "mine");
    assert!(!to.join(jello_core::OLD_JELLO_DIR).exists(), "Jello's folder has its new name in the copy");
    for left in ["mods", "logs", ".fabric", "screenshots/a.png"] {
        assert!(!to.join(left).exists(), "{left} stays behind");
    }
    assert!(paths.mods_dir_for(store.get(&copy.id).unwrap()).ends_with("mods-26.4"));
    // the original is exactly as it was
    let orig = store.get("default").unwrap();
    assert_eq!(orig.version, "26.3");
    assert_eq!(std::fs::read(game.join("saves/Survival/level.dat")).unwrap(), before);
    assert!(game.join("mods/mine.jar").is_file());
    assert_eq!(std::fs::read_to_string(game.join(jello_core::OLD_JELLO_DIR).join("config.json")).unwrap(), "mine");
    assert!(!game.join("jello").exists());
    let ids: Vec<_> = store.list().iter().map(|p| p.id.as_str()).collect();
    assert_eq!(ids, ["default", copy.id.as_str()]);
    // a second copy gets a name of its own
    assert_eq!(store.version_copy("default", "26.4.1").unwrap().name, "Default 26.4.1 2");
    assert!(store.insert_after("default", copy).is_err(), "the same id twice");
}

/// The client of 26.3 only knows the old name; newer ones use the new one.
#[test]
fn a_start_moves_jellos_folder_only_off_26_3() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    let new = store.create("New").unwrap().id.clone();
    store.update("default", |p| p.version = "26.3".into()).unwrap();
    let files = |id: &str| {
        let game = paths.profile_dir(id);
        (game.join(jello_core::OLD_JELLO_DIR).join("config.json"), game.join("jello").join("config.json"))
    };
    for id in ["default", new.as_str()] {
        std::fs::create_dir_all(files(id).0.parent().unwrap()).unwrap();
        std::fs::write(files(id).0, id).unwrap();
    }

    let mut store = ProfileStore::open(&paths).unwrap();
    let (old, now) = files("default");
    assert_eq!(std::fs::read_to_string(&old).unwrap(), "default");
    assert!(!now.exists());
    assert_eq!(paths.jello_dir_for(store.get("default").unwrap()), old.parent().unwrap());
    assert!(!files(&new).0.exists());
    assert_eq!(std::fs::read_to_string(files(&new).1).unwrap(), new);

    // switching the profile takes the folder along, there and back
    store.update("default", |p| p.version = "26.4.1".into()).unwrap();
    assert_eq!(std::fs::read_to_string(&now).unwrap(), "default");
    assert!(!old.exists());
    store.update("default", |p| p.version = "26.3".into()).unwrap();
    assert_eq!(std::fs::read_to_string(&old).unwrap(), "default");
    assert!(!now.exists());
}

#[test]
fn a_failed_copy_takes_its_half_copy_away() {
    let (_t, paths) = common::temp_paths();
    let store = ProfileStore::open(&paths).unwrap();
    let original = store.get("default").unwrap().clone();
    let copy = store.version_copy("default", "26.4.1").unwrap();
    // the place is taken already: nothing is written over
    std::fs::create_dir_all(paths.profile_dir(&copy.id)).unwrap();
    std::fs::write(paths.profile_dir(&copy.id).join("keep.txt"), "x").unwrap();
    assert!(copy_profile(&paths, &original, &copy, &mut |_| true).is_err());
    assert!(paths.profile_dir(&copy.id).join("keep.txt").is_file() || !paths.profile_dir(&copy.id).exists());
}

#[test]
fn long_names_still_fit_with_the_version() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.rename("default", "A very long profile name for PvP").unwrap();
    let c = store.version_copy("default", "26.4.1").unwrap();
    assert!(c.name.chars().count() <= 32, "{}", c.name);
    assert!(c.name.ends_with(" 26.4.1"), "{}", c.name);
}

#[test]
fn a_backup_copies_the_worlds_before_a_switch() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.update("default", |p| p.version = "26.3".into()).unwrap();
    world(&paths, "default", "Survival", b"blocks");
    let p = store.get("default").unwrap().clone();
    let first = backup_saves(&paths, &p, "2026-12-18", &mut |_| true).unwrap();
    assert_eq!(first, paths.profile_dir("default").join("backups").join("saves-26.3-2026-12-18"));
    assert_eq!(std::fs::read(first.join("Survival/level.dat")).unwrap(), b"blocks");
    let second = backup_saves(&paths, &p, "2026-12-18", &mut |_| true).unwrap();
    assert!(second.ends_with("saves-26.3-2026-12-18-2"));
    store.update("default", |p| p.version = "26.4.1".into()).unwrap();
    // the worlds stay where they are, and backups are not worlds
    assert_eq!(jello_core::versions::worlds(&paths.profile_dir("default")), ["Survival"]);
    // a copy of this profile later leaves the backups behind
    assert!(version_move::skipped_in_copy("backups"));
}

#[test]
fn only_your_mods_that_say_they_work_come_along() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    let p = store.update("default", |p| p.version = "26.3".into()).unwrap().clone();
    let old = paths.mods_dir_for(&p);
    let json = |id: &str, mc: &str| format!(r#"{{"schemaVersion":1,"id":"{id}","name":"{id}","version":"1","depends":{{"minecraft":{mc}}}}}"#);
    common::write_jar(&old.join("zoom.jar"), Some(&json("zoom", r#"">=26.3""#)));
    common::write_jar(&old.join("minimap.jar"), Some(&json("minimap", r#""~26.3""#)));
    common::write_jar(&old.join("lib.jar"), Some(r#"{"schemaVersion":1,"id":"lib","version":"1"}"#));
    common::write_jar(&old.join("off.jar.disabled"), Some(&json("off", r#"["26.3","26.4.x"]"#)));
    common::write_jar(&old.join("jello.jar"), Some(&json("sigma", r#""~26.3""#)));
    let plan = version_move::plan(&paths, &p, "26.4.1", &|m| m.file_name == "jello.jar");
    let mut along: Vec<String> = plan.mods_along.iter().map(|p| p.file_name().unwrap().to_string_lossy().into_owned()).collect();
    along.sort();
    assert_eq!(along, ["lib.jar", "off.jar.disabled", "zoom.jar"]);
    assert_eq!(plan.mods_not_for, ["minimap"]);
    assert!(!plan.has_worlds());

    let new_dir = paths.mods_dir_of(&p.id, p.mods, "26.4.1");
    common::write_jar(&new_dir.join("zoom.jar"), None);
    assert_eq!(bring_mods(&plan.mods_along, &new_dir).unwrap(), 2, "a jar already there stays as it is");
    assert!(new_dir.join("off.jar.disabled").is_file() && new_dir.join("lib.jar").is_file());
    // the old folder keeps everything
    assert!(old.join("zoom.jar").is_file() && old.join("minimap.jar").is_file());
    // the same release line shares one folder: nothing to bring
    let p264 = store.update("default", |p| p.version = "26.4".into()).unwrap().clone();
    assert!(version_move::plan(&paths, &p264, "26.4.1", &|_| false).mods_along.is_empty());
}

#[test]
fn storage_lists_world_backups_newest_first_and_trashes_only_backups() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.update("default", |p| p.version = "26.3".into()).unwrap();
    let other = store.create("Hardcore").unwrap().clone();
    world(&paths, "default", "Pinegrove", b"blocks");
    world(&paths, "default", "Skyblock", b"more blocks");
    let p = store.get("default").unwrap().clone();
    backup_saves(&paths, &p, "2026-12-02", &mut |_| true).unwrap();
    backup_saves(&paths, &p, "2026-12-02", &mut |_| true).unwrap();
    world(&paths, &other.id, "Hard", b"x");
    let mut o = other.clone();
    o.version = "26.4.1".into();
    backup_saves(&paths, &o, "2026-12-17", &mut |_| true).unwrap();
    // not backups: a stray file, a folder with another name, a name without a date
    let b = paths.profile_dir("default").join("backups");
    std::fs::write(b.join("notes.txt"), "x").unwrap();
    std::fs::create_dir_all(b.join("screenshots-old")).unwrap();
    std::fs::create_dir_all(b.join("saves-26.3")).unwrap();

    let all = version_move::world_backups(&paths, store.list());
    let seen: Vec<_> = all.iter().map(|b| (b.profile_id.as_str(), b.version.as_str(), b.date.as_str(), b.worlds)).collect();
    assert_eq!(seen, [(other.id.as_str(), "26.4.1", "2026-12-17", 1), ("default", "26.3", "2026-12-02", 2), ("default", "26.3", "2026-12-02", 2)]);
    assert!(all[1].dir.ends_with("saves-26.3-2026-12-02") && all[2].dir.ends_with("saves-26.3-2026-12-02-2"));
    assert_eq!(all[1].bytes, 2 * (6 + 11));

    // Delete hands the backup to the system's bin, worlds and all (here a stand-in that keeps it in a folder)
    let gone = all[1].clone();
    let bin = paths.root().join("bin");
    let to = bin.join("saves-26.3-2026-12-02");
    version_move::remove_backup(&paths, &gone, |dir| {
        std::fs::create_dir_all(&bin)?;
        std::fs::rename(dir, &to)
    })
    .unwrap();
    assert!(!gone.dir.exists());
    assert_eq!(std::fs::read(to.join("Pinegrove/level.dat")).unwrap(), b"blocks");
    // nothing goes to Jello's own Trash
    assert!(!paths.trash_dir().join("backups").exists());
    // the bin's own failure comes back as it is, and the backup stays
    let kept = version_move::remove_backup(&paths, &all[2], |_| Err(std::io::ErrorKind::Interrupted.into()));
    assert!(matches!(kept, Err(jello_core::Error::Io { ref source, .. }) if source.kind() == std::io::ErrorKind::Interrupted));
    assert!(all[2].dir.is_dir());
    assert_eq!(version_move::world_backups(&paths, store.list()).len(), 2);
    // the profile's own worlds are untouched
    assert_eq!(jello_core::versions::worlds(&paths.profile_dir("default")), ["Pinegrove", "Skyblock"]);

    // anything else is refused, even when it looks like one, and never reaches the bin
    let never = |_: &std::path::Path| -> std::io::Result<()> { panic!("not a backup") };
    let saves = WorldBackup { dir: paths.profile_dir("default").join("saves"), ..all[2].clone() };
    assert!(version_move::remove_backup(&paths, &saves, never).is_err());
    let elsewhere = WorldBackup { profile_id: other.id.clone(), ..all[2].clone() };
    assert!(version_move::remove_backup(&paths, &elsewhere, never).is_err());
    assert!(paths.profile_dir("default").join("saves/Pinegrove/level.dat").is_file());
    assert!(all[2].dir.is_dir());
}

#[test]
fn backup_names_with_dashes_in_the_version_still_read() {
    let (_t, paths) = common::temp_paths();
    let store = ProfileStore::open(&paths).unwrap();
    let b = paths.profile_dir("default").join("backups");
    for n in ["saves-26.4-pre1-2026-11-30", "saves-26.4-pre1-2026-11-30-12", "saves--2026-11-30", "saves-26.3-2026-1-30"] {
        std::fs::create_dir_all(b.join(n)).unwrap();
    }
    let all = version_move::world_backups(&paths, store.list());
    let seen: Vec<_> = all.iter().map(|b| (b.version.as_str(), b.date.as_str())).collect();
    assert_eq!(seen, [("26.4-pre1", "2026-11-30"), ("26.4-pre1", "2026-11-30")]);
}

#[test]
fn a_stopped_copy_or_backup_leaves_nothing_behind() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.update("default", |p| p.version = "26.3".into()).unwrap();
    world(&paths, "default", "Home", b"home");
    world(&paths, "default", "Island", b"island");
    let p = store.get("default").unwrap().clone();
    let copy = store.version_copy("default", "26.4.1").unwrap();
    // Stop after the first file
    let mut files = 0;
    let r = copy_profile(&paths, &p, &copy, &mut |_| {
        files += 1;
        files < 2
    });
    assert!(matches!(r, Err(Error::Stopped)), "{r:?}");
    assert!(!paths.profile_dir(&copy.id).exists(), "the half-made copy is gone");
    assert!(store.get(&copy.id).is_none());
    let mut files = 0;
    let r = backup_saves(&paths, &p, "2026-12-17", &mut |_| {
        files += 1;
        files < 2
    });
    assert!(matches!(r, Err(Error::Stopped)), "{r:?}");
    assert!(version_move::world_backups(&paths, store.list()).is_empty(), "no half-made backup");
    // the original was only read
    assert_eq!(std::fs::read(paths.profile_dir("default").join("saves/Island/level.dat")).unwrap(), b"island");
    assert_eq!(store.get("default").unwrap().version, "26.3");
}
