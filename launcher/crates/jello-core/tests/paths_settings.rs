mod common;

use std::ffi::OsString;

use jello_core::*;

#[test]
fn folder_layout_is_under_the_root() {
    let p = Paths::new("X:/home");
    assert_eq!(p.settings_file(), std::path::Path::new("X:/home").join("settings.json"));
    assert_eq!(p.profile_dir("a"), std::path::Path::new("X:/home").join("profiles").join("a"));
    assert_eq!(p.profile_logs_dir("a"), std::path::Path::new("X:/home").join("logs").join("a"));
}

#[test]
fn game_folder_setting_moves_profiles_only() {
    let (_t, paths) = common::temp_paths();
    let mut s = Settings::default();
    s.general.game_folder = Some("Z:/games".into());
    let p = s.apply_to(&paths);
    assert_eq!(p.profile_dir("a"), std::path::Path::new("Z:/games").join("a"));
    assert_eq!(p.settings_file(), paths.settings_file());
}

#[test]
fn ensure_layout_creates_folders() {
    let (_t, paths) = common::temp_paths();
    paths.ensure_layout().unwrap();
    for d in [paths.game_dir(), paths.profiles_dir(), paths.logs_dir(), paths.skins_dir(), paths.shared_mods_dir(), paths.shared_packs_dir()] {
        assert!(d.is_dir(), "{d:?}");
    }
}

#[test]
fn mods_folder_follows_sharing() {
    let (_t, paths) = common::temp_paths();
    let mut p = Profile { id: "pvp".into(), name: "PvP".into(), version: "26.3".into(), ..Profile::default() };
    assert_eq!(paths.mods_dir_for(&p), paths.shared_mods_dir());
    assert_eq!(paths.packs_dir_for(&p), paths.shared_packs_dir());
    p.mods = Sharing::Own;
    p.packs = Sharing::Own;
    assert_eq!(paths.mods_dir_for(&p), paths.profile_dir("pvp").join("mods"));
    assert_eq!(paths.packs_dir_for(&p), paths.profile_dir("pvp").join("resourcepacks"));
}

#[test]
fn each_minecraft_version_has_its_own_mods_folder() {
    let (_t, paths) = common::temp_paths();
    let mut p = Profile { id: "pvp".into(), name: "PvP".into(), version: "26.4.1".into(), ..Profile::default() };
    // 26.3 keeps shared/mods, so nothing moves when the launcher updates
    let shared = paths.shared_mods_dir().parent().unwrap().to_path_buf();
    assert_eq!(paths.mods_dir_for(&p), shared.join("mods-26.4"));
    p.version = "26.4".into();
    assert_eq!(paths.mods_dir_for(&p), shared.join("mods-26.4"));
    p.mods = Sharing::Own;
    assert_eq!(paths.mods_dir_for(&p), paths.profile_dir("pvp").join("mods-26.4"));
    p.version = "26.3".into();
    assert_eq!(paths.mods_dir_for(&p), paths.profile_dir("pvp").join("mods"));
    // packs are not per version
    assert_eq!(paths.packs_dir_for(&p), paths.shared_packs_dir());
    p.version = "26.4.1".into();
    assert_eq!(paths.packs_dir_for(&p), paths.shared_packs_dir());
    // a new profile starts on the newest version
    assert_eq!(Profile::default().version, jello_core::DEFAULT_VERSION);
    assert_eq!(jello_core::DEFAULT_VERSION, "26.4.1");
}

#[test]
fn settings_defaults_match_the_mock() {
    let s = Settings::default();
    assert_eq!(s.general.while_playing, WhilePlaying::Hide);
    assert_eq!(s.general.glass, Glass::Clear);
    assert_eq!(s.general.motion, Motion::Full);
    assert!(!s.general.start_with_computer);
    assert_eq!(s.general.language, "");
    assert_eq!(s.general.game_folder, None);
    assert_eq!(s.game.memory_mb, 6144);
    assert_eq!(s.game.window_mode, WindowMode::Window);
    assert_eq!((s.game.window_width, s.game.window_height), (1280, 720));
    assert!(!s.game.open_logs_on_start);
    assert_eq!(s.java.custom_path, None);
    assert_eq!(s.java.args, "");
    assert_eq!(s.updates.channel, UpdateChannel::Stable);
    assert!(s.updates.auto_update);
}

