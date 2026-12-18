//! The sentences of the Minecraft version work (beta 5) that need more than one word from the language files:
//! plural forms, lists of names, dates and versions the network sent. Every word is a key in `locales/en.json`;
//! plain labels are `t!` where they are drawn.
use jello_core::{Client, Graphics, t};

// ---- Party (board V7) ----

/// The party plays a Minecraft version this player has no profile of (under "PROFILE" on the Party screen).
pub fn party_no_profile(version: &str) -> String {
    if crate::network::safe_version(version) {
        t!("party.version.no_profile", version = version)
    } else {
        t!("party.version.no_profile.unknown").to_string()
    }
}

/// The button under it.
pub fn party_make_profile(version: &str) -> String {
    t!("party.version.make", version = shown(version))
}

/// What the button makes. `others`: the one version all this player's profiles are on, if they share one.
pub fn party_profile_note(name: &str, others: Option<&str>) -> String {
    match others {
        Some(v) => t!("party.version.note", name = name, version = v),
        None => t!("party.version.note.mixed", name = name),
    }
}

/// Join with no profile of the party's version.
pub fn party_needs_profile(version: &str) -> String {
    if crate::network::safe_version(version) {
        t!("party.version.needs", version = version)
    } else {
        t!("party.version.needs.unknown").to_string()
    }
}

// ---- the move sheet (boards V2, V3) ----

pub fn move_title(name: &str, to: &str) -> String {
    t!("version.move.title", name = name, to = to)
}

pub fn move_body(from: &str, to: &str) -> String {
    t!("version.move.body", from = from, to = to)
}

/// "3 worlds · Pinegrove, Skyblock, Creative build · 2.9 GB" (four names at most).
pub fn move_worlds(names: &[String], size: &str) -> String {
    let n = names.len();
    let shown = if n > 4 { t!("version.move.more", names = names[..3].join(t!("list.sep")), count = n - 3) } else { names.join(t!("list.sep")) };
    t!("version.move.worlds", count = n, names = shown, size = size)
}

pub fn copy_option(to: &str) -> String {
    t!("version.move.copy", to = to)
}

pub fn copy_option_sub(name: &str, copy_name: &str, from: &str) -> String {
    t!("version.move.copy.sub", copy = copy_name, name = name, from = from)
}

pub fn backup_option_sub(name: &str, to: &str, backup: &str) -> String {
    t!("version.move.backup.sub", name = name, to = to, backup = backup)
}

pub fn bring_mods(n: usize) -> String {
    t!("version.move.bring", count = n)
}

/// "2 of your mods aren't for 26.4.1: litematica, minihud."
pub fn mods_not_for(names: &[String], to: &str) -> String {
    t!("version.move.mods_not_for", count = names.len(), to = to, names = names.join(t!("list.sep")))
}

/// "Baritone, Continuity and ViaFabric aren't out for 26.4.1 yet. Goto and Build use the guide arrow."
pub fn not_out_yet(names: &[String], to: &str) -> String {
    let list = and_list(names);
    if names.iter().any(|n| n == "Baritone") {
        t!("version.move.not_out.guide", count = names.len(), names = list, to = to)
    } else {
        t!("version.move.not_out", count = names.len(), names = list, to = to)
    }
}

pub fn copying_title(name: &str, to: &str) -> String {
    t!("version.copying.copy", name = name, to = to)
}

pub fn backing_up_title(name: &str) -> String {
    t!("version.copying.backup", name = name)
}

pub fn only_read(name: &str) -> String {
    t!("version.copying.only_read", name = name)
}

/// "1.2 GB of 2.9 GB".
pub fn copied_of(done: &str, total: &str) -> String {
    t!("version.copying.of", done = done, total = total)
}

