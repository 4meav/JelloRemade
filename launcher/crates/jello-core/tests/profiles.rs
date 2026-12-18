mod common;

use jello_core::*;

#[test]
fn first_run_creates_default_profile() {
    let (_t, paths) = common::temp_paths();
    let store = ProfileStore::open(&paths).unwrap();
    assert_eq!(store.list().len(), 1);
    let d = store.selected();
    assert_eq!((d.id.as_str(), d.name.as_str()), ("default", "Default"));
    assert_eq!(d.client, Client::Jello);
    assert_eq!(d.colour, PALETTE[0]);
    assert!(paths.profile_dir("default").join("screenshots").is_dir());
    assert!(paths.profiles_file().is_file());
}

#[test]
fn create_persists_and_cycles_colours() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    let a = store.create("Bedwars").unwrap().clone();
    assert_eq!(a.id, "bedwars");
    assert_eq!(a.colour, PALETTE[1]);
    assert!(paths.profile_dir("bedwars").join("screenshots").is_dir());
    let b = store.create("Bedwars!").unwrap().clone();
    assert_eq!(b.id, "bedwars-2"); // same slug, different profile
    assert!(store.create("   ").is_err());

    let reopened = ProfileStore::open(&paths).unwrap();
    let ids: Vec<_> = reopened.list().iter().map(|p| p.id.as_str()).collect();
    assert_eq!(ids, ["default", "bedwars", "bedwars-2"]);
}

#[test]
fn update_applies_and_clamps() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.create("PvP").unwrap();
    let p = store
        .update("pvp", |p| {
            p.client = Client::JelloLegit;
            p.mods = Sharing::Own;
            p.packs = Sharing::Own;
            p.version = "26.3".into();
            p.memory_mb = Some(1);
            p.colour = "#123456".into(); // not in the palette: reverted
            p.id = "hacked".into(); // id cannot change
            p.name = "  ".into(); // empty name: kept
            p.java_args = Some("  ".into());
            p.window_size = Some([1, 99999]);
        })
        .unwrap()
        .clone();
    assert_eq!(p.id, "pvp");
    assert_eq!(p.name, "PvP");
    assert_eq!(p.colour, PALETTE[1]);
    assert_eq!(p.memory_mb, Some(MEMORY_MIN_MB));
    assert_eq!(p.java_args, None);
    assert_eq!(p.window_size, Some([320, 16384]));
    assert!(paths.profile_dir("pvp").join("mods").is_dir());
    assert!(paths.profile_dir("pvp").join("resourcepacks").is_dir());

    let p = store.update("pvp", |p| p.memory_mb = Some(6000)).unwrap();
    assert_eq!(p.memory_mb, Some(6144)); // snapped to the 512 MB step
    let p = store.update("pvp", |p| p.memory_mb = Some(1_000_000)).unwrap();
    assert_eq!(p.memory_mb, Some(MEMORY_MAX_MB));
    assert!(store.update("nope", |_| {}).is_err());
}

#[test]
fn effective_memory_falls_back_to_settings() {
    let mut p = Profile::default();
    let s = Settings::default();
    assert_eq!(p.effective_memory_mb(&s), 6144);
    p.memory_mb = Some(4096);
    assert_eq!(p.effective_memory_mb(&s), 4096);
}

#[test]
fn rename_keeps_folder_and_id() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.create("Building").unwrap();
    let p = store.rename("building", "  Creative world  ").unwrap();
    assert_eq!((p.id.as_str(), p.name.as_str()), ("building", "Creative world"));
    assert!(paths.profile_dir("building").is_dir());
    assert!(store.rename("building", "").is_err());
    assert_eq!(store.get("building").unwrap().name, "Creative world");
}

#[test]
fn select_persists() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.create("PvP").unwrap();
    store.select("pvp").unwrap();
    assert!(store.select("nope").is_err());
    assert_eq!(ProfileStore::open(&paths).unwrap().selected().id, "pvp");
}

#[test]
fn duplicate_copies_options_and_own_folders_only() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.create("PvP").unwrap();
    store
        .update("pvp", |p| {
            p.mods = Sharing::Own;
            p.client = Client::JelloLegit;
            p.memory_mb = Some(4096);
        })
        .unwrap();
    store.set_builtin_mod("pvp", "sodium", false).unwrap();
    common::write_jar(&paths.mods_dir_for(store.get("pvp").unwrap()).join("a.jar"), None);
    std::fs::write(paths.profile_dir("pvp").join("options.txt"), "fov:90").unwrap();
    std::fs::create_dir_all(paths.profile_dir("pvp").join("saves").join("w")).unwrap();

    let copy = store.duplicate("pvp").unwrap().clone();
    assert_eq!(copy.name, "PvP copy");
    assert_eq!(copy.id, "pvp-copy");
    assert_eq!(copy.client, Client::JelloLegit);
    assert_eq!(copy.memory_mb, Some(4096));
    assert!(!copy.builtin_enabled("sodium"));
    assert!(paths.mods_dir_for(&copy).join("a.jar").is_file());
    assert_eq!(std::fs::read_to_string(paths.profile_dir("pvp-copy").join("options.txt")).unwrap(), "fov:90");
    assert!(!paths.profile_dir("pvp-copy").join("saves").exists());
    // Placed right after the original.
    let ids: Vec<_> = store.list().iter().map(|p| p.id.as_str()).collect();
    assert_eq!(ids, ["default", "pvp", "pvp-copy"]);
    assert_eq!(store.duplicate("pvp").unwrap().name, "PvP copy 2");
}

