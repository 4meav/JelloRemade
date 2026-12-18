mod common;

use std::time::{Duration, SystemTime};

use jello_core::*;

fn set_mtime(path: &std::path::Path, secs_ago: u64) {
    let f = std::fs::OpenOptions::new().write(true).open(path).unwrap();
    f.set_modified(SystemTime::now() - Duration::from_secs(secs_ago)).unwrap();
}

#[test]
fn screenshots_scan_newest_first_across_profiles() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.create("PvP").unwrap();
    let d = paths.profile_screenshots_dir("default");
    let p = paths.profile_screenshots_dir("pvp");
    common::write_png(&d.join("2026-12-13_21.42.10.png"), 1920, 1080);
    common::write_png(&p.join("2026-12-13_22.00.00.png"), 800, 600);
    common::write_png(&d.join("2026-12-12_10.00.00.PNG"), 64, 64);
    std::fs::write(d.join("notes.txt"), "x").unwrap();
    std::fs::write(d.join("photo.jpg"), b"jpegish").unwrap();
    std::fs::create_dir_all(d.join("folder.png")).unwrap();
    set_mtime(&d.join("2026-12-13_21.42.10.png"), 3600);
    set_mtime(&p.join("2026-12-13_22.00.00.png"), 60);
    set_mtime(&d.join("2026-12-12_10.00.00.PNG"), 90_000);
    set_mtime(&d.join("photo.jpg"), 200_000);

    let shots = ScreenshotIndex::scan(&paths, store.list());
    let names: Vec<_> = shots.iter().map(|s| s.file_name.as_str()).collect();
    assert_eq!(names, ["2026-12-13_22.00.00.png", "2026-12-13_21.42.10.png", "2026-12-12_10.00.00.PNG", "photo.jpg"]);
    assert_eq!(shots[0].profile_id, "pvp");
    assert_eq!(shots[0].profile_name, "PvP");
    assert_eq!((shots[0].width, shots[0].height), (Some(800), Some(600)));
    assert_eq!((shots[1].width, shots[1].height), (Some(1920), Some(1080)));
    assert_eq!(shots[1].profile_id, "default");
    assert!(shots[1].size_bytes > 0);
    assert_eq!(shots[3].width, None); // jpg: no size read
    assert!(shots[0].modified_secs > shots[1].modified_secs);
}

#[test]
fn screenshots_missing_folder_is_empty_and_delete_goes_to_trash() {
    let (_t, paths) = common::temp_paths();
    let store = ProfileStore::open(&paths).unwrap();
    let ghost = Profile { id: "ghost".into(), name: "Ghost".into(), ..Profile::default() };
    assert!(ScreenshotIndex::scan_profile(&paths, &ghost).is_empty());

    let d = paths.profile_screenshots_dir("default");
    common::write_png(&d.join("a.png"), 10, 10);
    common::write_png(&d.join("b.png"), 10, 10);
    let shots = ScreenshotIndex::scan(&paths, store.list());
    let victim = shots.iter().find(|s| s.file_name == "a.png").unwrap().clone();
    let dest = ScreenshotIndex::delete(&paths, &victim).unwrap();
    assert!(dest.is_file());
    assert!(dest.starts_with(paths.trash_dir().join("screenshots")));
    assert!(!victim.path.exists());
    assert_eq!(ScreenshotIndex::scan(&paths, store.list()).len(), 1);
    assert!(ScreenshotIndex::delete(&paths, &victim).is_err()); // already gone

    // Not allowed to trash arbitrary files.
    let outside = paths.root().join("settings.json");
    std::fs::write(&outside, "{}").unwrap();
    let mut fake = shots[0].clone();
    fake.path = outside.clone();
    assert!(ScreenshotIndex::delete(&paths, &fake).is_err());
    assert!(outside.exists());
}

#[test]
fn builtin_mod_list_is_fixed_and_matches_the_mock() {
    let names: Vec<_> = BUILTIN_MODS.iter().map(|m| m.name).collect();
    assert_eq!(names, ["Sodium", "Lithium", "FerriteCore", "ImmediatelyFast", "Continuity", "Entity Texture Features", "Nuit", "ViaFabricPlus", "ViaFabric"]);
    let on: Vec<_> = BUILTIN_MODS.iter().map(|m| m.default_on).collect();
    assert_eq!(on, [true, true, true, true, true, false, true, false, false]);
    assert_eq!(BUILTIN_MODS[0].description, "Draws the world much faster");
    let mut keys: Vec<_> = BUILTIN_MODS.iter().map(|m| m.key).collect();
    keys.sort();
    keys.dedup();
    assert_eq!(keys.len(), 9);
}

