//! Jello's own updates. The launcher and the Jello client ship together as one release with one number
//! (Jello 6.0 is launcher 6.0.0 and client 6.0.0), published on the project's GitHub releases page.
//!
//! - **Check**: quietly once a day when the launcher starts (Settings, Updates, "Update automatically"), or when
//!   the user presses Check now. Stable sees releases, Beta also pre-releases. A version that was rolled back is
//!   not offered again until the user checks by hand.
//! - **Download**: in the background after a check finds something (or on "Download now"). Every file is hashed
//!   as it arrives and compared with the SHA-256 the release publishes (GitHub's asset `digest`, or a
//!   `<name>.sha256` asset). A closed launcher leaves `.part` files and resumes them on the next start; Cancel
//!   deletes everything.
//! - **Install**: only on "Restart to update" or when the user quits (see `selfupdate.rs`).
//! - **Client**: the Jello jar and bundled mods listed in the release's `jello-release.json` are swapped into a
//!   profile's mods folder when Play is pressed, never while the game has them open.
//!
//! A release looks like this on GitHub (tag `v6.0.0`, pre-release for Beta):
//! - `jello-launcher-6.0.0-windows-x64.exe` (and `...-mac...` for macOS): the launcher;
//! - `jello-release.json`: [`Manifest`], the client files with their SHA-256 and where they go;
//! - the client files it names (`jello-6.0.0.jar`, `sodium-....jar`, ...);
//! - optionally `<asset>.sha256` files, when GitHub's `digest` is missing;
//! - release notes as bullets: `- **Jello Atlas**: A full-screen map...`.
//!
//! Snapshots and `JELLO_FAKE_UPDATE` use [`FakeSource`] and never touch the network.
use jello_core::UpdateChannel;
use jello_ui::Waker;
use serde::{Deserialize, Serialize};
use std::future::Future;
use std::io::{Read, Write};
use std::path::{Path, PathBuf};
use std::pin::Pin;
use std::sync::mpsc::{Receiver, Sender, channel};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

/// The running Jello version. `JELLO_VERSION` at build time overrides it (development: an "old" build to
/// test updating from).
pub const VERSION: &str = match option_env!("JELLO_VERSION") {
    Some(v) => v,
    None => env!("CARGO_PKG_VERSION"),
};

/// The repository whose releases are Jello's.
const REPO: &str = "4meav/JelloRemade";
/// The release asset that lists the client files.
pub const MANIFEST: &str = "jello-release.json";
const DAY_MS: i64 = 24 * 60 * 60 * 1000;

/// "6.0.0" -> "6.0", "6.0.1" -> "6.0.1", "v6.1.0-beta.1" -> "6.1 beta.1".
pub fn short(v: &str) -> String {
    let v = v.trim().trim_start_matches(['v', 'V']);
    let (core, pre) = v.split_once('-').map_or((v, None), |(c, p)| (c, Some(p)));
    let mut parts: Vec<&str> = core.split('.').collect();
    while parts.len() > 2 && parts.last() == Some(&"0") {
        parts.pop();
    }
    let core = parts.join(".");
    match pre {
        Some(p) => format!("{core} {p}"),
        None => core,
    }
}

/// "6.0.0" -> "6.0": the part that names a Jello generation, for the once-per-version "what's new".
pub fn major_minor(v: &str) -> String {
    let (n, _) = parse_version(v);
    format!("{}.{}", n.first().copied().unwrap_or(0), n.get(1).copied().unwrap_or(0))
}

// ---- release model ---------------------------------------------------------------------------------

/// One bullet of the release notes ("Jello Atlas: A full-screen map...").
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Note {
    pub title: String,
    pub body: String,
}

/// What Jello 6 brings, for the "Jello 6 is here" card (the launcher knows its own notes; a release's notes
/// come from GitHub).
pub fn jello6_notes() -> Vec<Note> {
    let n = |t: &str, b: &str| Note { title: t.into(), body: b.into() };
    vec![
        n("Jello Atlas", "A full-screen map, a better minimap and markers in the game."),
        n("Jello Orbit", "Friends, parties and cosmetics. Optional, off until you join."),
        n("Jello Studio", "Instant replay, an editor and video export."),
        n("A new look", "Pick the classic Jello 5 look or the new Jello 6 look."),
    ]
}

/// A file of a release.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Asset {
    pub name: String,
    pub url: String,
    pub size: u64,
    /// Lowercase hex SHA-256, from GitHub's `digest` or the asset's `.sha256` file. `None`: nobody published one.
    pub sha256: Option<String>,
}

/// A file of the Jello client: the jar or a bundled mod.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct ClientFile {
    /// The release asset's name.
    pub asset: String,
    /// The file name in the profile's mods folder ("jello.jar", "jello-sodium.jar").
    pub install: String,
    /// The bundled mod's key (`jello_core::BUILTIN_MODS`); a profile that turned it off gets no file.
    #[serde(default, rename = "mod")]
    pub mod_key: Option<String>,
    pub sha256: String,
    pub size: u64,
}

/// `jello-release.json`.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Manifest {
    pub schema: String,
    pub version: String,
    /// The Minecraft version the client files are for; other profiles are left alone.
    pub minecraft: String,
    pub client: Vec<ClientFile>,
}

impl Manifest {
    /// Parse and refuse anything that could write outside the mods folder.
    pub fn parse(bytes: &[u8]) -> Result<Manifest, UpdateError> {
        let m: Manifest = serde_json::from_slice(bytes).map_err(|_| UpdateError::BadData("The release's file list could not be read.".into()))?;
        if m.schema != "jello-release/1" {
            return Err(UpdateError::BadData("The release's file list is in a newer format. Update the launcher by hand once.".into()));
        }
        for f in &m.client {
            if !safe_file_name(&f.install) || !f.install.to_ascii_lowercase().ends_with(".jar") || !safe_file_name(&f.asset) || !is_sha256(&f.sha256) {
                return Err(UpdateError::BadData("The release's file list names a file Jello won't write.".into()));
            }
        }
        Ok(m)
    }
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Release {
    /// "6.0.0" (no leading v).
    pub version: String,
    pub notes: Vec<Note>,
    pub prerelease: bool,
    /// The launcher for this computer.
    pub launcher: Asset,
    pub manifest: Option<Manifest>,
    /// Every asset, to find the client files in.
    pub assets: Vec<Asset>,
}

impl Release {
    pub fn asset(&self, name: &str) -> Option<&Asset> {
        self.assets.iter().find(|a| a.name == name)
    }
    pub fn client_size(&self) -> u64 {
        self.manifest.as_ref().map_or(0, |m| m.client.iter().map(|f| f.size).sum())
    }
    pub fn size(&self) -> u64 {
        self.launcher.size + self.client_size()
    }
}

fn safe_file_name(n: &str) -> bool {
    !n.is_empty() && n.len() < 200 && !n.starts_with('.') && !n.contains(['/', '\\', ':', '\0']) && n != ".."
}

fn is_sha256(s: &str) -> bool {
    s.len() == 64 && s.bytes().all(|b| b.is_ascii_hexdigit())
}

/// GitHub's `"sha256:ab12..."`, or the first word of a `.sha256` file (`ab12...  name`).
pub fn parse_sha256(s: &str) -> Option<String> {
    let s = s.trim();
    let s = s.strip_prefix("sha256:").unwrap_or(s);
    let word = s.split_whitespace().next()?.to_ascii_lowercase();
    is_sha256(&word).then_some(word)
}

pub fn hex(b: &[u8]) -> String {
    b.iter().map(|x| format!("{x:02x}")).collect()
}

/// SHA-256 of a file on disk.
pub fn file_sha256(p: &Path) -> std::io::Result<String> {
    let mut f = std::fs::File::open(p)?;
    let mut ctx = ring::digest::Context::new(&ring::digest::SHA256);
    let mut buf = vec![0u8; 1 << 16];
    loop {
        let n = f.read(&mut buf)?;
        if n == 0 {
            break;
        }
        ctx.update(&buf[..n]);
    }
    Ok(hex(ctx.finish().as_ref()))
}

/// Why a check or download did not work.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum UpdateError {
    /// No connection, DNS or timeout.
    Offline,
    /// The server answered, but not with what was asked (rate limit, 5xx, missing repo).
    Server(String),
    /// The answer made no sense, or a file did not arrive whole.
    BadData(String),
    /// A file arrived but did not match its published SHA-256.
    Checksum,
    /// The release published no SHA-256 for a file, so it can't be checked.
    NoChecksum,
}

impl UpdateError {
    pub fn message(&self) -> String {
        match self {
            UpdateError::Offline => "Jello couldn't reach github.com, so it could not look for a new version.".into(),
            UpdateError::Server(m) => format!("GitHub answered with a problem: {m}"),
            UpdateError::BadData(m) => m.clone(),
            UpdateError::Checksum => "The file did not match its checksum, so Jello threw it away before installing it.".into(),
            UpdateError::NoChecksum => "The release has no checksum for this file, so Jello won't install it.".into(),
        }
    }
    /// A download that can't be trusted (as opposed to one that could not be fetched).
    pub fn is_bad_file(&self) -> bool {
        matches!(self, UpdateError::Checksum | UpdateError::NoChecksum)
    }
}

