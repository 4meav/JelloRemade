//! The Jello data (boards L1–L4): the parts of the launcher and the client that change without a new release.
//!
//! One GitHub release with the fixed tag `data` holds an index, `jello-data.json` (schema `jello-data/1`), and the
//! part files it names, each with its SHA-256 and size: the add-on list per Minecraft version (`addons`), the Home
//! "What's new" card (`news`), short notices and pulled versions (`notices`), the client's server rules
//! (`server_rules`) and its plugin store (`plugins`), both read by the client, and the language packs (`lang`, for the
//! launcher and the client). Only text and lists come this way, never code, and every file is checked against the index
//! before it is used.
//!
//! The launcher reads the index when it starts (in the background), on Check now and on Mods Refresh. Files go to a
//! cache shared with the client (`JELLO_DATA_CACHE`, else the system's cache folder + `Jello/data`), written to a
//! `.part` file first and renamed, so neither program reads half a file. Offline, the last good copy is used, else
//! what is built in (English, the client release's add-on list, the built-in version list, the built-in card).
//!
//! `JELLO_DATA_URL` reads the index from somewhere else (a loopback server, or a `file:` folder). Snapshots and
//! `JELLO_FAKE_UPDATE` never touch the network (they read a cache only when `JELLO_DATA_CACHE` names one).
use crate::backend::Backend;
use crate::updater::{AddonList, VERSION, hex, is_newer};
use jello_core::i18n::{self, LANGUAGES, Progress};
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;
use std::io::Write;
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::mpsc::{Receiver, TryRecvError};
use std::time::Duration;

/// Where the index lives: a fixed address, no API call, no rate limit.
pub const INDEX_URL: &str = "https://github.com/4meav/JelloRemade/releases/download/data/jello-data.json";
/// The index's file name (in the release and in the cache).
pub const INDEX_FILE: &str = "jello-data.json";
const SCHEMA: &str = "jello-data/1";
const MAX_INDEX: u64 = 256 << 10;
const MAX_PART: u64 = 4 << 20;
/// Links in news and notices go to the project's own pages, nowhere else.
pub const REPO_PAGES: &str = "https://github.com/4meav/JelloRemade/";
/// The hosts the data comes from: the release, and GitHub's file hosts it sends the download on to.
const HOSTS: [&str; 3] = ["github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com"];

// ---- the index ------------------------------------------------------------------------------------

/// One file the index names. Which fields mean something depends on `kind`; unknown fields are ignored.
#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct Part {
    pub kind: String,
    pub file: String,
    pub sha256: String,
    pub size: u64,
    /// The day it last changed, `2026-12-20`.
    pub changed: String,
    /// `addons`: the Minecraft version, and the oldest client tested with those files.
    pub minecraft: String,
    pub client_min: String,
    /// `server_rules`: the rules' own revision.
    pub revision: u64,
    /// `lang`: `launcher` or `client`, the language tag, the oldest app version the pack fits, and how far it is.
    pub app: String,
    pub tag: String,
    pub app_min: String,
    pub done: u8,
    pub reviewed: u8,
}

impl Part {
    /// A part Jello will read: one plain file name, a SHA-256 and a size it accepts, and the fields its kind needs.
    fn usable(&self) -> bool {
        let kind_ok = match self.kind.as_str() {
            "addons" => jello_core::versions::is_version_number(&self.minecraft),
            "lang" => !self.tag.is_empty() && self.tag.len() <= 16 && self.tag.chars().all(|c| c.is_ascii_alphanumeric() || c == '-'),
            _ => true,
        };
        kind_ok && safe_name(&self.file) && is_sha256(&self.sha256) && self.size > 0 && self.size <= MAX_PART
    }

    /// The bytes are this part: its size, then its SHA-256.
    pub fn checks(&self, bytes: &[u8]) -> bool {
        bytes.len() as u64 == self.size && sha256(bytes) == self.sha256
    }

    /// A language pack's progress, as the pickers show it.
    pub fn progress(&self) -> Progress {
        Progress { translated: self.done.min(100), reviewed: self.reviewed.min(100) }
    }
}

/// `jello-data.json`.
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct Index {
    pub revision: u64,
    /// The day it was published, `2026-12-22`.
    pub published: String,
    pub parts: Vec<Part>,
}

impl Index {
    /// Read an index. A part with an odd name, hash or size is dropped (the last good copy, or what is built in,
    /// stays for it); unknown kinds are kept but nothing reads them. One `addons` part per Minecraft version.
    pub fn parse(bytes: &[u8]) -> Result<Index, String> {
        let v: serde_json::Value = serde_json::from_slice(bytes).map_err(|e| format!("the index is not JSON ({e})"))?;
        if v.get("schema").and_then(|s| s.as_str()) != Some(SCHEMA) {
            return Err("the index is not jello-data/1".into());
        }
        let mut parts: Vec<Part> = Vec::new();
        for p in v.get("parts").and_then(|p| p.as_array()).into_iter().flatten() {
            let Ok(mut p) = serde_json::from_value::<Part>(p.clone()) else { continue };
            p.sha256 = p.sha256.to_ascii_lowercase();
            if !p.usable() {
                eprintln!("jello data: part {:?} ({}) left out", p.file, p.kind);
                continue;
            }
            if p.kind == "addons" && parts.iter().any(|q| q.kind == "addons" && q.minecraft == p.minecraft) {
                continue;
            }
            parts.push(p);
        }
        Ok(Index {
            revision: v.get("revision").and_then(|r| r.as_u64()).unwrap_or(0),
            published: v.get("published").and_then(|p| p.as_str()).unwrap_or("").to_string(),
            parts,
        })
    }

    /// The first part of `kind`.
    pub fn part(&self, kind: &str) -> Option<&Part> {
        self.parts.iter().find(|p| p.kind == kind)
    }

    /// The launcher's language pack for `tag`, when it fits this launcher.
    pub fn lang(&self, tag: &str) -> Option<&Part> {
        self.parts.iter().find(|p| p.kind == "lang" && p.app == "launcher" && p.tag == tag && !is_newer(&p.app_min, VERSION))
    }
}

/// A part file name: one plain name, no folders, never the index's own.
pub fn safe_name(n: &str) -> bool {
    !n.is_empty()
        && n.len() <= 120
        && !n.starts_with('.')
        && !n.contains("..")
        && n != INDEX_FILE
        && n.ends_with(".json")
        && n.chars().all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '-' | '_'))
}

fn is_sha256(s: &str) -> bool {
    s.len() == 64 && s.bytes().all(|b| b.is_ascii_hexdigit())
}

