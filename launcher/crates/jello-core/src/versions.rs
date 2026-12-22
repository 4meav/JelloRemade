//! Minecraft versions: the ones Jello plays, the mods folder each one uses, and how a mod's `depends.minecraft`
//! reads.
//!
//! Two Minecraft versions never share a mods folder. Jello's jar, Fabric API and the add-ons are built for one
//! version, and a mod that pins another version (Baritone `~26.3`) stops Fabric from starting. So each release line
//! (`26.4` for 26.4 and 26.4.1) gets its own folder next to the old one: `mods` stays 26.3's, so nothing moves on
//! update, and the others are `mods-26.4`, `mods-26.5`, … (never nested under `mods`).

use std::cmp::Ordering;
use std::path::Path;

use serde_json::Value;

/// The Minecraft versions Jello can play, newest first: the toolbar's version menu lists these.
pub const MINECRAFT_VERSIONS: &[&str] = &["26.4.1", "26.3"];
/// New profiles start on this one.
pub const DEFAULT_VERSION: &str = "26.4.1";
/// A profile saved without a version was made before Jello played more than one: it is on this one. Its mods
/// folder is the plain `mods`.
pub const LEGACY_VERSION: &str = "26.3";

/// The release line a version belongs to: its first two parts (`26.4.1` → `26.4`, `26.3` → `26.3`). Versions of one
/// line share a mods folder.
pub fn line_of(version: &str) -> String {
    let v = version.trim();
    let mut parts = v.split('.');
    match (parts.next(), parts.next()) {
        (Some(a), Some(b)) if !a.is_empty() && !b.is_empty() => format!("{a}.{b}"),
        _ => v.to_string(),
    }
}

/// The name of the mods folder for `version`: `mods` for 26.3 (where every profile kept its mods before), else
/// `mods-<line>`. Only letters, digits, `.`, `_` and `-` reach the name.
pub fn mods_folder_name(version: &str) -> String {
    let line = line_of(version);
    if line == line_of(LEGACY_VERSION) {
        return "mods".into();
    }
    let safe: String = line.chars().filter(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '-')).collect();
    if safe.is_empty() || safe.starts_with('.') || safe.ends_with('.') || safe.contains("..") { "mods".into() } else { format!("mods-{safe}") }
}

/// Minecraft versions found since the program was built: each has a client release this launcher can install
/// (the launcher fills it from what its update check found).
static FOUND: std::sync::RwLock<Vec<String>> = std::sync::RwLock::new(Vec::new());

/// A Minecraft version number as a release names it: digits and dots only ("26.5", "26.4.2").
pub fn is_version_number(v: &str) -> bool {
    !v.is_empty() && v.len() <= 16 && v.starts_with(|c: char| c.is_ascii_digit()) && !v.ends_with('.') && !v.contains("..") && v.chars().all(|c| c.is_ascii_digit() || c == '.')
}

/// The Minecraft versions with a client release this launcher can install, besides the built-in ones. Anything
/// that isn't a plain version number is left out.
pub fn set_found<I: IntoIterator<Item = String>>(found: I) {
    let mut v: Vec<String> = found.into_iter().filter(|v| is_version_number(v)).collect();
    v.sort_by(|a, b| compare(b, a));
    v.dedup();
    if let Ok(mut f) = FOUND.write() {
        *f = v;
    }
}

/// Every Minecraft version Jello plays, newest first: [`MINECRAFT_VERSIONS`] and the ones found later (the
/// toolbar's version menu lists these).
pub fn all() -> Vec<String> {
    let mut v: Vec<String> = MINECRAFT_VERSIONS.iter().map(|s| s.to_string()).collect();
    if let Ok(f) = FOUND.read() {
        for x in f.iter() {
            if !v.contains(x) {
                v.push(x.clone());
            }
        }
    }
    v.sort_by(|a, b| compare(b, a));
    v
}

/// The newest Minecraft version Jello plays: new profiles start on it.
pub fn newest() -> String {
    all().into_iter().next().unwrap_or_else(|| DEFAULT_VERSION.to_string())
}

/// Does Jello play `version` (built in, or found)?
pub fn plays(version: &str) -> bool {
    MINECRAFT_VERSIONS.contains(&version) || FOUND.read().is_ok_and(|f| f.iter().any(|v| v == version))
}

/// Is `version` the newest Jello plays?
pub fn is_latest(version: &str) -> bool {
    newest() == version
}

