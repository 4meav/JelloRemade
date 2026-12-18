//! The English text of the Minecraft version work (beta 5): kept in one place until the launcher's translations
//! (`t!`) are in, then each line moves there.
use jello_core::{Client, Graphics};

/// The party plays a Minecraft version this player has no profile of (under "PROFILE" on the Party screen, board V7).
pub fn party_no_profile(version: &str) -> String {
    let v = shown(version);
    format!("Your party plays Minecraft {v}. You have no {v} profile yet.")
}

/// The button under it.
pub fn party_make_profile(version: &str) -> String {
    format!("Make a {} profile for this party", shown(version))
}

/// What the button makes. `others`: the one version all this player's profiles are on, if they share one.
pub fn party_profile_note(name: &str, others: Option<&str>) -> String {
    match others {
        Some(v) => format!("A new profile, “{name}”, with Jello's own mods. Your {v} profiles stay as they are."),
        None => format!("A new profile, “{name}”, with Jello's own mods. Your other profiles stay as they are."),
    }
}

/// Join with no profile of the party's version.
pub fn party_needs_profile(version: &str) -> String {
    let v = shown(version);
    format!("Your party plays Minecraft {v}. Make a {v} profile for this party first.")
}

/// The move sheet's title (board V2).
pub fn move_title(name: &str, to: &str) -> String {
    format!("Move “{name}” to {to}?")
}

pub fn move_body(from: &str, to: &str) -> String {
    format!("Worlds in this profile are updated the first time you open them in {to} and can't be opened in {from} again.")
}

/// "3 worlds · Pinegrove, Skyblock, Creative build · 2.9 GB" (four names at most).
pub fn move_worlds(names: &[String], size: &str) -> String {
    let n = names.len();
    let count = if n == 1 { "1 world".to_string() } else { format!("{n} worlds") };
    let mut shown = names.iter().take(if n > 4 { 3 } else { 4 }).cloned().collect::<Vec<_>>().join(", ");
    if n > 4 {
        shown.push_str(&format!(" and {} more", n - 3));
    }
    format!("{count} · {shown} · {size}")
}

pub fn copy_option(to: &str) -> String {
    format!("Make a {to} copy")
}

pub const RECOMMENDED: &str = "Recommended";

pub fn copy_option_sub(name: &str, copy_name: &str, from: &str) -> String {
    format!("A new profile, “{copy_name}”, gets a copy of the worlds, settings and keybinds. “{name}” stays on {from}, as it is.")
}

pub const BACKUP_OPTION: &str = "Switch and keep a backup";

pub fn backup_option_sub(name: &str, to: &str, backup: &str) -> String {
    format!("“{name}” moves to {to}. Its worlds are copied to {backup} first.")
}

pub fn bring_mods(n: usize) -> String {
    format!("Bring {n} of your mods along")
}

/// "2 of your mods aren't for 26.4.1: litematica, minihud."
pub fn mods_not_for(names: &[String], to: &str) -> String {
    match names.len() {
        1 => format!("1 of your mods isn't for {to}: {}.", names[0]),
        n => format!("{n} of your mods aren't for {to}: {}.", names.join(", ")),
    }
}

/// "Baritone, Continuity and ViaFabric aren't out for 26.4.1 yet. Goto and Build use the guide arrow."
pub fn not_out_yet(names: &[String], to: &str) -> String {
    let verb = if names.len() == 1 { "isn't" } else { "aren't" };
    let mut s = format!("{} {verb} out for {to} yet.", and_list(names));
    if names.iter().any(|n| n == "Baritone") {
        s.push_str(" Goto and Build use the guide arrow.");
    }
    s
}

pub const MAKE_COPY: &str = "Make the copy";
pub const SWITCH: &str = "Switch";
pub const CANCEL: &str = "Cancel";

/// The move sheet while it copies (board V3).
pub fn copying_title(name: &str, to: &str) -> String {
    format!("Making a {to} copy of “{name}”")
}

pub fn backing_up_title(name: &str) -> String {
    format!("Backing up the worlds of “{name}”")
}

pub fn only_read(name: &str) -> String {
    format!("Your worlds in “{name}” are only read, never changed.")
}

/// "1.2 GB of 2.9 GB".
pub fn copied_of(done: &str, total: &str) -> String {
    format!("{done} of {total}")
}

/// "about 20 seconds left", like the update download.
pub fn time_left(secs: f32) -> String {
    match secs as u64 {
        0..=9 => "a few seconds left".to_string(),
        10..=59 => format!("about {} seconds left", ((secs / 10.0).round() as u64 * 10).max(10)),
        n => format!("about {} minutes left", n.div_ceil(60)),
    }
}