pub fn sha256(b: &[u8]) -> String {
    hex(ring::digest::digest(&ring::digest::SHA256, b).as_ref())
}

// ---- the parts the launcher reads -----------------------------------------------------------------

/// Text by language tag; `en` is always there.
pub type Words = BTreeMap<String, String>;

/// The words for the language in use, else English.
pub fn pick(w: &Words) -> &str {
    let tag = i18n::language().tag;
    w.get(tag).filter(|s| !s.trim().is_empty()).or_else(|| w.get("en")).map_or("", String::as_str)
}

fn has_english(w: &Words) -> bool {
    w.get("en").is_some_and(|s| !s.trim().is_empty())
}

/// A link Jello opens: the project's own pages only.
pub fn link_ok(l: &str) -> bool {
    l.starts_with(REPO_PAGES) && l.len() < 300 && !l.contains(|c: char| c.is_whitespace() || matches!(c, '"' | '<' | '>' | '\\'))
}

/// `news.json` (`jello-news/1`): the Home "What's new" card.
#[derive(Clone, Debug, Default, PartialEq, Eq, Deserialize)]
pub struct News {
    #[serde(default)]
    pub id: String,
    pub headline: Words,
    pub text: Words,
    #[serde(default)]
    pub link: String,
}

impl News {
    pub fn parse(bytes: &[u8]) -> Option<News> {
        let v: serde_json::Value = serde_json::from_slice(bytes).ok()?;
        if v.get("schema").and_then(|s| s.as_str()) != Some("jello-news/1") {
            return None;
        }
        let n: News = serde_json::from_value(v).ok()?;
        (has_english(&n.headline) && has_english(&n.text)).then_some(n)
    }

    /// "Read more" opens this, when it is one of the project's pages.
    pub fn link(&self) -> Option<&str> {
        link_ok(&self.link).then_some(self.link.as_str())
    }
}

/// A short message (board L3): a blue banner (`info`) or an orange one (`warning`).
#[derive(Clone, Debug, Default, PartialEq, Eq, Deserialize)]
#[serde(default)]
pub struct Notice {
    pub id: String,
    pub level: String,
    pub title: Words,
    pub text: Words,
    /// Empty: every system; else `windows`, `mac`, `linux`.
    pub platforms: Vec<String>,
    /// Version ranges: empty (all), `>=a`, `<b` or `>=a <b`.
    pub launcher: String,
    pub client: String,
    pub link: String,
}

impl Notice {
    pub fn warning(&self) -> bool {
        self.level == "warning"
    }

    /// Shown here: this system, this launcher, and the selected profile's client (`None`: none installed yet).
    pub fn applies(&self, platform: &str, launcher: &str, client: Option<&str>) -> bool {
        on_platform(&self.platforms, platform) && in_range(&self.launcher, Some(launcher)) && in_range(&self.client, client)
    }

    pub fn link(&self) -> Option<&str> {
        link_ok(&self.link).then_some(self.link.as_str())
    }
}

/// A version marked broken: never installed or offered.
#[derive(Clone, Debug, Default, PartialEq, Eq, Deserialize)]
#[serde(default)]
pub struct Pulled {
    /// `client` or `launcher`.
    pub app: String,
    pub version: String,
    pub platforms: Vec<String>,
    pub reason: Words,
}

/// `notices.json` (`jello-notices/1`).
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct Notices {
    pub notices: Vec<Notice>,
    pub pulled: Vec<Pulled>,
}

impl Notices {
    /// Read the file; an entry Jello can't read is left out, the others stay.
    pub fn parse(bytes: &[u8]) -> Option<Notices> {
        let v: serde_json::Value = serde_json::from_slice(bytes).ok()?;
        if v.get("schema").and_then(|s| s.as_str()) != Some("jello-notices/1") {
            return None;
        }
        let list = |k: &str| v.get(k).and_then(|l| l.as_array()).cloned().unwrap_or_default();
        let notices = list("notices")
            .into_iter()
            .filter_map(|n| serde_json::from_value::<Notice>(n).ok())
            .filter(|n| !n.id.is_empty() && n.id.len() <= 80 && matches!(n.level.as_str(), "info" | "warning") && has_english(&n.title))
            .collect();
        let pulled = list("pulled")
            .into_iter()
            .filter_map(|p| serde_json::from_value::<Pulled>(p).ok())
            .filter(|p| matches!(p.app.as_str(), "client" | "launcher") && !p.version.trim().is_empty())
            .collect();
        Some(Notices { notices, pulled })
    }
}

/// `windows`, `mac` or `linux`: the system this launcher is for (or shows, with `--platform`).
pub fn platform() -> &'static str {
    match crate::selfbuild::shown().os {
        "macos" => "mac",
        "linux" => "linux",
        _ => "windows",
    }
}

pub fn on_platform(list: &[String], p: &str) -> bool {
    list.is_empty() || list.iter().any(|x| x.eq_ignore_ascii_case(p))
}

/// Is `v` in `range` (empty: every version; else `>=a`, `<b` or both)? A range Jello can't read, or no version to
/// compare, matches nothing.
pub fn in_range(range: &str, v: Option<&str>) -> bool {
    let r = range.trim();
    if r.is_empty() {
        return true;
    }
    let Some(v) = v else { return false };
    r.split_whitespace().all(|t| {
        if let Some(a) = t.strip_prefix(">=") {
            !a.is_empty() && !is_newer(a, v)
        } else if let Some(b) = t.strip_prefix('<') {
            !b.is_empty() && is_newer(b, v)
        } else {
            false
        }
    })
}

/// What the launcher uses from the data: the last good copy of each part.
#[derive(Clone, Debug, Default)]
pub struct Data {
    pub index: Option<Index>,
    /// Per Minecraft version: its part and its add-on list.
    pub addons: BTreeMap<String, (Part, AddonList)>,
    pub news: Option<(Part, News)>,
    pub notices: Option<(Part, Notices)>,
}