pub type BoxFuture<'a, T> = Pin<Box<dyn Future<Output = T> + Send + 'a>>;
pub type Progress<'a> = &'a (dyn Fn(u64) + Send + Sync);

/// Where updates come from.
pub trait UpdateSource: Send + Sync {
    /// Sample data: the UI says so and nothing is ever installed from it.
    fn is_demo(&self) -> bool {
        false
    }
    /// The newest release on `channel` with a launcher for this computer (Beta also sees pre-releases), its
    /// launcher's SHA-256 and its client file list resolved; `None` when there is none.
    fn latest(&self, channel: UpdateChannel) -> BoxFuture<'_, Result<Option<Release>, UpdateError>>;
    /// The release of exactly `version`, for the client files of the running launcher (a new install has none).
    fn release_of<'a>(&'a self, _version: &'a str) -> BoxFuture<'a, Result<Option<Release>, UpdateError>> {
        Box::pin(async { Ok(None) })
    }
    /// Fetch `asset` to `dest`, resuming `dest.part` if there is one, and check it against `sha256`. Reports bytes
    /// of this file so far.
    fn fetch<'a>(&'a self, asset: &'a Asset, sha256: &'a str, dest: &'a Path, progress: Progress<'a>) -> BoxFuture<'a, Result<(), UpdateError>>;
}

// ---- version compare -------------------------------------------------------------------------------

/// `"v0.2.0-beta.1+build"` -> ([0, 2, 0], Some("beta.1")). Missing or odd parts count as 0; build metadata
/// after `+` is ignored.
fn parse_version(v: &str) -> (Vec<u64>, Option<&str>) {
    let v = v.trim().trim_start_matches(['v', 'V']);
    let v = v.split_once('+').map_or(v, |(a, _)| a);
    let (core, pre) = match v.split_once('-') {
        Some((c, rest)) => (c, Some(rest).filter(|r| !r.is_empty())),
        None => (v, None),
    };
    (core.split('.').map(|p| p.trim().parse().unwrap_or(0)).collect(), pre)
}

/// Semantic Versioning's order of pre-release tags: dot by dot, numbers as numbers and below words, and a tag
/// that is a prefix of another below it ("beta" < "beta.1" < "beta.2" < "beta.10" < "rc.1").
fn pre_cmp(a: &str, b: &str) -> std::cmp::Ordering {
    use std::cmp::Ordering;
    let (mut x, mut y) = (a.split('.'), b.split('.'));
    loop {
        let o = match (x.next(), y.next()) {
            (None, None) => return Ordering::Equal,
            (None, Some(_)) => return Ordering::Less,
            (Some(_), None) => return Ordering::Greater,
            (Some(p), Some(q)) => match (p.parse::<u64>(), q.parse::<u64>()) {
                (Ok(m), Ok(n)) => m.cmp(&n),
                (Ok(_), Err(_)) => Ordering::Less,
                (Err(_), Ok(_)) => Ordering::Greater,
                (Err(_), Err(_)) => p.cmp(q),
            },
        };
        if o != Ordering::Equal {
            return o;
        }
    }
}

/// Is `candidate` a later version than `current`? A prerelease ranks below its release, and prereleases of one
/// version rank by their tag (6.0.0-beta.1 < 6.0.0-beta.2 < 6.0.0).
pub fn is_newer(candidate: &str, current: &str) -> bool {
    let (mut a, pa) = parse_version(candidate);
    let (mut b, pb) = parse_version(current);
    let n = a.len().max(b.len());
    a.resize(n, 0);
    b.resize(n, 0);
    match a.cmp(&b) {
        std::cmp::Ordering::Greater => true,
        std::cmp::Ordering::Less => false,
        std::cmp::Ordering::Equal => match (pa, pb) {
            (None, _) => pb.is_some(),
            (Some(_), None) => false,
            (Some(x), Some(y)) => pre_cmp(x, y) == std::cmp::Ordering::Greater,
        },
    }
}

// ---- files: resume, hash as it arrives, verify --------------------------------------------------------

fn part_of(dest: &Path) -> PathBuf {
    let mut n = dest.file_name().unwrap_or_default().to_os_string();
    n.push(".part");
    dest.with_file_name(n)
}

fn io_err(what: &str) -> impl Fn(std::io::Error) -> UpdateError + '_ {
    move |e| UpdateError::BadData(format!("Could not {what} ({e})."))
}

/// A finished file is there already and matches: nothing to fetch.
async fn already_there(dest: &Path, sha256: &str) -> bool {
    let (d, s) = (dest.to_path_buf(), sha256.to_string());
    tokio::task::spawn_blocking(move || d.is_file() && file_sha256(&d).is_ok_and(|h| h == s)).await.unwrap_or(false)
}

/// The end of every download: compare and move into place, or delete.
fn finish(part: &Path, dest: &Path, got: &str, want: &str) -> Result<(), UpdateError> {
    if got != want {
        let _ = std::fs::remove_file(part);
        eprintln!("update: {} did not match its checksum", dest.display());
        return Err(UpdateError::Checksum);
    }
    let _ = std::fs::remove_file(dest);
    std::fs::rename(part, dest).map_err(io_err("finish the download"))
}

// ---- GitHub Releases -------------------------------------------------------------------------------

/// GitHub's own hosts, plus a loopback address in `JELLO_UPDATE_API` (development: a local fake release).
fn allowed_url(url: &str, local: Option<&str>) -> bool {
    const HOSTS: [&str; 4] = ["https://api.github.com/", "https://github.com/", "https://objects.githubusercontent.com/", "https://release-assets.githubusercontent.com/"];
    HOSTS.iter().any(|h| url.starts_with(h)) || local.is_some_and(|l| url.starts_with(l))
}

/// `JELLO_UPDATE_API=http://127.0.0.1:8765`: only plain loopback addresses count.
fn local_api() -> Option<String> {
    let v = std::env::var("JELLO_UPDATE_API").ok()?;
    let v = v.trim().trim_end_matches('/');
    let ok = ["http://127.0.0.1:", "http://localhost:", "http://[::1]:"].iter().any(|p| v.starts_with(p)) && !v[7..].contains(['/', '@', '?', '#']);
    ok.then(|| v.to_string())
}

/// Releases of a GitHub repository: `GET /repos/<repo>/releases`. Stable takes the newest non-prerelease,
/// Beta the newest of all (drafts never).
pub struct GithubReleases {
    pub repo: String,
    api: String,
    local: Option<String>,
    client: reqwest::Client,
}

impl GithubReleases {
    pub fn new(repo: &str) -> GithubReleases {
        let local = local_api();
        let api = local.clone().unwrap_or_else(|| "https://api.github.com".into());
        let allow = local.clone();
        // a redirect to anywhere else ends the download
        let policy = reqwest::redirect::Policy::custom(move |a| {
            if a.previous().len() > 5 {
                a.error("too many redirects")
            } else if allowed_url(a.url().as_str(), allow.as_deref()) {
                a.follow()
            } else {
                a.error("redirect outside GitHub")
            }
        });
        // a generic client name only: no machine, user or account details go in a request
        let client = reqwest::Client::builder()
            .user_agent(format!("jello-launcher/{VERSION}"))
            .redirect(policy)
            .connect_timeout(Duration::from_secs(8))
            .read_timeout(Duration::from_secs(30))
            .build()
            .unwrap_or_default();
        GithubReleases { repo: repo.into(), api, local, client }
    }

    async fn get_small(&self, url: &str) -> Result<Vec<u8>, UpdateError> {
        if !allowed_url(url, self.local.as_deref()) {
            return Err(UpdateError::BadData("The release pointed somewhere other than GitHub.".into()));
        }
        let resp = self.client.get(url).timeout(Duration::from_secs(20)).send().await.map_err(map_err)?;
        if !resp.status().is_success() {
            return Err(UpdateError::Server(format!("HTTP {}.", resp.status().as_u16())));
        }
        let b = resp.bytes().await.map_err(map_err)?;
        if b.len() > 4 << 20 {
            return Err(UpdateError::BadData("A release file list was far too big.".into()));
        }
        Ok(b.to_vec())
    }

    /// The asset's SHA-256: GitHub's digest, else its `.sha256` file, else none.
    async fn resolve_sha(&self, a: &Asset, all: &[Asset]) -> Result<Option<String>, UpdateError> {
        if a.sha256.is_some() {
            return Ok(a.sha256.clone());
        }
        let Some(side) = all.iter().find(|s| s.name == format!("{}.sha256", a.name)) else { return Ok(None) };
        let text = self.get_small(&side.url).await?;
        Ok(parse_sha256(&String::from_utf8_lossy(&text)))
    }
}