/// "about 20 seconds left", like the update download.
pub fn time_left(secs: f32) -> String {
    match secs as u64 {
        0..=9 => t!("version.copying.left.few").to_string(),
        10..=59 => t!("version.copying.left.seconds", count = ((secs / 10.0).round() as u64 * 10).max(10)),
        n => t!("version.copying.left.minutes", count = n.div_ceil(60)),
    }
}

// ---- after a switch, and Mods (board V6) ----

/// A Mods row whose add-on isn't in its version's list yet.
pub fn not_out_for(version: &str) -> String {
    t!("mods.not_out", version = version)
}

/// The copy is ready (and selected).
pub fn copied(name: &str, from: &str, new_name: &str) -> String {
    t!("version.done.copied", new = new_name, from = from, name = name)
}

/// The version changed, after a backup of the worlds if it had any.
pub fn switched(name: &str, to: &str, backed_up: bool) -> String {
    if backed_up { t!("version.done.switched.backup", name = name, to = to) } else { t!("version.done.switched", name = name, to = to) }
}

/// The switch could not finish; nothing changed.
pub fn switch_failed(e: &str) -> String {
    t!("version.failed", error = e)
}

// ---- the profile list, Edit profile and Storage (boards V8 to V11) ----

/// A profile's word on the right of the sidebar (V8): its client, or once profiles are on different Minecraft
/// versions, its version ("Legit 26.4.1" for the other clients, so neither is lost).
pub fn sidebar_label(client: Client, version: &str, mixed: bool) -> String {
    let short = match client {
        Client::JelloLegit => "Legit",
        c => c.label(),
    };
    match (mixed, client) {
        (false, _) => short.to_string(),
        (true, Client::Jello) => version.to_string(),
        (true, _) => t!("sidebar.profile.mode_version", mode = short, version = version),
    }
}

/// The hint under Edit profile's Client row (V11); the choices are `Client::label`.
pub fn client_hint(client: Client) -> &'static str {
    match client {
        Client::Jello => t!("profiles.client.jello.sub"),
        Client::JelloLegit => t!("profiles.client.legit.sub"),
        Client::NoAddons => t!("profiles.client.no_addons.sub"),
    }
}

/// Edit profile's Graphics choices, in the order of `profiles::GRAPHICS_ORDER` (the backends are product names).
pub fn graphics_choices() -> [&'static str; 3] {
    [t!("profiles.graphics.same"), "Vulkan", "OpenGL"]
}

pub fn graphics_hint(g: Option<Graphics>) -> &'static str {
    match g {
        None => t!("profiles.graphics.same.sub"),
        Some(Graphics::Vulkan) => t!("profiles.graphics.vulkan.sub"),
        Some(Graphics::OpenGl) => t!("profiles.graphics.opengl.sub"),
    }
}

/// Storage's row for the backups "Switch and keep a backup" left (V9).
pub fn backups_row(n: usize) -> String {
    t!("storage.backups.sub", count = n)
}

/// The backup list (V10), after the profile's name: "26.3 worlds".
pub fn backup_of(version: &str) -> String {
    t!("storage.backups.of", version = version)
}

/// "3 worlds · Dec 17, 2026".
pub fn backup_sub(worlds: usize, date: &str) -> String {
    t!("storage.backups.worlds", count = worlds, date = day(date))
}

pub fn delete_backup(size: &str) -> String {
    t!("storage.backups.delete", size = size)
}

/// Delete asks on the backup's own row first.
pub fn trash_backup_ask(name: &str, os: &str) -> String {
    match bin(os) {
        Bin::Recycle => t!("storage.backups.ask_bin", name = name),
        Bin::MacTrash => t!("storage.backups.ask_mac", name = name),
        Bin::Trash => t!("storage.backups.ask", name = name),
    }
}

pub fn trash_frees(size: &str, os: &str) -> String {
    match bin(os) {
        Bin::Recycle => t!("storage.backups.frees_bin", size = size),
        Bin::MacTrash => t!("storage.backups.frees_mac", size = size),
        Bin::Trash => t!("storage.backups.frees", size = size),
    }
}