impl Data {
    /// Take a new index and the part files that arrived. A part that came and checks out replaces the copy kept;
    /// one that didn't come keeps it; a kind the index no longer names goes (back to what is built in). Returns
    /// true when an add-on list changed.
    pub fn take(&mut self, index: Index, files: &BTreeMap<String, Vec<u8>>) -> bool {
        let local = crate::updater::local_api();
        let mut changed = false;
        let before = self.addons.len();
        self.addons.retain(|mc, _| index.parts.iter().any(|p| p.kind == "addons" && p.minecraft == *mc));
        changed |= self.addons.len() != before;
        for p in index.parts.iter().filter(|p| p.kind == "addons") {
            let Some(bytes) = files.get(&p.file) else { continue };
            match AddonList::parse(bytes, local.as_deref()) {
                Ok(list) if list.minecraft == p.minecraft => {
                    if self.addons.get(&p.minecraft).is_none_or(|(_, old)| *old != list) {
                        changed = true;
                    }
                    self.addons.insert(p.minecraft.clone(), (p.clone(), list));
                }
                Ok(_) => eprintln!("jello data: {} is not the list for Minecraft {}", p.file, p.minecraft),
                Err(e) => eprintln!("jello data: {} left out: {e:?}", p.file),
            }
        }
        match index.part("news") {
            None => self.news = None,
            Some(p) => {
                if let Some(n) = files.get(&p.file).and_then(|b| News::parse(b)) {
                    self.news = Some((p.clone(), n));
                }
            }
        }
        match index.part("notices") {
            None => self.notices = None,
            Some(p) => {
                if let Some(n) = files.get(&p.file).and_then(|b| Notices::parse(b)) {
                    self.notices = Some((p.clone(), n));
                }
            }
        }
        self.index = Some(index);
        changed
    }

    /// Per Minecraft version: the oldest client its add-on list was tested with, and the list.
    pub fn addon_lists(&self) -> BTreeMap<String, (String, AddonList)> {
        self.addons.iter().map(|(mc, (p, l))| (mc.clone(), (p.client_min.clone(), l.clone()))).collect()
    }

    /// The pulled versions of `app` (`client` or `launcher`) on this system.
    pub fn pulled(&self, app: &str) -> Vec<String> {
        self.pulled_entries(app).map(|p| p.version.clone()).collect()
    }

    fn pulled_entries<'a>(&'a self, app: &'a str) -> impl Iterator<Item = &'a Pulled> + 'a {
        self.notices.iter().flat_map(|(_, n)| &n.pulled).filter(move |p| p.app == app && on_platform(&p.platforms, platform()))
    }

    /// Why `version` of `app` was pulled, when it was (on this system).
    pub fn pulled_reason<'a>(&'a self, app: &'a str, version: &str) -> Option<&'a Pulled> {
        self.pulled_entries(app).find(|p| p.version == version)
    }

    /// The notices for this system, this launcher and the selected profile's client, not hidden with ×.
    pub fn notices_for(&self, client: Option<&str>, hidden: &[String]) -> Vec<&Notice> {
        self.notices.iter().flat_map(|(_, n)| &n.notices).filter(|n| !hidden.contains(&n.id) && n.applies(platform(), VERSION, client)).collect()
    }
}

// ---- the cache ------------------------------------------------------------------------------------

/// `JELLO_DATA_CACHE`, else the system's cache folder + `Jello/data` (shared with the client).
pub fn cache_dir() -> Option<PathBuf> {
    cache_dir_from(std::env::var_os("JELLO_DATA_CACHE"), dirs::cache_dir())
}

fn cache_dir_from(env: Option<std::ffi::OsString>, system: Option<PathBuf>) -> Option<PathBuf> {
    match env {
        Some(v) if !v.is_empty() => Some(PathBuf::from(v)),
        _ => system.map(|c| c.join("Jello").join("data")),
    }
}

/// The cached copy of `p`, checked. A file that fails the check is deleted (it is fetched again).
pub fn read_checked(dir: &Path, p: &Part) -> Option<Vec<u8>> {
    let path = dir.join(&p.file);
    let bytes = std::fs::read(&path).ok()?;
    if p.checks(&bytes) {
        return Some(bytes);
    }
    eprintln!("jello data: {} in the cache doesn't match the index; fetching it again", p.file);
    let _ = std::fs::remove_file(&path);
    None
}

/// `<file>.<pid>-<nanos>.part`: never the name another write (this app's or the client's) is using.
fn part_name(file: &str) -> String {
    let nanos = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_or(0, |d| d.as_nanos());
    format!("{file}.{}-{nanos}.part", std::process::id())
}

/// Write `name` in the cache: to a `.part` file, then renamed, so nobody reads half of it.
fn write_atomic(dir: &Path, name: &str, bytes: &[u8]) -> std::io::Result<()> {
    std::fs::create_dir_all(dir)?;
    let part = dir.join(part_name(name));
    let r = (|| {
        let mut f = std::fs::File::create(&part)?;
        f.write_all(bytes)?;
        f.sync_all()?;
        drop(f);
        std::fs::rename(&part, dir.join(name))
    })();
    if r.is_err() {
        let _ = std::fs::remove_file(&part);
    }
    r
}

/// Files of an older revision (a day after the index stopped naming them) and `.part` files left by a write that
/// never finished.
fn tidy(dir: &Path, index: &Index) {
    let Ok(rd) = std::fs::read_dir(dir) else { return };
    for e in rd.flatten() {
        let name = e.file_name().to_string_lossy().into_owned();
        let old = e.metadata().and_then(|m| m.modified()).ok().and_then(|t| t.elapsed().ok()).is_some_and(|age| age > Duration::from_secs(24 * 3600));
        let stale = name.ends_with(".part") || (name.ends_with(".json") && name != INDEX_FILE && !index.parts.iter().any(|p| p.file == name));
        if old && stale && e.path().is_file() {
            let _ = std::fs::remove_file(e.path());
        }
    }
}

/// The last good index in the cache and the launcher's parts it names that are there and check out.
pub fn load_cache(dir: &Path) -> Option<(Index, BTreeMap<String, Vec<u8>>)> {
    let path = dir.join(INDEX_FILE);
    if std::fs::metadata(&path).ok()?.len() > MAX_INDEX {
        return None;
    }
    let index = Index::parse(&std::fs::read(&path).ok()?).map_err(|e| eprintln!("jello data: cached index: {e}")).ok()?;
    let files = index.parts.iter().filter(|p| eager(p)).filter_map(|p| Some((p.file.clone(), read_checked(dir, p)?))).collect();
    Some((index, files))
}

/// The parts every check fetches (language packs only when wanted).
fn eager(p: &Part) -> bool {
    matches!(p.kind.as_str(), "addons" | "news" | "notices")
}

// ---- fetching -------------------------------------------------------------------------------------

/// Why the data could not be fetched.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Fail {
    Offline,
    Server(u16),
    Bad(String),
}

/// Where the data comes from.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Source {
    /// The index's address; the parts are next to it.
    Web(String),
    /// A folder holding the index and the parts (`JELLO_DATA_URL=file:...`).
    Folder(PathBuf),
}