fn map_err(e: reqwest::Error) -> UpdateError {
    if e.is_connect() || e.is_timeout() || e.is_request() {
        UpdateError::Offline
    } else if e.is_redirect() {
        UpdateError::BadData("The download was sent somewhere other than GitHub, so Jello stopped.".into())
    } else {
        UpdateError::BadData("GitHub sent something unexpected.".into())
    }
}

/// "- **Jello Atlas**: A map." / "* Jello Atlas - A map." / "- A map." -> notes.
pub fn parse_notes(body: &str) -> Vec<Note> {
    let mut out = Vec::new();
    for line in body.lines() {
        let t = line.trim();
        let Some(t) = t.strip_prefix("- ").or_else(|| t.strip_prefix("* ")) else { continue };
        let t = t.trim();
        if t.is_empty() {
            continue;
        }
        let (title, rest) = if let Some(r) = t.strip_prefix("**")
            && let Some((title, rest)) = r.split_once("**")
        {
            (title.trim().to_string(), rest.trim_start_matches([':', '-', '–', ' ']).trim().to_string())
        } else if let Some((a, b)) = t.split_once(": ") {
            (a.trim().to_string(), b.trim().to_string())
        } else {
            (t.to_string(), String::new())
        };
        out.push(Note { title, body: rest });
    }
    out
}

fn assets_from_json(v: &serde_json::Value) -> Vec<Asset> {
    v.get("assets").and_then(|a| a.as_array()).into_iter().flatten().filter_map(|a| {
        Some(Asset {
            name: a.get("name")?.as_str()?.to_string(),
            url: a.get("browser_download_url")?.as_str()?.to_string(),
            size: a.get("size").and_then(|s| s.as_u64()).unwrap_or(0),
            sha256: a.get("digest").and_then(|d| d.as_str()).and_then(parse_sha256),
        })
    }).collect()
}

/// The launcher build for this computer: `jello-launcher-<version>-windows-x64.exe` or `...-mac...`.
pub fn launcher_asset(assets: &[Asset]) -> Option<&Asset> {
    let os = if cfg!(target_os = "macos") { "mac" } else { "windows" };
    assets.iter().find(|a| {
        let n = a.name.to_ascii_lowercase();
        n.starts_with("jello-launcher") && n.contains(os) && !n.ends_with(".sha256")
    })
}

impl GithubReleases {
    /// The newest releases that are not drafts and have a launcher for this computer, as (version, json).
    async fn list(&self) -> Result<Vec<(String, serde_json::Value)>, UpdateError> {
        let url = format!("{}/repos/{}/releases?per_page=10", self.api, self.repo);
        let resp = self.client.get(url).timeout(Duration::from_secs(20)).header("Accept", "application/vnd.github+json").send().await.map_err(map_err)?;
        let status = resp.status();
        if !status.is_success() {
            let msg = match status.as_u16() {
                403 | 429 => "it is limiting requests right now.".to_string(),
                404 => "the release list was not found.".to_string(),
                c => format!("HTTP {c}."),
            };
            return Err(UpdateError::Server(msg));
        }
        let json: serde_json::Value = resp.json().await.map_err(map_err)?;
        let list = json.as_array().ok_or_else(|| UpdateError::BadData("GitHub's release list was not a list.".into()))?;
        Ok(list
            .iter()
            .filter(|r| !r.get("draft").and_then(|d| d.as_bool()).unwrap_or(false))
            .filter(|r| launcher_asset(&assets_from_json(r)).is_some())
            .filter_map(|r| Some((r.get("tag_name")?.as_str()?.trim_start_matches(['v', 'V']).to_string(), r.clone())))
            .collect())
    }

    /// A release from the list, with its launcher's SHA-256 and its client file list resolved.
    async fn resolve(&self, version: String, r: &serde_json::Value) -> Result<Release, UpdateError> {
        let assets = assets_from_json(r);
        let mut launcher = launcher_asset(&assets).cloned().ok_or_else(|| UpdateError::BadData("The release has no launcher for this computer.".into()))?;
        launcher.sha256 = self.resolve_sha(&launcher, &assets).await?;
        let manifest = match assets.iter().find(|a| a.name == MANIFEST) {
            None => None,
            Some(a) => {
                let want = self.resolve_sha(a, &assets).await?.ok_or(UpdateError::NoChecksum)?;
                let bytes = self.get_small(&a.url).await?;
                let mut ctx = ring::digest::Context::new(&ring::digest::SHA256);
                ctx.update(&bytes);
                if hex(ctx.finish().as_ref()) != want {
                    return Err(UpdateError::Checksum);
                }
                Some(Manifest::parse(&bytes)?)
            }
        };
        Ok(Release {
            version,
            notes: parse_notes(r.get("body").and_then(|b| b.as_str()).unwrap_or("")),
            prerelease: r.get("prerelease").and_then(|p| p.as_bool()).unwrap_or(false),
            launcher,
            manifest,
            assets,
        })
    }
}

impl UpdateSource for GithubReleases {
    fn latest(&self, channel: UpdateChannel) -> BoxFuture<'_, Result<Option<Release>, UpdateError>> {
        Box::pin(async move {
            let list = self.list().await?;
            let best = list
                .iter()
                .filter(|(_, r)| channel == UpdateChannel::Beta || !r.get("prerelease").and_then(|p| p.as_bool()).unwrap_or(false))
                .fold(None::<&(String, serde_json::Value)>, |best, item| match best {
                    Some(b) if !is_newer(&item.0, &b.0) => Some(b),
                    _ => Some(item),
                });
            match best {
                None => Ok(None),
                Some((version, r)) => self.resolve(version.clone(), r).await.map(Some),
            }
        })
    }

    fn release_of<'a>(&'a self, version: &'a str) -> BoxFuture<'a, Result<Option<Release>, UpdateError>> {
        Box::pin(async move {
            let list = self.list().await?;
            match list.iter().find(|(v, _)| v == version) {
                None => Ok(None),
                Some((v, r)) => self.resolve(v.clone(), r).await.map(Some),
            }
        })
    }

    fn fetch<'a>(&'a self, asset: &'a Asset, sha256: &'a str, dest: &'a Path, progress: Progress<'a>) -> BoxFuture<'a, Result<(), UpdateError>> {
        Box::pin(async move {
            if !allowed_url(&asset.url, self.local.as_deref()) {
                return Err(UpdateError::BadData("The download address was not GitHub's.".into()));
            }
            if already_there(dest, sha256).await {
                progress(asset.size);
                return Ok(());
            }
            if let Some(d) = dest.parent() {
                std::fs::create_dir_all(d).map_err(io_err("make the updates folder"))?;
            }
            let part = part_of(dest);
            let mut have = std::fs::metadata(&part).map(|m| m.len()).unwrap_or(0);
            if asset.size > 0 && have > asset.size {
                let _ = std::fs::remove_file(&part);
                have = 0;
            }
            // hash what is there already, then carry on from the end of it
            let mut ctx = ring::digest::Context::new(&ring::digest::SHA256);
            if have > 0 {
                let p = part.clone();
                let r = tokio::task::spawn_blocking(move || -> std::io::Result<ring::digest::Context> {
                    let mut ctx = ring::digest::Context::new(&ring::digest::SHA256);
                    let mut f = std::fs::File::open(&p)?;
                    let mut buf = vec![0u8; 1 << 16];
                    loop {
                        let n = f.read(&mut buf)?;
                        if n == 0 {
                            return Ok(ctx);
                        }
                        ctx.update(&buf[..n]);
                    }
                })
                .await;
                match r {
                    Ok(Ok(c)) => ctx = c,
                    _ => {
                        let _ = std::fs::remove_file(&part);
                        have = 0;
                    }
                }
            }
            let mut req = self.client.get(&asset.url);
            if have > 0 {
                req = req.header("Range", format!("bytes={have}-"));
            }
            let mut resp = req.send().await.map_err(map_err)?;
            let status = resp.status().as_u16();
            let append = match status {
                206 if have > 0 => true,
                200 => {
                    // the server sent the whole file again
                    ctx = ring::digest::Context::new(&ring::digest::SHA256);
                    have = 0;
                    false
                }
                416 if have > 0 && have == asset.size => {
                    // the part file is complete already
                    let got = hex(ctx.finish().as_ref());
                    return finish(&part, dest, &got, sha256);
                }
                c => return Err(UpdateError::Server(format!("HTTP {c}."))),
            };
            let mut file = std::fs::OpenOptions::new().create(true).write(true).append(append).truncate(!append).open(&part).map_err(io_err("write the download"))?;
            progress(have);
            while let Some(chunk) = resp.chunk().await.map_err(map_err)? {
                file.write_all(&chunk).map_err(io_err("write the download"))?;
                ctx.update(&chunk);
                have += chunk.len() as u64;
                progress(have);
            }
            file.flush().map_err(io_err("write the download"))?;
            drop(file);
            if asset.size > 0 && have != asset.size {
                if have > asset.size {
                    let _ = std::fs::remove_file(&part);
                }
                return Err(UpdateError::BadData("The download did not arrive whole. It carries on next time.".into()));
            }
            let got = hex(ctx.finish().as_ref());
            finish(&part, dest, &got, sha256)
        })
    }
}

