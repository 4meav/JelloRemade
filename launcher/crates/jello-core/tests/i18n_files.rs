//! The language files in `jello-launcher/locales/` against the code and each other.
//!
//! - every `t!("key")` in the launcher's crates is in `en.json` (`key_one` / `key_other` when it has `count =`);
//! - `en.json` has no key the code doesn't use;
//! - every other language only has keys `en.json` has (plus the plural forms its language needs), the same
//!   `{{placeholders}}`, every plural form its language needs, and no empty text;
//! - `status/<tag>.json` only lists keys that exist, each stamped with a hash of its English text;
//! - every file is sorted and formatted as `JELLO_I18N_WRITE=1` writes it.
//!
//! `JELLO_I18N_WRITE=1 cargo test -p jello-core --test i18n_files` rewrites the files: sorted, unused English keys
//! and keys English no longer has dropped. It can't add a missing English key: write that one by hand.
use std::collections::{BTreeMap, BTreeSet};
use std::path::{Path, PathBuf};

use jello_core::i18n::plural::{self, Category};
use jello_core::i18n::{LANGUAGES, Status, english_hash, placeholders};

/// Keys the code builds at run time rather than writing them out.
const DYNAMIC: &[&str] = &["language.name."];

fn crates_dir() -> PathBuf {
    Path::new(env!("CARGO_MANIFEST_DIR")).parent().unwrap().to_path_buf()
}

fn locales() -> PathBuf {
    crates_dir().join("jello-launcher").join("locales")
}

fn rs_files(dir: &Path, out: &mut Vec<PathBuf>) {
    let Ok(rd) = std::fs::read_dir(dir) else { return };
    for e in rd.flatten() {
        let p = e.path();
        if p.is_dir() {
            rs_files(&p, out);
        } else if p.extension().is_some_and(|x| x == "rs") {
            out.push(p);
        }
    }
}

/// (key, has `count =`, where) for every `t!("...")` in the crates' sources.
fn used_keys() -> Vec<(String, bool, String)> {
    let mut files = Vec::new();
    for c in std::fs::read_dir(crates_dir()).unwrap().flatten() {
        rs_files(&c.path().join("src"), &mut files);
    }
    let mut v = Vec::new();
    for f in files {
        let src = std::fs::read_to_string(&f).unwrap().replace("\r\n", "\n");
        for (ln, line) in src.lines().enumerate() {
            if line.trim_start().starts_with("//") {
                continue;
            }
            let mut rest = line;
            let mut col = 0;
            while let Some(at) = rest.find("t!(") {
                let before = line[..col + at].chars().next_back();
                let start = col + at + 3;
                rest = &line[start..];
                col = start;
                if before.is_some_and(|c| c.is_alphanumeric() || c == '_') {
                    continue;
                }
                let tail = rest.trim_start();
                let Some(lit) = tail.strip_prefix('"') else { continue };
                let Some(end) = lit.find('"') else { continue };
                let key = &lit[..end];
                // the rest of this call, up to its closing bracket (the call may go on over more lines)
                let after_start = src.lines().take(ln).map(|l| l.len() + 1).sum::<usize>() + (line.len() - lit.len()) + end + 1;
                let mut depth = 1;
                let mut call = String::new();
                for ch in src[after_start.min(src.len())..].chars() {
                    match ch {
                        '(' | '[' | '{' => depth += 1,
                        ')' | ']' | '}' => depth -= 1,
                        _ => {}
                    }
                    if depth == 0 {
                        break;
                    }
                    call.push(ch);
                }
                let counted = call.split(',').any(|a| a.trim_start().starts_with("count") && a.trim_start()["count".len()..].trim_start().starts_with('='));
                v.push((key.to_string(), counted, format!("{}:{}", f.strip_prefix(crates_dir()).unwrap_or(&f).display(), ln + 1)));
            }
        }
    }
    v
}

fn read_map(p: &Path) -> BTreeMap<String, String> {
    let text = std::fs::read_to_string(p).unwrap_or_else(|e| panic!("{}: {e}", p.display()));
    serde_json::from_str(&text).unwrap_or_else(|e| panic!("{}: {e} (every value must be a string)", p.display()))
}

fn pretty<T: serde::Serialize>(v: &T) -> String {
    serde_json::to_string_pretty(v).unwrap() + "\n"
}

/// `key_few` → (`key`, Few).
fn split_plural(key: &str) -> Option<(&str, Category)> {
    Category::ALL.iter().find_map(|c| key.strip_suffix(c.suffix()).map(|b| (b, *c)))
}