impl Source {
    /// GitHub, or `JELLO_DATA_URL`.
    pub fn from_env() -> Source {
        match std::env::var("JELLO_DATA_URL") {
            Ok(v) if !v.trim().is_empty() => Source::parse(&v).unwrap_or_else(|| {
                eprintln!("jello data: JELLO_DATA_URL is neither a file: folder nor an address Jello reads from; using GitHub");
                Source::Web(INDEX_URL.into())
            }),
            _ => Source::Web(INDEX_URL.into()),
        }
    }

    /// `file:` + a folder (`file:///D:/data/`, `file:/home/me/data`), or an allowed address (of the index, or of
    /// its folder when it ends with `/`).
    pub fn parse(v: &str) -> Option<Source> {
        let v = v.trim();
        if let Some(rest) = v.strip_prefix("file:") {
            let p = rest.strip_prefix("//").unwrap_or(rest);
            // file:///D:/x
            let p = if p.len() > 2 && p.starts_with('/') && p.as_bytes()[2] == b':' { &p[1..] } else { p };
            return (!p.is_empty()).then(|| Source::Folder(PathBuf::from(p)));
        }
        if !allowed(v) {
            return None;
        }
        Some(Source::Web(if v.ends_with('/') { format!("{v}{INDEX_FILE}") } else { v.to_string() }))
    }

    /// The address of `name`: the index itself, or a part next to it.
    fn url(index: &str, name: &str) -> String {
        if name == INDEX_FILE {
            return index.to_string();
        }
        let base = index.rfind('/').map_or(index, |i| &index[..=i]);
        format!("{base}{name}")
    }

    /// The file `name`, at most `max` bytes; `progress` counts the bytes so far.
    async fn get(&self, client: &reqwest::Client, name: &str, max: u64, progress: Option<&AtomicU64>) -> Result<Vec<u8>, Fail> {
        match self {
            Source::Folder(d) => {
                let b = tokio::fs::read(d.join(name)).await.map_err(|e| Fail::Bad(format!("{name}: {e}")))?;
                if b.len() as u64 > max {
                    return Err(Fail::Bad(format!("{name} is too big")));
                }
                if let Some(p) = progress {
                    p.store(b.len() as u64, Ordering::Relaxed);
                }
                Ok(b)
            }
            Source::Web(index) => {
                let url = Self::url(index, name);
                if !allowed(&url) {
                    return Err(Fail::Bad(format!("{url} is not an address Jello reads from")));
                }
                let mut resp = client.get(&url).send().await.map_err(net)?;
                if !resp.status().is_success() {
                    return Err(Fail::Server(resp.status().as_u16()));
                }
                let mut out = Vec::new();
                while let Some(chunk) = resp.chunk().await.map_err(net)? {
                    if (out.len() + chunk.len()) as u64 > max {
                        return Err(Fail::Bad(format!("{name} is bigger than it should be")));
                    }
                    out.extend_from_slice(&chunk);
                    if let Some(p) = progress {
                        p.store(out.len() as u64, Ordering::Relaxed);
                    }
                }
                Ok(out)
            }
        }
    }
}

fn net(e: reqwest::Error) -> Fail {
    if e.is_connect() || e.is_timeout() || e.is_request() { Fail::Offline } else { Fail::Bad(e.to_string()) }
}

/// The data's own hosts over https, or a loopback test server.
pub fn allowed(url: &str) -> bool {
    let Some((scheme, rest)) = url.split_once("://") else { return false };
    let host = rest.split(['/', '?', '#']).next().unwrap_or("");
    if host.contains('@') || rest.contains('\\') {
        return false;
    }
    match scheme {
        "https" => HOSTS.contains(&host),
        "http" => ["127.0.0.1:", "localhost:", "[::1]:"].iter().any(|l| host.strip_prefix(l).is_some_and(|port| !port.is_empty() && port.bytes().all(|b| b.is_ascii_digit()))),
        _ => false,
    }
}

/// A generic client name only: no machine, user or account details go in a request. A redirect off the data's
/// hosts ends the request.
fn http() -> reqwest::Client {
    let policy = reqwest::redirect::Policy::custom(|a| {
        if a.previous().len() > 5 {
            a.error("too many redirects")
        } else if allowed(a.url().as_str()) {
            a.follow()
        } else {
            a.error("redirect away from GitHub")
        }
    });
    reqwest::Client::builder()
        .user_agent(format!("jello-launcher/{VERSION}"))
        .redirect(policy)
        .connect_timeout(Duration::from_secs(8))
        .timeout(Duration::from_secs(30))
        .build()
        .unwrap_or_default()
}

/// The part `p`: from the cache when it is there and checks out, else fetched, checked and cached.
pub async fn get_part(src: &Source, client: &reqwest::Client, dir: Option<&Path>, p: &Part, progress: Option<&AtomicU64>) -> Result<Vec<u8>, Fail> {
    if let Some(d) = dir
        && let Some(b) = read_checked(d, p)
    {
        if let Some(pr) = progress {
            pr.store(b.len() as u64, Ordering::Relaxed);
        }
        return Ok(b);
    }
    let b = src.get(client, &p.file, p.size, progress).await?;
    if !p.checks(&b) {
        return Err(Fail::Bad(format!("{} doesn't match the index", p.file)));
    }
    if let Some(d) = dir
        && let Err(e) = write_atomic(d, &p.file, &b)
    {
        eprintln!("jello data: could not keep {}: {e}", p.file);
    }
    Ok(b)
}

/// What one check brought.
#[derive(Debug)]
pub struct Fetched {
    pub index: Index,
    /// The part files that arrived and check out, by file name.
    pub files: BTreeMap<String, Vec<u8>>,
}

/// One check: the index, then the add-on lists, news and notices, and the launcher's language packs for `langs`.
/// The index replaces the cached one only when every part it names for the launcher arrived, so the cache never
/// has an index without its files.
pub async fn refresh(src: Source, dir: Option<PathBuf>, langs: Vec<String>) -> Result<Fetched, Fail> {
    let client = http();
    let raw = src.get(&client, INDEX_FILE, MAX_INDEX, None).await?;
    let index = Index::parse(&raw).map_err(Fail::Bad)?;
    let mut files = BTreeMap::new();
    let mut complete = true;
    let wanted: Vec<&Part> = index.parts.iter().filter(|p| eager(p) || langs.iter().any(|t| index.lang(t) == Some(*p))).collect();
    for p in wanted {
        match get_part(&src, &client, dir.as_deref(), p, None).await {
            Ok(b) => {
                files.insert(p.file.clone(), b);
            }
            Err(e) => {
                eprintln!("jello data: {} not fetched: {e:?}", p.file);
                complete &= !eager(p);
            }
        }
    }
    if complete && let Some(d) = &dir {
        match write_atomic(d, INDEX_FILE, &raw) {
            Ok(()) => tidy(d, &index),
            Err(e) => eprintln!("jello data: could not keep the index: {e}"),
        }
    }
    Ok(Fetched { index, files })
}

