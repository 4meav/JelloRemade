//! Jello's own updates. The launcher and the Jello client are released apart, on the project's GitHub releases
//! page, each with its own number:
//! - a **launcher release**, tag `launcher-v6.0.0`: `jello-launcher-6.0.0-windows-x64.exe` (and the Mac and Linux builds
//!   with `jello-launcher.json`, see [`crate::selfbuild`]);
//! - a **client release**, tag `client-v6.0.0`: the Jello jar, `jello-release.json` ([`Manifest`]: the jar's
//!   SHA-256, the Minecraft version and the oldest launcher that can install it) and `compatible-mods.json`
//!   ([`AddonList`]: optional add-ons by other authors, each with its official download address and SHA-256;
//!   Jello does not ship their files).
//!
//! Pre-releases are on Beta, releases on Stable and Beta. Release notes are bullets: `- **Jello Atlas**: A map...`.
//!
//! - **Check**: quietly once a day when the launcher starts (Settings, Updates, "Update automatically"), or when
//!   the user presses Check now. A launcher version that was rolled back is not offered again until the user
//!   checks by hand. The same check looks for the newest client release this launcher can install.
//! - **Launcher download**: in the background after a check finds something (or on "Download now"). Every file is
//!   hashed as it arrives and compared with the SHA-256 the release publishes (GitHub's asset `digest`, or a
//!   `<name>.sha256` asset). A closed launcher leaves `.part` files and resumes them on the next start; Cancel
//!   deletes everything. Installing: only on "Restart to update" or when the user quits (see `selfupdate.rs`).
//! - **Client**: one client release is for one Minecraft version (`jello-release.json` `minecraft`), so the
//!   launcher keeps, for each version it plays, the newest release of that version it can install: a 26.4.1 release
//!   never stops 26.3 profiles from getting their own updates. When Play is pressed, the jar and the add-ons the
//!   profile has switched on are fetched, checked and swapped into its mods folder (the one of its version), never
//!   while the game has them open. An add-on that can't be fetched or
//!   doesn't match is left out and the game starts without it. The Java libraries the add-on list names
//!   (MinecraftAuth, for Microsoft login) come from Maven Central into the shared `game/libraries` and go on the
//!   game's classpath (`jello_game::LIBRARY_RECORD`); one that can't be fetched is left out the same way.
//!
//! Snapshots and `JELLO_FAKE_UPDATE` use [`FakeSource`] and never touch the network.
use crate::selfbuild::{self, LauncherManifest};
use jello_core::{UpdateChannel, t};
use jello_ui::Waker;
use std::collections::BTreeMap;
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
/// The client release's asset that lists the client files.
pub const MANIFEST: &str = "jello-release.json";
/// Tag prefixes of the two release streams.
pub const LAUNCHER_TAG: &str = "launcher-v";
pub const CLIENT_TAG: &str = "client-v";
const DAY_MS: i64 = 24 * 60 * 60 * 1000;
/// Pages of 30 releases a check walks back through, looking for a client release for each Minecraft version.
const CLIENT_PAGES: u32 = 3;
/// Client file lists a check reads at most (each is a small download).
const CLIENT_LOOKS: usize = 12;

/// "6.0.0" -> "6.0", "6.0.1" -> "6.0.1", "v6.1.0-beta.1" -> "6.1 beta 1".
pub fn short(v: &str) -> String {
    let v = v.trim().trim_start_matches(['v', 'V']);
    let (core, pre) = v.split_once('-').map_or((v, None), |(c, p)| (c, Some(p)));
    let mut parts: Vec<&str> = core.split('.').collect();
    while parts.len() > 2 && parts.last() == Some(&"0") {
        parts.pop();
    }
    let core = parts.join(".");
    match pre {
        // only the first dot: "beta.1.1" reads "beta 1.1"
        Some(p) => format!("{core} {}", p.replacen('.', " ", 1)),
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
        n("Jello Atlas", t!("updater.notes.atlas")),
        n("Jello Orbit", t!("updater.notes.orbit")),
        n("Jello Studio", t!("updater.notes.studio")),
        n(t!("updater.notes.look.title"), t!("updater.notes.look")),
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

/// A file Play puts in a profile's mods folder: the Jello jar (a release asset) or an add-on (from its own site).
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct ClientFile {
    /// The release asset's name, or the add-on's file name; also its name in the download cache.
    pub asset: String,
    /// The file name in the profile's mods folder ("jello.jar", "sodium-fabric-0.9.4+mc26.3.jar").
    pub install: String,
    /// The bundled mod's key (`jello_core::BUILTIN_MODS`); a profile that turned it off gets no file.
    #[serde(default, rename = "mod")]
    pub mod_key: Option<String>,
    pub sha256: String,
    pub size: u64,
    /// An add-on's official download address. `None`: a file of the client release.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub url: Option<String>,
    /// An add-on's name, for the line that says it was left out.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub title: Option<String>,
}

/// Where the client release's add-on list is, and its SHA-256.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct AddonsRef {
    pub asset: String,
    pub sha256: String,
    pub size: u64,
}

/// `jello-release.json` of a client release.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Manifest {
    pub schema: String,
    pub version: String,
    /// The Minecraft version the client files are for; other profiles are left alone.
    pub minecraft: String,
    /// The oldest launcher that can install this client. A launcher older than that keeps the client it has.
    pub launcher_min: String,
    /// The Jello jar (release assets only).
    pub client: Vec<ClientFile>,
    /// `compatible-mods.json`, when the release has one.
    #[serde(default)]
    pub addons: Option<AddonsRef>,
}

impl Manifest {
    /// Parse and refuse anything that could write outside the mods folder.
    pub fn parse(bytes: &[u8]) -> Result<Manifest, UpdateError> {
        let m: Manifest = serde_json::from_slice(bytes).map_err(|_| UpdateError::BadData(t!("updater.bad.list_unreadable").into()))?;
        if m.schema != "jello-release/2" {
            return Err(UpdateError::BadData(t!("updater.bad.list_newer").into()));
        }
        let bad = || UpdateError::BadData(t!("updater.bad.list_path").into());
        for f in &m.client {
            if !jar_name(&f.install) || !safe_file_name(&f.asset) || !is_sha256(&f.sha256) || f.url.is_some() {
                return Err(bad());
            }
        }
        if let Some(a) = &m.addons
            && (!safe_file_name(&a.asset) || !is_sha256(&a.sha256))
        {
            return Err(bad());
        }
        Ok(m)
    }
}

/// One add-on in `compatible-mods.json`: a mod by other authors that this client works with. Never required.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Addon {
    pub id: String,
    pub title: String,
    pub version: String,
    /// Its file name in the mods folder: the authors' own, which is how the game recognises the copy Jello put there.
    pub file: String,
    /// The authors' official download (Modrinth's CDN, or the project's GitHub release).
    pub url: String,
    pub sha256: String,
    pub size: u64,
    #[serde(default)]
    pub license: Option<String>,
    /// The project's page, for credits.
    #[serde(default)]
    pub page: Option<String>,
    /// The launcher's per-profile switch for it (`jello_core::BUILTIN_MODS`); none: always installed.
    #[serde(default, rename = "switch")]
    pub switch: Option<String>,
    /// One line on what it does (the Jello plugins of the list, in Mods).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub description: Option<String>,
}

/// One Java library in `compatible-mods.json` that the client needs on the game's classpath (MinecraftAuth, for
/// Microsoft login). A plain library, not a mod: Play puts it under `game/libraries`, with Mojang's and Fabric's.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Library {
    /// Its Maven name, `group:artifact:version`.
    pub name: String,
    /// Maven Central, at the path `name` gives.
    pub url: String,
    pub sha256: String,
    pub size: u64,
    #[serde(default)]
    pub license: Option<String>,
    /// The project's page, for credits.
    #[serde(default)]
    pub page: Option<String>,
}

impl Library {
    /// The artifact ("MinecraftAuth"), for the line that says it was left out.
    pub fn title(&self) -> &str {
        self.name.split(':').nth(1).unwrap_or(&self.name)
    }
}

/// `compatible-mods.json` of a client release.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct AddonList {
    pub schema: String,
    pub minecraft: String,
    pub mods: Vec<Addon>,
    /// Not in lists made before the client stopped nesting its libraries: then there are none.
    #[serde(default)]
    pub libraries: Vec<Library>,
    /// Jello plugins that work with this client: off until switched on in Mods (`Profile::plugins`, by `id`).
    /// Launchers before 6.0.0 beta 5.2 don't read this, so a plugin never reaches them as an add-on to install.
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub plugins: Vec<Addon>,
}

impl AddonList {
    /// Parse and refuse a file name outside the mods folder or a download from anywhere but the allowed sites
    /// (`local`: the loopback test server of `JELLO_UPDATE_API`).
    pub fn parse(bytes: &[u8], local: Option<&str>) -> Result<AddonList, UpdateError> {
        let l: AddonList = serde_json::from_slice(bytes).map_err(|_| UpdateError::BadData(t!("updater.bad.addons_unreadable").into()))?;
        if l.schema != "jello-addons/1" {
            return Err(UpdateError::BadData(t!("updater.bad.addons_newer").into()));
        }
        for a in &l.mods {
            if a.id.is_empty() || !jar_name(&a.file) || !is_sha256(&a.sha256) || !allowed_addon_url(&a.url, local) {
                return Err(UpdateError::BadData(format!("The add-on list names {} in a way Jello won't accept.", a.id)));
            }
        }
        for p in &l.plugins {
            let plain = !p.id.is_empty() && p.id.chars().all(|c| c.is_ascii_alphanumeric() || matches!(c, '-' | '_' | '.'));
            if !plain || !jar_name(&p.file) || !is_sha256(&p.sha256) || !allowed_addon_url(&p.url, local) {
                return Err(UpdateError::BadData(format!("The add-on list names the plugin {} in a way Jello won't accept.", p.id)));
            }
        }
        for b in &l.libraries {
            if !is_sha256(&b.sha256) || !allowed_library_url(&b.name, &b.url, local) {
                return Err(UpdateError::BadData(format!("The add-on list names the library {} in a way Jello won't accept.", b.name)));
            }
        }
        Ok(l)
    }
}

/// A launcher release.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Release {
    /// "6.0.0" (no tag prefix).
    pub version: String,
    pub notes: Vec<Note>,
    pub prerelease: bool,
    /// The launcher for this computer.
    pub launcher: Asset,
}

impl Release {
    pub fn size(&self) -> u64 {
        self.launcher.size
    }
}

/// A client release, with its add-on list when it has one that could be fetched and checked.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct ClientRelease {
    pub version: String,
    pub notes: Vec<Note>,
    pub prerelease: bool,
    pub manifest: Manifest,
    /// `None`: no list, or it could not be fetched. Then no add-on is added or taken away.
    pub addons: Option<AddonList>,
    pub assets: Vec<Asset>,
}

impl ClientRelease {
    pub fn asset(&self, name: &str) -> Option<&Asset> {
        self.assets.iter().find(|a| a.name == name)
    }
    /// The jar, then the add-ons (an add-on can never take the jar's place).
    pub fn files(&self) -> Vec<ClientFile> {
        let mut out = self.manifest.client.clone();
        for a in self.addons.iter().flat_map(|l| &l.mods) {
            if out.iter().any(|f| f.install.eq_ignore_ascii_case(&a.file)) {
                continue;
            }
            out.push(ClientFile { asset: a.file.clone(), install: a.file.clone(), mod_key: a.switch.clone(), sha256: a.sha256.clone(), size: a.size, url: Some(a.url.clone()), title: Some(a.title.clone()) });
        }
        // the plugins, each behind its own switch ("plugin:<id>")
        for p in self.addons.iter().flat_map(|l| &l.plugins) {
            if out.iter().any(|f| f.install.eq_ignore_ascii_case(&p.file)) {
                continue;
            }
            out.push(ClientFile { asset: p.file.clone(), install: p.file.clone(), mod_key: Some(plugin_key(&p.id)), sha256: p.sha256.clone(), size: p.size, url: Some(p.url.clone()), title: Some(p.title.clone()) });
        }
        out
    }
    /// Can a launcher of version `launcher` install it?
    pub fn fits(&self, launcher: &str) -> bool {
        !is_newer(&self.manifest.launcher_min, launcher)
    }
}

/// The install switch of a Jello plugin from the add-on list (`ClientFile::mod_key`).
pub fn plugin_key(id: &str) -> String {
    format!("plugin:{id}")
}

/// What the check found on the client stream, for each Minecraft version looked for.
pub type ClientLookups = BTreeMap<String, ClientLookup>;

/// What the check found on the client stream for one Minecraft version.
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct ClientLookup {
    /// The newest client release on the channel that this launcher can install.
    pub usable: Option<ClientRelease>,
    /// A newer one that needs a newer launcher: (its version, the launcher it needs).
    pub needs_launcher: Option<(String, String)>,
}

/// For each Minecraft version in `versions`, and each other one a release is for (a version that came out after this
/// launcher, so its version menu lists it): [`pick_client`] among the releases for that version. Pulled versions
/// (`skip`) are never picked.
pub fn pick_clients(all: Vec<ClientRelease>, launcher: &str, versions: &[String], skip: &[String]) -> ClientLookups {
    let all: Vec<ClientRelease> = all.into_iter().filter(|r| !skip.contains(&r.version)).collect();
    let mut mcs: Vec<String> = versions.to_vec();
    for r in &all {
        if !mcs.contains(&r.manifest.minecraft) && jello_core::versions::is_version_number(&r.manifest.minecraft) {
            mcs.push(r.manifest.minecraft.clone());
        }
    }
    mcs.iter().map(|v| (v.clone(), pick_client(all.iter().filter(|r| r.manifest.minecraft == *v).cloned().collect(), launcher))).collect()
}