// ---- the fake source -------------------------------------------------------------------------------

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum FakeMode {
    /// Jello 6.0.0 with the Jello 6 notes.
    Available,
    /// Nothing newer than the running launcher.
    UpToDate,
    /// The check fails as if there were no internet.
    Offline,
    /// The launcher file arrives with the wrong checksum.
    BadDownload,
}

/// Sample data for screenshots and demos: nothing real is downloaded or installed.
pub struct FakeSource {
    pub mode: FakeMode,
    /// What "newer" means: the running launcher's version.
    pub current: String,
}

fn fake_bytes(name: &str) -> Vec<u8> {
    format!("sample update file {name}: not a real build\n").into_bytes()
}

fn sha_of(b: &[u8]) -> String {
    hex(ring::digest::digest(&ring::digest::SHA256, b).as_ref())
}

impl FakeSource {
    pub fn release() -> Release {
        let asset = |name: &str, mb: u64| Asset { name: name.into(), url: format!("https://github.com/{REPO}/releases/download/v6.0.0/{name}"), size: mb << 20, sha256: Some(sha_of(&fake_bytes(name))) };
        let launcher = asset(if cfg!(target_os = "macos") { "jello-launcher-6.0.0-mac.zip" } else { "jello-launcher-6.0.0-windows-x64.exe" }, 31);
        let client = [("jello-6.0.0.jar", "jello.jar", None, 12u64), ("sodium-mc26.3-0.7.0.jar", "jello-sodium.jar", Some("sodium"), 6)];
        let mut assets = vec![launcher.clone()];
        let mut files = Vec::new();
        for (name, install, key, mb) in client {
            let a = asset(name, mb);
            files.push(ClientFile { asset: name.into(), install: install.into(), mod_key: key.map(String::from), sha256: a.sha256.clone().unwrap_or_default(), size: a.size });
            assets.push(a);
        }
        Release {
            version: "6.0.0".into(),
            notes: jello6_notes(),
            prerelease: false,
            launcher,
            manifest: Some(Manifest { schema: "jello-release/1".into(), version: "6.0.0".into(), minecraft: "26.3".into(), client: files }),
            assets,
        }
    }
}

impl UpdateSource for FakeSource {
    fn is_demo(&self) -> bool {
        true
    }
    fn latest(&self, _channel: UpdateChannel) -> BoxFuture<'_, Result<Option<Release>, UpdateError>> {
        Box::pin(async move {
            tokio::time::sleep(Duration::from_millis(900)).await;
            match self.mode {
                FakeMode::Offline => Err(UpdateError::Offline),
                FakeMode::UpToDate => Ok(None),
                FakeMode::Available | FakeMode::BadDownload => Ok(Some(Self::release()).filter(|r| is_newer(&r.version, &self.current))),
            }
        })
    }
    fn fetch<'a>(&'a self, asset: &'a Asset, sha256: &'a str, dest: &'a Path, progress: Progress<'a>) -> BoxFuture<'a, Result<(), UpdateError>> {
        Box::pin(async move {
            for i in 1..=20u64 {
                tokio::time::sleep(Duration::from_millis(120)).await;
                progress(asset.size * i / 20);
            }
            let mut bytes = fake_bytes(&asset.name);
            if self.mode == FakeMode::BadDownload {
                bytes.extend_from_slice(b"one byte too many");
            }
            if let Some(d) = dest.parent() {
                std::fs::create_dir_all(d).map_err(io_err("make the updates folder"))?;
            }
            let part = part_of(dest);
            std::fs::write(&part, &bytes).map_err(io_err("write the download"))?;
            finish(&part, dest, &sha_of(&bytes), sha256)
        })
    }
}

/// `JELLO_FAKE_UPDATE=available|current|offline|baddownload` (or `JELLO_UPDATE_SOURCE=demo`) picks the sample
/// source; snapshots always use it. Otherwise GitHub Releases.
pub fn source_from_env(current: &str, snapshot: bool) -> Arc<dyn UpdateSource> {
    let demo = snapshot || std::env::var("JELLO_UPDATE_SOURCE").is_ok_and(|v| v.eq_ignore_ascii_case("demo")) || std::env::var("JELLO_FAKE_UPDATE").is_ok();
    if !demo {
        return Arc::new(GithubReleases::new(REPO));
    }
    let mode = match std::env::var("JELLO_FAKE_UPDATE").unwrap_or_default().to_ascii_lowercase().as_str() {
        "current" | "uptodate" => FakeMode::UpToDate,
        "offline" => FakeMode::Offline,
        "baddownload" => FakeMode::BadDownload,
        _ => FakeMode::Available,
    };
    Arc::new(FakeSource { mode, current: current.into() })
}

// ---- the client files of a profile ----------------------------------------------------------------

/// What Play has to change in a mods folder.
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct ClientPlan {
    /// Files that are missing or differ.
    pub install: Vec<ClientFile>,
    /// Bundled mods the profile turned off, and files an earlier release put there that this one doesn't have
    /// (a bundled mod's file name carries its version).
    pub remove: Vec<PathBuf>,
    /// The release's files this profile has once the plan is done: the record for the next release.
    pub record: Vec<String>,
}

/// In a mods folder: the file names Jello's client files were put in place under, so the next release can take
/// away what it no longer has without touching the player's own jars.
pub const CLIENT_RECORD: &str = ".jello-client.json";

fn read_record(mods: &Path) -> Vec<String> {
    std::fs::read(mods.join(CLIENT_RECORD))
        .ok()
        .and_then(|b| serde_json::from_slice::<serde_json::Value>(&b).ok())
        .and_then(|v| v.get("files").and_then(|f| f.as_array()).map(|a| a.iter().filter_map(|s| s.as_str().map(String::from)).collect()))
        .unwrap_or_default()
}

impl ClientPlan {
    pub fn is_empty(&self) -> bool {
        self.install.is_empty() && self.remove.is_empty()
    }
}

/// Compare a mods folder with the release's client files.
pub fn plan_client(m: &Manifest, mods: &Path, enabled: &dyn Fn(&str) -> bool) -> ClientPlan {
    let mut plan = ClientPlan::default();
    for old in read_record(mods) {
        let ours = safe_file_name(&old) && old.to_ascii_lowercase().ends_with(".jar");
        if ours && !m.client.iter().any(|f| f.install.eq_ignore_ascii_case(&old)) && mods.join(&old).is_file() {
            plan.remove.push(mods.join(&old));
        }
    }
    for f in &m.client {
        let dest = mods.join(&f.install);
        if f.mod_key.as_deref().is_some_and(|k| !enabled(k)) {
            if dest.exists() {
                plan.remove.push(dest);
            }
            continue;
        }
        plan.record.push(f.install.clone());
        let same = std::fs::metadata(&dest).is_ok_and(|md| md.len() == f.size || f.size == 0) && file_sha256(&dest).is_ok_and(|h| h == f.sha256);
        if !same {
            plan.install.push(f.clone());
        }
    }
    plan
}

/// Is a file held open by another program (the game has its jars open while it runs)?
pub fn in_use(p: &Path) -> bool {
    if !p.exists() {
        return false;
    }
    #[cfg(windows)]
    {
        use std::os::windows::fs::OpenOptionsExt;
        // asking for no sharing at all fails while anyone else has the file open
        match std::fs::OpenOptions::new().read(true).write(true).share_mode(0).open(p) {
            Ok(_) => false,
            Err(e) => matches!(e.raw_os_error(), Some(32) | Some(33)),
        }
    }
    #[cfg(not(windows))]
    {
        false
    }
}

/// Put the plan's files (verified copies in `cache`) into `mods`. Everything is copied next to its place first,
/// then renamed over the old file, so a failure part way leaves whole files only.
pub fn swap_client(plan: &ClientPlan, cache: &Path, mods: &Path) -> std::io::Result<()> {
    std::fs::create_dir_all(mods)?;
    let mut staged = Vec::new();
    for f in &plan.install {
        let tmp = mods.join(format!(".{}.new", f.install));
        std::fs::copy(cache.join(&f.asset), &tmp)?;
        if file_sha256(&tmp)? != f.sha256 {
            let _ = std::fs::remove_file(&tmp);
            return Err(std::io::Error::other(format!("{} changed on disk", f.asset)));
        }
        staged.push((tmp, mods.join(&f.install)));
    }
    for (tmp, dest) in staged {
        std::fs::rename(&tmp, &dest)?;
    }
    for p in &plan.remove {
        std::fs::remove_file(p)?;
    }
    let record = serde_json::json!({ "files": plan.record }).to_string();
    std::fs::write(mods.join(CLIENT_RECORD), record)?;
    Ok(())
}

// ---- state kept by the app --------------------------------------------------------------------------

