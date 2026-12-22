//! The launcher's languages (boards L1–L5).
//!
//! One i18next v4 JSON file per language in `jello-launcher/locales/`, flat keys, `{{name}}` placeholders and
//! plural keys by suffix (`_zero`, `_one`, `_few`, `_many`, `_other`). English is built into the program; the other
//! languages are packs from the Jello data (`jellodata.rs` in the launcher), installed with [`install_pack`] once
//! downloaded. Each is parsed once, and switching language only changes which table is read, so the next frame draws
//! the new words.
//!
//! ```ignore
//! use jello_core::t;
//! ui.text(r, t!("settings.general.motion.title"), &st);          // &'static str
//! ui.text(r, &t!("media.count", count = n), &st);                 // String, picks _one/_few/_many/_other
//! ui.text(r, &t!("updates.ready", version = v), &st);
//! ```
//!
//! A word missing from a language shows in English; English (`en.json`) is complete (a test checks that every
//! key the code uses is there). Product names (Jello, Jello Orbit, Minecraft, Fabric, Java, Mods, Legit),
//! version numbers, profile names, paths and server names are never keys.

pub mod fmt;
pub mod plural;

use std::borrow::Cow;
use std::collections::{BTreeMap, HashMap};
use std::sync::{OnceLock, RwLock};
use std::sync::atomic::{AtomicUsize, Ordering};

/// A language the launcher can show.
#[derive(Debug, PartialEq, Eq)]
pub struct Language {
    /// BCP 47 tag, as saved in `settings.json` (`general.language`) and used for the file name.
    pub tag: &'static str,
    /// The language's name in its own words ("Deutsch").
    pub native: &'static str,
    /// The locale handed to the font system, which decides the Han shapes (Japanese or Chinese).
    pub font_locale: &'static str,
    /// Chinese, Japanese or Korean: taller lines and the CJK fonts.
    pub cjk: bool,
    /// Number format: thousands separator, decimal separator, and the fewest digits before grouping starts
    /// (Spanish and Polish write 1234 but 12.345 / 12 345).
    pub group: &'static str,
    pub decimal: char,
    pub min_group: usize,
}

const NBSP: &str = "\u{a0}";

/// Every language, English first, then in the order of the picker (boards L1, L2).
pub const LANGUAGES: &[Language] = &[
    Language { tag: "en", native: "English", font_locale: "en-US", cjk: false, group: ",", decimal: '.', min_group: 1 },
    Language { tag: "de", native: "Deutsch", font_locale: "de-DE", cjk: false, group: ".", decimal: ',', min_group: 1 },
    Language { tag: "es", native: "Español", font_locale: "es-ES", cjk: false, group: ".", decimal: ',', min_group: 2 },
    Language { tag: "fr", native: "Français", font_locale: "fr-FR", cjk: false, group: NBSP, decimal: ',', min_group: 1 },
    Language { tag: "pt-BR", native: "Português (Brasil)", font_locale: "pt-BR", cjk: false, group: ".", decimal: ',', min_group: 1 },
    Language { tag: "pl", native: "Polski", font_locale: "pl-PL", cjk: false, group: NBSP, decimal: ',', min_group: 2 },
    Language { tag: "ru", native: "Русский", font_locale: "ru-RU", cjk: false, group: NBSP, decimal: ',', min_group: 1 },
    Language { tag: "ja", native: "日本語", font_locale: "ja", cjk: true, group: ",", decimal: '.', min_group: 1 },
    Language { tag: "zh-Hans", native: "简体中文", font_locale: "zh-CN", cjk: true, group: ",", decimal: '.', min_group: 1 },
];

/// The only language built into the program: the others are language packs from the Jello data, installed with
/// [`install_pack`] once downloaded (or read from the cache).
const ENGLISH: &str = include_str!(concat!(env!("CARGO_MANIFEST_DIR"), "/../jello-launcher/locales/en.json"));

