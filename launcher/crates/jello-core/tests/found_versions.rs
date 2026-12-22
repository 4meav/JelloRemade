//! The version menu's list: the built-in Minecraft versions and the ones a client release was found for later.
//! Its own test program, since the list is shared by the whole process.
mod common;

use jello_core::*;

#[test]
fn a_found_version_joins_the_menu_and_new_profiles_start_on_the_newest() {
    assert_eq!(versions::all(), ["26.4.1", "26.3"]);
    assert_eq!(versions::newest(), DEFAULT_VERSION);
    assert!(!versions::plays("26.5"));

    versions::set_found(["26.5".to_string(), "26.4.1".to_string(), "not a version".to_string(), "../x".to_string()]);
    assert_eq!(versions::all(), ["26.5", "26.4.1", "26.3"]);
    assert_eq!(versions::newest(), "26.5");
    assert!(versions::plays("26.5") && versions::is_latest("26.5") && !versions::is_latest("26.4.1"));
    assert!(!versions::plays("not a version"));

    let (_t, paths) = common::temp_paths();
    let mut store = ProfileStore::open(&paths).unwrap();
    assert_eq!(store.create("Fresh").unwrap().version, "26.5");
    assert_eq!(store.create_for_version("Party", "26.5", Client::Jello).unwrap().version, "26.5");
    assert!(store.create_for_version("Party", "27.1", Client::Jello).is_err());

    // nothing found any more (a check that found none, or offline with nothing kept): the built-in list
    versions::set_found(Vec::new());
    assert_eq!(versions::all(), ["26.4.1", "26.3"]);
}