/// Compare dotted versions part by part: numbers as numbers (`0.169.10` > `0.169.9`), a missing part as 0
/// (`26.3` = `26.3.0`), anything after `+` ignored, and a pre-release (`26.4-pre1`, `1.0.0-beta.2`) below its
/// release.
pub fn compare(a: &str, b: &str) -> Ordering {
    let split = |v: &str| -> (Vec<String>, Option<String>) {
        let v = v.trim().trim_start_matches(['v', 'V']);
        let v = v.split_once('+').map_or(v, |(x, _)| x);
        match v.split_once('-') {
            Some((core, pre)) => (core.split('.').map(str::to_string).collect(), Some(pre.to_string())),
            None => (v.split('.').map(str::to_string).collect(), None),
        }
    };
    let ((ca, pa), (cb, pb)) = (split(a), split(b));
    for i in 0..ca.len().max(cb.len()) {
        let x = ca.get(i).map_or("0", String::as_str);
        let y = cb.get(i).map_or("0", String::as_str);
        let o = match (x.parse::<u64>(), y.parse::<u64>()) {
            (Ok(m), Ok(n)) => m.cmp(&n),
            (Ok(_), Err(_)) => Ordering::Less,
            (Err(_), Ok(_)) => Ordering::Greater,
            (Err(_), Err(_)) => x.cmp(y),
        };
        if o != Ordering::Equal {
            return o;
        }
    }
    match (pa, pb) {
        (None, None) => Ordering::Equal,
        (Some(_), None) => Ordering::Less,
        (None, Some(_)) => Ordering::Greater,
        (Some(x), Some(y)) => compare(&x.replace(|c: char| !c.is_ascii_alphanumeric(), "."), &y.replace(|c: char| !c.is_ascii_alphanumeric(), ".")),
    }
}

/// Does a `fabric.mod.json` dependency on `minecraft` accept `version`? The value is a predicate string or a list of
/// them (any one is enough), as Fabric reads them: `*`, `26.3`, `26.3.x`, `>=26.3`, `<26.5`, `~26.4`, `^26.3`, or
/// several of those with spaces (all must hold). `None`: no answer (no value, or one Jello can't read), so the
/// game decides.
pub fn accepts(dep: Option<&Value>, version: &str) -> Option<bool> {
    match dep? {
        Value::String(s) => predicate(s, version),
        Value::Array(list) => {
            let answers: Vec<Option<bool>> = list.iter().map(|v| v.as_str().and_then(|s| predicate(s, version))).collect();
            if answers.contains(&Some(true)) {
                Some(true)
            } else if !answers.is_empty() && answers.iter().all(|a| *a == Some(false)) {
                Some(false)
            } else {
                None
            }
        }
        _ => None,
    }
}

/// One predicate string: terms separated by spaces, all of which must hold.
fn predicate(p: &str, version: &str) -> Option<bool> {
    let terms: Vec<&str> = p.split_whitespace().collect();
    if terms.is_empty() {
        return None;
    }
    let mut all = true;
    for t in terms {
        all &= term(t, version)?;
    }
    Some(all)
}

fn term(t: &str, v: &str) -> Option<bool> {
    if t == "*" {
        return Some(true);
    }
    let (op, rest) = ["<=", ">=", "<", ">", "=", "~", "^"].iter().find_map(|op| t.strip_prefix(op).map(|r| (*op, r.trim()))).unwrap_or(("", t));
    if rest.is_empty() || !rest.starts_with(|c: char| c.is_ascii_digit()) {
        return None;
    }
    // a wildcard part (26.3.x, 26.*) matches every value from there on
    let parts: Vec<&str> = rest.split_once(['+', '-']).map_or(rest, |(c, _)| c).split('.').collect();
    if let Some(w) = parts.iter().position(|p| matches!(*p, "x" | "X" | "*")) {
        if !matches!(op, "" | "=") {
            return None;
        }
        let vp: Vec<&str> = v.split_once(['+', '-']).map_or(v, |(c, _)| c).split('.').collect();
        return Some((0..w).all(|i| compare(parts[i], vp.get(i).copied().unwrap_or("0")) == Ordering::Equal));
    }
    let o = compare(v, rest);
    let nums: Vec<u64> = parts.iter().map(|p| p.parse().unwrap_or(0)).collect();
    let bump = |i: usize| -> String {
        let mut n: Vec<u64> = nums.iter().take(i + 1).copied().collect();
        n.resize(i + 1, 0);
        n[i] += 1;
        n.iter().map(u64::to_string).collect::<Vec<_>>().join(".")
    };
    Some(match op {
        "" | "=" => o == Ordering::Equal,
        ">=" => o != Ordering::Less,
        "<=" => o != Ordering::Greater,
        ">" => o == Ordering::Greater,
        "<" => o == Ordering::Less,
        // same minor (or same major when only a major is given)
        "~" => o != Ordering::Less && compare(v, &bump(if nums.len() >= 2 { 1 } else { 0 })) == Ordering::Less,
        // same major
        "^" => o != Ordering::Less && compare(v, &bump(0)) == Ordering::Less,
        _ => return None,
    })
}