#[test]
fn language_files_match_the_code_and_each_other() {
    let write = std::env::var("JELLO_I18N_WRITE").is_ok_and(|v| v == "1");
    let dir = locales();
    let mut problems: Vec<String> = Vec::new();
    let mut en = read_map(&dir.join("en.json"));

    // English plural keys: base -> forms
    let mut en_plural: BTreeMap<String, BTreeSet<String>> = BTreeMap::new();
    for k in en.keys() {
        if let Some((b, c)) = split_plural(k) {
            en_plural.entry(b.to_string()).or_default().insert(c.suffix().to_string());
        }
    }
    for (b, forms) in &en_plural {
        for need in ["_one", "_other"] {
            if !forms.contains(need) {
                problems.push(format!("en.json: plural {b} has no {b}{need}"));
            }
        }
    }

    // the code against en.json
    let used = used_keys();
    let mut used_set = BTreeSet::new();
    for (key, counted, at) in &used {
        if *counted {
            if !en_plural.contains_key(key) {
                problems.push(format!("{at}: t!(\"{key}\", count = ...) has no {key}_one / {key}_other in en.json"));
            }
            for c in Category::ALL {
                used_set.insert(format!("{key}{}", c.suffix()));
            }
        } else if !en.contains_key(key) {
            problems.push(format!("{at}: t!(\"{key}\") is not in en.json"));
        }
        used_set.insert(key.clone());
    }
    let unused: Vec<String> = en.keys().filter(|k| !used_set.contains(*k) && !DYNAMIC.iter().any(|d| k.starts_with(d))).cloned().collect();
    if write {
        for k in &unused {
            en.remove(k);
        }
    } else {
        for k in &unused {
            problems.push(format!("en.json: {k} is not used by the code (JELLO_I18N_WRITE=1 removes it)"));
        }
    }
    for (k, v) in &en {
        if v.trim().is_empty() {
            problems.push(format!("en.json: {k} is empty"));
        }
    }
    let en_text = pretty(&en);
    if write {
        std::fs::write(dir.join("en.json"), &en_text).unwrap();
    } else if std::fs::read_to_string(dir.join("en.json")).unwrap().replace("\r\n", "\n") != en_text {
        problems.push("en.json: not sorted / formatted (JELLO_I18N_WRITE=1 fixes it)".into());
    }

    // every other language
    for lang in LANGUAGES.iter().filter(|l| l.tag != "en") {
        let file = dir.join(format!("{}.json", lang.tag));
        let mut words = read_map(&file);
        let mut drop = Vec::new();
        let mut bases: BTreeMap<String, BTreeSet<Category>> = BTreeMap::new();
        for (k, v) in &words {
            let plural_base = split_plural(k).filter(|(b, _)| en_plural.contains_key(*b));
            let en_ref = match plural_base {
                Some((b, c)) => {
                    bases.entry(b.to_string()).or_default().insert(c);
                    en.get(&format!("{b}_other"))
                }
                None => en.get(k),
            };
            let Some(en_v) = en_ref else {
                drop.push(k.clone());
                continue;
            };
            if v.trim().is_empty() {
                problems.push(format!("{}.json: {k} is empty (leave the key out instead)", lang.tag));
            }
            let (mine, theirs) = (placeholders(v), placeholders(en_v));
            let ok = match plural_base {
                // a form may leave out {{count}} ("one minute"), never add a name English doesn't have
                Some(_) => mine.iter().all(|p| theirs.contains(p)),
                None => mine == theirs,
            };
            if !ok {
                problems.push(format!("{}.json: {k} has placeholders {mine:?}, English has {theirs:?}", lang.tag));
            }
        }
        for (b, have) in &bases {
            for need in plural::required(lang.tag) {
                if !have.contains(need) {
                    problems.push(format!("{}.json: plural {b} needs {b}{}", lang.tag, need.suffix()));
                }
            }
        }
        if write {
            for k in &drop {
                words.remove(k);
            }
        } else {
            for k in &drop {
                problems.push(format!("{}.json: {k} is not in en.json (JELLO_I18N_WRITE=1 removes it)", lang.tag));
            }
        }
        let text = pretty(&words);
        if write {
            std::fs::write(&file, &text).unwrap();
        } else if std::fs::read_to_string(&file).unwrap().replace("\r\n", "\n") != text {
            problems.push(format!("{}.json: not sorted / formatted (JELLO_I18N_WRITE=1 fixes it)", lang.tag));
        }

        // reviewed keys
        let sfile = dir.join("status").join(format!("{}.json", lang.tag));
        let raw = std::fs::read_to_string(&sfile).unwrap_or_else(|e| panic!("{}: {e}", sfile.display()));
        let mut status: Status = serde_json::from_str(&raw).unwrap_or_else(|e| panic!("{}: {e}", sfile.display()));
        // the English a reviewed key was checked against: its own text, or every English form of a plural
        let english_of = |k: &str| -> Option<String> {
            if let Some(t) = en.get(k) {
                return Some(t.clone());
            }
            let (b, _) = split_plural(k)?;
            Some(en_plural.get(b)?.iter().map(|s| en[&format!("{b}{s}")].clone()).collect::<Vec<_>>().join("\n"))
        };
        let stale: Vec<String> = status.reviewed.keys().filter(|k| english_of(k).is_none()).cloned().collect();
        let unstamped: Vec<String> = status.reviewed.iter().filter(|(k, h)| h.is_empty() && english_of(k).is_some()).map(|(k, _)| k.clone()).collect();
        if write {
            status.reviewed.retain(|k, _| english_of(k).is_some());
            for k in &unstamped {
                status.reviewed.insert(k.clone(), english_hash(&english_of(k).unwrap()));
            }
        }
        let stext = pretty(&status);
        if write {
            std::fs::write(&sfile, &stext).unwrap();
        } else {
            for k in &stale {
                problems.push(format!("status/{}.json: {k} is not in en.json", lang.tag));
            }
            for k in &unstamped {
                problems.push(format!("status/{}.json: {k} has no hash yet (JELLO_I18N_WRITE=1 stamps it)", lang.tag));
            }
            if raw.replace("\r\n", "\n") != stext {
                problems.push(format!("status/{}.json: not sorted / formatted (JELLO_I18N_WRITE=1 fixes it)", lang.tag));
            }
        }
    }
    assert!(problems.is_empty(), "{} problem(s) in the language files:\n  {}", problems.len(), problems.join("\n  "));
}

#[test]
fn every_language_has_a_file_and_a_status_file() {
    for l in LANGUAGES {
        assert!(locales().join(format!("{}.json", l.tag)).is_file(), "{}", l.tag);
        if l.tag != "en" {
            assert!(locales().join("status").join(format!("{}.json", l.tag)).is_file(), "{}", l.tag);
        }
    }
}