/// The confirm button: "Move to Recycle Bin" or "Move to Trash".
pub fn to_bin(os: &str) -> &'static str {
    match bin(os) {
        Bin::Recycle => t!("storage.backups.to_bin"),
        Bin::MacTrash => t!("storage.backups.to_trash_mac"),
        Bin::Trash => t!("storage.backups.to_trash"),
    }
}

/// Deleted backups go to the system's bin: Windows calls it the Recycle Bin, macOS and Linux the Trash.
/// The Mac's Trash has its own keys: some languages name it differently from Linux's (zh-Hans 废纸篓, pt-BR Lixo).
enum Bin {
    Recycle,
    MacTrash,
    Trash,
}

fn bin(os: &str) -> Bin {
    match os {
        "windows" => Bin::Recycle,
        "macos" => Bin::MacTrash,
        _ => Bin::Trash,
    }
}

/// The list's foot: "2 backups · 5.8 GB".
pub fn backups_total(n: usize, size: &str) -> String {
    t!("storage.backups.total", count = n, size = size)
}

pub fn trash_failed(e: &str, os: &str) -> String {
    match bin(os) {
        Bin::Recycle => t!("storage.backups.failed_bin", error = e),
        Bin::MacTrash => t!("storage.backups.failed_mac", error = e),
        Bin::Trash => t!("storage.backups.failed", error = e),
    }
}

// ---- helpers ----

/// "A", "A and B", "A, B and C".
fn and_list(names: &[String]) -> String {
    match names {
        [] => String::new(),
        [one] => one.clone(),
        [rest @ .., last] => t!("list.and", first = rest.join(t!("list.sep")), last = last),
    }
}

/// `2026-12-17` as "Dec 17, 2026"; anything else as it is.
pub fn day(date: &str) -> String {
    let mut it = date.split('-').map(|p| p.parse::<usize>().ok());
    let (Some(y), Some(m @ 1..=12), Some(d @ 1..=31), None) = (it.next().flatten(), it.next().flatten(), it.next().flatten(), it.next()) else {
        return date.to_string();
    };
    crate::timefmt::date_year(m as u32, d as u32, y as i64)
}