/// Why the last check, download or install went wrong (the three "something went wrong" cards).
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Fail {
    Check(UpdateError),
    Download { error: UpdateError, release: Release },
    /// The new launcher did not report a good start, so the helper put the old one back.
    RolledBack { version: String },
}

#[derive(Clone, Debug)]
pub enum Phase {
    /// Nothing checked this run.
    Idle,
    Checking { manual: bool },
    /// Checked and nothing newer exists.
    UpToDate,
    Available(Release),
    /// `(done, total)` bytes of the launcher, then of the client files.
    Downloading { release: Release, launcher: (u64, u64), client: (u64, u64) },
    /// Downloaded and checked: "Restart to update".
    Ready { release: Release, file: PathBuf },
    /// The install overlay: 0 checking the file, 1 closing, 2 replacing, 3 starting.
    Installing { release: Release, step: usize },
    Failed(Fail),
}

/// The client update that runs when Play is pressed.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum ClientPhase {
    /// Comparing the mods folder with the release.
    Planning,
    Downloading { done: u64, total: u64 },
    /// The game has the files open; the update waits for it to close.
    WaitingForGame,
    Swapping,
}

pub struct ClientJob {
    pub version: String,
    pub phase: ClientPhase,
    rx: Receiver<CEv>,
    task: tokio::task::JoinHandle<()>,
}

impl Drop for ClientJob {
    fn drop(&mut self) {
        self.task.abort();
    }
}

enum CEv {
    Phase(ClientPhase),
    /// The running version's own release, found by the lookup.
    Target(Box<Release>),
    /// Whether anything changed, or why it could not.
    Done(Result<bool, String>),
}

enum Ev {
    Checked { result: Result<Option<Release>, UpdateError>, manual: bool },
    Progress { client: bool, done: u64 },
    Downloaded(Result<PathBuf, UpdateError>),
    Verified(Result<(), String>),
}

/// What the app should do after [`UpdateState::pump`].
#[derive(Debug, Default)]
pub struct Pumped {
    /// A check finished at this time: store it as `last_checked`.
    pub checked_at: Option<i64>,
    /// A check by hand clears a skipped (rolled back) version.
    pub clear_skip: bool,
    /// The client update finished: start the game (with the reason it could not update, if any).
    pub client_done: Option<Result<bool, String>>,
    /// The launcher file was checked again before installing: start the helper.
    pub install_ready: bool,
}

#[derive(Serialize, Deserialize)]
struct Saved {
    version: String,
    /// "downloading", "ready", or "installed" (the running version's own release, for its client files).
    stage: String,
}

pub struct UpdateState {
    pub phase: Phase,
    pub source: Arc<dyn UpdateSource>,
    /// The running version (sample data may pretend to be older).
    pub current: String,
    /// The Jello client's version from its jar in the profile's mods folder (read when the screen opens).
    pub client_version: Option<String>,
    /// The release whose client files Play installs (the one downloaded, or being downloaded).
    pub target: Option<Release>,
    pub client: Option<ClientJob>,
    /// "Later" on an available update: no dot on the bell until the next check.
    pub dismissed: bool,
    /// The "Update ready" popover under the pill.
    pub pop_open: bool,
    /// When the last download started, and the bytes then (for "about 20 seconds left").
    dl_started: Option<(Instant, u64)>,
    /// The background download Play paused to update the client; it carries on afterwards.
    resume_after_client: Option<Release>,
    /// Play asked GitHub for the running version's own release this session (a new install has no client files).
    own_looked_up: bool,
    /// `<JELLO_HOME>/updates`.
    pub dir: PathBuf,
    /// Filled while an update is ready, so quitting the launcher installs it (read in `main` after the window closes).
    pub on_quit: Arc<Mutex<Option<(PathBuf, String)>>>,
    rx: Receiver<Ev>,
    tx: Sender<Ev>,
    waker: Option<Waker>,
    rt: Option<tokio::runtime::Runtime>,
    task: Option<tokio::task::JoinHandle<()>>,
}

impl UpdateState {
    pub fn new(dir: PathBuf, snapshot: bool) -> UpdateState {
        let current = VERSION.to_string();
        let (tx, rx) = channel();
        UpdateState {
            phase: Phase::Idle,
            source: source_from_env(&current, snapshot),
            current,
            client_version: None,
            target: None,
            client: None,
            dismissed: false,
            pop_open: false,
            dl_started: None,
            resume_after_client: None,
            own_looked_up: false,
            dir,
            on_quit: Arc::new(Mutex::new(None)),
            rx,
            tx,
            waker: None,
            rt: None,
            task: None,
        }
    }

    pub fn set_waker(&mut self, w: Waker) {
        self.waker = Some(w);
    }

    fn handle(&mut self) -> tokio::runtime::Handle {
        self.rt.get_or_insert_with(|| tokio::runtime::Builder::new_multi_thread().worker_threads(1).enable_all().build().expect("update runtime")).handle().clone()
    }

    fn send(tx: &Sender<Ev>, waker: &Option<Waker>, ev: Ev) {
        let _ = tx.send(ev);
        if let Some(w) = waker {
            w.wake();
        }
    }

    pub fn busy(&self) -> bool {
        matches!(self.phase, Phase::Checking { .. } | Phase::Downloading { .. } | Phase::Installing { .. })
    }

    /// The release that is newer than this launcher, when one is known.
    pub fn newer(&self) -> Option<&Release> {
        match &self.phase {
            Phase::Available(r) | Phase::Downloading { release: r, .. } | Phase::Ready { release: r, .. } | Phase::Installing { release: r, .. } => Some(r),
            Phase::Failed(Fail::Download { release, .. }) => Some(release),
            _ => None,
        }
    }

    fn release_dir(&self, version: &str) -> PathBuf {
        self.dir.join(version)
    }

    fn save_stage(&self, version: &str, stage: &str) {
        let s = Saved { version: version.into(), stage: stage.into() };
        if let Ok(j) = serde_json::to_vec_pretty(&s) {
            let _ = std::fs::create_dir_all(&self.dir);
            let tmp = self.dir.join("state.json.tmp");
            let _ = std::fs::write(&tmp, j).and_then(|_| std::fs::rename(&tmp, self.dir.join("state.json")));
        }
    }

    /// Back to where the last run left off: a download to resume, an update ready to install, the client files Play
    /// still has to put in place, or the notice that the helper rolled an update back. Returns the rolled back version.
    pub fn restore(&mut self, skipped: Option<&str>) -> Option<String> {
        let rolled = std::fs::read(self.dir.join("rolled-back.json"))
            .ok()
            .and_then(|b| serde_json::from_slice::<serde_json::Value>(&b).ok())
            .and_then(|v| v.get("version").and_then(|s| s.as_str()).map(String::from));
        let _ = std::fs::remove_file(self.dir.join("rolled-back.json"));
        let saved: Option<Saved> = std::fs::read(self.dir.join("state.json")).ok().and_then(|b| serde_json::from_slice(&b).ok());
        let release = saved.as_ref().and_then(|s| std::fs::read(self.release_dir(&s.version).join("release.json")).ok()).and_then(|b| serde_json::from_slice::<Release>(&b).ok());
        // older release folders are of no use any more
        if let Ok(rd) = std::fs::read_dir(&self.dir) {
            for e in rd.flatten() {
                let n = e.file_name().to_string_lossy().into_owned();
                if e.path().is_dir() && n.starts_with(|c: char| c.is_ascii_digit()) && is_newer(&self.current, &n) && saved.as_ref().is_none_or(|s| s.version != n) {
                    let _ = std::fs::remove_dir_all(e.path());
                }
            }
        }
        if let Some(v) = &rolled {
            self.phase = Phase::Failed(Fail::RolledBack { version: v.clone() });
            eprintln!("update: Jello {v} did not start, the helper put this version back");
            return rolled;
        }
        let (Some(saved), Some(release)) = (saved, release) else { return None };
        if skipped == Some(release.version.as_str()) {
            return None;
        }
        if release.manifest.is_some() {
            self.target = Some(release.clone());
        }
        if !is_newer(&release.version, &self.current) {
            // installed: only the client files (if any) are left for Play
            return None;
        }
        let file = self.release_dir(&release.version).join(&release.launcher.name);
        if saved.stage == "ready" && file.is_file() {
            self.phase = Phase::Ready { release, file };
            self.sync_quit();
        } else {
            self.download(release);
        }
        None
    }

    /// The quiet check when the launcher starts: at most once a day, and never with automatic updates off.
    pub fn daily(&mut self, auto: bool, last_checked: Option<i64>, now_ms: i64, channel: UpdateChannel) {
        if auto && matches!(self.phase, Phase::Idle) && last_checked.is_none_or(|t| now_ms - t >= DAY_MS || t > now_ms) {
            self.check(channel, false);
        }
    }

