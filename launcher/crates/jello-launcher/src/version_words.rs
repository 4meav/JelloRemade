//! The English text of the Minecraft version work (beta 5): kept in one place until the launcher's translations
//! (`t!`) are in, then each line moves there.

/// The party plays a Minecraft version this player has no profile of (under "PROFILE" on the Party screen).
pub fn party_no_profile(version: &str) -> String {
    format!("You have no Minecraft {} profile yet.", shown(version))
}

/// Join with no profile of the party's version.
pub fn party_needs_profile(version: &str) -> String {
    let v = shown(version);
    format!("Your party plays Minecraft {v}. Make a {v} profile in Profiles, then join.")
}

/// Picking another version for a profile with worlds, while the choice sheet is not built: the safe way, a copy.
pub fn copying(name: &str, to: &str) -> String {
    format!("Making a {to} copy of “{name}”. Its worlds stay as they are.")
}

/// The copy is ready (and selected).
pub fn copied(name: &str, from: &str, new_name: &str) -> String {
    format!("“{new_name}” is ready. Your {from} worlds stay in “{name}”.")
}

/// The version changed after a backup of the worlds.
pub fn switched(name: &str, to: &str) -> String {
    format!("“{name}” plays {to} now. Its worlds were backed up first.")
}

/// The switch could not finish; nothing changed.
pub fn switch_failed(e: &str) -> String {
    format!("The version could not be changed: {e}")
}

/// One switch at a time, and never while the game has the profile open.
pub const SWITCH_BUSY: &str = "Wait for the copy to finish first.";
pub const SWITCH_CLOSE_GAME: &str = "Close the game first, then change the version.";

/// A version the network sent, only shown when it looks like one.
fn shown(version: &str) -> &str {
    if crate::network::safe_version(version) { version } else { "another version" }
}
