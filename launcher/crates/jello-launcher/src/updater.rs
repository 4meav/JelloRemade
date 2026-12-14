//! Looking for launcher updates, through the [`UpdateSource`] trait: [`GithubReleases`] (`4meav/JelloRemade`, the
//! default) and [`FakeSource`] (snapshots and development: `JELLO_UPDATE_SOURCE=demo` or `JELLO_FAKE_UPDATE=...`).
//! A request is only made when the user presses "Check for updates" (or "Update now"); snapshots never use GitHub.
//!
//! Not built: replacing the running exe. The plan is in `S4.md`; today a finished download is only kept in
//! `<JELLO_HOME>/updates/`.
use jello_core::UpdateChannel;
use jello_ui::Waker;
use std::future::Future;
use std::path::{Path, PathBuf};
use std::pin::Pin;
use std::sync::Arc;
use std::sync::mpsc::{Receiver, Sender, channel};
use std::time::Duration;

/// One bullet of the release notes ("Wardrobe: Free capes, wings...").
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Note {
    pub title: String,
    pub body: String,
}

#[derive(Clone, Debug)]
pub struct Release {
    /// "0.2.0" (no leading v).
    pub version: String,
    pub notes: Vec<Note>,
    pub prerelease: bool,
    /// Where the Windows / macOS build can be fetched from, when the release has one.
    pub download_url: Option<String>,
    pub size: Option<u64>,
}

/// Why a check or download did not work, with the sentence the screen shows.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum UpdateError {
    /// No connection, DNS or timeout.
    Offline,
    /// The server answered, but not with a release list (rate limit, 5xx, missing repo).
    Server(String),
    /// The answer made no sense, or the file did not arrive whole.
    BadData(String),
}

impl UpdateError {
    pub fn message(&self) -> String {
        match self {
            UpdateError::Offline => "Jello can't reach the update server. Check your internet connection, then try again.".into(),
            UpdateError::Server(m) => format!("The update server answered with a problem: {m} Try again in a few minutes."),
            UpdateError::BadData(m) => format!("{m} Nothing was changed. Try again."),
        }
    }
}

pub type BoxFuture<'a, T> = Pin<Box<dyn Future<Output = T> + Send + 'a>>;

/// Where updates come from. Async so a real source can use the tokio runtime that already runs the game flow.
pub trait UpdateSource: Send + Sync {
    /// Shown in the UI so a demo source is never mistaken for the real one.
    fn name(&self) -> &'static str;
    fn is_demo(&self) -> bool {
        false
    }
    /// The newest release on `channel` (Beta also sees prereleases), or `None` when there is none.
    fn latest(&self, channel: UpdateChannel) -> BoxFuture<'_, Result<Option<Release>, UpdateError>>;
    /// Fetch the release's file into `dest` (a folder), reporting `(done, total)` bytes. Returns the file's path.
    fn download<'a>(&'a self, release: &'a Release, dest: &'a Path, progress: &'a (dyn Fn(u64, u64) + Send + Sync)) -> BoxFuture<'a, Result<PathBuf, UpdateError>>;
}

// ---- version compare -------------------------------------------------------------------------------

/// `"v0.2.0-beta.1"` -> ([0, 2, 0], is_prerelease). Missing or odd parts count as 0.
fn parse_version(v: &str) -> (Vec<u64>, bool) {
    let v = v.trim().trim_start_matches(['v', 'V']);
    let (core, pre) = match v.split_once(['-', '+']) {
        Some((c, rest)) => (c, !rest.is_empty() && v.contains('-')),
        None => (v, false),
    };
    (core.split('.').map(|p| p.trim().parse().unwrap_or(0)).collect(), pre)
}

/// Is `candidate` a later version than `current`? A prerelease ranks below its release.
pub fn is_newer(candidate: &str, current: &str) -> bool {
    let (mut a, pa) = parse_version(candidate);
    let (mut b, pb) = parse_version(current);
    let n = a.len().max(b.len());
    a.resize(n, 0);
    b.resize(n, 0);
    match a.cmp(&b) {
        std::cmp::Ordering::Greater => true,
        std::cmp::Ordering::Less => false,
        std::cmp::Ordering::Equal => pb && !pa,
    }
}