// ---- the launcher's side --------------------------------------------------------------------------

/// A language pack being fetched (board L4).
struct LangJob {
    lang: usize,
    done: Arc<AtomicU64>,
    total: u64,
    progress: Progress,
    rx: Receiver<Result<Vec<u8>, Fail>>,
}

/// What [`DataState::poll`] saw.
#[derive(Debug, Default, PartialEq, Eq)]
pub struct Polled {
    /// A check finished (with or without the index).
    pub checked: bool,
    /// An add-on list or the pulled versions may have changed: hand them to the updater.
    pub changed: bool,
    /// A language pack was installed (index in `LANGUAGES`).
    pub lang_ready: Option<usize>,
    /// A language pack could not be fetched.
    pub lang_failed: Option<usize>,
}

/// The Jello data in the launcher: the copy in use, the check that runs, and a language pack being fetched.
pub struct DataState {
    pub data: Data,
    src: Option<Source>,
    dir: Option<PathBuf>,
    job: Option<Receiver<Result<Fetched, Fail>>>,
    /// The check that runs was asked for by hand (Check now, Mods Refresh).
    pub manual: bool,
    /// The last check this run: when (unix ms), and whether the index came.
    pub last: Option<(i64, bool)>,
    lang: Option<LangJob>,
    /// The language whose pack could not be fetched last ("Can't download it now").
    pub lang_failed: Option<usize>,
    /// Sample data (`--demo`): a language reads as downloading.
    demo_lang: Option<(usize, u64, u64)>,
}

impl DataState {
    /// The last good copy from the cache, read now (it is small). Snapshots and the sample update source never
    /// touch the network, and read a cache only when `JELLO_DATA_CACHE` names one.
    pub fn new(snapshot: bool) -> DataState {
        let fake = std::env::var("JELLO_FAKE_UPDATE").is_ok() || std::env::var("JELLO_UPDATE_SOURCE").is_ok_and(|v| v.eq_ignore_ascii_case("demo"));
        let offline = snapshot || fake;
        let named = std::env::var_os("JELLO_DATA_CACHE").is_some_and(|v| !v.is_empty());
        let dir = if offline && !named { None } else { cache_dir() };
        let src = (!offline).then(Source::from_env);
        DataState::with(src, dir)
    }

    fn with(src: Option<Source>, dir: Option<PathBuf>) -> DataState {
        let mut s = DataState { data: Data::default(), src, dir, job: None, manual: false, last: None, lang: None, lang_failed: None, demo_lang: None };
        if let Some((index, files)) = s.dir.as_deref().and_then(load_cache) {
            s.data.take(index, &files);
        }
        s.advertise();
        s
    }

    /// The pickers show how far each pack is before it is downloaded.
    fn advertise(&self) {
        let Some(index) = &self.data.index else { return };
        for (i, l) in LANGUAGES.iter().enumerate().skip(1) {
            if let Some(p) = index.lang(l.tag) {
                i18n::set_progress(i, p.progress());
            }
        }
    }

    /// The index names a pack for `LANGUAGES[i]` this launcher can use.
    pub fn lang_part(&self, i: usize) -> Option<&Part> {
        self.data.index.as_ref()?.lang(LANGUAGES.get(i)?.tag)
    }

    /// Put the cached pack of `LANGUAGES[i]` in place now (at start, before the first frame). True when it is in.
    pub fn install_cached(&self, i: usize) -> bool {
        if i18n::installed(i) {
            return true;
        }
        let (Some(p), Some(d)) = (self.lang_part(i), self.dir.as_deref()) else { return false };
        read_checked(d, p).and_then(|b| String::from_utf8(b).ok()).is_some_and(|json| i18n::install_pack(i, &json, p.progress()))
    }

    /// Checks reach the network (not in a snapshot, not with sample updates).
    pub fn online(&self) -> bool {
        self.src.is_some()
    }

    pub fn checking(&self) -> bool {
        self.job.is_some()
    }

    /// The last check this run didn't get the index.
    pub fn failed(&self) -> bool {
        self.last.is_some_and(|(_, ok)| !ok)
    }

    /// Read the index again, in the background; `langs` are the launcher's language packs to fetch with it.
    pub fn refresh(&mut self, backend: &Backend, manual: bool, langs: Vec<String>) {
        let Some(src) = self.src.clone() else { return };
        if self.job.is_some() {
            self.manual |= manual;
            return;
        }
        self.manual = manual;
        self.job = Some(backend.fetch(refresh(src, self.dir.clone(), langs)));
    }

    /// Fetch the pack of `LANGUAGES[i]` (board L4). False when it can't start: no data, no pack for it, or no
    /// network in this run.
    pub fn fetch_lang(&mut self, backend: &Backend, i: usize) -> bool {
        self.lang_failed = None;
        if self.lang.as_ref().is_some_and(|j| j.lang == i) {
            return true;
        }
        let Some(p) = self.lang_part(i).cloned() else { return false };
        let Some(src) = self.src.clone() else {
            // offline runs can still use the cache
            return self.install_cached(i);
        };
        let done = Arc::new(AtomicU64::new(0));
        let (d, dir) = (done.clone(), self.dir.clone());
        let part = p.clone();
        let rx = backend.fetch(async move { get_part(&src, &http(), dir.as_deref(), &part, Some(&d)).await });
        self.lang = Some(LangJob { lang: i, done, total: p.size, progress: p.progress(), rx });
        true
    }

    /// The pack of `LANGUAGES[i]` being fetched: (bytes so far, size).
    pub fn lang_progress(&self, i: usize) -> Option<(u64, u64)> {
        if let Some((l, d, t)) = self.demo_lang
            && l == i
        {
            return Some((d, t));
        }
        self.lang.as_ref().filter(|j| j.lang == i).map(|j| (j.done.load(Ordering::Relaxed).min(j.total), j.total))
    }

    /// A pack is being fetched (the window asks for frames to draw its progress).
    pub fn lang_busy(&self) -> bool {
        self.lang.is_some()
    }