/// The Minecraft versions the launcher looks for client releases for: every one it plays.
pub fn wanted_versions() -> Vec<String> {
    jello_core::MINECRAFT_VERSIONS.iter().map(|v| v.to_string()).collect()
}

/// From client releases on one channel, newest first or not: the newest this launcher can install, and the newest
/// that needs a newer launcher (if it is newer than that).
pub fn pick_client(mut all: Vec<ClientRelease>, launcher: &str) -> ClientLookup {
    all.sort_by(|a, b| version_cmp(&b.version, &a.version));
    let mut out = ClientLookup::default();
    for r in all {
        if r.fits(launcher) {
            out.usable = Some(r);
            break;
        }
        if out.needs_launcher.is_none() {
            out.needs_launcher = Some((r.version.clone(), r.manifest.launcher_min.clone()));
        }
    }
    out
}

fn safe_file_name(n: &str) -> bool {
    !n.is_empty() && n.len() < 200 && !n.starts_with('.') && !n.contains(['/', '\\', ':', '\0']) && n != ".."
}

fn jar_name(n: &str) -> bool {
    safe_file_name(n) && n.to_ascii_lowercase().ends_with(".jar")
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
    /// The server answered, but not with what was asked (rate limit, 5xx, missing repo); the whole message, in the
    /// player's language.
    Server(String),
    /// The answer made no sense, or a file did not arrive whole; the message, in the player's language.
    BadData(String),
    /// A file arrived but did not match its published SHA-256.
    Checksum,
    /// The release published no SHA-256 for a file, so it can't be checked.
    NoChecksum,
}