/// The worlds in a game folder: the folders under `saves/` that hold a `level.dat`, by name.
pub fn worlds(game_dir: &Path) -> Vec<String> {
    worlds_in(&game_dir.join("saves"))
}

/// The worlds directly in `saves` (a `saves/` folder, or a backup of one).
pub fn worlds_in(saves: &Path) -> Vec<String> {
    let mut out: Vec<String> = std::fs::read_dir(saves)
        .into_iter()
        .flatten()
        .flatten()
        .filter(|e| e.path().join("level.dat").is_file())
        .map(|e| e.file_name().to_string_lossy().into_owned())
        .collect();
    out.sort_by_key(|n| n.to_lowercase());
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn each_line_gets_its_own_mods_folder_and_26_3_keeps_the_old_one() {
        assert_eq!(line_of("26.4.1"), "26.4");
        assert_eq!(line_of("26.4"), "26.4");
        assert_eq!(line_of("26.3"), "26.3");
        assert_eq!(mods_folder_name("26.3"), "mods");
        assert_eq!(mods_folder_name("26.3.1"), "mods");
        assert_eq!(mods_folder_name("26.4.1"), "mods-26.4");
        assert_eq!(mods_folder_name("26.4"), "mods-26.4");
        assert_eq!(mods_folder_name("26.5"), "mods-26.5");
        // nothing outside the folder's own name
        assert_eq!(mods_folder_name("../x"), "mods");
        assert_eq!(mods_folder_name("a/b.c"), "mods-ab.c");
        assert_eq!(MINECRAFT_VERSIONS[0], DEFAULT_VERSION);
        assert!(is_latest("26.4.1") && !is_latest("26.3"));
    }

    #[test]
    fn only_plain_version_numbers_count_as_found() {
        assert!(is_version_number("26.5") && is_version_number("26.4.2"));
        for bad in ["", "26.5-pre1", "../26", "26..5", "26.5.", "x26", "26.5 ", "1234567890.1234567"] {
            assert!(!is_version_number(bad), "{bad}");
        }
    }

    #[test]
    fn versions_compare_as_numbers() {
        assert_eq!(compare("0.169.10+26.3", "0.169.9+26.3"), Ordering::Greater);
        assert_eq!(compare("26.3", "26.3.0"), Ordering::Equal);
        assert_eq!(compare("26.4.1", "26.4"), Ordering::Greater);
        assert_eq!(compare("26.4-pre1", "26.4"), Ordering::Less);
        assert_eq!(compare("26.10", "26.9"), Ordering::Greater);
    }

    #[test]
    fn fabric_minecraft_ranges() {
        let yes = |p: Value, v: &str| assert_eq!(accepts(Some(&p), v), Some(true), "{p} accepts {v}");
        let no = |p: Value, v: &str| assert_eq!(accepts(Some(&p), v), Some(false), "{p} refuses {v}");
        yes(json!("*"), "26.4.1");
        yes(json!("~26.3"), "26.3");
        no(json!("~26.3"), "26.4.1");
        yes(json!("~26.4"), "26.4.1");
        yes(json!("~26.4.1"), "26.4.1");
        no(json!("~26.4.1"), "26.4");
        no(json!("~26.4.1"), "26.5");
        yes(json!(">=26.3"), "26.4.1");
        no(json!(">=26.3 <26.4"), "26.4.1");
        yes(json!(">=26.3 <26.5"), "26.4.1");
        yes(json!("26.4.x"), "26.4.1");
        no(json!("26.3.x"), "26.4.1");
        yes(json!("26.4.1"), "26.4.1");
        no(json!("26.3"), "26.4.1");
        yes(json!("^26.3"), "26.4.1");
        yes(json!(["26.3", "26.4.1"]), "26.4.1");
        no(json!(["26.3", "~26.2"]), "26.4.1");
        // nothing to go by: the game decides
        assert_eq!(accepts(None, "26.4.1"), None);
        assert_eq!(accepts(Some(&json!("1.21-alpha.24.w")), "26.4.1"), Some(false));
        assert_eq!(accepts(Some(&json!("latest")), "26.4.1"), None);
        assert_eq!(accepts(Some(&json!(["latest", "26.3"])), "26.4.1"), None);
    }

    #[test]
    fn only_folders_with_a_level_dat_are_worlds() {
        let d = tempfile::tempdir().unwrap();
        for (name, level) in [("Survival", true), ("broken", false), ("Creative", true)] {
            let w = d.path().join("saves").join(name);
            std::fs::create_dir_all(&w).unwrap();
            if level {
                std::fs::write(w.join("level.dat"), b"x").unwrap();
            }
        }
        assert_eq!(worlds(d.path()), vec!["Creative".to_string(), "Survival".to_string()]);
        assert!(worlds(&d.path().join("none")).is_empty());
    }
}