    pub fn check(&mut self, channel: UpdateChannel, manual: bool) {
        if self.busy() || matches!(self.phase, Phase::Ready { .. }) {
            return;
        }
        self.phase = Phase::Checking { manual };
        let (src, tx, waker) = (self.source.clone(), self.tx.clone(), self.waker.clone());
        self.task = Some(self.handle().spawn(async move {
            let result = src.latest(channel).await;
            Self::send(&tx, &waker, Ev::Checked { result, manual });
        }));
    }

    /// Fetch the launcher, then the client files, into `updates/<version>/`.
    pub fn download(&mut self, release: Release) {
        if self.busy() {
            return;
        }
        let dir = self.release_dir(&release.version);
        if std::fs::create_dir_all(&dir).is_ok()
            && let Ok(j) = serde_json::to_vec_pretty(&release)
        {
            let _ = std::fs::write(dir.join("release.json"), j);
        }
        self.save_stage(&release.version, "downloading");
        if release.manifest.is_some() {
            self.target = Some(release.clone());
        }
        self.dismissed = false;
        self.dl_started = Some((Instant::now(), 0));
        self.phase = Phase::Downloading { release: release.clone(), launcher: (0, release.launcher.size), client: (0, release.client_size()) };
        let (src, tx, waker) = (self.source.clone(), self.tx.clone(), self.waker.clone());
        self.task = Some(self.handle().spawn(async move {
            let r = async {
                let sha = release.launcher.sha256.clone().ok_or(UpdateError::NoChecksum)?;
                let file = dir.join(&release.launcher.name);
                let (t, w) = (tx.clone(), waker.clone());
                src.fetch(&release.launcher, &sha, &file, &move |d| Self::send(&t, &w, Ev::Progress { client: false, done: d })).await?;
                let mut base = 0u64;
                for f in release.manifest.iter().flat_map(|m| &m.client) {
                    let a = release.asset(&f.asset).ok_or_else(|| UpdateError::BadData(format!("The release is missing {}.", f.asset)))?;
                    if a.sha256.as_ref().is_some_and(|s| *s != f.sha256) {
                        return Err(UpdateError::Checksum);
                    }
                    let (t, w) = (tx.clone(), waker.clone());
                    src.fetch(a, &f.sha256, &dir.join("client").join(&f.asset), &move |d| Self::send(&t, &w, Ev::Progress { client: true, done: base + d })).await?;
                    base += f.size;
                }
                Ok(file)
            }
            .await;
            Self::send(&tx, &waker, Ev::Downloaded(r));
        }));
    }

    /// Stop what is running. A download keeps nothing.
    pub fn cancel(&mut self) {
        if let Some(t) = self.task.take() {
            t.abort();
        }
        while self.rx.try_recv().is_ok() {}
        self.phase = match std::mem::replace(&mut self.phase, Phase::Idle) {
            Phase::Downloading { release, .. } => {
                let _ = std::fs::remove_dir_all(self.release_dir(&release.version));
                let _ = std::fs::remove_file(self.dir.join("state.json"));
                if self.target.as_ref().is_some_and(|t| t.version == release.version) {
                    self.target = None;
                }
                Phase::Available(release)
            }
            Phase::Installing { release, .. } => {
                let file = self.release_dir(&release.version).join(&release.launcher.name);
                Phase::Ready { release, file }
            }
            _ => Phase::Idle,
        };
        self.sync_quit();
    }

    /// "Restart to update": check the file once more, then the app starts the helper.
    pub fn begin_install(&mut self) {
        let Phase::Ready { release, file } = self.phase.clone() else { return };
        self.pop_open = false;
        self.phase = Phase::Installing { release: release.clone(), step: 0 };
        let (tx, waker) = (self.tx.clone(), self.waker.clone());
        let want = release.launcher.sha256.clone().unwrap_or_default();
        let demo = self.source.is_demo();
        std::thread::spawn(move || {
            std::thread::sleep(Duration::from_millis(500));
            let r = match file_sha256(&file) {
                Ok(h) if h == want || demo => Ok(()),
                Ok(_) => Err("The downloaded launcher changed on disk.".to_string()),
                Err(e) => Err(format!("The downloaded launcher could not be read ({e}).")),
            };
            Self::send(&tx, &waker, Ev::Verified(r));
        });
    }

    /// Keep `on_quit` in step with the phase: quitting with an update ready installs it.
    fn sync_quit(&self) {
        let v = match &self.phase {
            Phase::Ready { release, file } if !self.source.is_demo() => Some((file.clone(), release.version.clone())),
            _ => None,
        };
        if let Ok(mut q) = self.on_quit.lock() {
            *q = v;
        }
    }

    /// Bytes per second since the download started, for the time left.
    pub fn seconds_left(&self) -> Option<f32> {
        let Phase::Downloading { launcher, client, .. } = &self.phase else { return None };
        let (t0, b0) = self.dl_started?;
        let done = launcher.0 + client.0;
        let total = launcher.1 + client.1;
        let secs = t0.elapsed().as_secs_f32();
        if secs < 1.0 || done <= b0 {
            return None;
        }
        Some((total.saturating_sub(done)) as f32 / ((done - b0) as f32 / secs))
    }

    /// Apply what the tasks reported. Call every frame (and from `background`).
    pub fn pump(&mut self, now_ms: i64, skipped: Option<&str>, auto: bool) -> Pumped {
        let mut out = Pumped::default();
        while let Ok(ev) = self.rx.try_recv() {
            match ev {
                Ev::Checked { result, manual } => {
                    if !matches!(self.phase, Phase::Checking { .. }) {
                        continue;
                    }
                    out.checked_at = Some(now_ms);
                    out.clear_skip = manual;
                    self.dismissed = false;
                    self.phase = match result {
                        Ok(Some(rel)) if is_newer(&rel.version, &self.current) && (manual || skipped != Some(rel.version.as_str())) => {
                            eprintln!("update: Jello {} is available", rel.version);
                            if auto {
                                self.phase = Phase::Idle;
                                self.download(rel);
                                continue;
                            }
                            Phase::Available(rel)
                        }
                        Ok(_) => Phase::UpToDate,
                        Err(e) => {
                            eprintln!("update: check failed: {e:?}");
                            Phase::Failed(Fail::Check(e))
                        }
                    };
                }
                Ev::Progress { client, done } => {
                    if let Phase::Downloading { launcher, client: c, .. } = &mut self.phase {
                        let p = if client { c } else { launcher };
                        p.0 = done.min(p.1.max(done));
                        if self.dl_started.is_some_and(|(_, b)| b == 0) && done > 0 && !client {
                            // a resumed download: time only what arrives from now on
                            self.dl_started = Some((Instant::now(), done));
                        }
                    }
                }
                Ev::Downloaded(r) => {
                    let Phase::Downloading { release, .. } = &self.phase else { continue };
                    let release = release.clone();
                    self.phase = match r {
                        Ok(file) => {
                            eprintln!("update: Jello {} downloaded and checked", release.version);
                            self.save_stage(&release.version, "ready");
                            Phase::Ready { release, file }
                        }
                        Err(error) => {
                            eprintln!("update: download failed: {error:?}");
                            if error.is_bad_file() {
                                // nothing of a file that can't be trusted stays
                                let _ = std::fs::remove_dir_all(self.release_dir(&release.version));
                                let _ = std::fs::remove_file(self.dir.join("state.json"));
                                self.target = None;
                            }
                            Phase::Failed(Fail::Download { error, release })
                        }
                    };
                    self.sync_quit();
                }
                Ev::Verified(r) => {
                    let Phase::Installing { release, .. } = &self.phase else { continue };
                    match r {
                        Ok(()) => {
                            let release = release.clone();
                            self.phase = Phase::Installing { release, step: 1 };
                            out.install_ready = true;
                        }
                        Err(m) => {
                            eprintln!("update: {m}");
                            let release = release.clone();
                            let _ = std::fs::remove_dir_all(self.release_dir(&release.version));
                            let _ = std::fs::remove_file(self.dir.join("state.json"));
                            self.phase = Phase::Failed(Fail::Download { error: UpdateError::Checksum, release });
                            self.sync_quit();
                        }
                    }
                }
            }
        }
        let mut own = None;
        if let Some(job) = &mut self.client {
            while let Ok(ev) = job.rx.try_recv() {
                match ev {
                    CEv::Phase(p) => job.phase = p,
                    CEv::Done(r) => out.client_done = Some(r),
                    CEv::Target(r) => own = Some(*r),
                }
            }
        }
        if let Some(r) = own {
            // the running version's own release: kept, so the next start knows it without asking
            let dir = self.release_dir(&r.version);
            if std::fs::create_dir_all(&dir).is_ok()
                && let Ok(j) = serde_json::to_vec_pretty(&r)
            {
                let _ = std::fs::write(dir.join("release.json"), j);
                if self.target.is_none() && matches!(self.phase, Phase::Idle | Phase::UpToDate | Phase::Checking { .. } | Phase::Failed(Fail::Check(_))) {
                    self.save_stage(&r.version, "installed");
                }
            }
            if self.target.is_none() {
                self.target = Some(r);
            }
        }
        if out.client_done.is_some() {
            self.client = None;
            if let Some(r) = self.resume_after_client.take() {
                self.download(r);
            }
        }
        out
    }