#[test]
fn settings_round_trip_and_leave_no_temp_file() {
    let (_t, paths) = common::temp_paths();
    let mut s = Settings::default();
    s.general.while_playing = WhilePlaying::StayOpen;
    s.general.glass = Glass::Tinted;
    s.game.memory_mb = 8192;
    s.game.window_mode = WindowMode::FullScreen;
    s.java.args = " -XX:+UseZGC ".into();
    s.updates.channel = UpdateChannel::Beta;
    s.save(&paths).unwrap();
    let loaded = Settings::load(&paths);
    assert_eq!(loaded.general.while_playing, WhilePlaying::StayOpen);
    assert_eq!(loaded.general.glass, Glass::Tinted);
    assert_eq!(loaded.game.memory_mb, 8192);
    assert_eq!(loaded.game.window_mode, WindowMode::FullScreen);
    assert_eq!(loaded.java.args, "-XX:+UseZGC");
    assert_eq!(loaded.updates.channel, UpdateChannel::Beta);
    let names: Vec<_> = std::fs::read_dir(paths.root()).unwrap().map(|e| e.unwrap().file_name()).collect();
    assert_eq!(names, vec![OsString::from("settings.json")]);
}

#[test]
fn settings_load_tolerates_missing_unknown_and_wrong_fields() {
    let (_t, paths) = common::temp_paths();
    assert_eq!(Settings::load(&paths), Settings::default()); // no file
    paths.ensure_layout().unwrap();
    std::fs::write(
        paths.settings_file(),
        r#"{
            "future_field": 1,
            "general": { "glass": "tinted", "motion": "sideways", "language": 42, "mystery": true },
            "game": { "memory_mb": 99999999, "window_width": "wide", "open_logs_on_start": true },
            "java": null,
            "updates": { "channel": "beta" }
        }"#,
    )
    .unwrap();
    let s = Settings::load(&paths);
    assert_eq!(s.general.glass, Glass::Tinted); // valid field kept
    assert_eq!(s.general.motion, Motion::Full); // unknown variant -> default
    assert_eq!(s.general.language, ""); // wrong type -> default
    assert_eq!(s.game.memory_mb, MEMORY_MAX_MB); // clamped
    assert_eq!(s.game.window_width, 1280);
    assert!(s.game.open_logs_on_start);
    assert_eq!(s.java, JavaSettings::default());
    assert_eq!(s.updates.channel, UpdateChannel::Beta);
}

#[test]
fn a_beta_build_starts_on_beta_until_the_user_picks() {
    let (_t, paths) = common::temp_paths();
    paths.ensure_layout().unwrap();
    // a file from before `channel_chosen`: no record of a choice, so it follows the build
    std::fs::write(paths.settings_file(), r#"{ "updates": { "channel": "stable", "auto_update": true } }"#).unwrap();
    let mut s = Settings::load(&paths);
    assert!(!s.updates.channel_chosen);
    s.updates.follow_build("6.0.0-beta.1");
    assert_eq!(s.updates.channel, UpdateChannel::Beta);
    s.updates.follow_build("6.0.0");
    assert_eq!(s.updates.channel, UpdateChannel::Stable);
    // the user picks Stable on a beta build: it stays Stable, also after a save and a restart
    s.updates.follow_build("6.0.0-beta.1");
    s.updates.choose(UpdateChannel::Stable);
    s.save(&paths).unwrap();
    let mut again = Settings::load(&paths);
    again.updates.follow_build("6.0.0-beta.2");
    assert_eq!(again.updates.channel, UpdateChannel::Stable);
    // and a picked Beta stays Beta on a stable build
    again.updates.choose(UpdateChannel::Beta);
    again.updates.follow_build("6.0.0");
    assert_eq!(again.updates.channel, UpdateChannel::Beta);
    // a fresh install of a stable build is on Stable
    let mut fresh = Settings::default();
    fresh.updates.follow_build("6.0.0");
    assert_eq!(fresh.updates.channel, UpdateChannel::Stable);
}

#[test]
fn settings_load_survives_garbage_files() {
    let (_t, paths) = common::temp_paths();
    paths.ensure_layout().unwrap();
    for junk in ["", "{", "not json", "[1,2,3]", "null", "\"x\"", "\u{0}\u{0}"] {
        std::fs::write(paths.settings_file(), junk).unwrap();
        assert_eq!(Settings::load(&paths), Settings::default(), "{junk:?}");
    }
    // A file that is not JSON is set aside so the next save starts clean.
    std::fs::write(paths.settings_file(), "{ broken").unwrap();
    let _ = Settings::load(&paths);
    assert!(paths.root().join("settings.json.bad").is_file());
    assert!(!paths.settings_file().exists());
}

#[test]
fn clear_downloaded_files_keeps_everything_else() {
    let (_t, paths) = common::temp_paths();
    let store = ProfileStore::open(&paths).unwrap();
    std::fs::create_dir_all(paths.game_dir().join("libraries")).unwrap();
    std::fs::write(paths.game_dir().join("libraries").join("a.jar"), vec![0u8; 1000]).unwrap();
    std::fs::write(paths.game_dir().join("x.json"), "{}").unwrap();
    assert_eq!(paths.downloaded_size(), 1002);
    paths.clear_downloaded_files().unwrap();
    assert_eq!(paths.downloaded_size(), 0);
    assert!(paths.game_dir().is_dir());
    assert!(paths.profile_dir(&store.selected().id).is_dir());
}