/// How much of a language is done, in whole percent of the keys in `en.json`.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct Progress {
    /// Keys the file has.
    pub translated: u8,
    /// Keys a native speaker has checked (`locales/status/<tag>.json`); the rest are machine drafts.
    pub reviewed: u8,
}

impl Progress {
    /// Shown normally in the picker: 90% or more translated and reviewed.
    pub fn complete(self) -> bool {
        self.translated >= 90 && self.reviewed >= 90
    }
    /// Left out of the picker: under half translated.
    pub fn hidden(self) -> bool {
        self.translated < 50
    }
}

type Words = HashMap<&'static str, &'static str>;
const COUNT: usize = LANGUAGES.len();

fn english() -> &'static Words {
    static EN: OnceLock<Words> = OnceLock::new();
    EN.get_or_init(|| parse(ENGLISH, "en").unwrap_or_default())
}

/// The installed language packs, by index in [`LANGUAGES`] (English is never one: it is built in).
static PACKS: RwLock<[Option<&'static Words>; COUNT]> = RwLock::new([None; COUNT]);
/// What is known of each language's progress: from its installed pack, else from the Jello data's index.
static PROGRESS: RwLock<[Option<Progress>; COUNT]> = RwLock::new([None; COUNT]);

fn words(i: usize) -> Option<&'static Words> {
    if i == 0 {
        return Some(english());
    }
    PACKS.read().ok()?.get(i).copied().flatten()
}

/// Use `json` (a language file in `en.json`'s format) for `LANGUAGES[i]`, with the progress the Jello data gives
/// for it. Words it lacks show in English. False when it isn't a language file (or `i` is English or unknown), and
/// nothing changes.
pub fn install_pack(i: usize, json: &str, progress: Progress) -> bool {
    if i == 0 || i >= COUNT {
        return false;
    }
    let Some(map) = parse(json, LANGUAGES[i].tag) else { return false };
    // a pack is installed once or twice a run at most: the old table stays (a word handed out may still be drawn)
    let table: &'static Words = Box::leak(Box::new(map));
    if let Ok(mut p) = PACKS.write() {
        p[i] = Some(table);
    }
    set_progress(i, progress);
    true
}

/// Is `LANGUAGES[i]`'s pack installed (English always is)?
pub fn installed(i: usize) -> bool {
    words(i).is_some()
}

/// What the Jello data says of a language not installed yet (the picker shows it).
pub fn set_progress(i: usize, progress: Progress) {
    if i == 0 || i >= COUNT {
        return;
    }
    if let Ok(mut p) = PROGRESS.write() {
        p[i] = Some(progress);
    }
}

/// How much of `LANGUAGES[i]` is translated and reviewed, when known (English: always).
pub fn progress_known(i: usize) -> Option<Progress> {
    if i == 0 {
        return Some(Progress { translated: 100, reviewed: 100 });
    }
    PROGRESS.read().ok()?.get(i).copied().flatten()
}

/// `locales/status/<tag>.json`.
#[derive(serde::Deserialize, serde::Serialize, Default)]
pub struct Status {
    /// Keys a native speaker has read and fixed where needed, each with the [`english_hash`] of the English text it
    /// was checked against. When the English changes the hash no longer matches, and the key is a draft again.
    /// An empty hash marks a key just reviewed: `JELLO_I18N_WRITE=1` stamps the current hash in.
    #[serde(default)]
    pub reviewed: BTreeMap<String, String>,
}

/// A short hash of an English text for `status/<tag>.json`: FNV-1a, 32 bits, as 8 hex digits.
pub fn english_hash(text: &str) -> String {
    let h = text.bytes().fold(0x811c_9dc5u32, |h, b| (h ^ b as u32).wrapping_mul(0x0100_0193));
    format!("{h:08x}")
}

/// Reviewed keys that still count (the release script counts them the same way for the Jello data's index): the language has the key and its English is the text that was reviewed.
pub fn still_reviewed(en: &HashMap<&str, &str>, words: &HashMap<&str, &str>, reviewed: &BTreeMap<String, String>) -> usize {
    reviewed.iter().filter(|(k, h)| words.contains_key(k.as_str()) && en.get(k.as_str()).is_some_and(|e| english_hash(e) == **h)).count()
}