// ---- the fake source -------------------------------------------------------------------------------

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum FakeMode {
    /// A newer release with the four notes from the mock.
    Available,
    /// Nothing newer than the running launcher.
    UpToDate,
    /// The check fails as if there were no internet.
    Offline,
    /// The download fails half way.
    BadDownload,
}

pub struct FakeSource {
    pub mode: FakeMode,
    /// What "newer" means: the running launcher's version.
    pub current: String,
}

impl FakeSource {
    fn release(&self) -> Release {
        let note = |t: &str, b: &str| Note { title: t.into(), body: b.into() };
        Release {
            version: "0.2.0".into(),
            notes: vec![
                note("Wardrobe", "Free capes, wings, hats, halos, pets and emotes."),
                note("Skins", "Keep a skin library and switch in one click."),
                note("Screenshots", "A gallery with one-click upload."),
                note("Faster", "Sodium, Lithium, FerriteCore and ImmediatelyFast are built in."),
            ],
            prerelease: false,
            download_url: None,
            size: Some(31 * 1024 * 1024),
        }
    }
}

impl UpdateSource for FakeSource {
    fn name(&self) -> &'static str {
        "demo"
    }
    fn is_demo(&self) -> bool {
        true
    }
    fn latest(&self, _channel: UpdateChannel) -> BoxFuture<'_, Result<Option<Release>, UpdateError>> {
        Box::pin(async move {
            tokio::time::sleep(Duration::from_millis(900)).await;
            match self.mode {
                FakeMode::Offline => Err(UpdateError::Offline),
                FakeMode::UpToDate => Ok(None),
                FakeMode::Available | FakeMode::BadDownload => Ok(Some(self.release()).filter(|r| is_newer(&r.version, &self.current))),
            }
        })
    }
    fn download<'a>(&'a self, release: &'a Release, dest: &'a Path, progress: &'a (dyn Fn(u64, u64) + Send + Sync)) -> BoxFuture<'a, Result<PathBuf, UpdateError>> {
        Box::pin(async move {
            let total = release.size.unwrap_or(30 << 20);
            for i in 1..=20u64 {
                tokio::time::sleep(Duration::from_millis(150)).await;
                progress(total * i / 20, total);
                if self.mode == FakeMode::BadDownload && i == 9 {
                    return Err(UpdateError::BadData("The download stopped half way.".into()));
                }
            }
            // a stand-in file, so "Show in folder" has something to point at
            let file = dest.join(format!("jello-launcher-{}.demo", release.version));
            std::fs::create_dir_all(dest).map_err(|e| UpdateError::BadData(format!("Could not make the updates folder ({e}).")))?;
            std::fs::write(&file, b"demo update source: this is not a real build\n").map_err(|e| UpdateError::BadData(format!("Could not write the file ({e}).")))?;
            Ok(file)
        })
    }
}

// ---- GitHub Releases -------------------------------------------------------------------------------

/// Releases of a GitHub repository: `GET /repos/<repo>/releases`. Stable takes the newest non-prerelease,
/// Beta the newest of all (drafts never). The Windows build is the asset whose name contains `windows`.
pub struct GithubReleases {
    pub repo: String,
    client: reqwest::Client,
}

impl GithubReleases {
    pub fn new(repo: &str) -> GithubReleases {
        // a generic client name only: no machine, user or account details go in a request
        let client = reqwest::Client::builder()
            .user_agent(concat!("jello-launcher/", env!("CARGO_PKG_VERSION")))
            .connect_timeout(Duration::from_secs(8))
            .timeout(Duration::from_secs(20))
            .build()
            .unwrap_or_default();
        GithubReleases { repo: repo.into(), client }
    }
}