    /// Press Play: put the release's client files in `mods` first. Returns false when there is nothing to do
    /// (no release with client files, or one for another Minecraft version), so the game starts straight away.
    /// With no release known yet (a new install), the running version's own release is looked up first, once.
    pub fn start_client(&mut self, mc_version: &str, mods: PathBuf, enabled: Vec<String>) -> bool {
        if self.client.is_some() {
            return false;
        }
        let known = self.target.clone();
        match &known {
            Some(r) if r.manifest.as_ref().is_none_or(|m| m.minecraft != mc_version) => return false,
            None if self.own_looked_up || self.source.is_demo() => return false,
            _ => {}
        }
        if known.is_none() {
            self.own_looked_up = true;
        }
        let (current, mc) = (self.current.clone(), mc_version.to_string());
        // the background download would write the same files
        let resume = match &self.phase {
            Phase::Downloading { release: r, .. } => {
                let r = r.clone();
                self.pause_download();
                Some(r)
            }
            _ => None,
        };
        let (tx, rx) = channel();
        let waker = self.waker.clone();
        let src = self.source.clone();
        let dir = self.dir.clone();
        let version = known.as_ref().map_or_else(|| current.clone(), |r| r.version.clone());
        let task = self.handle().spawn(async move {
            let send = |e: CEv| {
                let _ = tx.send(e);
                if let Some(w) = &waker {
                    w.wake();
                }
            };
            let r = async {
                let release = match known {
                    Some(r) => r,
                    None => match src.release_of(&current).await {
                        Ok(Some(r)) if r.manifest.as_ref().is_some_and(|m| m.minecraft == mc) => {
                            send(CEv::Target(Box::new(r.clone())));
                            r
                        }
                        Ok(_) => {
                            eprintln!("update: no client files published for Jello {current} on Minecraft {mc}");
                            return Ok(false);
                        }
                        Err(e) => {
                            eprintln!("update: could not look up Jello {current}'s client files: {e:?}");
                            return Ok(false);
                        }
                    },
                };
                let Some(m) = release.manifest.clone() else { return Ok(false) };
                let cache = dir.join(&release.version).join("client");
                let (mm, mo) = (m.clone(), mods.clone());
                let plan = tokio::task::spawn_blocking(move || plan_client(&mm, &mo, &|k| enabled.iter().any(|e| e == k))).await.map_err(|e| e.to_string())?;
                if plan.is_empty() {
                    return Ok(false);
                }
                let total: u64 = plan.install.iter().map(|f| f.size).sum();
                send(CEv::Phase(ClientPhase::Downloading { done: 0, total }));
                let mut base = 0u64;
                for f in &plan.install {
                    let a = release.asset(&f.asset).ok_or_else(|| format!("The release is missing {}.", f.asset))?;
                    let (t, w) = (tx.clone(), waker.clone());
                    let progress = move |d: u64| {
                        let _ = t.send(CEv::Phase(ClientPhase::Downloading { done: base + d, total }));
                        if let Some(w) = &w {
                            w.wake();
                        }
                    };
                    src.fetch(a, &f.sha256, &cache.join(&f.asset), &progress).await.map_err(|e| e.message())?;
                    base += f.size;
                }
                // never while the game has the files open
                let mut told = false;
                loop {
                    let mo = mods.clone();
                    let mut paths: Vec<PathBuf> = plan.install.iter().map(|f| mo.join(&f.install)).collect();
                    paths.extend(plan.remove.iter().cloned());
                    let busy = tokio::task::spawn_blocking(move || paths.iter().any(|p| in_use(p))).await.unwrap_or(false);
                    if !busy {
                        break;
                    }
                    if !told {
                        send(CEv::Phase(ClientPhase::WaitingForGame));
                        told = true;
                    }
                    tokio::time::sleep(Duration::from_secs(1)).await;
                }
                send(CEv::Phase(ClientPhase::Swapping));
                let (p, c, mo) = (plan.clone(), cache.clone(), mods.clone());
                tokio::task::spawn_blocking(move || swap_client(&p, &c, &mo)).await.map_err(|e| e.to_string())?.map_err(|e| format!("Could not put the new files in place ({e})."))?;
                eprintln!("update: Jello client files updated in {}", mods.display());
                Ok::<bool, String>(true)
            }
            .await;
            send(CEv::Done(r));
        });
        self.client = Some(ClientJob { version, phase: ClientPhase::Planning, rx, task });
        self.resume_after_client = resume;
        true
    }

    /// Stop the background download but keep its `.part` files, to carry on later.
    fn pause_download(&mut self) {
        if let Some(t) = self.task.take() {
            t.abort();
        }
        while self.rx.try_recv().is_ok() {}
        self.phase = Phase::Idle;
    }

