//! Static labels shared by the screens.

/// Nav rows by number: 0..=4 here, 5 is the development Logs row, then [`NAV_NETWORK`] from 6.
pub const NAV: [&str; 5] = ["Play", "Wardrobe", "Skins", "Media", "Mods"];
/// The Orbit service's own rows; their nav numbers follow Play..Logs.
pub const NAV_NETWORK: [&str; 3] = ["Friends", "Party", "Cloud sync"];
pub const NAV_NETWORK_FIRST: usize = 6;
/// The rows at the top of the sidebar, by nav number (Logs follows in development).
pub const NAV_TOP: [usize; 3] = [0, 3, 4];
/// The ORBIT section, by nav number: Friends, Party, Wardrobe, Skins, Cloud sync. Wardrobe and Skins live here
/// because they are your profile, but they work without joining.
pub const NAV_ORBIT: [usize; 5] = [6, 7, 1, 2, 8];

pub const SETTINGS_TABS: [&str; 8] = ["General", "Game", "Java", "Accounts", "Updates", "Orbit", "Storage", "About"];
/// The Storage tab (Settings → Storage).
pub const STORAGE_TAB: usize = 6;