fn map_err(e: reqwest::Error) -> UpdateError {
    if e.is_connect() || e.is_timeout() || e.is_request() {
        UpdateError::Offline
    } else {
        UpdateError::BadData("The update server sent something unexpected.".into())
    }
}

/// "- **Wardrobe**: Free capes." / "* Wardrobe - Free capes." / "- Free capes." -> notes.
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

fn release_from_json(v: &serde_json::Value) -> Option<Release> {
    let tag = v.get("tag_name")?.as_str()?;
    let asset = v.get("assets")?.as_array()?.iter().find(|a| {
        let n = a.get("name").and_then(|n| n.as_str()).unwrap_or("").to_ascii_lowercase();
        n.contains(if cfg!(target_os = "macos") { "mac" } else { "windows" })
    });
    Some(Release {
        version: tag.trim_start_matches(['v', 'V']).to_string(),
        notes: parse_notes(v.get("body").and_then(|b| b.as_str()).unwrap_or("")),
        prerelease: v.get("prerelease").and_then(|p| p.as_bool()).unwrap_or(false),
        download_url: asset.and_then(|a| a.get("browser_download_url")).and_then(|u| u.as_str()).map(str::to_string),
        size: asset.and_then(|a| a.get("size")).and_then(|s| s.as_u64()),
    })
}

impl UpdateSource for GithubReleases {
    fn name(&self) -> &'static str {
        "GitHub Releases"
    }
    fn latest(&self, channel: UpdateChannel) -> BoxFuture<'_, Result<Option<Release>, UpdateError>> {
        Box::pin(async move {
            let url = format!("https://api.github.com/repos/{}/releases?per_page=10", self.repo);
            let resp = self.client.get(url).header("Accept", "application/vnd.github+json").send().await.map_err(map_err)?;
            let status = resp.status();
            if !status.is_success() {
                let msg = match status.as_u16() {
                    403 | 429 => "GitHub is limiting requests right now.".to_string(),
                    404 => "The release list was not found.".to_string(),
                    c => format!("HTTP {c}."),
                };
                return Err(UpdateError::Server(msg));
            }
            let json: serde_json::Value = resp.json().await.map_err(map_err)?;
            let list = json.as_array().ok_or_else(|| UpdateError::BadData("The release list was not a list.".into()))?;
            let best = list
                .iter()
                .filter(|r| !r.get("draft").and_then(|d| d.as_bool()).unwrap_or(false))
                .filter_map(release_from_json)
                .filter(|r| channel == UpdateChannel::Beta || !r.prerelease)
                .fold(None::<Release>, |best, r| match best {
                    Some(b) if !is_newer(&r.version, &b.version) => Some(b),
                    _ => Some(r),
                });
            Ok(best)
        })
    }
    fn download<'a>(&'a self, release: &'a Release, dest: &'a Path, progress: &'a (dyn Fn(u64, u64) + Send + Sync)) -> BoxFuture<'a, Result<PathBuf, UpdateError>> {
        Box::pin(async move {
            use std::io::Write;
            let url = release.download_url.as_deref().ok_or_else(|| UpdateError::BadData("This release has no build for this computer.".into()))?;
            // only ever from GitHub's own hosts
            if !(url.starts_with("https://github.com/") || url.starts_with("https://objects.githubusercontent.com/")) {
                return Err(UpdateError::BadData("The download address was not GitHub's.".into()));
            }
            let name = url.rsplit('/').next().filter(|n| !n.is_empty() && !n.contains(['\\', ':'])).unwrap_or("jello-launcher-update.bin");
            std::fs::create_dir_all(dest).map_err(|e| UpdateError::BadData(format!("Could not make the updates folder ({e}).")))?;
            let part = dest.join(format!("{name}.part"));
            let mut resp = self.client.get(url).send().await.map_err(map_err)?;
            if !resp.status().is_success() {
                return Err(UpdateError::Server(format!("HTTP {}.", resp.status().as_u16())));
            }
            let total = resp.content_length().or(release.size).unwrap_or(0);
            let mut file = std::fs::File::create(&part).map_err(|e| UpdateError::BadData(format!("Could not write the download ({e}).")))?;
            let mut done = 0u64;
            while let Some(chunk) = resp.chunk().await.map_err(map_err)? {
                file.write_all(&chunk).map_err(|e| UpdateError::BadData(format!("Could not write the download ({e}).")))?;
                done += chunk.len() as u64;
                progress(done, total);
            }
            drop(file);
            if total > 0 && done != total {
                let _ = std::fs::remove_file(&part);
                return Err(UpdateError::BadData("The download did not arrive whole.".into()));
            }
            let file = dest.join(name);
            std::fs::rename(&part, &file).map_err(|e| UpdateError::BadData(format!("Could not finish the download ({e}).")))?;
            Ok(file)
        })
    }
}