    /// For `--demo`: jump straight to a state without running a task. The sample release is 6.0, so the states
    /// before the install pretend this launcher is still 5.1.
    pub fn demo(&mut self, name: &str) -> bool {
        let rel = FakeSource::release();
        let file = self.dir.join("6.0.0").join(&rel.launcher.name);
        let (l, c) = (rel.launcher.size, rel.client_size());
        self.current = "5.1.0".into();
        self.phase = match name {
            "update-current" => Phase::UpToDate,
            "update-checking" => Phase::Checking { manual: false },
            "update-available" => Phase::Available(rel),
            "update-downloading" => {
                self.dl_started = Some((Instant::now() - Duration::from_secs(16), 0));
                Phase::Downloading { release: rel, launcher: (18 << 20, l), client: (0, c) }
            }
            "update-ready" => {
                self.pop_open = true;
                Phase::Ready { release: rel, file }
            }
            "update-installing" => Phase::Installing { release: rel, step: 2 },
            "update-offline" => Phase::Failed(Fail::Check(UpdateError::Offline)),
            "update-bad" => Phase::Failed(Fail::Download { error: UpdateError::Checksum, release: rel }),
            "update-rolledback" => Phase::Failed(Fail::RolledBack { version: "6.0.0".into() }),
            "play-update" | "play-waiting" => {
                self.target = Some(rel.clone());
                // after the restart: the launcher is new, the client files come at Play
                self.current = rel.version.clone();
                let phase = if name == "play-update" { ClientPhase::Downloading { done: (rel.client_size() * 46) / 100, total: rel.client_size() } } else { ClientPhase::WaitingForGame };
                let (_tx, rx) = channel();
                let task = self.handle().spawn(async {});
                self.client = Some(ClientJob { version: rel.version.clone(), phase, rx, task });
                let _ = file;
                Phase::UpToDate
            }
            "first-start" => {
                self.current = VERSION.into();
                Phase::UpToDate
            }
            _ => return false,
        };
        true
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tmp(name: &str) -> PathBuf {
        let d = std::env::temp_dir().join(format!("jello-updater-test-{name}-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&d);
        std::fs::create_dir_all(&d).unwrap();
        d
    }

    fn file(name: &str, install: &str, key: Option<&str>, bytes: &[u8]) -> ClientFile {
        ClientFile { asset: name.into(), install: install.into(), mod_key: key.map(String::from), sha256: sha_of(bytes), size: bytes.len() as u64 }
    }

    #[test]
    fn versions_compare_and_shorten() {
        assert!(is_newer("6.0.0", "5.1.0"));
        assert!(is_newer("v6.0.1", "6.0"));
        assert!(!is_newer("6.0.0-beta.2", "6.0.0"));
        assert!(is_newer("6.0.0", "6.0.0-beta.2"));
        // one beta to the next (a beta tester must be offered the next beta)
        assert!(is_newer("6.0.0-beta.1", "6.0.0-beta.0"));
        assert!(is_newer("6.0.0-beta.10", "6.0.0-beta.2"));
        assert!(is_newer("6.0.0-rc.1", "6.0.0-beta.9"));
        assert!(is_newer("6.0.0-beta.1", "6.0.0-beta"));
        assert!(!is_newer("6.0.0-beta.1", "6.0.0-beta.1"));
        assert!(!is_newer("6.0.0-beta.0", "6.0.0-beta.1"));
        assert!(!is_newer("6.0.0+build.5", "6.0.0"));
        assert!(is_newer("6.0.1-beta.1", "6.0.0"));
        assert_eq!(short("6.0.0"), "6.0");
        assert_eq!(short("6.0.1"), "6.0.1");
        assert_eq!(short("6.1.0-beta.1"), "6.1 beta.1");
        assert_eq!(major_minor("6.0.3"), "6.0");
    }

    #[test]
    fn checksums_parse_from_github_and_sha256_files() {
        let h = "a".repeat(64);
        assert_eq!(parse_sha256(&format!("sha256:{h}")), Some(h.clone()));
        assert_eq!(parse_sha256(&format!("{}  jello-launcher.exe\n", h.to_uppercase())), Some(h));
        assert_eq!(parse_sha256("sha256:abc"), None);
        assert_eq!(parse_sha256(""), None);
    }

    #[test]
    fn manifest_refuses_paths_outside_the_mods_folder() {
        let ok = r#"{"schema":"jello-release/1","version":"6.0.0","minecraft":"26.3","client":[{"asset":"jello-6.0.0.jar","install":"jello.jar","sha256":"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA","size":3}]}"#;
        assert!(Manifest::parse(ok.as_bytes()).is_ok());
        for bad in ["../jello.jar", "mods\\\\x.jar", "C:x.jar", "jello.exe", ".hidden.jar"] {
            let j = ok.replace("\"install\":\"jello.jar\"", &format!("\"install\":\"{bad}\""));
            assert!(Manifest::parse(j.as_bytes()).is_err(), "{bad}");
        }
        assert!(Manifest::parse(ok.replace("jello-release/1", "jello-release/2").as_bytes()).is_err());
    }

    #[test]
    fn launcher_asset_is_picked_by_name() {
        let a = |n: &str| Asset { name: n.into(), url: String::new(), size: 1, sha256: None };
        let list = [a("jello-release.json"), a("jello-launcher-6.0.0-windows-x64.exe.sha256"), a("jello-launcher-6.0.0-windows-x64.exe"), a("jello-launcher-6.0.0-mac.zip")];
        let want = if cfg!(target_os = "macos") { "jello-launcher-6.0.0-mac.zip" } else { "jello-launcher-6.0.0-windows-x64.exe" };
        assert_eq!(launcher_asset(&list).map(|x| x.name.as_str()), Some(want));
    }

    #[test]
    fn client_plan_installs_what_differs_and_removes_turned_off_mods() {
        let d = tmp("plan");
        let mods = d.join("mods");
        std::fs::create_dir_all(&mods).unwrap();
        let m = Manifest {
            schema: "jello-release/1".into(),
            version: "6.0.0".into(),
            minecraft: "26.3".into(),
            client: vec![file("jello-6.0.0.jar", "jello.jar", None, b"new jello"), file("sodium.jar", "jello-sodium.jar", Some("sodium"), b"sodium"), file("nuit.jar", "jello-nuit.jar", Some("nuit"), b"nuit")],
        };
        std::fs::write(mods.join("jello.jar"), b"old jello").unwrap();
        std::fs::write(mods.join("jello-sodium.jar"), b"sodium").unwrap();
        std::fs::write(mods.join("jello-nuit.jar"), b"nuit").unwrap();
        let plan = plan_client(&m, &mods, &|k| k != "nuit");
        assert_eq!(plan.install.iter().map(|f| f.install.as_str()).collect::<Vec<_>>(), ["jello.jar"]);
        assert_eq!(plan.remove, [mods.join("jello-nuit.jar")]);

        let cache = d.join("cache");
        std::fs::create_dir_all(&cache).unwrap();
        std::fs::write(cache.join("jello-6.0.0.jar"), b"new jello").unwrap();
        swap_client(&plan, &cache, &mods).unwrap();
        assert_eq!(std::fs::read(mods.join("jello.jar")).unwrap(), b"new jello");
        assert!(!mods.join("jello-nuit.jar").exists());
        assert!(plan_client(&m, &mods, &|k| k != "nuit").is_empty());

        // a cached file that changed after it was checked is not put in place
        std::fs::write(mods.join("jello.jar"), b"old jello").unwrap();
        std::fs::write(cache.join("jello-6.0.0.jar"), b"tampered").unwrap();
        let plan = plan_client(&m, &mods, &|_| true);
        assert!(swap_client(&plan, &cache, &mods).is_err());
        assert_eq!(std::fs::read(mods.join("jello.jar")).unwrap(), b"old jello");
        let _ = std::fs::remove_dir_all(&d);
    }

    #[test]
    fn the_next_release_takes_away_files_only_the_last_one_put_there() {
        let file = |asset: &str, install: &str, key: Option<&str>, body: &[u8]| ClientFile { asset: asset.into(), install: install.into(), mod_key: key.map(String::from), sha256: sha_of(body), size: body.len() as u64 };
        let man = |v: &str, client: Vec<ClientFile>| Manifest { schema: "jello-release/1".into(), version: v.into(), minecraft: "26.3".into(), client };
        let d = tmp("record");
        let (mods, cache) = (d.join("mods"), d.join("cache"));
        std::fs::create_dir_all(&mods).unwrap();
        std::fs::create_dir_all(&cache).unwrap();
        std::fs::write(mods.join("my-own-mod.jar"), b"the player's").unwrap();
        // beta.1 ships sodium 0.9.4
        let one = man("6.0.0-beta.1", vec![file("jello-6.0.0-beta.1.jar", "jello.jar", None, b"j1"), file("sodium-0.9.4.jar", "sodium-0.9.4.jar", Some("sodium"), b"s94")]);
        std::fs::write(cache.join("jello-6.0.0-beta.1.jar"), b"j1").unwrap();
        std::fs::write(cache.join("sodium-0.9.4.jar"), b"s94").unwrap();
        let plan = plan_client(&one, &mods, &|_| true);
        swap_client(&plan, &cache, &mods).unwrap();
        assert!(mods.join(CLIENT_RECORD).is_file());
        // beta.2 ships sodium 0.9.5 under its own name: 0.9.4 goes, the player's jar stays
        let two = man("6.0.0-beta.2", vec![file("jello-6.0.0-beta.2.jar", "jello.jar", None, b"j2"), file("sodium-0.9.5.jar", "sodium-0.9.5.jar", Some("sodium"), b"s95")]);
        std::fs::write(cache.join("jello-6.0.0-beta.2.jar"), b"j2").unwrap();
        std::fs::write(cache.join("sodium-0.9.5.jar"), b"s95").unwrap();
        let plan = plan_client(&two, &mods, &|_| true);
        assert_eq!(plan.remove, [mods.join("sodium-0.9.4.jar")]);
        swap_client(&plan, &cache, &mods).unwrap();
        let mut names: Vec<String> = std::fs::read_dir(&mods).unwrap().map(|e| e.unwrap().file_name().to_string_lossy().into_owned()).collect();
        names.sort();
        assert_eq!(names, [CLIENT_RECORD, "jello.jar", "my-own-mod.jar", "sodium-0.9.5.jar"]);
        assert_eq!(std::fs::read(mods.join("jello.jar")).unwrap(), b"j2");
        assert!(plan_client(&two, &mods, &|_| true).is_empty());
        // a record naming something outside the folder is ignored
        std::fs::write(mods.join(CLIENT_RECORD), r#"{"files":["..\\my-own-mod.jar","my-own-mod.jar.txt"]}"#).unwrap();
        assert!(plan_client(&two, &mods, &|_| true).remove.is_empty());
        let _ = std::fs::remove_dir_all(&d);
    }

    #[cfg(windows)]
    #[test]
    fn a_file_the_game_holds_open_is_in_use() {
        use std::os::windows::fs::OpenOptionsExt;
        let d = tmp("inuse");
        let p = d.join("jello.jar");
        std::fs::write(&p, b"jar").unwrap();
        assert!(!in_use(&p));
        // like the JVM: open for reading, sharing reads
        let held = std::fs::OpenOptions::new().read(true).share_mode(1).open(&p).unwrap();
        assert!(in_use(&p));
        drop(held);
        assert!(!in_use(&p));
        let _ = std::fs::remove_dir_all(&d);
    }

    #[test]
    fn a_bad_download_is_thrown_away() {
        let d = tmp("fake");
        let rt = tokio::runtime::Builder::new_current_thread().enable_all().build().unwrap();
        let rel = FakeSource::release();
        let want = rel.launcher.sha256.clone().unwrap();
        let dest = d.join(&rel.launcher.name);
        let bad = FakeSource { mode: FakeMode::BadDownload, current: "5.1.0".into() };
        assert_eq!(rt.block_on(bad.fetch(&rel.launcher, &want, &dest, &|_| {})), Err(UpdateError::Checksum));
        assert!(!dest.exists() && !part_of(&dest).exists());
        let good = FakeSource { mode: FakeMode::Available, current: "5.1.0".into() };
        assert_eq!(rt.block_on(good.fetch(&rel.launcher, &want, &dest, &|_| {})), Ok(()));
        assert_eq!(file_sha256(&dest).unwrap(), want);
        let _ = std::fs::remove_dir_all(&d);
    }

    #[test]
    fn only_github_or_a_loopback_test_server_is_trusted() {
        assert!(allowed_url("https://github.com/4meav/JelloRemade/releases/download/v6.0.0/x.exe", None));
        assert!(allowed_url("https://objects.githubusercontent.com/x", None));
        assert!(!allowed_url("http://github.com/x", None));
        assert!(!allowed_url("https://github.com.evil.example/x", None));
        assert!(!allowed_url("http://127.0.0.1:8765/x", None));
        assert!(allowed_url("http://127.0.0.1:8765/x", Some("http://127.0.0.1:8765")));
    }
}