impl UpdateError {
    pub fn message(&self) -> String {
        match self {
            UpdateError::Offline => t!("updater.error.offline").into(),
            UpdateError::Server(m) => m.clone(),
            UpdateError::BadData(m) => m.clone(),
            UpdateError::Checksum => t!("updater.error.checksum").into(),
            UpdateError::NoChecksum => t!("updater.error.no_checksum").into(),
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
    /// The newest launcher release on `channel` with a launcher for this computer (Beta also sees pre-releases),
    /// its SHA-256 resolved; `None` when there is none.
    /// Pulled versions (`skip`, from the Jello data) are passed over.
    fn latest<'a>(&'a self, channel: UpdateChannel, skip: &'a [String]) -> BoxFuture<'a, Result<Option<Release>, UpdateError>>;
    /// For each Minecraft version of `versions` (and each newer one found on the way): the newest client release on
    /// `channel` for it that launcher `launcher` can install and that isn't pulled (`skip`), its file lists fetched
    /// and checked.
    fn latest_clients<'a>(&'a self, channel: UpdateChannel, launcher: &'a str, versions: &'a [String], skip: &'a [String]) -> BoxFuture<'a, Result<ClientLookups, UpdateError>>;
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

/// The order of two versions, as [`is_newer`] sees it.
pub fn version_cmp(a: &str, b: &str) -> std::cmp::Ordering {
    if is_newer(a, b) {
        std::cmp::Ordering::Greater
    } else if is_newer(b, a) {
        std::cmp::Ordering::Less
    } else {
        std::cmp::Ordering::Equal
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

/// What a failed file operation was doing, for its message.
#[derive(Clone, Copy)]
enum Io {
    Finish,
    MakeFolder,
    Write,
}

fn io_err(what: Io) -> impl Fn(std::io::Error) -> UpdateError {
    move |e| {
        let error = e.to_string();
        UpdateError::BadData(match what {
            Io::Finish => t!("updater.io.finish", error = error),
            Io::MakeFolder => t!("updater.io.make_folder", error = error),
            Io::Write => t!("updater.io.write", error = error),
        })
    }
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
    std::fs::rename(part, dest).map_err(io_err(Io::Finish))
}

// ---- GitHub Releases -------------------------------------------------------------------------------

/// GitHub's own hosts, plus a loopback address in `JELLO_UPDATE_API` (development: a local fake release).
fn allowed_url(url: &str, local: Option<&str>) -> bool {
    const HOSTS: [&str; 4] = ["https://api.github.com/", "https://github.com/", "https://objects.githubusercontent.com/", "https://release-assets.githubusercontent.com/"];
    HOSTS.iter().any(|h| url.starts_with(h)) || local.is_some_and(|l| url.starts_with(l))
}

/// Where an add-on may be downloaded from: Modrinth's file CDN and Baritone's and Seed Cracker's GitHub releases (which send the
/// download on to GitHub's file host, allowed by [`allowed_url`]), plus the loopback test server.
fn allowed_addon_url(url: &str, local: Option<&str>) -> bool {
    const PREFIXES: [&str; 3] = [
        "https://cdn.modrinth.com/data/",
        "https://github.com/cabaletta/baritone/releases/download/",
        "https://github.com/4meav/SeedcrackerX/releases/download/",
    ];
    let Some(rest) = PREFIXES.iter().chain(local.iter()).find_map(|p| url.strip_prefix(*p)) else { return false };
    !rest.is_empty() && !rest.contains("..") && !rest.contains(['@', '\\', '?', '#', ' ']) && !rest.to_ascii_lowercase().contains("%2e")
}

/// Where the client's Java libraries come from.
const MAVEN_CENTRAL: &str = "https://repo1.maven.org/maven2/";

/// Where a library may be downloaded from: Maven Central, at exactly the path of its Maven name (plain parts only,
/// see `jello_game::library_path`), so a list can't put a file anywhere but that library's own place under
/// `game/libraries`. The loopback test server serves the same paths under `/maven2/`.
fn allowed_library_url(name: &str, url: &str, local: Option<&str>) -> bool {
    let Some(path) = jello_game::library_path(name) else { return false };
    let rest = url.strip_prefix(MAVEN_CENTRAL).or_else(|| local.and_then(|l| url.strip_prefix(l.trim_end_matches('/'))?.strip_prefix("/maven2/")));
    rest == Some(path.as_str())
}

/// The host of an address, for messages ("cdn.modrinth.com").
fn host_of(url: &str) -> &str {
    url.split("://").nth(1).and_then(|r| r.split('/').next()).unwrap_or(url)
}

/// `JELLO_UPDATE_API=http://127.0.0.1:8765`: only plain loopback addresses count.
pub(crate) fn local_api() -> Option<String> {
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
            } else if allowed_url(a.url().as_str(), allow.as_deref()) || allowed_addon_url(a.url().as_str(), allow.as_deref()) {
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
            return Err(UpdateError::BadData(t!("updater.bad.not_github").into()));
        }
        let resp = self.client.get(url).timeout(Duration::from_secs(20)).send().await.map_err(map_err)?;
        if !resp.status().is_success() {
            return Err(UpdateError::Server(t!("updater.github.http", code = resp.status().as_u16())));
        }
        let b = resp.bytes().await.map_err(map_err)?;
        if b.len() > 4 << 20 {
            return Err(UpdateError::BadData(t!("updater.bad.list_too_big").into()));
        }
        Ok(b.to_vec())
    }

    /// A small release file whose SHA-256 is known: fetched and compared.
    async fn get_checked(&self, a: &Asset, want: &str) -> Result<Vec<u8>, UpdateError> {
        let bytes = self.get_small(&a.url).await?;
        if sha_of(&bytes) != want {
            return Err(UpdateError::Checksum);
        }
        Ok(bytes)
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
        UpdateError::BadData(t!("updater.bad.redirect").into())
    } else {
        UpdateError::BadData(t!("updater.bad.unexpected").into())
    }
}

/// "- **Jello Atlas**: A map." / "* Jello Atlas - A map." / "- A map." -> notes. Only the first list: a heading
/// after it starts another section (known issues, the add-ons' credits).
pub fn parse_notes(body: &str) -> Vec<Note> {
    let mut out = Vec::new();
    for line in body.lines() {
        let t = line.trim();
        if t.starts_with('#') && !out.is_empty() {
            break;
        }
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

/// The launcher build for this computer, by name (`jello-launcher-<version>-windows-x64.exe`, `...-macos-...zip`,
/// `...-linux-x86_64.AppImage`); [`GithubReleases::resolve`] reads `jello-launcher.json` first.
pub fn launcher_asset(assets: &[Asset]) -> Option<&Asset> {
    selfbuild::pick(None, assets, selfbuild::this())
}

/// `launcher-v6.0.0` with prefix `launcher-v` -> "6.0.0".
fn tag_version<'a>(tag: &'a str, prefix: &str) -> Option<&'a str> {
    let t = tag.trim();
    (t.len() > prefix.len() && t[..prefix.len()].eq_ignore_ascii_case(prefix)).then(|| &t[prefix.len()..])
}

fn on_channel(r: &serde_json::Value, channel: UpdateChannel) -> bool {
    channel == UpdateChannel::Beta || !r.get("prerelease").and_then(|p| p.as_bool()).unwrap_or(false)
}

impl GithubReleases {
    /// The newest releases of one stream (tag prefix) that are not drafts, as (version, json).
    async fn list(&self, prefix: &str) -> Result<Vec<(String, serde_json::Value)>, UpdateError> {
        self.list_page(prefix, 1).await
    }

    /// One page (from 1) of 30 releases, newest first, of one stream.
    async fn list_page(&self, prefix: &str, page: u32) -> Result<Vec<(String, serde_json::Value)>, UpdateError> {
        let url = format!("{}/repos/{}/releases?per_page=30&page={page}", self.api, self.repo);
        let resp = self.client.get(url).timeout(Duration::from_secs(20)).header("Accept", "application/vnd.github+json").send().await.map_err(map_err)?;
        let status = resp.status();
        if !status.is_success() {
            let msg = match status.as_u16() {
                403 | 429 => t!("updater.github.limited").to_string(),
                404 => t!("updater.github.not_found").to_string(),
                c => t!("updater.github.http", code = c),
            };
            return Err(UpdateError::Server(msg));
        }
        let json: serde_json::Value = resp.json().await.map_err(map_err)?;
        let list = json.as_array().ok_or_else(|| UpdateError::BadData(t!("updater.bad.not_a_list").into()))?;
        Ok(list
            .iter()
            .filter(|r| !r.get("draft").and_then(|d| d.as_bool()).unwrap_or(false))
            .filter_map(|r| Some((tag_version(r.get("tag_name")?.as_str()?, prefix)?.to_string(), r.clone())))
            .collect())
    }

    /// A launcher release from the list, with its launcher's SHA-256 resolved.
    async fn resolve(&self, version: String, r: &serde_json::Value) -> Result<Release, UpdateError> {
        let assets = assets_from_json(r);
        let manifest = self.launcher_manifest(&version, &assets).await?;
        let mut launcher = selfbuild::pick(manifest.as_ref(), &assets, selfbuild::this())
            .cloned()
            .ok_or_else(|| UpdateError::BadData(t!("updater.bad.no_launcher").into()))?;
        launcher.sha256 = self.resolve_sha(&launcher, &assets).await?;
        Ok(Release {
            version,
            notes: parse_notes(r.get("body").and_then(|b| b.as_str()).unwrap_or("")),
            prerelease: r.get("prerelease").and_then(|p| p.as_bool()).unwrap_or(false),
            launcher,
        })
    }

    /// `jello-launcher.json` when the release has one. One in a newer format is left alone (names decide then).
    async fn launcher_manifest(&self, version: &str, assets: &[Asset]) -> Result<Option<LauncherManifest>, UpdateError> {
        let Some(a) = assets.iter().find(|a| a.name == selfbuild::MANIFEST_ASSET) else { return Ok(None) };
        let bytes = match self.resolve_sha(a, assets).await? {
            Some(want) => self.get_checked(a, &want).await?,
            None => self.get_small(&a.url).await?,
        };
        let m = LauncherManifest::parse(&bytes);
        if m.as_ref().is_some_and(|m| m.version != version) {
            return Err(UpdateError::BadData(t!("updater.bad.launcher_list_version").into()));
        }
        Ok(m)
    }

    /// A client release's file list, fetched and checked: it says which Minecraft version the release is for.
    async fn resolve_manifest(&self, version: &str, r: &serde_json::Value) -> Result<Manifest, UpdateError> {
        let assets = assets_from_json(r);
        let a = assets.iter().find(|a| a.name == MANIFEST).ok_or_else(|| UpdateError::BadData(t!("updater.bad.client_no_list").into()))?;
        let want = self.resolve_sha(a, &assets).await?.ok_or(UpdateError::NoChecksum)?;
        let manifest = Manifest::parse(&self.get_checked(a, &want).await?)?;
        if manifest.version != version {
            return Err(UpdateError::BadData(t!("updater.bad.client_list_version").into()));
        }
        Ok(manifest)
    }

    /// A client release from the list with its file list (from [`resolve_manifest`](Self::resolve_manifest)), then its
    /// add-on list. An add-on list that can't be fetched or doesn't match only means no add-ons.
    async fn resolve_client(&self, version: String, r: &serde_json::Value, manifest: Manifest) -> Result<ClientRelease, UpdateError> {
        let assets = assets_from_json(r);
        let addons = match &manifest.addons {
            None => None,
            Some(ar) => {
                let got = async {
                    let a = assets.iter().find(|a| a.name == ar.asset).ok_or_else(|| UpdateError::BadData(format!("The release is missing {}.", ar.asset)))?;
                    if a.sha256.as_ref().is_some_and(|s| *s != ar.sha256) {
                        return Err(UpdateError::Checksum);
                    }
                    AddonList::parse(&self.get_checked(a, &ar.sha256).await?, self.local.as_deref())
                }
                .await;
                match got {
                    Ok(l) => Some(l),
                    Err(e) => {
                        eprintln!("update: no add-ons for Jello client {version}: {e:?}");
                        None
                    }
                }
            }
        };
        Ok(ClientRelease {
            version,
            notes: parse_notes(r.get("body").and_then(|b| b.as_str()).unwrap_or("")),
            prerelease: r.get("prerelease").and_then(|p| p.as_bool()).unwrap_or(false),
            manifest,
            addons,
            assets,
        })
    }
}

impl UpdateSource for GithubReleases {
    fn latest<'a>(&'a self, channel: UpdateChannel, skip: &'a [String]) -> BoxFuture<'a, Result<Option<Release>, UpdateError>> {
        Box::pin(async move {
            let list = self.list(LAUNCHER_TAG).await?;
            let best = list
                .iter()
                .filter(|(v, r)| on_channel(r, channel) && !skip.contains(v) && launcher_asset(&assets_from_json(r)).is_some())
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

    fn latest_clients<'a>(&'a self, channel: UpdateChannel, launcher: &'a str, versions: &'a [String], skip: &'a [String]) -> BoxFuture<'a, Result<ClientLookups, UpdateError>> {
        Box::pin(async move {
            // newest first, until every version has one that fits this launcher. Only the file list says which
            // version a release is for, so each one looked at costs that small file; the add-on list is fetched
            // only for a release that is kept.
            let mut found: Vec<ClientRelease> = Vec::new();
            let mut done: Vec<String> = Vec::new();
            let mut looked = 0;
            'pages: for page in 1..=CLIENT_PAGES {
                let list = match self.list_page(CLIENT_TAG, page).await {
                    Ok(l) => l,
                    Err(e) if page == 1 => return Err(e),
                    Err(e) => {
                        eprintln!("update: client releases page {page} skipped: {e:?}");
                        break;
                    }
                };
                if list.is_empty() {
                    break;
                }
                let mut list: Vec<_> = list.into_iter().filter(|(_, r)| on_channel(r, channel)).collect();
                list.sort_by(|a, b| version_cmp(&b.0, &a.0));
                for (v, r) in &list {
                    if versions.iter().all(|w| done.contains(w)) || looked >= CLIENT_LOOKS {
                        break 'pages;
                    }
                    // pulled: as if it were not there, so the one before it is found
                    if skip.contains(v) {
                        continue;
                    }
                    looked += 1;
                    let m = match self.resolve_manifest(v, r).await {
                        Ok(m) => m,
                        Err(e) => {
                            eprintln!("update: client release {v} skipped: {e:?}");
                            continue;
                        }
                    };
                    // a Minecraft version not in the list yet is kept too (it came out after this launcher)
                    let mc = m.minecraft.clone();
                    if done.contains(&mc) || !jello_core::versions::is_version_number(&mc) {
                        continue;
                    }
                    if is_newer(&m.launcher_min, launcher) {
                        // needs a newer launcher: said, never installed (no add-on list needed)
                        found.push(ClientRelease { version: v.clone(), notes: Vec::new(), prerelease: false, manifest: m, addons: None, assets: Vec::new() });
                        continue;
                    }
                    match self.resolve_client(v.clone(), r, m).await {
                        Ok(c) => {
                            found.push(c);
                            done.push(mc);
                        }
                        Err(e) => eprintln!("update: client release {v} skipped: {e:?}"),
                    }
                }
            }
            Ok(pick_clients(found, launcher, versions, skip))
        })
    }

    fn fetch<'a>(&'a self, asset: &'a Asset, sha256: &'a str, dest: &'a Path, progress: Progress<'a>) -> BoxFuture<'a, Result<(), UpdateError>> {
        Box::pin(async move {
            // a library's asset is named by its Maven name
            let local = self.local.as_deref();
            if !allowed_url(&asset.url, local) && !allowed_addon_url(&asset.url, local) && !allowed_library_url(&asset.name, &asset.url, local) {
                return Err(UpdateError::BadData(t!("updater.bad.untrusted_address").into()));
            }
            if already_there(dest, sha256).await {
                progress(asset.size);
                return Ok(());
            }
            if let Some(d) = dest.parent() {
                std::fs::create_dir_all(d).map_err(io_err(Io::MakeFolder))?;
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
                c => return Err(UpdateError::Server(t!("updater.github.http", code = c))),
            };
            let mut file = std::fs::OpenOptions::new().create(true).write(true).append(append).truncate(!append).open(&part).map_err(io_err(Io::Write))?;
            progress(have);
            while let Some(chunk) = resp.chunk().await.map_err(map_err)? {
                file.write_all(&chunk).map_err(io_err(Io::Write))?;
                ctx.update(&chunk);
                have += chunk.len() as u64;
                progress(have);
            }
            file.flush().map_err(io_err(Io::Write))?;
            drop(file);
            if asset.size > 0 && have != asset.size {
                if have > asset.size {
                    let _ = std::fs::remove_file(&part);
                }
                return Err(UpdateError::BadData(t!("updater.bad.partial").into()));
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
    fn asset(tag: &str, name: &str, mb: u64) -> Asset {
        Asset { name: name.into(), url: format!("https://github.com/{REPO}/releases/download/{tag}/{name}"), size: mb << 20, sha256: Some(sha_of(&fake_bytes(name))) }
    }

    pub fn release() -> Release {
        let name = match selfbuild::this().install.kind() {
            Some(selfbuild::Kind::AppZip) => "jello-launcher-6.0.0-macos-universal.zip",
            Some(selfbuild::Kind::AppImage) => "jello-launcher-6.0.0-linux-x86_64.AppImage",
            Some(selfbuild::Kind::Tar) => "jello-launcher-6.0.0-linux-x86_64.tar.gz",
            _ => "jello-launcher-6.0.0-windows-x64.exe",
        };
        let launcher = Self::asset("launcher-v6.0.0", name, 16);
        Release { version: "6.0.0".into(), notes: jello6_notes(), prerelease: false, launcher }
    }

    /// The sample client release for every Minecraft version Jello plays.
    pub fn client_releases() -> Vec<ClientRelease> {
        jello_core::MINECRAFT_VERSIONS
            .iter()
            .map(|mc| {
                let mut r = Self::client_release();
                r.manifest.minecraft = mc.to_string();
                if let Some(a) = r.addons.as_mut() {
                    a.minecraft = mc.to_string();
                }
                r
            })
            .collect()
    }

    pub fn client_release() -> ClientRelease {
        let jar = Self::asset("client-v6.0.0", "jello-6.0.0.jar", 12);
        let sodium = sha_of(&fake_bytes("sodium-fabric-0.9.4+mc26.3.jar"));
        ClientRelease {
            version: "6.0.0".into(),
            notes: jello6_notes(),
            prerelease: false,
            manifest: Manifest {
                schema: "jello-release/2".into(),
                version: "6.0.0".into(),
                minecraft: "26.3".into(),
                launcher_min: "6.0.0".into(),
                client: vec![ClientFile { asset: jar.name.clone(), install: "jello.jar".into(), mod_key: None, sha256: jar.sha256.clone().unwrap_or_default(), size: jar.size, url: None, title: None }],
                addons: None,
            },
            addons: Some(AddonList {
                schema: "jello-addons/1".into(),
                minecraft: "26.3".into(),
                mods: vec![Addon {
                    id: "sodium".into(),
                    title: "Sodium".into(),
                    version: "0.9.4+mc26.3".into(),
                    file: "sodium-fabric-0.9.4+mc26.3.jar".into(),
                    url: "https://cdn.modrinth.com/data/AANobbMI/versions/WpLMZKBh/sodium-fabric-0.9.4%2Bmc26.3.jar".into(),
                    sha256: sodium,
                    size: 6 << 20,
                    license: None,
                    page: None,
                    switch: Some("sodium".into()),
                    description: None,
                }],
                libraries: Vec::new(),
                plugins: Vec::new(),
            }),
            assets: vec![jar],
        }
    }
}

impl UpdateSource for FakeSource {
    fn is_demo(&self) -> bool {
        true
    }
    fn latest<'a>(&'a self, _channel: UpdateChannel, skip: &'a [String]) -> BoxFuture<'a, Result<Option<Release>, UpdateError>> {
        Box::pin(async move {
            tokio::time::sleep(Duration::from_millis(900)).await;
            match self.mode {
                FakeMode::Offline => Err(UpdateError::Offline),
                FakeMode::UpToDate => Ok(None),
                FakeMode::Available | FakeMode::BadDownload => Ok(Some(Self::release()).filter(|r| is_newer(&r.version, &self.current) && !skip.contains(&r.version))),
            }
        })
    }
    fn latest_clients<'a>(&'a self, _channel: UpdateChannel, launcher: &'a str, versions: &'a [String], skip: &'a [String]) -> BoxFuture<'a, Result<ClientLookups, UpdateError>> {
        Box::pin(async move {
            match self.mode {
                FakeMode::Offline => Err(UpdateError::Offline),
                _ => Ok(pick_clients(Self::client_releases(), launcher, versions, skip)),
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
                std::fs::create_dir_all(d).map_err(io_err(Io::MakeFolder))?;
            }
            let part = part_of(dest);
            std::fs::write(&part, &bytes).map_err(io_err(Io::Write))?;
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

/// The jars Play put in `mods` (from the record): Jello and its add-ons, never the player's own.
pub fn client_files(mods: &Path) -> Vec<String> {
    read_record(mods).into_iter().filter(|n| jar_name(n)).collect()
}

/// The client version Play last put in `mods` (from the record).
pub fn installed_client(mods: &Path) -> Option<String> {
    std::fs::read(mods.join(CLIENT_RECORD))
        .ok()
        .and_then(|b| serde_json::from_slice::<serde_json::Value>(&b).ok())
        .and_then(|v| v.get("version").and_then(|s| s.as_str()).map(String::from))
}

fn write_record(mods: &Path, files: &[String], version: &str) -> std::io::Result<()> {
    std::fs::write(mods.join(CLIENT_RECORD), serde_json::json!({ "files": files, "version": version }).to_string())
}

impl ClientPlan {
    pub fn is_empty(&self) -> bool {
        self.install.is_empty() && self.remove.is_empty()
    }
}

/// Compare a mods folder with the release's client files. `addons_known`: the add-on list could be read, so a
/// file the last release put there and this one doesn't list goes; without it those files stay as they are.
pub fn plan_client(files: &[ClientFile], addons_known: bool, mods: &Path, enabled: &dyn Fn(&str) -> bool) -> ClientPlan {
    let mut plan = ClientPlan::default();
    let recorded = read_record(mods);
    for old in recorded.iter().cloned() {
        if !jar_name(&old) || files.iter().any(|f| f.install.eq_ignore_ascii_case(&old)) || !mods.join(&old).is_file() {
            continue;
        }
        if addons_known {
            plan.remove.push(mods.join(&old));
        } else {
            plan.record.push(old);
        }
    }
    for f in files {
        let dest = mods.join(&f.install);
        // an older Mods screen listed add-ons as the player's own, and turning one off there left a renamed copy
        let twin = mods.join(format!("{}.disabled", f.install));
        let plugin = f.mod_key.as_deref().is_some_and(|k| k.starts_with("plugin:"));
        if twin.is_file() && !plugin {
            plan.remove.push(twin);
        }
        if f.mod_key.as_deref().is_some_and(|k| !enabled(k)) {
            // a plugin's jar goes only if Play put it there: the player may have added the same file themselves
            let ours = !plugin || recorded.iter().any(|r| r.eq_ignore_ascii_case(&f.install));
            if dest.exists() && ours {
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

/// The libraries of `list` that are missing under `libs` (`game/libraries`) or differ from the list.
pub fn missing_libraries(list: &[Library], libs: &Path) -> Vec<Library> {
    list.iter()
        .filter(|l| {
            let Some(rel) = jello_game::library_path(&l.name) else { return false };
            let p = libs.join(rel);
            !(std::fs::metadata(&p).is_ok_and(|m| m.len() == l.size) && file_sha256(&p).is_ok_and(|h| h == l.sha256))
        })
        .cloned()
        .collect()
}

/// Record in `mods` the libraries of `list` that are in place (all but `left_out`): the game is started with them on
/// its classpath (`jello_game::LIBRARY_RECORD`).
fn record_libraries(mods: &Path, list: &[Library], left_out: &[String]) {
    let names: Vec<String> = list.iter().map(|l| l.name.clone()).filter(|n| !left_out.contains(n) && jello_game::library_path(n).is_some()).collect();
    if jello_game::read_library_record(mods) != names
        && let Err(e) = jello_game::write_library_record(mods, &names)
    {
        eprintln!("update: could not record the client's libraries in {}: {e}", mods.display());
    }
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
pub fn swap_client(plan: &ClientPlan, cache: &Path, mods: &Path, version: &str) -> std::io::Result<()> {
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
    write_record(mods, &plan.record, version)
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

/// How Play's client update went.
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct ClientDone {
    /// Something in the mods folder changed.
    pub changed: bool,
    /// Add-ons left out this time: (title, why).
    pub skipped: Vec<(String, String)>,
}

impl ClientDone {
    /// The quiet line under Play: "Playing without Baritone: github.com didn't answer."
    pub fn skipped_line(&self) -> Option<String> {
        match self.skipped.as_slice() {
            [] => None,
            [(name, why)] => Some(t!("updater.addon.skipped", addon = name.as_str(), reason = why.as_str())),
            more => {
                let names: Vec<&str> = more.iter().map(|(t, _)| t.as_str()).collect();
                Some(t!("updater.addon.skipped.several", addons = names.join(t!("list.sep"))))
            }
        }
    }
}

/// Why an add-on download didn't work, in a few words.
fn addon_why(e: &UpdateError, url: &str) -> String {
    match e {
        UpdateError::Offline => t!("updater.addon.why.offline", host = host_of(url)),
        UpdateError::Checksum | UpdateError::NoChecksum => t!("updater.addon.why.checksum").into(),
        UpdateError::Server(_) => t!("updater.addon.why.server", host = host_of(url)),
        UpdateError::BadData(_) => t!("updater.addon.why.partial").into(),
    }
}

impl Drop for ClientJob {
    fn drop(&mut self) {
        self.task.abort();
    }
}

enum CEv {
    Phase(ClientPhase),
    /// What Play's own look at the client releases found.
    Looked(Box<ClientLookups>),
    /// What changed, or why it could not.
    Done(Result<ClientDone, String>),
}

enum Ev {
    Checked { result: Result<Option<Release>, UpdateError>, manual: bool },
    ClientChecked(Result<Box<ClientLookups>, UpdateError>),
    Progress { client: bool, done: u64 },
    Downloaded(Result<PathBuf, UpdateError>),
    Verified(Result<(), String>),
    /// The background client download: bytes so far, then whether the Jello jar arrived.
    Prefetch { version: String, done: u64 },
    Prefetched { version: String, ok: bool },
}

/// What the app should do after [`UpdateState::pump`].
#[derive(Debug, Default)]
pub struct Pumped {
    /// A check finished at this time: store it as `last_checked`.
    pub checked_at: Option<i64>,
    /// A check by hand clears a skipped (rolled back) version.
    pub clear_skip: bool,
    /// The client update finished: start the game (with the reason it could not update, if any).
    pub client_done: Option<Result<ClientDone, String>>,
    /// The launcher file was checked again before installing: start the helper.
    pub install_ready: bool,
}

#[derive(Serialize, Deserialize)]
struct Saved {
    version: String,
    /// "downloading" or "ready".
    stage: String,
}

pub struct UpdateState {
    pub phase: Phase,
    pub source: Arc<dyn UpdateSource>,
    /// The running version (sample data may pretend to be older).
    pub current: String,
    /// The client release Play installs for the Minecraft version in view ([`view`](Self::view)): the newest this
    /// launcher can, as last found.
    pub target: Option<ClientRelease>,
    /// A newer client release for the version in view needs a newer launcher: (its version, the launcher it needs).
    pub client_needs: Option<(String, String)>,
    /// The client release Play installs, per Minecraft version (kept in `updates/client/releases.json`, so Play
    /// works offline with what was found before).
    targets: BTreeMap<String, ClientRelease>,
    /// Per Minecraft version: a newer client release needs a newer launcher.
    needs: BTreeMap<String, (String, String)>,
    /// The Minecraft version `target` and `client_needs` are for: the selected profile's.
    viewing: String,
    pub client: Option<ClientJob>,
    /// "Later" on an available update: no dot on the bell until the next check.
    pub dismissed: bool,
    /// The "Update ready" popover under the pill.
    pub pop_open: bool,
    /// When the last download started, and the bytes then (for "about 20 seconds left").
    dl_started: Option<(Instant, u64)>,
    /// The background download Play paused to update the client; it carries on afterwards.
    resume_after_client: Option<Release>,
    /// The client releases were looked at this session (by a check, or by Play).
    client_looked: bool,
    /// The background download of the client release Play installs next: (version, done, total) while it runs.
    pub prefetch: Option<(String, u64, u64)>,
    prefetch_task: Option<tokio::task::JoinHandle<()>>,
    /// The client release whose files are downloaded and checked, waiting for Play.
    pub prefetched: Option<String>,
    /// Versions the background download was started for this session (once each).
    prefetch_tried: Vec<String>,
    /// The client version in the selected profile's mods folder, with that folder (the app fills it).
    pub installed: Option<(PathBuf, Option<String>)>,
    /// `<JELLO_HOME>/updates`.
    pub dir: PathBuf,
    /// Filled while an update is ready, so quitting the launcher installs it (read in `main` after the window closes).
    pub on_quit: Arc<Mutex<Option<(PathBuf, String)>>>,
    rx: Receiver<Ev>,
    tx: Sender<Ev>,
    waker: Option<Waker>,
    rt: Option<tokio::runtime::Runtime>,
    task: Option<tokio::task::JoinHandle<()>>,
    /// The Jello data's add-on lists, per Minecraft version, with the oldest client each was tested with: used
    /// instead of the client release's own list for a client that new.
    data_addons: BTreeMap<String, (String, AddonList)>,
    /// Versions the Jello data says are pulled on this system: never installed or offered.
    pulled_clients: Vec<String>,
    pulled_launchers: Vec<String>,
}

/// `r` with the Jello data's add-on list for its Minecraft version, when the data has one and `r` is at least the
/// client it was tested with; else as it is (its own `compatible-mods.json`).
fn with_data_addons(mut r: ClientRelease, data: Option<&(String, AddonList)>) -> ClientRelease {
    if let Some((min, list)) = data
        && !is_newer(min, &r.version)
    {
        r.addons = Some(list.clone());
    }
    r
}

impl UpdateState {
    pub fn new(dir: PathBuf, snapshot: bool) -> UpdateState {
        let current = VERSION.to_string();
        let (tx, rx) = channel();
        UpdateState {
            phase: Phase::Idle,
            source: source_from_env(&current, snapshot),
            current,
            target: None,
            client_needs: None,
            targets: BTreeMap::new(),
            needs: BTreeMap::new(),
            viewing: String::new(),
            client: None,
            dismissed: false,
            pop_open: false,
            dl_started: None,
            resume_after_client: None,
            client_looked: false,
            prefetch: None,
            prefetch_task: None,
            prefetched: None,
            prefetch_tried: Vec::new(),
            installed: None,
            dir,
            on_quit: Arc::new(Mutex::new(None)),
            rx,
            tx,
            waker: None,
            rt: None,
            task: None,
            data_addons: BTreeMap::new(),
            pulled_clients: Vec::new(),
            pulled_launchers: Vec::new(),
        }
    }

    /// What the Jello data says now: its add-on lists (Minecraft version -> (client_min, list)) and the pulled
    /// client and launcher versions. A kept client release that is now pulled is dropped, and the next Play looks
    /// again (finding the one before it); a launcher update to a pulled version stops.
    pub fn set_data(&mut self, addons: BTreeMap<String, (String, AddonList)>, pulled_clients: Vec<String>, pulled_launchers: Vec<String>) {
        self.data_addons = addons;
        if pulled_clients != self.pulled_clients {
            let before = self.targets.len();
            self.targets.retain(|_, r| !pulled_clients.contains(&r.version));
            if self.targets.len() != before {
                eprintln!("update: a kept Jello client release was pulled; Play looks again");
                self.client_looked = false;
                self.prefetched = None;
            }
            self.pulled_clients = pulled_clients;
            self.sync_view();
        }
        if pulled_launchers != self.pulled_launchers {
            self.pulled_launchers = pulled_launchers;
            let pulled = self.newer().is_some_and(|r| self.pulled_launchers.contains(&r.version));
            if pulled {
                eprintln!("update: the launcher update found was pulled");
                if matches!(self.phase, Phase::Downloading { .. } | Phase::Ready { .. }) {
                    self.cancel();
                }
                if let Phase::Ready { release, .. } = &self.phase {
                    let _ = std::fs::remove_dir_all(self.release_dir(&release.version));
                    let _ = std::fs::remove_file(self.dir.join("state.json"));
                }
                self.phase = Phase::UpToDate;
                self.sync_quit();
            }
        }
    }

    /// Is the running launcher a pulled version?
    pub fn launcher_pulled(&self) -> bool {
        self.pulled_launchers.contains(&self.current)
    }

    /// Is client `version` pulled?
    pub fn client_pulled(&self, version: &str) -> bool {
        self.pulled_clients.iter().any(|v| v == version)
    }

    /// The Minecraft versions a client release this launcher can install was found for.
    pub fn found_versions(&self) -> Vec<String> {
        self.targets.keys().cloned().collect()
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

    /// `updates/client`: the client releases found last, one per Minecraft version (`releases.json`; launchers
    /// before 6.0 beta 5 kept one, in `release.json`), and their downloads (`<version>/`).
    fn client_dir(&self) -> PathBuf {
        self.dir.join("client")
    }

    /// Show the client release of Minecraft `mc` in `target` and `client_needs`: the app calls this with the
    /// selected profile's version.
    pub fn view(&mut self, mc: &str) {
        if self.viewing != mc {
            self.viewing = mc.to_string();
            self.sync_view();
        }
    }

    fn sync_view(&mut self) {
        self.target = self.targets.get(&self.viewing).cloned();
        self.client_needs = self.needs.get(&self.viewing).cloned();
    }

    /// The client release Play installs for Minecraft `mc`, as last found.
    #[cfg(test)]
    pub fn target_for(&self, mc: &str) -> Option<&ClientRelease> {
        self.targets.get(mc)
    }

    /// The add-on list for Minecraft `mc`: the Jello data's when the client release Play installs is at least the
    /// client that list was tested with, else the release's own (`compatible-mods.json`), as last found.
    pub fn addons_for(&self, mc: &str) -> Option<&AddonList> {
        let r = self.targets.get(mc)?;
        match self.data_addons.get(mc) {
            Some((min, list)) if !is_newer(min, &r.version) => Some(list),
            _ => r.addons.as_ref(),
        }
    }

    /// [`addons_for`](Self::addons_for), else, before any client release was looked up (offline), the Jello data's
    /// list when the client installed (`installed`) is new enough for it.
    pub fn addons_or_data(&self, mc: &str, installed: Option<&str>) -> Option<&AddonList> {
        self.addons_for(mc).or_else(|| {
            let v = installed?;
            let (min, list) = self.data_addons.get(mc)?;
            (!is_newer(min, v)).then_some(list)
        })
    }

    /// The client release's own add-on list for Minecraft `mc` (what the Jello data's list is compared with).
    pub fn release_addons_for(&self, mc: &str) -> Option<&AddonList> {
        self.targets.get(mc).and_then(|r| r.addons.as_ref())
    }

    /// The Jello data's list is the one in use for `mc`.
    pub fn data_addons_used(&self, mc: &str) -> bool {
        match (self.targets.get(mc), self.data_addons.get(mc)) {
            (Some(r), Some((min, _))) => !is_newer(min, &r.version),
            _ => false,
        }
    }

    /// Keep `r` as the client release Play installs for its Minecraft version, and view that version (sample data
    /// and tests).
    pub fn set_target(&mut self, r: ClientRelease) {
        let mc = r.manifest.minecraft.clone();
        self.targets.insert(mc.clone(), r);
        self.viewing = mc;
        self.sync_view();
    }

    /// Take what a look at the client releases found. A newer usable release replaces the one kept for its
    /// Minecraft version; the downloads of releases no version keeps go.
    fn take_lookup(&mut self, found: ClientLookups) {
        self.client_looked = true;
        let mut changed = false;
        for (mc, l) in found {
            let needs = l.needs_launcher.filter(|(v, _)| l.usable.as_ref().is_none_or(|u| is_newer(v, &u.version)));
            match needs {
                Some(n) => {
                    eprintln!("update: Jello client {} for Minecraft {mc} needs launcher {} or newer", n.0, n.1);
                    self.needs.insert(mc.clone(), n);
                }
                None => {
                    self.needs.remove(&mc);
                }
            }
            // nothing found for a version (none out yet, or the look stopped early): the one kept stays
            let Some(r) = l.usable else { continue };
            if self.targets.get(&mc).is_some_and(|t| *t == r) {
                continue;
            }
            eprintln!("update: Jello client {} is the newest for Minecraft {mc} this launcher can install", r.version);
            self.targets.insert(mc, r);
            changed = true;
        }
        self.sync_view();
        if !changed {
            return;
        }
        let dir = self.client_dir();
        if std::fs::create_dir_all(&dir).is_ok()
            && let Ok(j) = serde_json::to_vec_pretty(&self.targets)
        {
            let tmp = dir.join("releases.json.tmp");
            let _ = std::fs::write(&tmp, j).and_then(|_| std::fs::rename(&tmp, dir.join("releases.json")));
        }
        if let Ok(rd) = std::fs::read_dir(&dir) {
            for e in rd.flatten() {
                let n = e.file_name().to_string_lossy().into_owned();
                if e.path().is_dir() && !self.targets.values().any(|t| t.version == n) {
                    let _ = std::fs::remove_dir_all(e.path());
                }
            }
        }
    }

    /// The client releases kept by the last run: `releases.json`, or the one release of an older launcher's
    /// `release.json`. Those this launcher can't install are left out.
    fn read_targets(&self) -> BTreeMap<String, ClientRelease> {
        let dir = self.client_dir();
        let mut all: BTreeMap<String, ClientRelease> = std::fs::read(dir.join("releases.json")).ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or_else(|| {
            std::fs::read(dir.join("release.json"))
                .ok()
                .and_then(|b| serde_json::from_slice::<ClientRelease>(&b).ok())
                .map(|r| BTreeMap::from([(r.manifest.minecraft.clone(), r)]))
                .unwrap_or_default()
        });
        all.retain(|mc, r| r.manifest.minecraft == *mc && r.fits(&self.current));
        all
    }

    fn save_stage(&self, version: &str, stage: &str) {
        let s = Saved { version: version.into(), stage: stage.into() };
        if let Ok(j) = serde_json::to_vec_pretty(&s) {
            let _ = std::fs::create_dir_all(&self.dir);
            let tmp = self.dir.join("state.json.tmp");
            let _ = std::fs::write(&tmp, j).and_then(|_| std::fs::rename(&tmp, self.dir.join("state.json")));
        }
    }

    /// Back to where the last run left off: a download to resume, an update ready to install, the client release
    /// Play installs, or the notice that the helper rolled an update back. Returns the rolled back version.
    pub fn restore(&mut self, skipped: Option<&str>) -> Option<String> {
        self.targets = self.read_targets();
        self.sync_view();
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
            eprintln!("update: launcher {v} did not start, the helper put this version back");
            return rolled;
        }
        let (Some(saved), Some(release)) = (saved, release) else { return None };
        if skipped == Some(release.version.as_str()) || !(is_newer(&release.version, &self.current) || self.launcher_pulled()) || self.pulled_launchers.contains(&release.version) {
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
        let (src, tx, waker, current) = (self.source.clone(), self.tx.clone(), self.waker.clone(), self.current.clone());
        let (skip_l, skip_c) = (self.pulled_launchers.clone(), self.pulled_clients.clone());
        self.task = Some(self.handle().spawn(async move {
            let result = src.latest(channel, &skip_l).await;
            Self::send(&tx, &waker, Ev::Checked { result, manual });
            let found = src.latest_clients(channel, &current, &wanted_versions(), &skip_c).await;
            Self::send(&tx, &waker, Ev::ClientChecked(found.map(Box::new)));
        }));
    }

    /// False for a copy that can't replace itself (disk image, read-only folder, Flatpak): it never downloads one.
    pub fn can_replace_itself(&self) -> bool {
        selfbuild::blocked().is_none() || self.source.is_demo()
    }

    /// Fetch the launcher into `updates/<version>/`.
    pub fn download(&mut self, release: Release) {
        if self.busy() || !self.can_replace_itself() || self.pulled_launchers.contains(&release.version) {
            return;
        }
        let dir = self.release_dir(&release.version);
        if std::fs::create_dir_all(&dir).is_ok()
            && let Ok(j) = serde_json::to_vec_pretty(&release)
        {
            let _ = std::fs::write(dir.join("release.json"), j);
        }
        self.save_stage(&release.version, "downloading");
        self.dismissed = false;
        self.dl_started = Some((Instant::now(), 0));
        self.phase = Phase::Downloading { release: release.clone(), launcher: (0, release.launcher.size), client: (0, 0) };
        let (src, tx, waker) = (self.source.clone(), self.tx.clone(), self.waker.clone());
        self.task = Some(self.handle().spawn(async move {
            let r = async {
                let sha = release.launcher.sha256.clone().ok_or(UpdateError::NoChecksum)?;
                let file = dir.join(&release.launcher.name);
                let (t, w) = (tx.clone(), waker.clone());
                src.fetch(&release.launcher, &sha, &file, &move |d| Self::send(&t, &w, Ev::Progress { client: false, done: d })).await?;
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
            // a Mac zip or a .tar.gz is unpacked and checked now, so a bad one fails before anything changes
            let r = r.and_then(|()| if demo { Ok(()) } else { crate::selfupdate::prepare(&file).map(|_| ()) });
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
                    // a pulled launcher that runs is offered the version before it (the newest that isn't pulled)
                    let pulled_here = self.launcher_pulled();
                    self.phase = match result {
                        Ok(Some(rel))
                            if !self.pulled_launchers.contains(&rel.version)
                                && (is_newer(&rel.version, &self.current) || (pulled_here && rel.version != self.current))
                                && (manual || skipped != Some(rel.version.as_str())) =>
                        {
                            eprintln!("update: launcher {} is available", rel.version);
                            if auto && self.can_replace_itself() {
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
                Ev::ClientChecked(r) => match r {
                    Ok(found) => self.take_lookup(*found),
                    Err(e) => eprintln!("update: could not look at the client releases: {e:?}"),
                },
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
                            eprintln!("update: launcher {} downloaded and checked", release.version);
                            self.save_stage(&release.version, "ready");
                            Phase::Ready { release, file }
                        }
                        Err(error) => {
                            eprintln!("update: download failed: {error:?}");
                            if error.is_bad_file() {
                                // nothing of a file that can't be trusted stays
                                let _ = std::fs::remove_dir_all(self.release_dir(&release.version));
                                let _ = std::fs::remove_file(self.dir.join("state.json"));
                            }
                            Phase::Failed(Fail::Download { error, release })
                        }
                    };
                    self.sync_quit();
                }
                Ev::Prefetch { version, done } => {
                    if let Some((v, d, _)) = &mut self.prefetch
                        && *v == version
                    {
                        *d = done;
                    }
                }
                Ev::Prefetched { version, ok } => {
                    self.prefetch = None;
                    self.prefetch_task = None;
                    if ok {
                        eprintln!("update: Jello client {version} downloaded and checked");
                        self.prefetched = Some(version);
                    }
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
        let mut looked = None;
        if let Some(job) = &mut self.client {
            while let Ok(ev) = job.rx.try_recv() {
                match ev {
                    CEv::Phase(p) => job.phase = p,
                    CEv::Done(r) => out.client_done = Some(r),
                    CEv::Looked(l) => looked = Some(l),
                }
            }
        }
        if let Some(l) = looked {
            self.take_lookup(*l);
        }
        if out.client_done.is_some() {
            self.client = None;
            // the mods folder's record changed: read it again
            self.installed = None;
            if let Some(r) = self.resume_after_client.take() {
                self.download(r);
            }
        }
        out
    }

    /// Press Play: put the newest client release for Minecraft `mc_version` this launcher can install, and the
    /// add-ons the profile has switched on, in `mods` first, and the release's libraries in `libs` (the shared
    /// `game/libraries`). The first Play of a session looks at the client releases unless a check did already;
    /// offline it uses the release found before. Returns false when there is nothing to do (no client release known
    /// for that version), so the game starts straight away.
    pub fn start_client(&mut self, mc_version: &str, mods: PathBuf, libs: PathBuf, enabled: Vec<String>, chan: UpdateChannel) -> bool {
        if self.client.is_some() {
            return false;
        }
        let look = !self.client_looked && !self.source.is_demo();
        let data = self.data_addons.get(mc_version).cloned();
        let known = self.targets.get(mc_version).cloned().map(|r| with_data_addons(r, data.as_ref()));
        if !look && known.is_none() {
            return false;
        }
        // once a session: offline, every Play would wait for the same timeout again
        self.client_looked = true;
        // Play takes over the background client download (its .part files carry on)
        if let Some(t) = self.prefetch_task.take() {
            t.abort();
        }
        self.prefetch = None;
        // the record changes
        self.installed = None;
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
        let dir = self.client_dir();
        let version = known.as_ref().map_or_else(|| current.clone(), |r| r.version.clone());
        let mut wanted = wanted_versions();
        if !wanted.contains(&mc) {
            wanted.push(mc.clone());
        }
        let skip = self.pulled_clients.clone();
        let task = self.handle().spawn(async move {
            let send = |e: CEv| {
                let _ = tx.send(e);
                if let Some(w) = &waker {
                    w.wake();
                }
            };
            let r = async {
                let mut release = known;
                if look {
                    match src.latest_clients(chan, &current, &wanted, &skip).await {
                        Ok(l) => {
                            if let Some(u) = l.get(&mc).and_then(|l| l.usable.as_ref()) {
                                release = Some(with_data_addons(u.clone(), data.as_ref()));
                            }
                            send(CEv::Looked(Box::new(l)));
                        }
                        Err(e) => eprintln!("update: could not look at the client releases: {e:?}"),
                    }
                }
                let release = match release {
                    Some(r) if r.manifest.minecraft == mc => r,
                    Some(r) => {
                        eprintln!("update: Jello client {} is for Minecraft {}, not {mc}", r.version, r.manifest.minecraft);
                        return Ok(ClientDone::default());
                    }
                    None => {
                        eprintln!("update: no Jello client release for launcher {current} yet");
                        return Ok(ClientDone::default());
                    }
                };
                let cache = dir.join(&release.version);
                let files = release.files();
                let known_addons = release.addons.is_some();
                // `None`: the add-on list could not be read, so the libraries recorded last stay as they are
                let libraries = release.addons.as_ref().map(|l| l.libraries.clone());
                let (mo, lb, ls) = (mods.clone(), libs.clone(), libraries.clone());
                let (mut plan, fetch_libs) = tokio::task::spawn_blocking(move || {
                    let plan = plan_client(&files, known_addons, &mo, &|k| enabled.iter().any(|e| e == k));
                    (plan, ls.map(|l| missing_libraries(&l, &lb)).unwrap_or_default())
                })
                .await
                .map_err(|e| e.to_string())?;
                if plan.is_empty() && fetch_libs.is_empty() {
                    if installed_client(&mods).as_deref() != Some(release.version.as_str()) {
                        let _ = write_record(&mods, &plan.record, &release.version);
                    }
                    if let Some(l) = &libraries {
                        record_libraries(&mods, l, &[]);
                    }
                    return Ok(ClientDone::default());
                }
                let total: u64 = plan.install.iter().map(|f| f.size).sum::<u64>() + fetch_libs.iter().map(|l| l.size).sum::<u64>();
                send(CEv::Phase(ClientPhase::Downloading { done: 0, total }));
                let mut base = 0u64;
                let mut got = Vec::new();
                let mut skipped = Vec::new();
                for f in std::mem::take(&mut plan.install) {
                    let asset = match &f.url {
                        // an add-on, from its authors' own site
                        Some(u) => Asset { name: f.asset.clone(), url: u.clone(), size: f.size, sha256: Some(f.sha256.clone()) },
                        None => {
                            let a = release.asset(&f.asset).cloned().ok_or_else(|| format!("The release is missing {}.", f.asset))?;
                            if a.sha256.as_ref().is_some_and(|s| *s != f.sha256) {
                                return Err(UpdateError::Checksum.message());
                            }
                            a
                        }
                    };
                    let (t, w) = (tx.clone(), waker.clone());
                    let progress = move |d: u64| {
                        let _ = t.send(CEv::Phase(ClientPhase::Downloading { done: base + d, total }));
                        if let Some(w) = &w {
                            w.wake();
                        }
                    };
                    match src.fetch(&asset, &f.sha256, &cache.join(&f.asset), &progress).await {
                        Ok(()) => got.push(f.clone()),
                        // an add-on is never worth not playing for
                        Err(e) if f.url.is_some() => {
                            eprintln!("update: add-on {} left out: {e:?}", f.asset);
                            skipped.push((f.title.clone().unwrap_or_else(|| f.asset.clone()), addon_why(&e, &asset.url)));
                            plan.record.retain(|n| !n.eq_ignore_ascii_case(&f.install));
                        }
                        Err(e) => return Err(e.message()),
                    }
                    base += f.size;
                }
                // the libraries, from Maven Central into the shared libraries folder; like an add-on, one that can't
                // be fetched is left out (the game starts, without Microsoft login)
                let mut left_out = Vec::new();
                for l in fetch_libs {
                    let Some(rel) = jello_game::library_path(&l.name) else { continue };
                    let asset = Asset { name: l.name.clone(), url: l.url.clone(), size: l.size, sha256: Some(l.sha256.clone()) };
                    let (t, w) = (tx.clone(), waker.clone());
                    let progress = move |d: u64| {
                        let _ = t.send(CEv::Phase(ClientPhase::Downloading { done: base + d, total }));
                        if let Some(w) = &w {
                            w.wake();
                        }
                    };
                    if let Err(e) = src.fetch(&asset, &l.sha256, &libs.join(rel), &progress).await {
                        eprintln!("update: library {} left out: {e:?}", l.name);
                        skipped.push((l.title().to_string(), addon_why(&e, &l.url)));
                        left_out.push(l.name.clone());
                    }
                    base += l.size;
                }
                // the game gets the libraries that are in place, once its client files are
                let record_libs = || {
                    if let Some(l) = &libraries {
                        record_libraries(&mods, l, &left_out);
                    }
                };
                plan.install = got;
                if plan.is_empty() {
                    let _ = write_record(&mods, &plan.record, &release.version);
                    record_libs();
                    return Ok(ClientDone { changed: false, skipped });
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
                let (p, c, mo, v) = (plan.clone(), cache.clone(), mods.clone(), release.version.clone());
                tokio::task::spawn_blocking(move || swap_client(&p, &c, &mo, &v)).await.map_err(|e| e.to_string())?.map_err(|e| t!("updater.io.swap", error = e.to_string()))?;
                record_libs();
                eprintln!("update: Jello client {} files updated in {}", release.version, mods.display());
                Ok::<ClientDone, String>(ClientDone { changed: true, skipped })
            }
            .await;
            send(CEv::Done(r));
        });
        self.client = Some(ClientJob { version, phase: ClientPhase::Planning, rx, task });
        self.resume_after_client = resume;
        true
    }

    /// The client version in the selected profile's mods folder: what Play put there last.
    pub fn installed_client(&mut self, mods: &Path) -> Option<String> {
        match &self.installed {
            Some((p, v)) if p == mods => v.clone(),
            _ => {
                let v = installed_client(mods);
                self.installed = Some((mods.to_path_buf(), v.clone()));
                v
            }
        }
    }

    /// The client releases were looked at this session.
    pub fn looked(&self) -> bool {
        self.client_looked
    }

    /// Is there a client release, for the Minecraft version in view, newer than `installed` for Play to put in place?
    pub fn client_waiting(&self, installed: Option<&str>) -> Option<&ClientRelease> {
        // a pulled client goes back to the release kept (older) at the next Play
        self.target.as_ref().filter(|r| installed.is_none_or(|v| is_newer(&r.version, v) || (self.client_pulled(v) && r.version != v)))
    }

    /// With automatic updates on: download the client release Play installs next, so Play only puts it in place.
    /// Once a session per version; Play takes over a download that is still running.
    pub fn prefetch_client(&mut self, installed: Option<&str>) {
        let Some(r) = self.client_waiting(installed).cloned() else { return };
        let data = self.data_addons.get(&r.manifest.minecraft).cloned();
        let r = with_data_addons(r, data.as_ref());
        if self.source.is_demo() || self.client.is_some() || self.prefetch.is_some() || self.prefetch_tried.contains(&r.version) || self.prefetched.as_ref() == Some(&r.version) {
            return;
        }
        self.prefetch_tried.push(r.version.clone());
        let files = r.files();
        let total: u64 = files.iter().map(|f| f.size).sum();
        self.prefetch = Some((r.version.clone(), 0, total));
        let cache = self.client_dir().join(&r.version);
        let (src, tx, waker) = (self.source.clone(), self.tx.clone(), self.waker.clone());
        self.prefetch_task = Some(self.handle().spawn(async move {
            let mut base = 0u64;
            let mut ok = true;
            for f in files {
                let asset = match &f.url {
                    Some(u) => Asset { name: f.asset.clone(), url: u.clone(), size: f.size, sha256: Some(f.sha256.clone()) },
                    None => match r.asset(&f.asset) {
                        Some(a) if a.sha256.as_ref().is_none_or(|s| *s == f.sha256) => a.clone(),
                        _ => {
                            ok = false;
                            break;
                        }
                    },
                };
                let (t, w, v) = (tx.clone(), waker.clone(), r.version.clone());
                let progress = move |d: u64| Self::send(&t, &w, Ev::Prefetch { version: v.clone(), done: base + d });
                if let Err(e) = src.fetch(&asset, &f.sha256, &cache.join(&f.asset), &progress).await {
                    eprintln!("update: background download of {} stopped: {e:?}", f.asset);
                    // an add-on is tried again at Play; without the jar there is nothing to put in place
                    if f.url.is_none() {
                        ok = false;
                        break;
                    }
                }
                base += f.size;
            }
            Self::send(&tx, &waker, Ev::Prefetched { version: r.version.clone(), ok });
        }));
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
        let l = rel.launcher.size;
        self.current = "5.1.0".into();
        // the client release Play installs next, as a check would have found it
        if name.starts_with("update-") {
            for mut c in FakeSource::client_releases() {
                c.manifest.launcher_min = "5.1.0".into();
                if name == "update-needs" {
                    self.needs.insert(c.manifest.minecraft.clone(), ("6.1.0".into(), "6.1.0".into()));
                }
                self.set_target(c);
            }
            self.client_looked = true;
        }
        self.phase = match name {
            "update-current" | "update-needs" => Phase::UpToDate,
            "update-checking" => Phase::Checking { manual: false },
            "update-available" => Phase::Available(rel),
            "update-downloading" => {
                self.dl_started = Some((Instant::now() - Duration::from_secs(16), 0));
                Phase::Downloading { release: rel, launcher: (9 << 20, l), client: (0, 0) }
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
                let c = FakeSource::client_release();
                let total: u64 = c.files().iter().map(|f| f.size).sum();
                // after the restart: the launcher is new, the client files come at Play
                self.current = rel.version.clone();
                let phase = if name == "play-update" { ClientPhase::Downloading { done: (total * 46) / 100, total } } else { ClientPhase::WaitingForGame };
                let (_tx, rx) = channel();
                let task = self.handle().spawn(async {});
                self.client = Some(ClientJob { version: c.version.clone(), phase, rx, task });
                for c in FakeSource::client_releases() {
                    self.set_target(c);
                }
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
        ClientFile { asset: name.into(), install: install.into(), mod_key: key.map(String::from), sha256: sha_of(bytes), size: bytes.len() as u64, url: None, title: None }
    }

    fn addon(id: &str, file: &str, switch: Option<&str>, bytes: &[u8]) -> Addon {
        Addon {
            id: id.into(),
            title: id.into(),
            version: "1".into(),
            file: file.into(),
            url: format!("https://cdn.modrinth.com/data/abc/versions/def/{file}"),
            sha256: sha_of(bytes),
            size: bytes.len() as u64,
            license: None,
            page: None,
            switch: switch.map(String::from),
            description: None,
        }
    }

    fn client(version: &str, launcher_min: &str, jar: &[u8], addons: Option<Vec<Addon>>) -> ClientRelease {
        ClientRelease {
            version: version.into(),
            notes: Vec::new(),
            prerelease: true,
            manifest: Manifest {
                schema: "jello-release/2".into(),
                version: version.into(),
                minecraft: "26.3".into(),
                launcher_min: launcher_min.into(),
                client: vec![file(&format!("jello-{version}.jar"), "jello.jar", None, jar)],
                addons: None,
            },
            addons: addons.map(|mods| AddonList { schema: "jello-addons/1".into(), minecraft: "26.3".into(), mods, libraries: Vec::new(), plugins: Vec::new() }),
            assets: Vec::new(),
        }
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
        assert_eq!(version_cmp("6.0.0-beta.2", "6.0.0-beta.10"), std::cmp::Ordering::Less);
        assert_eq!(version_cmp("6.0.0", "6.0"), std::cmp::Ordering::Equal);
        assert_eq!(short("6.0.0"), "6.0");
        assert_eq!(short("6.0.1"), "6.0.1");
        assert_eq!(short("6.1.0-beta.1"), "6.1 beta 1");
        assert_eq!(short("6.0.0-beta.1"), "6.0 beta 1");
        assert_eq!(short("6.0.0-beta.1.1"), "6.0 beta 1.1");
        assert_eq!(major_minor("6.0.3"), "6.0");
    }

    #[test]
    fn notes_are_the_first_list_only() {
        let body = "Intro.\n\n## What's new\n\n- **Jello Atlas**: A map.\n- **Add-ons**: From their pages.\n\n## Known issues\n\nNo server yet.\n\n## Compatible add-ons\n\n- **Sodium** 0.9.4 by JellySquid\n";
        let n = parse_notes(body);
        assert_eq!(n.iter().map(|n| n.title.as_str()).collect::<Vec<_>>(), ["Jello Atlas", "Add-ons"]);
        assert_eq!(n[0].body, "A map.");
    }

    #[test]
    fn tags_name_their_stream() {
        assert_eq!(tag_version("launcher-v6.0.0-beta.1", LAUNCHER_TAG), Some("6.0.0-beta.1"));
        assert_eq!(tag_version("Client-V6.0.0", CLIENT_TAG), Some("6.0.0"));
        assert_eq!(tag_version("client-v6.0.0", LAUNCHER_TAG), None);
        assert_eq!(tag_version("v6.0.0", LAUNCHER_TAG), None);
        assert_eq!(tag_version("launcher-v", LAUNCHER_TAG), None);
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
        let h = "A".repeat(64);
        let ok = format!(
            r#"{{"schema":"jello-release/2","version":"6.0.0","minecraft":"26.3","launcher_min":"6.0.0-beta.1","client":[{{"asset":"jello-6.0.0.jar","install":"jello.jar","sha256":"{h}","size":3}}],"addons":{{"asset":"compatible-mods.json","sha256":"{h}","size":9}}}}"#
        );
        let m = Manifest::parse(ok.as_bytes()).unwrap();
        assert_eq!(m.launcher_min, "6.0.0-beta.1");
        assert_eq!(m.addons.unwrap().asset, "compatible-mods.json");
        for bad in ["../jello.jar", "mods\\\\x.jar", "C:x.jar", "jello.exe", ".hidden.jar"] {
            let j = ok.replace("\"install\":\"jello.jar\"", &format!("\"install\":\"{bad}\""));
            assert!(Manifest::parse(j.as_bytes()).is_err(), "{bad}");
        }
        // the old one-release format, a client file with an address, an add-on list outside the release
        assert!(Manifest::parse(ok.replace("jello-release/2", "jello-release/1").as_bytes()).is_err());
        assert!(Manifest::parse(ok.replace("\"size\":3", "\"size\":3,\"url\":\"https://cdn.modrinth.com/data/x/y.jar\"").as_bytes()).is_err());
        assert!(Manifest::parse(ok.replace("\"asset\":\"compatible-mods.json\"", "\"asset\":\"../x.json\"").as_bytes()).is_err());
        // a client release without launcher_min is not read
        assert!(Manifest::parse(ok.replace("\"launcher_min\":\"6.0.0-beta.1\",", "").as_bytes()).is_err());
    }

    #[test]
    fn add_ons_come_only_from_their_official_sites() {
        assert!(allowed_addon_url("https://cdn.modrinth.com/data/AANobbMI/versions/WpLMZKBh/sodium-fabric-0.9.4%2Bmc26.3.jar", None));
        assert!(allowed_addon_url("https://github.com/cabaletta/baritone/releases/download/v1.20.0/baritone-api-fabric-1.20.0.jar", None));
        for bad in [
            "https://github.com/someone/else/releases/download/v1/x.jar",
            "https://cdn.modrinth.com/other/x.jar",
            "http://cdn.modrinth.com/data/a/x.jar",
            "https://cdn.modrinth.com.evil.example/data/a/x.jar",
            "https://cdn.modrinth.com/data/../../x.jar",
            "https://cdn.modrinth.com/data/%2E%2E/x.jar",
            "https://cdn.modrinth.com/data/a/x.jar?u=1",
            "https://cdn.modrinth.com/data/",
            "https://example.com/x.jar",
        ] {
            assert!(!allowed_addon_url(bad, None), "{bad}");
        }
        assert!(allowed_addon_url("http://127.0.0.1:18765/addons/x.jar", Some("http://127.0.0.1:18765/")));
        // Jello's own files stay GitHub-only
        assert!(!allowed_url("https://cdn.modrinth.com/data/a/x.jar", None));
        assert_eq!(host_of("https://cdn.modrinth.com/data/a/x.jar"), "cdn.modrinth.com");

        let h = "b".repeat(64);
        let list = |file: &str, url: &str| format!(r#"{{"schema":"jello-addons/1","minecraft":"26.3","mods":[{{"id":"sodium","title":"Sodium","version":"0.9.4","file":"{file}","url":"{url}","sha256":"{h}","size":5,"switch":"sodium"}}]}}"#);
        let ok = AddonList::parse(list("sodium-fabric-0.9.4+mc26.3.jar", "https://cdn.modrinth.com/data/AANobbMI/versions/WpLMZKBh/sodium-fabric-0.9.4%2Bmc26.3.jar").as_bytes(), None).unwrap();
        assert_eq!(ok.mods[0].switch.as_deref(), Some("sodium"));
        assert!(AddonList::parse(list("sodium.jar", "https://example.com/sodium.jar").as_bytes(), None).is_err());
        assert!(AddonList::parse(list("../sodium.jar", "https://cdn.modrinth.com/data/a/b/sodium.jar").as_bytes(), None).is_err());
        assert!(AddonList::parse(list("sodium.exe", "https://cdn.modrinth.com/data/a/b/sodium.exe").as_bytes(), None).is_err());
    }

    fn library(name: &str, bytes: &[u8]) -> Library {
        let url = format!("{MAVEN_CENTRAL}{}", jello_game::library_path(name).unwrap());
        Library { name: name.into(), url, sha256: sha_of(bytes), size: bytes.len() as u64, license: Some("MIT".into()), page: None }
    }

    #[test]
    fn libraries_come_only_from_maven_central_at_their_own_path() {
        let auth = "net.raphimc:MinecraftAuth:5.0.2";
        assert!(allowed_library_url(auth, "https://repo1.maven.org/maven2/net/raphimc/MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar", None));
        assert!(allowed_library_url("net.lenni0451.commons:httpclient:1.9.2", "https://repo1.maven.org/maven2/net/lenni0451/commons/httpclient/1.9.2/httpclient-1.9.2.jar", None));
        for bad in [
            // another library's path, or another version's
            "https://repo1.maven.org/maven2/net/raphimc/MinecraftAuth/5.0.1/MinecraftAuth-5.0.1.jar",
            "https://repo1.maven.org/maven2/net/lenni0451/commons/gson/1.9.2/gson-1.9.2.jar",
            "https://repo1.maven.org/maven2/net/raphimc/MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar?x=1",
            "https://repo1.maven.org/maven2/net/raphimc/MinecraftAuth/5.0.2/../5.0.2/MinecraftAuth-5.0.2.jar",
            "http://repo1.maven.org/maven2/net/raphimc/MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar",
            "https://repo1.maven.org.evil.example/maven2/net/raphimc/MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar",
            "https://repo.maven.apache.org/maven2/net/raphimc/MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar",
            "https://cdn.modrinth.com/data/net/raphimc/MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar",
        ] {
            assert!(!allowed_library_url(auth, bad, None), "{bad}");
        }
        // a name that isn't a plain Maven name is never fetched, wherever it points
        for name in ["..:x:1", "a:b:c:natives-windows", "a:b:c@zip", "a/b:c:1"] {
            assert!(!allowed_library_url(name, "https://repo1.maven.org/maven2/a/b/c/b-c.jar", None), "{name}");
        }
        // the loopback test server, under /maven2/
        let local = Some("http://127.0.0.1:18765");
        assert!(allowed_library_url(auth, "http://127.0.0.1:18765/maven2/net/raphimc/MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar", local));
        assert!(!allowed_library_url(auth, "http://127.0.0.1:18765/addons/net/raphimc/MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar", local));
        // Jello's own files and the add-ons don't come from Maven Central
        assert!(!allowed_url("https://repo1.maven.org/maven2/x.jar", None) && !allowed_addon_url("https://repo1.maven.org/maven2/x.jar", None));
        assert_eq!(library(auth, b"x").title(), "MinecraftAuth");
    }

    #[test]
    fn the_add_on_list_may_name_libraries() {
        let h = "c".repeat(64);
        let base = r#"{"schema":"jello-addons/1","minecraft":"26.3","mods":[]}"#;
        // a list from before libraries: none, and an older launcher reads a list with them
        assert!(AddonList::parse(base.as_bytes(), None).unwrap().libraries.is_empty());
        let with = |name: &str, url: &str| base.replace("\"mods\":[]", &format!(r#""mods":[],"libraries":[{{"name":"{name}","url":"{url}","sha256":"{h}","size":175855,"license":"LGPL-3.0","page":"https://github.com/RaphiMC/MinecraftAuth"}}]"#));
        let ok = AddonList::parse(with("net.raphimc:MinecraftAuth:5.0.2", "https://repo1.maven.org/maven2/net/raphimc/MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar").as_bytes(), None).unwrap();
        assert_eq!(ok.libraries[0].size, 175855);
        assert_eq!(ok.libraries[0].license.as_deref(), Some("LGPL-3.0"));
        assert!(AddonList::parse(with("net.raphimc:MinecraftAuth:5.0.2", "https://example.com/MinecraftAuth-5.0.2.jar").as_bytes(), None).is_err());
        assert!(AddonList::parse(with("..:MinecraftAuth:5.0.2", "https://repo1.maven.org/maven2/../MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar").as_bytes(), None).is_err());
        assert!(AddonList::parse(with("net.raphimc:MinecraftAuth:5.0.2", "https://repo1.maven.org/maven2/net/raphimc/MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar").replace(&h, "abc").as_bytes(), None).is_err());
    }

    #[test]
    fn play_puts_the_libraries_in_place_and_records_them_for_the_classpath() {
        let d = tmp("libraries");
        let (mods, libs) = (d.join("mods"), d.join("game/libraries"));
        // the sample source: nothing goes on the network, and each file arrives as `fake_bytes(<its asset name>)`
        let mut u = UpdateState::new(d.join("updates"), true);
        let jar = fake_bytes("jello-6.0.0.jar");
        let auth = library("net.raphimc:MinecraftAuth:5.0.2", &fake_bytes("net.raphimc:MinecraftAuth:5.0.2"));
        let gson = library("net.lenni0451.commons:gson:1.9.2", b"not what arrives");
        let mut c = client("6.0.0", "6.0.0", &jar, Some(Vec::new()));
        c.addons.as_mut().unwrap().libraries = vec![auth.clone(), gson.clone()];
        // the client files are in place already: only the libraries are missing
        std::fs::create_dir_all(&mods).unwrap();
        std::fs::write(mods.join("jello.jar"), &jar).unwrap();
        write_record(&mods, &["jello.jar".into()], "6.0.0").unwrap();
        assert_eq!(missing_libraries(&c.addons.as_ref().unwrap().libraries, &libs).len(), 2);
        u.set_target(c.clone());
        let play = |u: &mut UpdateState| {
            assert!(u.start_client("26.3", mods.clone(), libs.clone(), Vec::new(), UpdateChannel::Beta));
            let t = Instant::now();
            loop {
                if let Some(r) = u.pump(0, None, false).client_done {
                    break r.unwrap();
                }
                assert!(t.elapsed() < Duration::from_secs(30), "Play never finished");
                std::thread::sleep(Duration::from_millis(20));
            }
        };
        let done = play(&mut u);
        let auth_jar = libs.join("net/raphimc/MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar");
        assert_eq!(std::fs::read(&auth_jar).unwrap(), fake_bytes(&auth.name));
        // the one that didn't match is left out, said in the line under Play, and not recorded
        assert!(!libs.join("net/lenni0451/commons/gson/1.9.2/gson-1.9.2.jar").exists());
        assert_eq!(done.skipped, [("gson".to_string(), "its file didn't match the list".to_string())]);
        assert_eq!(jello_game::read_library_record(&mods), [auth.name.clone()]);
        assert_eq!(std::fs::read(mods.join("jello.jar")).unwrap(), jar, "the client files are not touched");

        // a release that names no libraries: the record goes empty, the shared files stay
        let mut none = c.clone();
        none.addons.as_mut().unwrap().libraries.clear();
        u.set_target(none);
        play(&mut u);
        assert!(jello_game::read_library_record(&mods).is_empty());
        assert!(auth_jar.is_file());

        // an add-on list that couldn't be read: the record stays as it was
        jello_game::write_library_record(&mods, std::slice::from_ref(&auth.name)).unwrap();
        let mut unknown = c.clone();
        unknown.addons = None;
        u.set_target(unknown);
        play(&mut u);
        assert_eq!(jello_game::read_library_record(&mods), [auth.name.clone()]);
        let _ = std::fs::remove_dir_all(&d);
    }

    fn client_for(mc: &str, version: &str, launcher_min: &str) -> ClientRelease {
        let mut c = client(version, launcher_min, version.as_bytes(), None);
        c.manifest.minecraft = mc.into();
        c
    }

    fn addon_list(mc: &str, ids: &[&str]) -> AddonList {
        let mods = ids
            .iter()
            .map(|id| Addon {
                id: id.to_string(),
                title: id.to_string(),
                version: "1.0.0".into(),
                file: format!("{id}-1.0.0.jar"),
                url: format!("https://cdn.modrinth.com/data/sample/{id}-1.0.0.jar"),
                sha256: String::new(),
                size: 1,
                license: None,
                page: None,
                switch: Some(id.to_string()),
                description: None,
            })
            .collect();
        AddonList { schema: "jello-addons/1".into(), minecraft: mc.into(), mods, libraries: Vec::new(), plugins: Vec::new() }
    }

    #[test]
    fn a_pulled_client_is_never_picked_and_an_installed_one_goes_back() {
        let all = vec![client_for("26.4.1", "6.0.0-beta.5", "6.0.0-beta.5"), client_for("26.4.1", "6.0.0-beta.6", "6.0.0-beta.5")];
        let pulled = vec!["6.0.0-beta.6".to_string()];
        // the newest release that isn't pulled
        let got = pick_clients(all.clone(), "6.0.0-beta.6", &["26.4.1".to_string()], &pulled);
        assert_eq!(got["26.4.1"].usable.as_ref().map(|r| r.version.as_str()), Some("6.0.0-beta.5"));

        let d = tmp("pulled-client");
        let mut u = UpdateState::new(d.join("updates"), true);
        u.current = "6.0.0-beta.6".into();
        u.view("26.4.1");
        u.take_lookup(pick_clients(all, "6.0.0-beta.6", &["26.4.1".to_string()], &[]));
        assert_eq!(u.target.as_ref().map(|r| r.version.as_str()), Some("6.0.0-beta.6"));
        // the data says beta 6 was pulled: it is not kept, and Play looks again
        u.set_data(BTreeMap::new(), pulled.clone(), Vec::new());
        assert!(u.client_pulled("6.0.0-beta.6"));
        assert!(u.target.is_none());
        assert!(!u.looked());
        // the look finds beta 5: a profile with the pulled beta 6 installed gets it at its next Play, one with
        // beta 5 has nothing waiting
        u.take_lookup(pick_clients(vec![client_for("26.4.1", "6.0.0-beta.5", "6.0.0-beta.5")], "6.0.0-beta.6", &["26.4.1".to_string()], &pulled));
        assert_eq!(u.client_waiting(Some("6.0.0-beta.6")).map(|r| r.version.as_str()), Some("6.0.0-beta.5"));
        assert!(u.client_waiting(Some("6.0.0-beta.5")).is_none());
    }

    #[test]
    fn a_pulled_launcher_is_never_downloaded() {
        let d = tmp("pulled-launcher");
        let mut u = UpdateState::new(d.join("updates"), true);
        u.current = "6.0.0-beta.5".into();
        u.set_data(BTreeMap::new(), Vec::new(), vec!["6.0.0-beta.7".to_string()]);
        assert!(!u.launcher_pulled());
        let mut r = FakeSource::release();
        r.version = "6.0.0-beta.7".into();
        u.download(r);
        assert!(!u.busy());
        assert!(!d.join("updates").join("6.0.0-beta.7").exists());
        // the one running was pulled
        u.set_data(BTreeMap::new(), Vec::new(), vec!["6.0.0-beta.5".to_string()]);
        assert!(u.launcher_pulled());
    }

    #[test]
    fn the_data_add_on_list_is_used_from_its_client_min() {
        let d = tmp("data-addons");
        let mut u = UpdateState::new(d.join("updates"), true);
        u.current = "6.0.0-beta.6".into();
        let mut r = client_for("26.4.1", "6.0.0-beta.5", "6.0.0-beta.5");
        r.addons = Some(addon_list("26.4.1", &["sodium"]));
        u.set_target(r);
        let data = addon_list("26.4.1", &["sodium", "viafabricplus"]);
        // made for clients from beta 6: beta 5 keeps its own list
        u.set_data(BTreeMap::from([("26.4.1".to_string(), ("6.0.0-beta.6".to_string(), data.clone()))]), Vec::new(), Vec::new());
        assert_eq!(u.addons_for("26.4.1").map(|a| a.mods.len()), Some(1));
        assert!(!u.data_addons_used("26.4.1"));
        assert!(u.addons_or_data("26.4.1", Some("6.0.0-beta.6")).is_some_and(|a| a.mods.len() == 1));
        // from beta 5: the data's list
        u.set_data(BTreeMap::from([("26.4.1".to_string(), ("6.0.0-beta.5".to_string(), data))]), Vec::new(), Vec::new());
        assert_eq!(u.addons_for("26.4.1").map(|a| a.mods.len()), Some(2));
        assert!(u.data_addons_used("26.4.1"));
        assert_eq!(u.release_addons_for("26.4.1").map(|a| a.mods.len()), Some(1));
        // no client release known yet (offline): the installed client decides
        let mut offline = UpdateState::new(d.join("offline"), true);
        offline.set_data(BTreeMap::from([("26.4.1".to_string(), ("6.0.0-beta.5".to_string(), addon_list("26.4.1", &["sodium", "viafabricplus"])))]), Vec::new(), Vec::new());
        assert!(offline.addons_or_data("26.4.1", Some("6.0.0-beta.5")).is_some());
        assert!(offline.addons_or_data("26.4.1", Some("6.0.0-beta.4")).is_none());
        assert!(offline.addons_or_data("26.4.1", None).is_none());
    }

    #[test]
    fn each_minecraft_version_keeps_its_own_client_release() {
        let all = vec![client_for("26.3", "6.0.0-beta.4", "6.0.0-beta.4"), client_for("26.4.1", "6.0.0-beta.5", "6.0.0-beta.5"), client_for("26.4.1", "6.0.0-beta.6", "6.0.0-beta.6"), client_for("1.21", "6.0.0-beta.7", "6.0.0-beta.0")];
        let wanted = vec!["26.4.1".to_string(), "26.3".to_string()];
        let got = pick_clients(all, "6.0.0-beta.5", &wanted, &[]);
        // newer 26.4.1 releases never take a 26.3 profile's client away; a version the launcher didn't know of comes
        // in with its release (the version menu lists it)
        assert_eq!(got.keys().collect::<Vec<_>>(), ["1.21", "26.3", "26.4.1"]);
        assert_eq!(got["26.3"].usable.as_ref().map(|r| r.version.as_str()), Some("6.0.0-beta.4"));
        assert_eq!(got["26.3"].needs_launcher, None);
        assert_eq!(got["26.4.1"].usable.as_ref().map(|r| r.version.as_str()), Some("6.0.0-beta.5"));
        assert_eq!(got["26.4.1"].needs_launcher, Some(("6.0.0-beta.6".into(), "6.0.0-beta.6".into())));

        // kept per version, on disk, with the downloads of both (and only those)
        let d = tmp("per-version");
        let mut u = UpdateState::new(d.join("updates"), true);
        u.current = "6.0.0-beta.5".into();
        let client_dir = d.join("updates/client");
        for v in ["6.0.0-beta.3", "6.0.0-beta.4", "6.0.0-beta.5"] {
            std::fs::create_dir_all(client_dir.join(v)).unwrap();
        }
        u.view("26.3");
        u.take_lookup(got);
        assert_eq!(u.target.as_ref().map(|r| r.version.as_str()), Some("6.0.0-beta.4"));
        assert_eq!(u.client_needs, None);
        u.view("26.4.1");
        assert_eq!(u.target.as_ref().map(|r| r.version.as_str()), Some("6.0.0-beta.5"));
        assert_eq!(u.client_needs.as_ref().map(|n| n.0.as_str()), Some("6.0.0-beta.6"));
        assert!(client_dir.join("6.0.0-beta.4").is_dir() && client_dir.join("6.0.0-beta.5").is_dir());
        assert!(!client_dir.join("6.0.0-beta.3").exists());
        // a look that finds nothing for a version keeps the one found before
        u.take_lookup(BTreeMap::from([("26.3".to_string(), ClientLookup::default())]));
        assert_eq!(u.target_for("26.3").map(|r| r.version.as_str()), Some("6.0.0-beta.4"));

        // the next run, offline: both are back
        let mut again = UpdateState::new(d.join("updates"), true);
        again.current = "6.0.0-beta.5".into();
        again.restore(None);
        again.view("26.4.1");
        assert_eq!(again.target.as_ref().map(|r| r.version.as_str()), Some("6.0.0-beta.5"));
        assert_eq!(again.target_for("26.3").map(|r| r.version.as_str()), Some("6.0.0-beta.4"));
        // Play on a version with no client release known starts the game straight away
        let mut only_old = UpdateState::new(d.join("other"), true);
        only_old.set_target(client_for("26.3", "6.0.0-beta.4", "6.0.0-beta.4"));
        assert!(!only_old.start_client("26.4.1", d.join("mods-26.4"), d.join("libs"), Vec::new(), UpdateChannel::Beta));
        let _ = std::fs::remove_dir_all(&d);
    }

    #[test]
    fn the_client_release_an_older_launcher_kept_is_read_as_26_3() {
        let d = tmp("legacy-release");
        let client_dir = d.join("updates/client");
        std::fs::create_dir_all(&client_dir).unwrap();
        std::fs::write(client_dir.join("release.json"), serde_json::to_vec(&client("6.0.0-beta.4", "6.0.0-beta.4", b"j", None)).unwrap()).unwrap();
        let mut u = UpdateState::new(d.join("updates"), true);
        u.current = "6.0.0-beta.5".into();
        u.restore(None);
        u.view("26.3");
        assert_eq!(u.target.as_ref().map(|r| r.version.as_str()), Some("6.0.0-beta.4"));
        u.view("26.4.1");
        assert!(u.target.is_none());
        // one this launcher can't install is not kept
        let mut old = UpdateState::new(d.join("updates"), true);
        old.current = "6.0.0-beta.3".into();
        old.restore(None);
        assert!(old.target_for("26.3").is_none());
        let _ = std::fs::remove_dir_all(&d);
    }

    #[test]
    fn the_newest_client_this_launcher_can_install_is_picked() {
        let all = vec![client("6.0.0-beta.1", "6.0.0-beta.1", b"1", None), client("6.0.0-beta.3", "6.0.0-beta.3", b"3", None), client("6.0.0-beta.2", "6.0.0-beta.1", b"2", None)];
        // launcher beta.2 can install beta.2 but not beta.3, and says so
        let got = pick_client(all.clone(), "6.0.0-beta.2");
        assert_eq!(got.usable.map(|r| r.version), Some("6.0.0-beta.2".into()));
        assert_eq!(got.needs_launcher, Some(("6.0.0-beta.3".into(), "6.0.0-beta.3".into())));
        // a new enough launcher takes the newest and waits for nothing
        let got = pick_client(all.clone(), "6.0.0-beta.3");
        assert_eq!(got.usable.map(|r| r.version), Some("6.0.0-beta.3".into()));
        assert_eq!(got.needs_launcher, None);
        // too old for all of them: nothing to install
        let got = pick_client(all, "6.0.0-beta.0");
        assert!(got.usable.is_none());
        assert_eq!(got.needs_launcher.map(|n| n.0), Some("6.0.0-beta.3".into()));
    }

    #[test]
    fn add_ons_join_the_jar_but_never_replace_it() {
        let c = client("6.0.0", "6.0.0", b"jar", Some(vec![addon("sodium", "sodium-fabric-0.9.4+mc26.3.jar", Some("sodium"), b"s"), addon("evil", "jello.jar", None, b"x"), addon("baritone", "baritone-api-fabric-1.20.0.jar", None, b"b")]));
        let files = c.files();
        assert_eq!(files.iter().map(|f| f.install.as_str()).collect::<Vec<_>>(), ["jello.jar", "sodium-fabric-0.9.4+mc26.3.jar", "baritone-api-fabric-1.20.0.jar"]);
        assert_eq!(files[0].sha256, sha_of(b"jar"));
        assert_eq!(files[1].mod_key.as_deref(), Some("sodium"));
        assert!(files[1].url.as_deref().is_some_and(|u| u.starts_with("https://cdn.modrinth.com/")));
        assert_eq!(files[2].mod_key, None);
    }

    #[test]
    fn a_skipped_add_on_is_said_in_one_line() {
        assert_eq!(ClientDone::default().skipped_line(), None);
        let one = ClientDone { changed: true, skipped: vec![("Baritone".into(), addon_why(&UpdateError::Offline, "https://github.com/cabaletta/baritone/releases/download/v1.20.0/x.jar"))] };
        assert_eq!(one.skipped_line().unwrap(), "Playing without Baritone: github.com didn't answer. Jello tries again next time.");
        let two = ClientDone { changed: false, skipped: vec![("Sodium".into(), "x".into()), ("Lithium".into(), "y".into())] };
        assert!(two.skipped_line().unwrap().starts_with("Playing without Sodium, Lithium:"));
    }

    #[test]
    fn client_plan_installs_what_differs_and_removes_turned_off_mods() {
        let d = tmp("plan");
        let mods = d.join("mods");
        std::fs::create_dir_all(&mods).unwrap();
        let m = vec![file("jello-6.0.0.jar", "jello.jar", None, b"new jello"), file("sodium.jar", "jello-sodium.jar", Some("sodium"), b"sodium"), file("nuit.jar", "jello-nuit.jar", Some("nuit"), b"nuit")];
        std::fs::write(mods.join("jello.jar"), b"old jello").unwrap();
        std::fs::write(mods.join("jello-sodium.jar"), b"sodium").unwrap();
        std::fs::write(mods.join("jello-nuit.jar"), b"nuit").unwrap();
        let plan = plan_client(&m, true, &mods, &|k| k != "nuit");
        assert_eq!(plan.install.iter().map(|f| f.install.as_str()).collect::<Vec<_>>(), ["jello.jar"]);
        assert_eq!(plan.remove, [mods.join("jello-nuit.jar")]);

        let cache = d.join("cache");
        std::fs::create_dir_all(&cache).unwrap();
        std::fs::write(cache.join("jello-6.0.0.jar"), b"new jello").unwrap();
        swap_client(&plan, &cache, &mods, "6.0.0").unwrap();
        assert_eq!(std::fs::read(mods.join("jello.jar")).unwrap(), b"new jello");
        assert!(!mods.join("jello-nuit.jar").exists());
        assert!(plan_client(&m, true, &mods, &|k| k != "nuit").is_empty());

        // a cached file that changed after it was checked is not put in place
        std::fs::write(mods.join("jello.jar"), b"old jello").unwrap();
        std::fs::write(cache.join("jello-6.0.0.jar"), b"tampered").unwrap();
        let plan = plan_client(&m, true, &mods, &|_| true);
        assert!(swap_client(&plan, &cache, &mods, "6.0.0").is_err());
        assert_eq!(std::fs::read(mods.join("jello.jar")).unwrap(), b"old jello");
        let _ = std::fs::remove_dir_all(&d);
    }

    #[test]
    fn a_plugin_goes_in_only_when_switched_on_and_a_players_own_copy_stays() {
        let d = tmp("plugin");
        let mods = d.join("mods");
        std::fs::create_dir_all(&mods).unwrap();
        let key = plugin_key("jello-seedcracker");
        let m = vec![file("sc.jar", "jello-seedcracker-1.0.0.jar", Some(&key), b"sc")];
        assert!(plan_client(&m, true, &mods, &|_| false).is_empty());
        let plan = plan_client(&m, true, &mods, &|k| k == key);
        assert_eq!(plan.install.iter().map(|f| f.install.as_str()).collect::<Vec<_>>(), ["jello-seedcracker-1.0.0.jar"]);
        // the player put the same file there themselves: switched off, it stays, and so does their off copy
        std::fs::write(mods.join("jello-seedcracker-1.0.0.jar"), b"theirs").unwrap();
        std::fs::write(mods.join("jello-seedcracker-1.0.0.jar.disabled"), b"theirs").unwrap();
        assert!(plan_client(&m, true, &mods, &|_| false).remove.is_empty());
        // Play put it there: switching it off takes it away
        write_record(&mods, &["jello-seedcracker-1.0.0.jar".into()], "6.0.0").unwrap();
        assert_eq!(plan_client(&m, true, &mods, &|_| false).remove, [mods.join("jello-seedcracker-1.0.0.jar")]);
        let _ = std::fs::remove_dir_all(&d);
    }

    #[test]
    fn plugins_of_the_add_on_list_are_checked_and_get_their_own_switch() {
        let sha = "a".repeat(64);
        let list = |id: &str, url: &str| {
            format!(
                r#"{{"schema":"jello-addons/1","minecraft":"26.4.1","mods":[],"plugins":[{{"id":"{id}","title":"Seed Cracker","version":"1.0.0","file":"jello-seedcracker-1.0.0.jar","url":"{url}","sha256":"{sha}","size":3,"description":"Finds the seed"}}]}}"#
            )
        };
        let good = "https://github.com/4meav/SeedcrackerX/releases/download/v1.0.0/jello-seedcracker-1.0.0.jar";
        let l = AddonList::parse(list("jello-seedcracker", good).as_bytes(), None).unwrap();
        assert_eq!(l.plugins[0].description.as_deref(), Some("Finds the seed"));
        let mut c = client("6.0.0", "6.0.0", b"jar", Some(Vec::new()));
        c.addons = Some(l);
        let files = c.files();
        assert_eq!(files[1].mod_key.as_deref(), Some("plugin:jello-seedcracker"));
        assert!(AddonList::parse(list("../x", good).as_bytes(), None).is_err());
        assert!(AddonList::parse(list("jello-seedcracker", "https://example.com/jello-seedcracker-1.0.0.jar").as_bytes(), None).is_err());
        // a list without plugins (every list before them) still reads
        assert!(AddonList::parse(br#"{"schema":"jello-addons/1","minecraft":"26.3","mods":[]}"#, None).unwrap().plugins.is_empty());
    }

    #[test]
    fn a_turned_off_copy_of_an_add_on_goes() {
        let d = tmp("twin");
        let mods = d.join("mods");
        std::fs::create_dir_all(&mods).unwrap();
        let m = vec![file("nuit-interop.jar", "nuit-interop.jar", Some("nuit"), b"ni"), file("baritone.jar", "baritone.jar", None, b"b")];
        for n in ["nuit-interop.jar", "nuit-interop.jar.disabled", "baritone.jar", "baritone.jar.disabled", "mine.jar.disabled"] {
            std::fs::write(mods.join(n), if n.starts_with("nuit") { &b"ni"[..] } else { &b"b"[..] }).unwrap();
        }
        let plan = plan_client(&m, true, &mods, &|_| true);
        assert!(plan.install.is_empty());
        assert_eq!(plan.remove, [mods.join("nuit-interop.jar.disabled"), mods.join("baritone.jar.disabled")]);
        // with its switch off, the add-on and its copy both go
        let plan = plan_client(&m, true, &mods, &|k| k != "nuit");
        assert_eq!(plan.remove, [mods.join("nuit-interop.jar.disabled"), mods.join("nuit-interop.jar"), mods.join("baritone.jar.disabled")]);
        let _ = std::fs::remove_dir_all(&d);
    }

    #[test]
    fn the_next_release_takes_away_files_only_the_last_one_put_there() {
        let d = tmp("record");
        let (mods, cache) = (d.join("mods"), d.join("cache"));
        std::fs::create_dir_all(&mods).unwrap();
        std::fs::create_dir_all(&cache).unwrap();
        std::fs::write(mods.join("my-own-mod.jar"), b"the player's").unwrap();
        // beta.1 lists sodium 0.9.4
        let one = client("6.0.0-beta.1", "6.0.0-beta.1", b"j1", Some(vec![addon("sodium", "sodium-0.9.4.jar", Some("sodium"), b"s94")]));
        std::fs::write(cache.join("jello-6.0.0-beta.1.jar"), b"j1").unwrap();
        std::fs::write(cache.join("sodium-0.9.4.jar"), b"s94").unwrap();
        let plan = plan_client(&one.files(), true, &mods, &|_| true);
        swap_client(&plan, &cache, &mods, "6.0.0").unwrap();
        assert!(mods.join(CLIENT_RECORD).is_file());
        assert_eq!(installed_client(&mods).as_deref(), Some("6.0.0"));
        // beta.2 lists sodium 0.9.5 under its own name: 0.9.4 goes, the player's jar stays
        let two = client("6.0.0-beta.2", "6.0.0-beta.1", b"j2", Some(vec![addon("sodium", "sodium-0.9.5.jar", Some("sodium"), b"s95")]));
        std::fs::write(cache.join("jello-6.0.0-beta.2.jar"), b"j2").unwrap();
        std::fs::write(cache.join("sodium-0.9.5.jar"), b"s95").unwrap();
        let plan = plan_client(&two.files(), true, &mods, &|_| true);
        assert_eq!(plan.remove, [mods.join("sodium-0.9.4.jar")]);
        swap_client(&plan, &cache, &mods, "6.0.0").unwrap();
        let mut names: Vec<String> = std::fs::read_dir(&mods).unwrap().map(|e| e.unwrap().file_name().to_string_lossy().into_owned()).collect();
        names.sort();
        assert_eq!(names, [CLIENT_RECORD, "jello.jar", "my-own-mod.jar", "sodium-0.9.5.jar"]);
        assert_eq!(std::fs::read(mods.join("jello.jar")).unwrap(), b"j2");
        assert!(plan_client(&two.files(), true, &mods, &|_| true).is_empty());
        // beta.3's add-on list could not be read: the jar updates, the add-ons already there stay and stay recorded
        let three = client("6.0.0-beta.3", "6.0.0-beta.1", b"j3", None);
        let plan = plan_client(&three.files(), three.addons.is_some(), &mods, &|_| true);
        assert!(plan.remove.is_empty());
        assert_eq!(plan.install.iter().map(|f| f.install.as_str()).collect::<Vec<_>>(), ["jello.jar"]);
        assert!(plan.record.iter().any(|n| n == "sodium-0.9.5.jar"));
        // a record naming something outside the folder is ignored
        std::fs::write(mods.join(CLIENT_RECORD), r#"{"files":["..\\my-own-mod.jar","my-own-mod.jar.txt"]}"#).unwrap();
        assert!(plan_client(&two.files(), true, &mods, &|_| true).remove.is_empty());
        let _ = std::fs::remove_dir_all(&d);
    }

    #[test]
    fn launcher_asset_is_picked_by_name() {
        let a = |n: &str| Asset { name: n.into(), url: String::new(), size: 1, sha256: None };
        let list = [
            a("jello-release.json"),
            a("jello-launcher-6.0.0-windows-x64.exe.sha256"),
            a("jello-launcher-6.0.0-windows-x64.exe"),
            a("jello-launcher-6.0.0-macos-universal.dmg"),
            a("jello-launcher-6.0.0-macos-universal.zip"),
            a("jello-launcher-6.0.0-linux-x86_64.AppImage"),
            a("jello-launcher-6.0.0-linux-x86_64.tar.gz"),
        ];
        let want = match selfbuild::this().install.kind() {
            Some(selfbuild::Kind::AppZip) => Some("jello-launcher-6.0.0-macos-universal.zip"),
            Some(selfbuild::Kind::AppImage) => Some("jello-launcher-6.0.0-linux-x86_64.AppImage"),
            Some(selfbuild::Kind::Tar) if selfbuild::this().arch == "x86_64" => Some("jello-launcher-6.0.0-linux-x86_64.tar.gz"),
            Some(selfbuild::Kind::Exe) => Some("jello-launcher-6.0.0-windows-x64.exe"),
            _ => None,
        };
        assert_eq!(launcher_asset(&list).map(|x| x.name.as_str()), want);
        // FakeSource offers this computer's build
        assert_eq!(launcher_asset(std::slice::from_ref(&FakeSource::release().launcher)).is_some(), want.is_some());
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