fn parse(json: &str, tag: &str) -> Option<Words> {
    match serde_json::from_str::<HashMap<String, String>>(json) {
        Ok(map) => Some(map.into_iter().map(|(k, v)| (leak(k), leak(v))).collect()),
        Err(e) => {
            // English: a test keeps this from happening in a release; a pack: it is not used
            eprintln!("locales/{tag}.json: {e}");
            None
        }
    }
}

fn leak(s: String) -> &'static str {
    Box::leak(s.into_boxed_str())
}

static ACTIVE: AtomicUsize = AtomicUsize::new(0);

/// The language in use.
pub fn language() -> &'static Language {
    &LANGUAGES[ACTIVE.load(Ordering::Relaxed)]
}

/// Index in [`LANGUAGES`] of the language in use.
pub fn active() -> usize {
    ACTIVE.load(Ordering::Relaxed)
}

/// Use the language saved in settings: a tag, or empty for "Match this computer". A language whose pack isn't
/// installed yet stays English (call it again once the pack is in).
pub fn set_language(setting: &str) {
    let i = wanted(setting).filter(|i| installed(*i)).unwrap_or(0);
    ACTIVE.store(i, Ordering::Relaxed);
}

/// The language a setting asks for, installed or not (`None`: English).
pub fn wanted(setting: &str) -> Option<usize> {
    if setting.is_empty() { system().map(|(i, _)| i) } else { resolve(setting) }.filter(|i| *i != 0)
}

/// The language this computer asks for, if Jello has it: (index in [`LANGUAGES`], the system's own tag).
/// Windows display language, macOS preferred languages (the first one Jello has), on Linux `LANGUAGE`,
/// `LC_ALL`, `LC_MESSAGES`, `LANG`.
pub fn system() -> Option<(usize, &'static str)> {
    static SYSTEM: OnceLock<Option<(usize, &'static str)>> = OnceLock::new();
    *SYSTEM.get_or_init(|| {
        // development and tests: JELLO_SYSTEM_LANG stands in for the computer's language
        let tags: Vec<String> = match std::env::var("JELLO_SYSTEM_LANG") {
            Ok(v) if !v.is_empty() => vec![v],
            _ => sys_locale::get_locales().collect(),
        };
        tags.into_iter().find_map(|t| resolve(&t).map(|i| (i, leak(t))))
    })
}

/// The language Jello uses for a tag from settings or the system: `de-AT` → Deutsch, `zh-CN` → 简体中文.
/// `pt-PT` and Traditional Chinese have no file of their own and give `None` (English), since Brazilian
/// Portuguese and Simplified Chinese are not what those readers expect.
pub fn resolve(tag: &str) -> Option<usize> {
    let t = tag.split(['.', '@']).next().unwrap_or("").replace('_', "-").to_ascii_lowercase();
    if t.is_empty() || t == "c" || t == "posix" {
        return None;
    }
    if let Some(i) = LANGUAGES.iter().position(|l| l.tag.eq_ignore_ascii_case(&t)) {
        return Some(i);
    }
    let mut parts = t.split('-');
    let primary = parts.next().unwrap_or("");
    let rest: Vec<&str> = parts.collect();
    let index = |tag: &str| LANGUAGES.iter().position(|l| l.tag == tag);
    match primary {
        "zh" => {
            let traditional = rest.iter().any(|p| matches!(*p, "hant" | "tw" | "hk" | "mo"));
            if traditional { None } else { index("zh-Hans") }
        }
        "pt" => rest.contains(&"br").then(|| index("pt-BR")).flatten(),
        p => LANGUAGES.iter().position(|l| l.tag == p),
    }
}

/// How much of `LANGUAGES[i]` is translated and reviewed (nothing, when not known yet).
pub fn progress(i: usize) -> Progress {
    progress_known(i).unwrap_or_default()
}

/// The word for `key` in the language in use. Use [`t!`](crate::t) in code, so the key check finds it.
pub fn get(key: &str) -> &'static str {
    get_in(active(), key)
}