#[test]
fn delete_moves_to_trash_and_never_hard_deletes() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.create("PvP").unwrap();
    std::fs::write(paths.profile_dir("pvp").join("precious.txt"), "world data").unwrap();
    store.select("pvp").unwrap();
    store.delete("pvp").unwrap();
    assert!(store.get("pvp").is_none());
    assert_eq!(store.selected().id, "default");
    assert!(!paths.profile_dir("pvp").exists());
    let trashed: Vec<_> = std::fs::read_dir(paths.trash_dir().join("profiles")).unwrap().map(|e| e.unwrap().path()).collect();
    assert_eq!(trashed.len(), 1);
    assert_eq!(std::fs::read_to_string(trashed[0].join("precious.txt")).unwrap(), "world data");

    // Same name again: a new id, so the old logs/folder are never mixed in.
    store.create("PvP").unwrap();
    // Deleting the last profile is refused.
    store.delete("pvp").unwrap();
    assert!(matches!(store.delete("default"), Err(Error::LastProfile)));
    assert_eq!(store.list().len(), 1);
    // Two trashed profiles with the same id do not collide.
    store.create("PvP").unwrap();
    store.delete("pvp").unwrap();
    assert_eq!(std::fs::read_dir(paths.trash_dir().join("profiles")).unwrap().count(), 3);
}

#[test]
fn reorder_moves_and_persists() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.create("A").unwrap();
    store.create("B").unwrap();
    store.reorder("b", 0).unwrap();
    let ids = |s: &ProfileStore| s.list().iter().map(|p| p.id.clone()).collect::<Vec<_>>();
    assert_eq!(ids(&store), ["b", "default", "a"]);
    store.reorder("b", 99).unwrap();
    assert_eq!(ids(&store), ["default", "a", "b"]);
    assert_eq!(ids(&ProfileStore::open(&paths).unwrap()), ["default", "a", "b"]);
}

#[test]
fn builtin_mod_toggles_are_per_profile() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.create("PvP").unwrap();
    store.set_builtin_mod("pvp", "entity_texture_features", true).unwrap();
    store.set_builtin_mod("pvp", "sodium", false).unwrap();
    assert!(store.set_builtin_mod("pvp", "not_a_mod", true).is_err());
    let s = ProfileStore::open(&paths).unwrap();
    assert!(s.get("pvp").unwrap().builtin_enabled("entity_texture_features"));
    assert!(!s.get("pvp").unwrap().builtin_enabled("sodium"));
    assert!(!s.get("default").unwrap().builtin_enabled("entity_texture_features"));
    assert!(s.get("default").unwrap().builtin_enabled("sodium"));
}

#[test]
fn via_mods_are_never_on_together() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.set_builtin_mod("default", "viafabricplus", true).unwrap();
    store.set_builtin_mod("default", "viafabric", true).unwrap();
    let p = store.get("default").unwrap();
    assert!(p.builtin_enabled("viafabric") && !p.builtin_enabled("viafabricplus"));
    store.set_builtin_mod("default", "viafabricplus", true).unwrap();
    let p = store.get("default").unwrap();
    assert!(p.builtin_enabled("viafabricplus") && !p.builtin_enabled("viafabric"));
    // turning one off leaves the other off
    store.set_builtin_mod("default", "viafabricplus", false).unwrap();
    let p = store.get("default").unwrap();
    assert!(!p.builtin_enabled("viafabricplus") && !p.builtin_enabled("viafabric"));
}

#[test]
fn profiles_json_is_tolerant() {
    let (_t, paths) = common::temp_paths();
    paths.ensure_layout().unwrap();
    std::fs::write(
        paths.profiles_file(),
        r##"{"selected":"ghost","extra":1,"profiles":[
            {"id":"ok","name":"OK","client":"jello_legit","memory_mb":"lots","colour":"#ff9a5a"},
            {"id":"../escape","name":"Evil"},
            {"name":"no id"},
            {"id":"ok","name":"dup"},
            "junk",
            {"id":"noname"}
        ]}"##,
    )
    .unwrap();
    let store = ProfileStore::open(&paths).unwrap();
    let ids: Vec<_> = store.list().iter().map(|p| p.id.as_str()).collect();
    assert_eq!(ids, ["ok", "noname"]);
    let ok = store.get("ok").unwrap();
    assert_eq!(ok.client, Client::JelloLegit);
    assert_eq!(ok.memory_mb, None);
    assert_eq!(ok.colour, "#ff9a5a");
    assert_eq!(store.get("noname").unwrap().name, "noname");
    assert_eq!(store.selected().id, "ok");

    std::fs::write(paths.profiles_file(), "}{").unwrap();
    let store = ProfileStore::open(&paths).unwrap();
    assert_eq!(store.selected().id, "default");
}