/// `JELLO_UPDATE_SOURCE=github` picks GitHub Releases; `JELLO_FAKE_UPDATE=available|current|offline|baddownload`
/// tunes the demo source. With neither set the demo source answers "available", so nothing ever touches the network
/// until the default here is changed on purpose.
pub fn source_from_env(current: &str, snapshot: bool) -> Arc<dyn UpdateSource> {
    // GitHub Releases is the default; `JELLO_UPDATE_SOURCE=demo` (or any `JELLO_FAKE_UPDATE`) selects the fake one.
    let demo = snapshot || std::env::var("JELLO_UPDATE_SOURCE").is_ok_and(|v| v.eq_ignore_ascii_case("demo")) || std::env::var("JELLO_FAKE_UPDATE").is_ok();
    if !demo {
        return Arc::new(GithubReleases::new("4meav/JelloRemade"));
    }
    let mode = match std::env::var("JELLO_FAKE_UPDATE").unwrap_or_default().to_ascii_lowercase().as_str() {
        "current" | "uptodate" => FakeMode::UpToDate,
        "offline" => FakeMode::Offline,
        "baddownload" => FakeMode::BadDownload,
        _ => FakeMode::Available,
    };
    Arc::new(FakeSource { mode, current: current.into() })
}

// ---- state kept by the app --------------------------------------------------------------------------

#[derive(Clone, Debug)]
pub enum Phase {
    /// Never checked this run.
    Idle,
    Checking,
    /// Checked and nothing newer exists.
    UpToDate,
    Available(Release),
    Downloading { release: Release, done: u64, total: u64 },
    /// The file is in `<JELLO_HOME>/updates/`; installing it is not built yet.
    Downloaded { release: Release, file: PathBuf },
    Failed { download: bool, error: UpdateError, release: Option<Release> },
}

enum Ev {
    Checked(Result<Option<Release>, UpdateError>),
    Progress(u64, u64),
    Downloaded(Result<PathBuf, UpdateError>),
}

pub struct UpdateState {
    pub phase: Phase,
    /// Unix ms of the last finished check.
    pub checked_ms: Option<i64>,
    pub source: Arc<dyn UpdateSource>,
    pub current: String,
    /// The Jello client's version from its jar in the profile's mods folder (read when the screen opens).
    pub client_version: Option<String>,
    rx: Receiver<Ev>,
    tx: Sender<Ev>,
    waker: Option<Waker>,
    rt: Option<tokio::runtime::Runtime>,
    task: Option<tokio::task::JoinHandle<()>>,
}

impl UpdateState {
    pub fn new(snapshot: bool) -> UpdateState {
        let current = env!("CARGO_PKG_VERSION").to_string();
        let (tx, rx) = channel();
        UpdateState { phase: Phase::Idle, checked_ms: None, source: source_from_env(&current, snapshot), current, client_version: None, rx, tx, waker: None, rt: None, task: None }
    }

    pub fn set_waker(&mut self, w: Waker) {
        self.waker = Some(w);
    }

    fn handle(&mut self) -> tokio::runtime::Handle {
        self.rt.get_or_insert_with(|| tokio::runtime::Builder::new_multi_thread().worker_threads(1).enable_all().build().expect("update runtime")).handle().clone()
    }