/// The word for `key` in `LANGUAGES[lang]`, else in English.
pub fn get_in(lang: usize, key: &str) -> &'static str {
    find(lang, key).or_else(|| find(0, key)).unwrap_or_else(|| missing(key))
}

fn find(lang: usize, key: &str) -> Option<&'static str> {
    words(lang).and_then(|w| w.get(key).copied())
}

/// A key nobody wrote: `⟦key⟧` in a debug build so it stands out, the bare key in a release (a test keeps
/// release builds from ever getting here).
fn missing(key: &str) -> &'static str {
    use std::sync::Mutex;
    static SEEN: OnceLock<Mutex<HashMap<String, &'static str>>> = OnceLock::new();
    let mut seen = SEEN.get_or_init(Default::default).lock().unwrap_or_else(|e| e.into_inner());
    if let Some(s) = seen.get(key) {
        return s;
    }
    let s = leak(if cfg!(debug_assertions) { format!("⟦{key}⟧") } else { key.to_string() });
    seen.insert(key.to_string(), s);
    s
}

/// A value for a `{{placeholder}}`.
#[derive(Clone, Debug)]
pub enum Arg<'a> {
    Int(i64),
    Text(Cow<'a, str>),
}

impl std::fmt::Display for Arg<'_> {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            Arg::Int(n) => write!(f, "{n}"),
            Arg::Text(s) => f.write_str(s),
        }
    }
}

/// What [`t!`](crate::t) accepts as a value: text and whole numbers (format anything else first, for example
/// with [`fmt`]).
pub trait ToArg {
    fn to_arg(&self) -> Arg<'_>;
}

impl ToArg for str {
    fn to_arg(&self) -> Arg<'_> {
        Arg::Text(Cow::Borrowed(self))
    }
}
impl ToArg for String {
    fn to_arg(&self) -> Arg<'_> {
        Arg::Text(Cow::Borrowed(self))
    }
}
impl ToArg for Cow<'_, str> {
    fn to_arg(&self) -> Arg<'_> {
        Arg::Text(Cow::Borrowed(self))
    }
}
impl ToArg for char {
    fn to_arg(&self) -> Arg<'_> {
        Arg::Text(Cow::Owned(self.to_string()))
    }
}
impl<T: ToArg + ?Sized> ToArg for &T {
    fn to_arg(&self) -> Arg<'_> {
        (**self).to_arg()
    }
}
macro_rules! int_arg {
    ($($t:ty),*) => {$(
        impl ToArg for $t {
            fn to_arg(&self) -> Arg<'_> {
                Arg::Int(i64::try_from(*self).unwrap_or(i64::MAX))
            }
        }
    )*};
}
int_arg!(i8, i16, i32, i64, isize, u8, u16, u32, u64, usize);

/// The text for `key` with its placeholders filled in. A `count` value picks the plural form
/// (`key_zero` for 0 if the language has one, then the language's own form, then `key_other`).
pub fn format(key: &str, args: &[(&str, Arg)]) -> String {
    format_in(active(), key, args)
}

/// [`format`] in `LANGUAGES[lang]`.
pub fn format_in(lang: usize, key: &str, args: &[(&str, Arg)]) -> String {
    let count = args.iter().find_map(|(n, a)| match (n, a) {
        (&"count", Arg::Int(c)) => Some(*c),
        _ => None,
    });
    let template = match count {
        Some(n) => plural_template(lang, key, n),
        None => get_in(lang, key),
    };
    fill(template, args, lang)
}