/// A version the network sent, only shown when it looks like one.
fn shown(version: &str) -> &str {
    if crate::network::safe_version(version) { version } else { t!("version.another") }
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
        assert_eq!(not_out_yet(&names(&["Continuity", "ViaFabric"]), "26.4.1"), "Continuity and ViaFabric aren't out for 26.4.1 yet.");
        assert_eq!(move_worlds(&names(&["Pinegrove", "Skyblock", "Creative build"]), "2.9 GB"), "3 worlds · Pinegrove, Skyblock, Creative build · 2.9 GB");
        assert_eq!(move_worlds(&names(&["Home"]), "40 MB"), "1 world · Home · 40 MB");
        assert_eq!(move_worlds(&names(&["A", "B", "C", "D", "E", "F"]), "1.0 GB"), "6 worlds · A, B, C and 3 more · 1.0 GB");
        assert_eq!(mods_not_for(&names(&["litematica", "minihud"]), "26.4.1"), "2 of your mods aren't for 26.4.1: litematica, minihud.");
        assert_eq!(mods_not_for(&names(&["litematica"]), "26.4.1"), "1 of your mods isn't for 26.4.1: litematica.");
        assert_eq!(bring_mods(3), "Bring 3 of your mods along");
        assert_eq!(move_title("Survival", "26.4.1"), "Move “Survival” to 26.4.1?");
        assert_eq!(copy_option_sub("Survival", "Survival 26.4.1", "26.3"), "A new profile, “Survival 26.4.1”, gets a copy of the worlds, settings and keybinds. “Survival” stays on 26.3, as it is.");
        assert_eq!(time_left(22.7), "about 20 seconds left");
        assert_eq!(time_left(4.0), "a few seconds left");
        assert_eq!(time_left(130.0), "about 3 minutes left");
        // one minute is singular now
        assert_eq!(time_left(60.0), "about 1 minute left");
        assert_eq!(copied("Survival", "26.3", "Survival 26.4.1"), "“Survival 26.4.1” is ready. Your 26.3 worlds stay in “Survival”.");
        assert_eq!(switched("Survival", "26.4.1", false), "“Survival” plays 26.4.1 now.");
        assert_eq!(switched("Survival", "26.4.1", true), "“Survival” plays 26.4.1 now. Its worlds were backed up first.");
        assert_eq!(not_out_for("26.4.1"), "Not out for 26.4.1 yet");
        assert_eq!(party_profile_note("Default 26.4.1", Some("26.3")), "A new profile, “Default 26.4.1”, with Jello's own mods. Your 26.3 profiles stay as they are.");
        assert_eq!(party_no_profile("26.4.1"), "Your party plays Minecraft 26.4.1. You have no 26.4.1 profile yet.");
        // a version from the network is shown only when it looks like one
        assert_eq!(party_make_profile("26.4.1"), "Make a 26.4.1 profile for this party");
        assert!(!party_no_profile("26.4.1\n<b>").contains('<'));
        assert_eq!(party_needs_profile("<b>"), "Your party plays a Minecraft version you have no profile of yet. Make one first.");
    }

    #[test]
    fn the_profile_list_editor_and_backups_read_as_drawn() {
        // V8: the client alone while every profile is on one version, the version once they differ
        assert_eq!(sidebar_label(Client::JelloLegit, "26.3", false), "Legit");
        assert_eq!(sidebar_label(Client::NoAddons, "26.3", false), "No Addons");
        assert_eq!(sidebar_label(Client::Jello, "26.4.1", true), "26.4.1");
        assert_eq!(sidebar_label(Client::JelloLegit, "26.3", true), "Legit 26.3");
        assert_eq!(sidebar_label(Client::NoAddons, "26.4.1", true), "No Addons 26.4.1");
        // V11
        assert_eq!(graphics_choices(), ["Same as Jello Settings", "Vulkan", "OpenGL"]);
        assert_eq!(graphics_hint(None), "Uses Graphics in the game's Jello Settings");
        assert_eq!(client_hint(Client::NoAddons), "Minecraft's own screens, without Jello's modules");
        // V9 and V10
        assert_eq!(backups_row(2), "2 backups, kept when a profile switched to another Minecraft version.");
        assert_eq!(backups_row(1), "1 backup, kept when a profile switched to another Minecraft version.");
        assert_eq!(backup_sub(3, "2026-12-17"), "3 worlds · Dec 17, 2026");
        assert_eq!(backup_sub(1, "2027-01-02"), "1 world · Jan 2, 2027");
        assert_eq!(backups_total(2, "5.8 GB"), "2 backups · 5.8 GB");
        assert_eq!(trash_backup_ask("Survival", "windows"), "Move the Survival backup to the Recycle Bin?");
        assert_eq!(trash_backup_ask("Survival", "macos"), "Move the Survival backup to the Trash?");
        assert_eq!(trash_frees("2.9 GB", "windows"), "Empty the Recycle Bin to free 2.9 GB.");
        assert_eq!(trash_frees("2.9 GB", "linux"), "Empty the Trash to free 2.9 GB.");
        assert_eq!((to_bin("windows"), to_bin("macos"), to_bin("linux")), ("Move to Recycle Bin", "Move to Trash", "Move to Trash"));
        assert_eq!(trash_failed("busy", "macos"), "Couldn't move it to the Trash: busy");
        // a date that isn't one is shown as it is
        assert_eq!(day("2026-13-01"), "2026-13-01");
        assert_eq!(day("2026-12-17-2"), "2026-12-17-2");
        assert_eq!(day("soon"), "soon");
    }
}