    pub fn busy(&self) -> bool {
        matches!(self.phase, Phase::Checking | Phase::Downloading { .. })
    }

    pub fn check(&mut self, channel: UpdateChannel) {
        if self.busy() {
            return;
        }
        self.phase = Phase::Checking;
        let (src, tx, waker) = (self.source.clone(), self.tx.clone(), self.waker.clone());
        self.task = Some(self.handle().spawn(async move {
            let r = src.latest(channel).await;
            let _ = tx.send(Ev::Checked(r));
            if let Some(w) = waker {
                w.wake();
            }
        }));
    }

    pub fn download(&mut self, release: Release, dest: PathBuf) {
        if self.busy() {
            return;
        }
        self.phase = Phase::Downloading { release: release.clone(), done: 0, total: release.size.unwrap_or(0) };
        let (src, tx, waker) = (self.source.clone(), self.tx.clone(), self.waker.clone());
        self.task = Some(self.handle().spawn(async move {
            let (ptx, pw) = (tx.clone(), waker.clone());
            let progress = move |d: u64, t: u64| {
                let _ = ptx.send(Ev::Progress(d, t));
                if let Some(w) = &pw {
                    w.wake();
                }
            };
            let r = src.download(&release, &dest, &progress).await;
            let _ = tx.send(Ev::Downloaded(r));
            if let Some(w) = waker {
                w.wake();
            }
        }));
    }

    /// Stop what is running (dropping the task ends the request). Back to where it was before.
    pub fn cancel(&mut self) {
        if let Some(t) = self.task.take() {
            t.abort();
        }
        while self.rx.try_recv().is_ok() {}
        self.phase = match std::mem::replace(&mut self.phase, Phase::Idle) {
            Phase::Downloading { release, .. } => Phase::Available(release),
            _ => Phase::Idle,
        };
    }

    /// Apply what the task reported. Call every frame (and from `background`).
    pub fn pump(&mut self, now_ms: i64) {
        while let Ok(ev) = self.rx.try_recv() {
            match ev {
                Ev::Checked(r) => {
                    if !matches!(self.phase, Phase::Checking) {
                        continue;
                    }
                    self.checked_ms = Some(now_ms);
                    self.phase = match r {
                        Ok(Some(rel)) if is_newer(&rel.version, &self.current) => Phase::Available(rel),
                        Ok(_) => Phase::UpToDate,
                        Err(e) => Phase::Failed { download: false, error: e, release: None },
                    };
                }
                Ev::Progress(d, t) => {
                    if let Phase::Downloading { done, total, .. } = &mut self.phase {
                        *done = d;
                        if t > 0 {
                            *total = t;
                        }
                    }
                }
                Ev::Downloaded(r) => {
                    let Phase::Downloading { release, .. } = &self.phase else { continue };
                    let release = release.clone();
                    self.phase = match r {
                        Ok(file) => Phase::Downloaded { release, file },
                        Err(e) => Phase::Failed { download: true, error: e, release: Some(release) },
                    };
                }
            }
        }
    }

    /// For `--demo`: jump straight to a state without running a task.
    pub fn demo(&mut self, name: &str) -> bool {
        let rel = FakeSource { mode: FakeMode::Available, current: self.current.clone() }.release();
        self.checked_ms = Some(crate::timefmt::now_ms() - 120_000);
        self.phase = match name {
            "update-current" => Phase::UpToDate,
            "update-checking" => Phase::Checking,
            "update-available" => Phase::Available(rel),
            "update-downloading" => Phase::Downloading { release: rel, done: 14 << 20, total: 31 << 20 },
            "update-downloaded" => Phase::Downloaded { release: rel, file: PathBuf::from("updates").join("jello-launcher-0.2.0.demo") },
            "update-error" => Phase::Failed { download: false, error: UpdateError::Offline, release: None },
            "update-download-error" => Phase::Failed { download: true, error: UpdateError::BadData("The download stopped half way.".into()), release: Some(rel) },
            _ => return false,
        };
        true
    }
}