fn plural_template(lang: usize, key: &str, n: i64) -> &'static str {
    let pick = |l: usize| -> Option<&'static str> {
        let tag = LANGUAGES.get(l)?.tag;
        let zero = if n == 0 { find(l, &format!("{key}_zero")) } else { None };
        zero.or_else(|| find(l, &format!("{key}{}", plural::category(tag, n).suffix()))).or_else(|| find(l, &format!("{key}_other")))
    };
    pick(lang).or_else(|| pick(0)).or_else(|| find(lang, key)).or_else(|| find(0, key)).unwrap_or_else(|| missing(&format!("{key}_other")))
}

fn fill(template: &str, args: &[(&str, Arg)], lang: usize) -> String {
    let mut out = String::with_capacity(template.len() + 16);
    let mut rest = template;
    while let Some(open) = rest.find("{{") {
        out.push_str(&rest[..open]);
        let after = &rest[open + 2..];
        let Some(close) = after.find("}}") else {
            out.push_str(&rest[open..]);
            return out;
        };
        let name = after[..close].trim();
        match args.iter().find(|(n, _)| *n == name) {
            Some((_, Arg::Int(v))) if name == "count" => out.push_str(&fmt::int_in(lang, *v)),
            Some((_, a)) => out.push_str(&a.to_string()),
            None => out.push_str(&rest[open..open + 2 + close + 2]),
        }
        rest = &after[close + 2..];
    }
    out.push_str(rest);
    out
}

/// The `{{names}}` in a text, for the key checks.
pub fn placeholders(text: &str) -> Vec<String> {
    let mut v = Vec::new();
    let mut rest = text;
    while let Some(open) = rest.find("{{") {
        let after = &rest[open + 2..];
        let Some(close) = after.find("}}") else { break };
        v.push(after[..close].trim().to_string());
        rest = &after[close + 2..];
    }
    v.sort();
    v.dedup();
    v
}

/// `t!("key")` gives the word in the language in use (`&'static str`); `t!("key", name = value, ...)` fills in
/// `{{name}}` and gives a `String`. A `count = n` value picks the plural form. Keys are string literals, so the
/// key test can find every one in the code.
#[macro_export]
macro_rules! t {
    ($key:literal) => {
        $crate::i18n::get($key)
    };
    ($key:literal, $($name:ident = $val:expr),+ $(,)?) => {
        $crate::i18n::format($key, &[$((stringify!($name), $crate::i18n::ToArg::to_arg(&$val))),+])
    };
}

#[cfg(test)]
mod tests {
    use super::*;