    /// Take what the background tasks brought.
    pub fn poll(&mut self, now_ms: i64) -> Polled {
        let mut out = Polled::default();
        if let Some(rx) = &self.job {
            match rx.try_recv() {
                Err(TryRecvError::Empty) => {}
                Ok(r) => {
                    self.job = None;
                    out.checked = true;
                    match r {
                        Ok(f) => {
                            self.last = Some((now_ms, true));
                            self.data.take(f.index, &f.files);
                            out.changed = true;
                            self.advertise();
                            // a pack that came with the check (the language in use, or the system's on first start)
                            for (i, l) in LANGUAGES.iter().enumerate().skip(1) {
                                let Some(p) = self.data.index.as_ref().and_then(|x| x.lang(l.tag)) else { continue };
                                if let Some(json) = f.files.get(&p.file).and_then(|b| std::str::from_utf8(b).ok())
                                    && i18n::install_pack(i, json, p.progress())
                                {
                                    out.lang_ready = Some(i);
                                }
                            }
                        }
                        Err(e) => {
                            eprintln!("jello data: check failed: {e:?}");
                            self.last = Some((now_ms, false));
                        }
                    }
                }
                Err(TryRecvError::Disconnected) => {
                    self.job = None;
                    self.last = Some((now_ms, false));
                    out.checked = true;
                }
            }
        }
        if let Some(j) = &self.lang {
            let got = match j.rx.try_recv() {
                Err(TryRecvError::Empty) => None,
                Ok(r) => Some(r),
                Err(TryRecvError::Disconnected) => Some(Err(Fail::Offline)),
            };
            if let Some(r) = got {
                let (i, progress) = (j.lang, j.progress);
                self.lang = None;
                match r.ok().and_then(|b| String::from_utf8(b).ok()) {
                    Some(json) if i18n::install_pack(i, &json, progress) => out.lang_ready = Some(i),
                    _ => {
                        self.lang_failed = Some(i);
                        out.lang_failed = Some(i);
                    }
                }
            }
        }
        out
    }

    /// `--demo lang-downloading`: the first language not installed reads as 64 % downloaded.
    /// Sample state for `--demo addons-updated`: as if online and checked a minute ago.
    pub fn demo_checked(&mut self) {
        self.src = Some(Source::Web(INDEX_URL.into()));
        self.last = Some((crate::timefmt::now_ms() - 60_000, true));
    }

