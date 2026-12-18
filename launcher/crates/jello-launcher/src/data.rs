//! Labels shared by the screens.
use jello_core::t;

/// Nav row labels by number: 0..=4 here (Mods is a name and stays), 5 is the development Logs row, then
/// [`nav_network`] from 6.
pub fn nav(i: usize) -> &'static str {
    [t!("nav.play"), t!("nav.wardrobe"), t!("nav.skins"), t!("nav.media"), "Mods"][i]
}
/// The Orbit service's own rows; their nav numbers follow Play..Logs.
pub fn nav_network(i: usize) -> Option<&'static str> {
    [t!("nav.friends"), t!("nav.party"), t!("nav.sync")].get(i).copied()
}
pub const NAV_NETWORK_FIRST: usize = 6;
/// The rows at the top of the sidebar, by nav number (Logs follows in development).
pub const NAV_TOP: [usize; 3] = [0, 3, 4];
/// The ORBIT section, by nav number: Friends, Party, Wardrobe, Skins, Cloud sync. Wardrobe and Skins live here
/// because they are your profile, but they work without joining.
pub const NAV_ORBIT: [usize; 5] = [6, 7, 1, 2, 8];

/// The Settings tabs (Java and Orbit are names and stay).
pub fn settings_tabs() -> [&'static str; 8] {
    [
        t!("settings.tab.general"),
        t!("settings.tab.game"),
        "Java",
        t!("settings.tab.accounts"),
        t!("settings.tab.updates"),
        "Orbit",
        t!("settings.tab.storage"),
        t!("settings.tab.about"),
    ]
}
/// The Orbit tab (Settings → Orbit).
pub const ORBIT_TAB: usize = 5;
/// The Storage tab (Settings → Storage).
pub const STORAGE_TAB: usize = 6;
// TEMP until join.rs uses ORBIT_TAB
pub const SETTINGS_TABS: [&str; 8] = ["General", "Game", "Java", "Accounts", "Updates", "Orbit", "Storage", "About"];