    fn idx(tag: &str) -> Option<&'static str> {
        resolve(tag).map(|i| LANGUAGES[i].tag)
    }

    #[test]
    fn a_review_goes_stale_when_the_english_changes() {
        assert_eq!(english_hash(""), "811c9dc5");
        assert_eq!(english_hash("Wear"), english_hash("Wear"));
        assert_ne!(english_hash("Away"), english_hash("Offline"));
        let words = HashMap::from([("party.member.away", "Abwesend"), ("skins.wear", "Tragen")]);
        let reviewed = BTreeMap::from([
            ("party.member.away".to_string(), english_hash("Away")),
            ("skins.wear".to_string(), english_hash("Wear")),
        ]);
        let before = HashMap::from([("party.member.away", "Away"), ("skins.wear", "Wear")]);
        assert_eq!(still_reviewed(&before, &words, &reviewed), 2);
        // the English changed: that review counts as a draft again
        let after = HashMap::from([("party.member.away", "Offline"), ("skins.wear", "Wear")]);
        assert_eq!(still_reviewed(&after, &words, &reviewed), 1);
        // a key just marked (no hash yet) and a key the language lacks don't count
        let marked = BTreeMap::from([("skins.wear".to_string(), String::new()), ("skins.worn".to_string(), english_hash("Worn"))]);
        assert_eq!(still_reviewed(&HashMap::from([("skins.wear", "Wear"), ("skins.worn", "Worn")]), &words, &marked), 0);
    }

    #[test]
    fn tags_resolve_to_a_file_or_english() {
        assert_eq!(idx("de"), Some("de"));
        assert_eq!(idx("de-AT"), Some("de"));
        assert_eq!(idx("de_CH.UTF-8"), Some("de"));
        assert_eq!(idx("en-GB"), Some("en"));
        assert_eq!(idx("es-419"), Some("es"));
        assert_eq!(idx("fr-CA"), Some("fr"));
        assert_eq!(idx("pt-BR"), Some("pt-BR"));
        assert_eq!(idx("pt_BR"), Some("pt-BR"));
        assert_eq!(idx("pt-PT"), None);
        assert_eq!(idx("pt"), None);
        assert_eq!(idx("zh-CN"), Some("zh-Hans"));
        assert_eq!(idx("zh-Hans-CN"), Some("zh-Hans"));
        assert_eq!(idx("zh"), Some("zh-Hans"));
        assert_eq!(idx("zh-TW"), None);
        assert_eq!(idx("zh-Hant-HK"), None);
        assert_eq!(idx("ja-JP"), Some("ja"));
        assert_eq!(idx("ru-RU"), Some("ru"));
        assert_eq!(idx("pl-PL"), Some("pl"));
        assert_eq!(idx("ko-KR"), None);
        assert_eq!(idx("C"), None);
        assert_eq!(idx("POSIX"), None);
        assert_eq!(idx(""), None);
    }

    #[test]
    fn placeholders_fill_and_unknown_ones_stay() {
        let a = [("name", "Nova".to_arg()), ("n", 3.to_arg())];
        assert_eq!(fill("Hi {{name}}, {{ n }} new · {{other}}", &a, 0), "Hi Nova, 3 new · {{other}}");
        assert_eq!(fill("no end {{name", &a, 0), "no end {{name");
        assert_eq!(placeholders("{{b}} and {{a}} and {{ b }}"), vec!["a".to_string(), "b".to_string()]);
    }

    #[test]
    fn count_is_grouped_like_the_language() {
        let de = resolve("de").unwrap();
        assert_eq!(fill("{{count}} Dateien", &[("count", 12345.to_arg())], de), "12.345 Dateien");
        assert_eq!(fill("{{count}} files", &[("count", 12345.to_arg())], 0), "12,345 files");
    }

    #[test]
    fn english_falls_back_for_missing_words() {
        let ja = resolve("ja").unwrap();
        assert!(!installed(ja));
        // not downloaded: English
        assert_eq!(get_in(ja, "language.title"), get_in(0, "language.title"));
        assert!(!install_pack(ja, "not json", Progress::default()));
        assert!(!install_pack(ja, r#"{"a": {"nested": 1}}"#, Progress::default()));
        assert!(!install_pack(0, "{}", Progress::default()), "English is built in");
        assert!(!installed(ja));
        assert!(install_pack(ja, r#"{"language.title": "言語"}"#, Progress { translated: 96, reviewed: 0 }));
        assert!(installed(ja));
        assert_eq!(get_in(ja, "language.title"), "言語");
        assert_eq!(progress(ja), Progress { translated: 96, reviewed: 0 });
        // a word the pack lacks shows in English
        assert_eq!(get_in(ja, "language.footer"), get_in(0, "language.footer"));
        assert_eq!(get_in(ja, "no.such.key"), get_in(0, "no.such.key"));
        assert!(get_in(0, "no.such.key").contains("no.such.key"));
    }

    #[test]
    fn a_language_without_its_pack_stays_english() {
        let ru = resolve("ru").unwrap();
        assert_eq!(wanted("ru"), Some(ru));
        assert_eq!(wanted("en"), None);
        assert_eq!(progress_known(ru), None);
        set_progress(ru, Progress { translated: 98, reviewed: 0 });
        assert_eq!(progress(ru).translated, 98);
        assert!(!installed(ru));
    }

    #[test]
    fn english_is_complete_and_every_language_has_its_name() {
        assert_eq!(progress(0), Progress { translated: 100, reviewed: 100 });
        assert!(installed(0));
        for l in LANGUAGES {
            assert!(!get_in(0, &format!("language.name.{}", l.tag)).contains('⟦'), "{}", l.tag);
        }
    }
}