pub const STOP: &str = "Stop";
pub const STOPPING: &str = "Stopping…";

/// A Mods row whose add-on isn't in its version's list yet (board V6).
pub fn not_out_for(version: &str) -> String {
    format!("Not out for {version} yet")
}

/// "A", "A and B", "A, B and C".
fn and_list(names: &[String]) -> String {
    match names {
        [] => String::new(),
        [one] => one.clone(),
        [rest @ .., last] => format!("{} and {last}", rest.join(", ")),
    }
}

/// The copy is ready (and selected).
pub fn copied(name: &str, from: &str, new_name: &str) -> String {
    format!("“{new_name}” is ready. Your {from} worlds stay in “{name}”.")
}

/// The version changed, after a backup of the worlds if it had any.
pub fn switched(name: &str, to: &str, backed_up: bool) -> String {
    if backed_up { format!("“{name}” plays {to} now. Its worlds were backed up first.") } else { format!("“{name}” plays {to} now.") }
}

/// The switch could not finish; nothing changed.
pub fn switch_failed(e: &str) -> String {
    format!("The version could not be changed: {e}")
}

/// One switch at a time, and never while the game has the profile open.
pub const SWITCH_BUSY: &str = "Wait for the copy to finish first.";
pub const SWITCH_CLOSE_GAME: &str = "Close the game first, then change the version.";

// ---- the profile list, Edit profile and Storage (boards V8 to V11) ----

/// A profile's word on the right of the sidebar (V8): its client, or once profiles are on different Minecraft
/// versions, its version ("Legit 26.4.1" for the other clients, so neither is lost).
pub fn sidebar_label(client: Client, version: &str, mixed: bool) -> String {
    let short = match client {
        Client::Jello => "Jello",
        Client::JelloLegit => "Legit",
        Client::NoAddons => "No Addons",
    };
    match (mixed, client) {
        (false, _) => short.to_string(),
        (true, Client::Jello) => version.to_string(),
        (true, _) => format!("{short} {version}"),
    }
}

/// The hint under Edit profile's Client row (V11); the choices are `Client::label`.
pub fn client_hint(client: Client) -> &'static str {
    match client {
        Client::Jello => "Every Jello module",
        Client::JelloLegit => "Only what servers like Hypixel allow",
        Client::NoAddons => "Minecraft's own screens, without Jello's modules",
    }
}

/// Edit profile's Graphics row (V11), its choices in `graphics_choice` order and the hint for each.
pub const GRAPHICS: &str = "Graphics";
pub const GRAPHICS_CHOICES: [&str; 3] = ["Same as Jello Settings", "Vulkan", "OpenGL"];
pub fn graphics_hint(g: Option<Graphics>) -> &'static str {
    match g {
        None => "The game's choice in Jello Settings",
        Some(Graphics::Vulkan) => "This profile always starts on Vulkan",
        Some(Graphics::OpenGl) => "This profile always starts on OpenGL",
    }
}

/// Storage's row for the backups "Switch and keep a backup" left (V9), and its button ("Review · 5.8 GB").
pub const BACKUPS_TITLE: &str = "Old world backups";
pub fn backups_row(n: usize) -> String {
    format!("{}, kept when a profile switched to another Minecraft version.", count(n, "backup", "backups"))
}
pub const REVIEW: &str = "Review";
/// Storage's Trash row, which now names world backups too.
pub const TRASH_ROW: &str = "Deleted profiles, skins, screenshots and world backups wait here.";

/// The backup list (V10).
pub const BACKUPS_INTRO: &str = "Jello kept these when a profile switched to another Minecraft version. The worlds in your profiles aren't touched.";
/// After the profile's name: "26.3 worlds".
pub fn backup_of(version: &str) -> String {
    format!("{version} worlds")
}
/// "3 worlds · Dec 17, 2026".
pub fn backup_sub(worlds: usize, date: &str) -> String {
    format!("{} · {}", count(worlds, "world", "worlds"), day(date))
}
pub fn delete_backup(size: &str) -> String {
    format!("Delete · {size}")
}
/// Delete asks on the backup's own row first.
pub fn trash_backup_ask(name: &str) -> String {
    format!("Move the {name} backup to the Trash?")
}
pub fn trash_frees(size: &str) -> String {
    format!("Empty the Trash to free {size}.")
}
pub const MOVE_TO_TRASH: &str = "Move to Trash";
/// The list's foot: "2 backups · 5.8 GB".
pub fn backups_total(n: usize, size: &str) -> String {
    format!("{} · {size}", count(n, "backup", "backups"))
}
pub const NO_BACKUPS_LEFT: &str = "No world backups left.";
pub fn trash_failed(e: &str) -> String {
    format!("Couldn't move it to the Trash: {e}")
}
pub const CLOSE: &str = "Close";