    pub fn demo(&mut self, name: &str) -> bool {
        match name {
            "lang-downloading" => {
                let i = (1..LANGUAGES.len()).find(|i| !i18n::installed(*i)).unwrap_or(1);
                let total = self.lang_part(i).map_or(100_000, |p| p.size);
                self.demo_lang = Some((i, total * 64 / 100, total));
                true
            }
            "lang-offline" => {
                self.lang_failed = (1..LANGUAGES.len()).find(|i| !i18n::installed(*i));
                true
            }
            _ => false,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn part(kind: &str, file: &str, body: &[u8]) -> serde_json::Value {
        serde_json::json!({"kind": kind, "file": file, "sha256": sha256(body), "size": body.len(), "changed": "2026-12-20"})
    }

    fn index(parts: Vec<serde_json::Value>) -> Vec<u8> {
        serde_json::to_vec(&serde_json::json!({"schema": "jello-data/1", "revision": 3, "published": "2026-12-22", "parts": parts})).unwrap()
    }

    const NEWS: &[u8] = br#"{"schema":"jello-news/1","id":"via","headline":{"en":"ViaFabricPlus is back","de":"ViaFabricPlus ist zur\u00fcck"},"text":{"en":"Join servers on other versions again."},"link":"https://github.com/4meav/JelloRemade/releases"}"#;

    fn addons(mc: &str) -> Vec<u8> {
        let sha = "a".repeat(64);
        serde_json::to_vec(&serde_json::json!({"schema": "jello-addons/1", "minecraft": mc, "mods": [
            {"id": "viafabricplus", "title": "ViaFabricPlus", "version": "5.2.1", "file": "ViaFabricPlus-5.2.1.jar", "url": "https://cdn.modrinth.com/data/rIC2XJV4/versions/x/ViaFabricPlus-5.2.1.jar", "sha256": sha, "size": 100, "switch": "viafabricplus"}
        ]}))
        .unwrap()
    }

    #[test]
    fn the_index_drops_parts_it_cannot_trust_and_ignores_what_it_does_not_know() {
        let mut odd_hash = part("news", "news.r3.json", NEWS);
        odd_hash["sha256"] = "xyz".into();
        let mut too_big = part("news", "big.r3.json", NEWS);
        too_big["size"] = (MAX_PART + 1).into();
        let mut unknown = part("wallpapers", "walls.r3.json", b"{}");
        unknown["colour"] = "blue".into();
        let mut addons_a = part("addons", "addons-26.4.1.r3.json", b"a");
        addons_a["minecraft"] = "26.4.1".into();
        let mut addons_b = addons_a.clone();
        addons_b["file"] = "addons-26.4.1.r3b.json".into();
        let mut bad_mc = addons_a.clone();
        bad_mc["minecraft"] = "../26".into();
        let bytes = index(vec![
            part("news", "../news.json", NEWS),
            part("news", "sub/news.json", NEWS),
            part("news", "sub\\news.json", NEWS),
            part("news", "jello-data.json", NEWS),
            odd_hash,
            too_big,
            unknown,
            addons_a,
            addons_b,
            bad_mc,
            part("notices", "notices.r3.json", b"{}"),
        ]);
        let i = Index::parse(&bytes).unwrap();
        assert_eq!(i.revision, 3);
        assert_eq!(i.published, "2026-12-22");
        let files: Vec<&str> = i.parts.iter().map(|p| p.file.as_str()).collect();
        assert_eq!(files, ["walls.r3.json", "addons-26.4.1.r3.json", "notices.r3.json"]);
        assert!(Index::parse(br#"{"schema":"jello-data/2","parts":[]}"#).is_err(), "a newer format is not read");
        assert!(Index::parse(b"not json").is_err());
    }

    #[test]
    fn a_part_is_used_only_when_its_size_and_hash_match() {
        let p: Part = serde_json::from_value(part("news", "news.r3.json", NEWS)).unwrap();
        assert!(p.checks(NEWS));
        assert!(!p.checks(&NEWS[1..]));
        let mut other = NEWS.to_vec();
        other[5] ^= 1;
        assert!(!p.checks(&other));
    }

    #[test]
    fn a_language_pack_fits_from_its_app_version() {
        let mut de = part("lang", "lang-launcher-de.r3.json", b"{}");
        de["app"] = "launcher".into();
        de["tag"] = "de".into();
        de["app_min"] = "1.0.0".into();
        de["done"] = 100.into();
        let mut fr = de.clone();
        fr["tag"] = "fr".into();
        fr["file"] = "lang-launcher-fr.r3.json".into();
        fr["app_min"] = "99.0.0".into();
        let mut client = de.clone();
        client["app"] = "client".into();
        client["file"] = "lang-client-de.r3.json".into();
        let i = Index::parse(&index(vec![de, fr, client])).unwrap();
        assert_eq!(i.lang("de").map(|p| p.file.as_str()), Some("lang-launcher-de.r3.json"));
        assert_eq!(i.lang("de").unwrap().progress(), Progress { translated: 100, reviewed: 0 });
        assert!(i.lang("fr").is_none(), "made for a newer launcher");
        assert!(i.lang("ru").is_none());
    }

    #[test]
    fn news_needs_english_and_links_only_to_the_project() {
        let n = News::parse(NEWS).unwrap();
        assert_eq!(n.headline["en"], "ViaFabricPlus is back");
        assert_eq!(n.link(), Some("https://github.com/4meav/JelloRemade/releases"));
        let elsewhere = String::from_utf8_lossy(NEWS).replace("https://github.com/4meav/JelloRemade/releases", "https://example.com/x");
        assert_eq!(News::parse(elsewhere.as_bytes()).unwrap().link(), None);
        assert!(News::parse(br#"{"schema":"jello-news/1","headline":{"de":"x"},"text":{"en":"y"}}"#).is_none());
        assert!(News::parse(br#"{"schema":"jello-news/2","headline":{"en":"x"},"text":{"en":"y"}}"#).is_none());
        assert!(!link_ok("https://github.com/4meav/JelloRemade/a b"));
        assert!(!link_ok("https://github.com/4meav/JelloRemadeX"));
    }

    #[test]
    fn notices_match_system_and_version_ranges() {
        assert!(in_range("", None));
        assert!(in_range(">=6.0.0-beta.5", Some("6.0.0-beta.5")));
        assert!(in_range(">=6.0.0-beta.5", Some("6.0.0")));
        assert!(!in_range(">=6.0.0-beta.5", Some("6.0.0-beta.4")));
        assert!(in_range("<6.0.0", Some("6.0.0-beta.6")));
        assert!(!in_range("<6.0.0", Some("6.0.0")));
        assert!(in_range(">=6.0.0-beta.5 <6.0.0", Some("6.0.0-beta.6")));
        assert!(!in_range(">=6.0.0-beta.5 <6.0.0", Some("6.0.1")));
        assert!(!in_range(">=6.0.0", None), "no client installed: a client range matches nothing");
        assert!(!in_range("~6.0", Some("6.0.0")), "a range Jello can't read matches nothing");
        assert!(on_platform(&[], "mac"));
        assert!(on_platform(&["mac".into()], "mac") && !on_platform(&["mac".into()], "windows"));

        let n = Notices::parse(
            br#"{"schema":"jello-notices/1",
            "notices":[
              {"id":"mac","level":"info","title":{"en":"Hello"},"text":{"en":"t"},"platforms":["mac"],"launcher":">=6.0.0-beta.5","client":"","link":""},
              {"id":"loud","level":"shout","title":{"en":"x"}},
              {"id":"","level":"info","title":{"en":"x"}},
              {"id":"no-en","level":"info","title":{"de":"x"}},
              {"id":"all","level":"warning","title":{"en":"All"},"text":{"en":"t"}}
            ],
            "pulled":[{"app":"client","version":"6.0.0-beta.6","platforms":[],"reason":{"en":"It can crash on Mac."}},{"app":"game","version":"1"}]}"#,
        )
        .unwrap();
        let ids: Vec<&str> = n.notices.iter().map(|n| n.id.as_str()).collect();
        assert_eq!(ids, ["mac", "all"]);
        assert!(n.notices[0].applies("mac", "6.0.0-beta.5", None));
        assert!(!n.notices[0].applies("windows", "6.0.0-beta.5", None));
        assert!(!n.notices[0].applies("mac", "6.0.0-beta.4", None));
        assert!(n.notices[1].warning());
        assert_eq!(n.pulled.len(), 1);
        assert!(Notices::parse(br#"{"schema":"jello-notices/9"}"#).is_none());
    }

    #[test]
    fn taking_a_new_index_keeps_the_last_good_copy_of_a_part_that_did_not_come() {
        let a = addons("26.4.1");
        let mut ap = part("addons", "addons-26.4.1.r3.json", &a);
        ap["minecraft"] = "26.4.1".into();
        ap["client_min"] = "6.0.0-beta.5".into();
        let notices = br#"{"schema":"jello-notices/1","notices":[],"pulled":[{"app":"client","version":"6.0.0-beta.6","reason":{"en":"Crashes."}}]}"#;
        let i3 = Index::parse(&index(vec![ap.clone(), part("news", "news.r3.json", NEWS), part("notices", "notices.r3.json", notices)])).unwrap();
        let files: BTreeMap<String, Vec<u8>> =
            [("addons-26.4.1.r3.json".to_string(), a.clone()), ("news.r3.json".to_string(), NEWS.to_vec()), ("notices.r3.json".to_string(), notices.to_vec())].into();
        let mut d = Data::default();
        assert!(d.take(i3, &files), "a new add-on list");
        assert_eq!(d.addon_lists()["26.4.1"].0, "6.0.0-beta.5");
        assert_eq!(d.news.as_ref().unwrap().1.id, "via");
        assert_eq!(d.pulled("client"), ["6.0.0-beta.6"]);
        assert_eq!(d.pulled_reason("client", "6.0.0-beta.6").map(|p| p.reason["en"].as_str()), Some("Crashes."));
        assert!(d.pulled("launcher").is_empty());

        // revision 4: nothing arrived (offline halfway); what was kept stays
        let mut ap4 = ap.clone();
        ap4["file"] = "addons-26.4.1.r4.json".into();
        let i4 = Index::parse(&index(vec![ap4, part("news", "news.r4.json", NEWS), part("notices", "notices.r4.json", notices)])).unwrap();
        assert!(!d.take(i4, &BTreeMap::new()));
        assert!(d.addons.contains_key("26.4.1") && d.news.is_some() && d.notices.is_some());

        // revision 5 names no news and no list for 26.4.1: back to what is built in
        let i5 = Index::parse(&index(vec![])).unwrap();
        assert!(d.take(i5, &BTreeMap::new()));
        assert!(d.addons.is_empty() && d.news.is_none() && d.notices.is_none());

        // a list for another Minecraft version than its part says is not used
        let mut wrong = part("addons", "addons-26.3.r6.json", &a);
        wrong["minecraft"] = "26.3".into();
        let i6 = Index::parse(&index(vec![wrong])).unwrap();
        d.take(i6, &[("addons-26.3.r6.json".to_string(), a)].into());
        assert!(d.addons.is_empty());
    }

    #[test]
    fn only_the_data_hosts_and_loopback_are_read() {
        assert!(allowed(INDEX_URL));
        assert!(allowed("https://objects.githubusercontent.com/x"));
        assert!(allowed("https://release-assets.githubusercontent.com/x"));
        assert!(allowed("http://127.0.0.1:8765/jello-data.json"));
        assert!(!allowed("http://github.com/x"), "plain http only on loopback");
        assert!(!allowed("https://api.github.com/x"));
        assert!(!allowed("https://example.com/x"));
        assert!(!allowed("https://github.com@example.com/x"));
        assert!(!allowed("http://127.0.0.1/x"));
        assert!(!allowed("file:///x"));
        assert_eq!(Source::url(INDEX_URL, "news.r3.json"), "https://github.com/4meav/JelloRemade/releases/download/data/news.r3.json");
        assert_eq!(Source::url(INDEX_URL, INDEX_FILE), INDEX_URL);
        assert_eq!(Source::parse("file:///D:/data/"), Some(Source::Folder(PathBuf::from("D:/data/"))));
        assert_eq!(Source::parse("file:/srv/data"), Some(Source::Folder(PathBuf::from("/srv/data"))));
        assert_eq!(Source::parse("http://127.0.0.1:9000/"), Some(Source::Web("http://127.0.0.1:9000/jello-data.json".into())));
        assert_eq!(Source::parse("https://example.com/jello-data.json"), None);
    }

    #[test]
    fn the_cache_folder_can_be_moved() {
        assert_eq!(cache_dir_from(Some("D:/c".into()), Some(PathBuf::from("C:/sys"))), Some(PathBuf::from("D:/c")));
        assert_eq!(cache_dir_from(Some("".into()), Some(PathBuf::from("C:/sys"))), Some(PathBuf::from("C:/sys").join("Jello").join("data")));
        assert_eq!(cache_dir_from(None, None), None);
    }

    /// A data folder as `make-release.ps1 -Data` writes it: the index and its parts.
    fn data_folder(dir: &Path, news: &[u8]) {
        let n = part("news", "news.r3.json", news);
        std::fs::write(dir.join("news.r3.json"), news).unwrap();
        let mut de = part("lang", "lang-launcher-de.r3.json", br#"{"language.title":"Sprache"}"#);
        de["app"] = "launcher".into();
        de["tag"] = "de".into();
        de["app_min"] = "1.0.0".into();
        std::fs::write(dir.join("lang-launcher-de.r3.json"), br#"{"language.title":"Sprache"}"#).unwrap();
        std::fs::write(dir.join(INDEX_FILE), index(vec![n, de])).unwrap();
    }

    #[test]
    fn a_check_fills_the_cache_through_part_files_and_a_bad_file_is_refused() {
        let src = tempfile::tempdir().unwrap();
        let cache = tempfile::tempdir().unwrap();
        data_folder(src.path(), NEWS);
        let rt = tokio::runtime::Builder::new_current_thread().enable_all().build().unwrap();
        let f = rt.block_on(refresh(Source::Folder(src.path().into()), Some(cache.path().into()), vec!["de".into()])).unwrap();
        assert_eq!(f.files.len(), 2, "the news and the wanted language");
        let mut names: Vec<String> = std::fs::read_dir(cache.path()).unwrap().flatten().map(|e| e.file_name().to_string_lossy().into_owned()).collect();
        names.sort();
        assert_eq!(names, ["jello-data.json", "lang-launcher-de.r3.json", "news.r3.json"], "no .part file is left");
        let (index, files) = load_cache(cache.path()).unwrap();
        assert_eq!(index.revision, 3);
        assert!(files.contains_key("news.r3.json"));

        // a part that doesn't match its index: not used, and the cached index stays the last good one
        let bad = tempfile::tempdir().unwrap();
        data_folder(bad.path(), NEWS);
        std::fs::write(bad.path().join("news.r3.json"), b"{\"changed\":true}").unwrap();
        let cache2 = tempfile::tempdir().unwrap();
        let f = rt.block_on(refresh(Source::Folder(bad.path().into()), Some(cache2.path().into()), Vec::new())).unwrap();
        assert!(f.files.is_empty());
        assert!(!cache2.path().join(INDEX_FILE).exists(), "an index whose files didn't all arrive is not kept");

        // a cached file that went bad is deleted when read
        std::fs::write(cache.path().join("news.r3.json"), b"broken").unwrap();
        let p = index.part("news").unwrap();
        assert!(read_checked(cache.path(), p).is_none());
        assert!(!cache.path().join("news.r3.json").exists());

        // nowhere to read from
        let gone = rt.block_on(refresh(Source::Folder(src.path().join("missing")), None, Vec::new()));
        assert!(gone.is_err());
    }

    #[test]
    fn the_last_good_copy_is_read_at_start() {
        let src = tempfile::tempdir().unwrap();
        let cache = tempfile::tempdir().unwrap();
        data_folder(src.path(), NEWS);
        let rt = tokio::runtime::Builder::new_current_thread().enable_all().build().unwrap();
        rt.block_on(refresh(Source::Folder(src.path().into()), Some(cache.path().into()), vec!["de".into()])).unwrap();
        // offline (no source): the cache only
        let s = DataState::with(None, Some(cache.path().into()));
        assert_eq!(s.data.news.as_ref().map(|(_, n)| n.id.as_str()), Some("via"));
        assert!(!s.online());
        let de = i18n::resolve("de").unwrap();
        assert_eq!(s.lang_part(de).map(|p| p.file.as_str()), Some("lang-launcher-de.r3.json"));
        assert!(s.install_cached(de));
        assert_eq!(i18n::get_in(de, "language.title"), "Sprache");
        // nothing cached: nothing, and English
        let empty = tempfile::tempdir().unwrap();
        let s = DataState::with(None, Some(empty.path().into()));
        assert!(s.data.index.is_none() && s.data.news.is_none());
    }
}