#[test]
fn palette_and_memory_constants_match_the_mock() {
    assert_eq!(PALETTE, ["#5aa9ff", "#ff9a5a", "#7ee8c6", "#d6456b", "#f5c542", "#b39ddb"]);
    assert_eq!((MEMORY_MIN_MB, MEMORY_MAX_MB), (2048, 16384));
    assert_eq!((MEMORY_SUGGEST_MIN_MB, MEMORY_SUGGEST_MAX_MB), (4096, 8192));
    assert_eq!(Client::JelloLegit.label(), "Jello Legit");
}

#[test]
fn no_addons_and_the_graphics_choice_are_kept_and_older_files_still_read() {
    let (_t, paths) = common::temp_paths();
    paths.ensure_layout().unwrap();
    let file = serde_json::json!({
        "selected": "plain",
        "profiles": [
            { "id": "plain", "name": "Plain", "client": "no_addons", "graphics": "opengl" },
            { "id": "fast", "name": "Fast", "client": "jello_legit", "graphics": "vulkan" },
            { "id": "old", "name": "Old", "client": "jello" },
            { "id": "future", "name": "Future", "client": "something_new", "graphics": "metal" }
        ]
    });
    std::fs::write(paths.profiles_file(), file.to_string()).unwrap();
    let mut store = ProfileStore::open(&paths).unwrap();
    let got = |s: &ProfileStore, id: &str| {
        let p = s.get(id).unwrap();
        (p.client, p.graphics)
    };
    assert_eq!(got(&store, "plain"), (Client::NoAddons, Some(Graphics::OpenGl)));
    assert_eq!(got(&store, "fast"), (Client::JelloLegit, Some(Graphics::Vulkan)));
    // a file from before has no graphics choice: Jello Settings decides
    assert_eq!(got(&store, "old"), (Client::Jello, None));
    // a value this launcher doesn't know falls back, the rest of the profile stays
    assert_eq!(got(&store, "future"), (Client::Jello, None));
    assert_eq!(store.get("future").unwrap().name, "Future");

    store.update("old", |p| p.graphics = Some(Graphics::OpenGl)).unwrap();
    let saved: serde_json::Value = serde_json::from_str(&std::fs::read_to_string(paths.profiles_file()).unwrap()).unwrap();
    let ps = saved["profiles"].as_array().unwrap();
    assert_eq!(ps[0]["client"], "no_addons");
    assert_eq!(ps[0]["graphics"], "opengl");
    assert_eq!(ps[1]["graphics"], "vulkan");
    assert_eq!(ps[2]["graphics"], "opengl");

    let again = ProfileStore::open(&paths).unwrap();
    assert_eq!(got(&again, "plain"), (Client::NoAddons, Some(Graphics::OpenGl)));
    assert_eq!(got(&again, "old"), (Client::Jello, Some(Graphics::OpenGl)));
    // a copy for another version keeps both
    let copy = again.version_copy("plain", "26.3").unwrap();
    assert_eq!((copy.client, copy.graphics), (Client::NoAddons, Some(Graphics::OpenGl)));

    assert_eq!(Client::ALL.map(Client::mode), ["jello", "legit", "noaddons"]);
    assert_eq!(Client::ALL.map(Client::label), ["Jello", "Jello Legit", "No Addons"]);
    assert_eq!([Graphics::Vulkan, Graphics::OpenGl].map(Graphics::arg), ["vulkan", "opengl"]);
}

#[test]
fn a_party_profile_is_fresh_on_the_party_version_and_named_like_a_copy() {
    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    store.update("default", |p| p.version = "26.3".into()).unwrap();
    std::fs::create_dir_all(paths.profile_dir("default").join("saves").join("Home")).unwrap();
    let made = store.create_for_version("Default", "26.4.1", Client::JelloLegit).unwrap().clone();
    assert_eq!((made.name.as_str(), made.version.as_str(), made.client), ("Default 26.4.1", "26.4.1", Client::JelloLegit));
    assert!(!paths.profile_dir(&made.id).join("saves").exists(), "fresh: no worlds come along");
    assert_eq!(store.list().last().unwrap().id, made.id);
    assert_eq!(store.get("default").unwrap().version, "26.3", "the others stay as they are");
    // a second one gets its own name, and only versions Jello plays are made
    assert_eq!(store.create_for_version("Default", "26.4.1", Client::Jello).unwrap().name, "Default 26.4.1 2");
    assert!(store.create_for_version("Default", "1.8.9", Client::Jello).is_err());
    assert!(store.create_for_version("   ", "26.4.1", Client::Jello).is_ok(), "a blank name still makes one");
    let again = ProfileStore::open(&paths).unwrap();
    assert_eq!(again.get(&made.id).unwrap().client, Client::JelloLegit);
}