#[test]
fn mod_list_reads_fabric_mod_json_and_toggles_by_renaming() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.create("PvP").unwrap();
    let profile = store.update("pvp", |p| p.mods = Sharing::Own).unwrap().clone();
    let dir = paths.mods_dir_for(&profile);
    common::write_jar(&dir.join("zeta-1.0.jar"), Some(r#"{"schemaVersion":1,"id":"zeta","name":"Zeta Mod","version":"1.0.3","extra":[1]}"#));
    common::write_jar(&dir.join("alpha.jar.disabled"), Some(r#"{"id":"alpha","version":"2.0"}"#));
    common::write_jar(&dir.join("noinfo.jar"), None);
    common::write_jar(&dir.join("badjson.jar"), Some("{ nope"));
    std::fs::write(dir.join("broken.jar"), b"not a zip").unwrap();
    std::fs::write(dir.join("readme.txt"), "x").unwrap();
    std::fs::create_dir_all(dir.join("dir.jar")).unwrap();

    let list = ModList::load(&paths, &profile).unwrap();
    assert_eq!(list.builtin.len(), 9);
    assert!(list.builtin.iter().all(|m| m.enabled == m.info.default_on));
    let rows: Vec<_> = list.user.iter().map(|m| (m.name.as_str(), m.id.as_deref(), m.version.as_deref(), m.enabled)).collect();
    assert_eq!(
        rows,
        [
            ("alpha", Some("alpha"), Some("2.0"), false), // name falls back to id
            ("badjson", None, None, true),
            ("broken", None, None, true),
            ("noinfo", None, None, true),
            ("Zeta Mod", Some("zeta"), Some("1.0.3"), true),
        ]
    );
    assert_eq!(list.user[4].file_name, "zeta-1.0.jar");
    assert!(list.user[4].size_bytes > 0);

    ModList::set_user_enabled(&paths, &profile, "zeta-1.0.jar", false).unwrap();
    assert!(dir.join("zeta-1.0.jar.disabled").is_file() && !dir.join("zeta-1.0.jar").exists());
    ModList::set_user_enabled(&paths, &profile, "alpha.jar.disabled", true).unwrap();
    assert!(dir.join("alpha.jar").is_file());
    ModList::set_user_enabled(&paths, &profile, "alpha.jar", true).unwrap(); // already on: no-op
    let again = ModList::load(&paths, &profile).unwrap();
    let zeta = again.user.iter().find(|m| m.id.as_deref() == Some("zeta")).unwrap();
    assert!(!zeta.enabled);
    assert_eq!(zeta.name, "Zeta Mod"); // still readable while disabled
    assert!(ModList::set_user_enabled(&paths, &profile, "missing.jar", false).is_err());
    assert!(ModList::set_user_enabled(&paths, &profile, "../settings.json", false).is_err());
}

#[test]
fn shared_mods_come_from_the_shared_folder() {
    let (_t, paths) = common::temp_paths();
    let store = ProfileStore::open(&paths).unwrap();
    let p = store.selected().clone();
    assert_eq!(p.mods, Sharing::Shared);
    common::write_jar(&paths.mods_dir_for(&p).join("shared.jar"), Some(r#"{"id":"shared","name":"S","version":"1"}"#));
    common::write_jar(&paths.mods_dir_of("default", Sharing::Own, &p.version).join("own.jar"), None);
    // another Minecraft version's shared folder is not this profile's
    common::write_jar(&paths.mods_dir_of("default", Sharing::Shared, "26.3").join("old.jar"), None);
    let list = ModList::load(&paths, &p).unwrap();
    assert_eq!(list.user.len(), 1);
    assert_eq!(list.user[0].id.as_deref(), Some("shared"));
}

#[test]
fn add_user_mod_copies_valid_jars_only() {
    let (t, paths) = common::temp_paths();
    let store = ProfileStore::open(&paths).unwrap();
    let p = store.selected().clone();
    let src = t.path().join("dl");
    common::write_jar(&src.join("cool.jar"), Some(r#"{"id":"cool","version":"1"}"#));
    std::fs::write(src.join("bad.jar"), "nope").unwrap();
    std::fs::write(src.join("x.zip"), "nope").unwrap();
    let dest = ModList::add_user_mod(&paths, &p, &src.join("cool.jar")).unwrap();
    assert!(dest.is_file());
    assert!(ModList::add_user_mod(&paths, &p, &src.join("cool.jar")).is_err()); // no overwrite
    assert!(ModList::add_user_mod(&paths, &p, &src.join("bad.jar")).is_err());
    assert!(ModList::add_user_mod(&paths, &p, &src.join("x.zip")).is_err());
    assert_eq!(ModList::load(&paths, &p).unwrap().user.len(), 1);
}

#[test]
fn jar_icon_is_the_one_fabric_mod_json_names() {
    let (_t, paths) = common::temp_paths();
    let dir = paths.root().join("jars");
    let small = common::png_bytes(16, 16);
    let big = common::png_bytes(64, 64);
    common::write_jar_with(&dir.join("a.jar"), r#"{"id":"a","icon":"assets/a/icon.png"}"#, &[("assets/a/icon.png", &big)]);
    assert_eq!(jar_icon(&dir.join("a.jar")), Some(big.clone()));
    // sizes to paths: the largest
    common::write_jar_with(&dir.join("b.jar"), r#"{"id":"b","icon":{"16":"s.png","64":"/b.png"}}"#, &[("s.png", &small), ("b.png", &big)]);
    assert_eq!(jar_icon(&dir.join("b.jar")), Some(big));
    // none named, missing, or not a PNG
    common::write_jar_with(&dir.join("c.jar"), r#"{"id":"c"}"#, &[("icon.png", &small)]);
    common::write_jar_with(&dir.join("d.jar"), r#"{"id":"d","icon":"gone.png"}"#, &[]);
    common::write_jar_with(&dir.join("e.jar"), r#"{"id":"e","icon":"icon.png"}"#, &[("icon.png", b"GIF89a")]);
    // a raw line break inside a string, as Entity Texture Features ships it
    common::write_jar_with(&dir.join("f.jar"), "{\"id\":\"f\",\"description\":\"two\n\tlines \\\"quoted\\\"\",\"icon\":\"i.png\"}", &[("i.png", &small)]);
    assert_eq!(jar_icon(&dir.join("f.jar")), Some(small.clone()));
    for j in ["c.jar", "d.jar", "e.jar", "missing.jar"] {
        assert_eq!(jar_icon(&dir.join(j)), None, "{j}");
    }
}