/// "1 world", "3 worlds".
fn count(n: usize, one: &str, many: &str) -> String {
    format!("{n} {}", if n == 1 { one } else { many })
}

/// `2026-12-17` as "Dec 17, 2026"; anything else as it is.
pub fn day(date: &str) -> String {
    const MONTHS: [&str; 12] = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
    let mut it = date.split('-').map(|p| p.parse::<usize>().ok());
    match (it.next().flatten(), it.next().flatten(), it.next().flatten(), it.next()) {
        (Some(y), Some(m @ 1..=12), Some(d @ 1..=31), None) => format!("{} {d}, {y}", MONTHS[m - 1]),
        _ => date.to_string(),
    }
}

/// A version the network sent, only shown when it looks like one.
fn shown(version: &str) -> &str {
    if crate::network::safe_version(version) { version } else { "another version" }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn names(n: &[&str]) -> Vec<String> {
        n.iter().map(|s| s.to_string()).collect()
    }

    #[test]
    fn the_move_sheet_reads_as_drawn() {
        assert_eq!(not_out_yet(&names(&["Baritone", "Continuity", "ViaFabric"]), "26.4.1"), "Baritone, Continuity and ViaFabric aren't out for 26.4.1 yet. Goto and Build use the guide arrow.");
        assert_eq!(not_out_yet(&names(&["Continuity"]), "26.4.1"), "Continuity isn't out for 26.4.1 yet.");
        assert_eq!(move_worlds(&names(&["Pinegrove", "Skyblock", "Creative build"]), "2.9 GB"), "3 worlds · Pinegrove, Skyblock, Creative build · 2.9 GB");
        assert_eq!(move_worlds(&names(&["Home"]), "40 MB"), "1 world · Home · 40 MB");
        assert_eq!(move_worlds(&names(&["A", "B", "C", "D", "E", "F"]), "1.0 GB"), "6 worlds · A, B, C and 3 more · 1.0 GB");
        assert_eq!(mods_not_for(&names(&["litematica", "minihud"]), "26.4.1"), "2 of your mods aren't for 26.4.1: litematica, minihud.");
        assert_eq!(mods_not_for(&names(&["litematica"]), "26.4.1"), "1 of your mods isn't for 26.4.1: litematica.");
        assert_eq!(time_left(22.7), "about 20 seconds left");
        assert_eq!(time_left(4.0), "a few seconds left");
        assert_eq!(time_left(130.0), "about 3 minutes left");
        assert_eq!(switched("Survival", "26.4.1", false), "“Survival” plays 26.4.1 now.");
        assert_eq!(party_profile_note("Default 26.4.1", Some("26.3")), "A new profile, “Default 26.4.1”, with Jello's own mods. Your 26.3 profiles stay as they are.");
        // a version from the network is shown only when it looks like one
        assert_eq!(party_make_profile("26.4.1"), "Make a 26.4.1 profile for this party");
        assert!(!party_no_profile("26.4.1\n<b>").contains('<'));
    }

    #[test]
    fn the_profile_list_editor_and_backups_read_as_drawn() {
        // V8: the client alone while every profile is on one version, the version once they differ
        assert_eq!(sidebar_label(Client::JelloLegit, "26.3", false), "Legit");
        assert_eq!(sidebar_label(Client::Jello, "26.4.1", true), "26.4.1");
        assert_eq!(sidebar_label(Client::JelloLegit, "26.3", true), "Legit 26.3");
        assert_eq!(sidebar_label(Client::NoAddons, "26.4.1", true), "No Addons 26.4.1");
        // V11
        assert_eq!(graphics_hint(None), "The game's choice in Jello Settings");
        assert_eq!(client_hint(Client::NoAddons), "Minecraft's own screens, without Jello's modules");
        // V9 and V10
        assert_eq!(backups_row(2), "2 backups, kept when a profile switched to another Minecraft version.");
        assert_eq!(backups_row(1), "1 backup, kept when a profile switched to another Minecraft version.");
        assert_eq!(backup_sub(3, "2026-12-17"), "3 worlds · Dec 17, 2026");
        assert_eq!(backup_sub(1, "2027-01-02"), "1 world · Jan 2, 2027");
        assert_eq!(backups_total(2, "5.8 GB"), "2 backups · 5.8 GB");
        // a date that isn't one is shown as it is
        assert_eq!(day("2026-13-01"), "2026-13-01");
        assert_eq!(day("2026-12-17-2"), "2026-12-17-2");
        assert_eq!(day("soon"), "soon");
    }
}
