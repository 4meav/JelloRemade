//! Fonts for the launcher's own language, fetched the first time that language is used. Nothing is bundled: Polish
//! and Russian get Inter, Chinese Noto Sans SC and Japanese Noto Sans JP, unmodified, from google/fonts at a pinned
//! commit (all SIL OFL 1.1; the licences are in `assets/licenses/`). Only the font the UI language needs is fetched,
//! in the background; until it is in place, or offline, the system's fonts draw as before.
//!
//! The cache is shared with the Jello client; keep the two in step:
//! - the folder is `JELLO_FONT_CACHE`, else the system's cache folder + `Jello/fonts` (Windows
//!   `%LOCALAPPDATA%\Jello\fonts`, macOS `~/Library/Caches/Jello/fonts`, Linux `$XDG_CACHE_HOME` or `~/.cache`
//!   + `/Jello/fonts`);
//! - each font is the upstream file under its upstream name (`Inter[opsz,wght].ttf`), right in that folder;
//! - a download goes to `<file>.<pid>-<nanos>.part` in the same folder, and only once its size and SHA-256 are
//!   right is it renamed over the final name; a wrong one is deleted. Two apps fetching at once each write their
//!   own part file, so no lock is needed;
//! - a cached file's size and SHA-256 are checked every start before it is used. A bad one is deleted, the system's
//!   fonts stay, and it is fetched again (at most once a run).
//!
//! `JELLO_FONT_BASE_URL` replaces `https://raw.githubusercontent.com/google/fonts/<commit>/ofl`, for tests with a
//! local server (the hashes are still checked).
use std::ffi::OsString;
use std::io::Write as _;
use std::path::{Path, PathBuf};
use std::sync::mpsc::{Receiver, TryRecvError};
use std::time::Duration;

use crate::backend::Backend;
use jello_core::i18n::{self, LANGUAGES};
use jello_core::t;
use jello_ui::{Cjk, FontRole, Ui};

/// The google/fonts commit the sizes and hashes below are from.
const COMMIT: &str = "f8656d9819bfc7754f09a597410c58825a5efcfc";

/// A font the launcher can fetch.
pub struct Pack {
    /// Its name, for the credits.
    pub name: &'static str,
    /// The upstream file name, which is also its name in the cache.
    pub file: &'static str,
    /// Its folder under `ofl/` in google/fonts.
    pub dir: &'static str,
    pub size: u64,
    /// SHA-256, lower-case hex.
    pub sha256: &'static str,
    role: FontRole,
}

pub const PACKS: [Pack; 3] = [
    Pack {
        name: "Inter",
        file: "Inter[opsz,wght].ttf",
        dir: "inter",
        size: 876_576,
        sha256: "29160a80ff49ddcab2c97711247e08b1fab27a484a329ce8b813d820dc559031",
        // the UI fonts have every Polish and Russian letter: Inter only catches what they and the system lack
        role: FontRole::Fallback,
    },
    Pack {
        name: "Noto Sans SC",
        file: "NotoSansSC[wght].ttf",
        dir: "notosanssc",
        size: 17_772_300,
        sha256: "a3041811a78c361b1de50f953c805e0244951c21c5bd412f7232ef0d899af0da",
        role: FontRole::Cjk(Cjk::Chinese),
    },
    Pack {
        name: "Noto Sans JP",
        file: "NotoSansJP[wght].ttf",
        dir: "notosansjp",
        size: 9_589_900,
        sha256: "c2f3b4d463500a2ddcd3849cded1fceeb9fd6d1c32e6cbecd568453ba50fc68f",
        role: FontRole::Cjk(Cjk::Japanese),
    },
];

/// The font (index in [`PACKS`]) the UI language `tag` needs, if any.
fn pack_for(tag: &str) -> Option<usize> {
    match tag {
        "pl" | "ru" => Some(0),
        "zh-Hans" => Some(1),
        "ja" => Some(2),
        _ => None,
    }
}

/// The font's folder in google/fonts, for the credits.
pub fn page(p: &Pack) -> String {
    format!("https://github.com/google/fonts/tree/{COMMIT}/ofl/{}", p.dir)
}

/// What the credits show for [`page`]: the full pinned URL does not fit the row.
pub fn page_label(p: &Pack) -> String {
    format!("google/fonts · ofl/{}", p.dir)
}

/// Where the file comes from: `base` (`JELLO_FONT_BASE_URL`) or google/fonts at [`COMMIT`], then `<dir>/<file>` with
/// the brackets escaped.
fn url(p: &Pack, base: Option<&str>) -> String {
    let base = match base {
        Some(b) => b.trim_end_matches('/').to_string(),
        None => format!("https://raw.githubusercontent.com/google/fonts/{COMMIT}/ofl"),
    };
    format!("{base}/{}/{}", p.dir, p.file.replace('[', "%5B").replace(']', "%5D"))
}

fn base_url() -> Option<String> {
    std::env::var("JELLO_FONT_BASE_URL").ok().map(|v| v.trim().to_string()).filter(|v| !v.is_empty())
}

/// The shared cache folder: `JELLO_FONT_CACHE`, else the system's cache folder + `Jello/fonts`.
pub fn cache_dir() -> Option<PathBuf> {
    cache_dir_from(std::env::var_os("JELLO_FONT_CACHE"), dirs::cache_dir())
}

fn cache_dir_from(env: Option<OsString>, system: Option<PathBuf>) -> Option<PathBuf> {
    match env {
        Some(v) if !v.is_empty() => Some(PathBuf::from(v)),
        _ => system.map(|c| c.join("Jello").join("fonts")),
    }
}

/// The bytes are the font: its size, then its SHA-256.
fn verify(p: &Pack, bytes: &[u8]) -> Result<(), String> {
    if bytes.len() as u64 != p.size {
        return Err(format!("{} bytes, expected {}", bytes.len(), p.size));
    }
    let got = crate::updater::hex(ring::digest::digest(&ring::digest::SHA256, bytes).as_ref());
    if got != p.sha256 {
        return Err(format!("SHA-256 {got}, expected {}", p.sha256));
    }
    Ok(())
}

/// The cached font, checked. A file that fails the check is deleted (it is fetched again).
fn read_cached(dir: &Path, p: &Pack) -> Option<Vec<u8>> {
    let path = dir.join(p.file);
    let bytes = std::fs::read(&path).ok()?;
    match verify(p, &bytes) {
        Ok(()) => Some(bytes),
        Err(e) => {
            eprintln!("font cache: {} is bad ({e}); fetching it again", path.display());
            let _ = std::fs::remove_file(&path);
            None
        }
    }
}

/// `<file>.<pid>-<nanos>.part`: never the name another download (this app's or the client's) is writing.
fn part_name(file: &str) -> String {
    let nanos = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_or(0, |d| d.as_nanos());
    format!("{file}.{}-{nanos}.part", std::process::id())
}

/// Part files of `file` left by a download that never finished (a day old: none is still being written).
fn tidy_parts(dir: &Path, file: &str) {
    let Ok(rd) = std::fs::read_dir(dir) else { return };
    let prefix = format!("{file}.");
    for e in rd.flatten() {
        let name = e.file_name().to_string_lossy().into_owned();
        let old = e.metadata().and_then(|m| m.modified()).ok().and_then(|t| t.elapsed().ok()).is_some_and(|age| age > Duration::from_secs(24 * 3600));
        if old && name.starts_with(&prefix) && name.ends_with(".part") {
            let _ = std::fs::remove_file(e.path());
        }
    }
}

/// Fetch the font into the cache and give its bytes. The part file is checked before it takes the final name, and
/// deleted when the check fails.
async fn download(p: &Pack, dir: &Path, base: Option<&str>) -> Result<Vec<u8>, String> {
    std::fs::create_dir_all(dir).map_err(|e| format!("{}: {e}", dir.display()))?;
    tidy_parts(dir, p.file);
    let client = reqwest::Client::builder()
        .user_agent(concat!("JelloLauncher/", env!("CARGO_PKG_VERSION")))
        .connect_timeout(Duration::from_secs(15))
        .read_timeout(Duration::from_secs(30))
        .build()
        .map_err(|e| e.to_string())?;
    let mut resp = client.get(url(p, base)).send().await.map_err(|e| e.to_string())?;
    if !resp.status().is_success() {
        return Err(format!("HTTP {}", resp.status().as_u16()));
    }
    let part = dir.join(part_name(p.file));
    let got = receive(&mut resp, &part, p).await;
    let bytes = match got {
        Ok(b) => b,
        Err(e) => {
            let _ = std::fs::remove_file(&part);
            return Err(e);
        }
    };
    if let Err(e) = std::fs::rename(&part, dir.join(p.file)) {
        // the client may hold the file it just put there; these bytes are checked, so they are used anyway
        eprintln!("font cache: could not put {} in place: {e}", p.file);
        let _ = std::fs::remove_file(&part);
    }
    Ok(bytes)
}

async fn receive(resp: &mut reqwest::Response, part: &Path, p: &Pack) -> Result<Vec<u8>, String> {
    let io = |e: std::io::Error| format!("{}: {e}", part.display());
    let mut file = std::fs::File::create(part).map_err(io)?;
    let mut bytes = Vec::with_capacity(p.size as usize);
    while let Some(chunk) = resp.chunk().await.map_err(|e| e.to_string())? {
        if (bytes.len() + chunk.len()) as u64 > p.size {
            return Err(format!("more than {} bytes", p.size));
        }
        file.write_all(&chunk).map_err(io)?;
        bytes.extend_from_slice(&chunk);
    }
    file.sync_all().map_err(io)?;
    drop(file);
    verify(p, &bytes)?;
    Ok(bytes)
}

/// What the Language sheet says under a language whose font is being fetched.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Status {
    Downloading,
    Failed,
}

impl Status {
    pub fn text(self) -> &'static str {
        match self {
            Status::Downloading => t!("language.font.downloading"),
            Status::Failed => t!("language.font.failed"),
        }
    }
}

#[derive(Default)]
struct Slot {
    /// Checked or fetched already this run (each font at most once).
    started: bool,
    status: Option<Status>,
    /// The language (index in `LANGUAGES`) that asked for it last: its row shows the status.
    wanted_by: usize,
    dir: PathBuf,
    check: Option<Receiver<Option<Vec<u8>>>>,
    fetch: Option<Receiver<Result<Vec<u8>, String>>>,
}

/// The fonts of the languages used this run.
#[derive(Default)]
pub struct Fonts {
    slots: [Slot; 3],
    /// The UI language seen last.
    lang: Option<usize>,
}

impl Fonts {
    /// Every frame: when the UI language changes to one that needs a font, check the cache (and fetch it when it isn't
    /// there or is bad), off the UI thread; a font that arrives goes to the text system.
    pub fn frame(&mut self, ui: &mut Ui, backend: &Backend, snapshot: bool) {
        let lang = i18n::active();
        if self.lang != Some(lang) {
            self.lang = Some(lang);
            if let Some(p) = pack_for(LANGUAGES[lang].tag) {
                self.slots[p].wanted_by = lang;
                if !std::mem::replace(&mut self.slots[p].started, true) {
                    self.start(p, ui, backend, snapshot);
                }
            }
        }
        for p in 0..PACKS.len() {
            self.poll(p, ui, backend);
        }
    }

    fn start(&mut self, p: usize, ui: &mut Ui, backend: &Backend, snapshot: bool) {
        let Some(dir) = cache_dir() else {
            self.slots[p].status = Some(Status::Failed);
            return;
        };
        if snapshot {
            // screenshots never touch the network: the cache only, read now
            if let Some(bytes) = read_cached(&dir, &PACKS[p]) {
                ui.add_font(PACKS[p].role, bytes);
            }
            return;
        }
        let d = dir.clone();
        self.slots[p].dir = dir;
        self.slots[p].check = Some(backend.fetch(async move { tokio::task::spawn_blocking(move || read_cached(&d, &PACKS[p])).await.ok().flatten() }));
    }

    fn poll(&mut self, p: usize, ui: &mut Ui, backend: &Backend) {
        let s = &mut self.slots[p];
        if let Some(rx) = &s.check {
            match rx.try_recv() {
                Err(TryRecvError::Empty) => {}
                Ok(Some(bytes)) => {
                    s.check = None;
                    use_font(ui, p, bytes);
                }
                Ok(None) => {
                    s.check = None;
                    s.status = Some(Status::Downloading);
                    let (dir, base) = (s.dir.clone(), base_url());
                    s.fetch = Some(backend.fetch(async move { download(&PACKS[p], &dir, base.as_deref()).await }));
                }
                Err(TryRecvError::Disconnected) => {
                    s.check = None;
                    s.status = Some(Status::Failed);
                }
            }
        }
        if let Some(rx) = &s.fetch {
            match rx.try_recv() {
                Err(TryRecvError::Empty) => {}
                Ok(Ok(bytes)) => {
                    s.fetch = None;
                    s.status = None;
                    use_font(ui, p, bytes);
                }
                Ok(Err(e)) => {
                    eprintln!("font {}: {e}", PACKS[p].name);
                    s.fetch = None;
                    s.status = Some(Status::Failed);
                }
                Err(TryRecvError::Disconnected) => {
                    s.fetch = None;
                    s.status = Some(Status::Failed);
                }
            }
        }
    }

    /// The line for `LANGUAGES[lang]`'s row in the Language sheet: its font is being fetched, or that failed.
    pub fn status(&self, lang: usize) -> Option<Status> {
        let s = &self.slots[pack_for(LANGUAGES.get(lang)?.tag)?];
        if s.wanted_by == lang { s.status } else { None }
    }

    /// `--demo font-downloading|font-failed`: the UI language's font in that state (with `--lang pl|ru|ja|zh-Hans`).
    pub fn demo(&mut self, name: &str) -> bool {
        let status = match name {
            "font-downloading" => Status::Downloading,
            "font-failed" => Status::Failed,
            _ => return false,
        };
        let lang = i18n::active();
        if let Some(p) = pack_for(LANGUAGES[lang].tag) {
            let s = &mut self.slots[p];
            (s.started, s.wanted_by, s.status) = (true, lang, Some(status));
        }
        true
    }
}

fn use_font(ui: &mut Ui, p: usize, bytes: Vec<u8>) {
    if !ui.add_font(PACKS[p].role, bytes) {
        eprintln!("font {}: not used", PACKS[p].name);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A stand-in font: the three bytes "abc".
    const ABC: Pack = Pack {
        name: "abc",
        file: "abc[wght].ttf",
        dir: "abc",
        size: 3,
        sha256: "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
        role: FontRole::Fallback,
    };

    #[test]
    fn urls_are_pinned_and_escape_the_brackets() {
        assert_eq!(
            url(&PACKS[0], None),
            "https://raw.githubusercontent.com/google/fonts/f8656d9819bfc7754f09a597410c58825a5efcfc/ofl/inter/Inter%5Bopsz,wght%5D.ttf"
        );
        assert_eq!(
            url(&PACKS[1], None),
            "https://raw.githubusercontent.com/google/fonts/f8656d9819bfc7754f09a597410c58825a5efcfc/ofl/notosanssc/NotoSansSC%5Bwght%5D.ttf"
        );
        assert_eq!(url(&PACKS[2], Some("http://127.0.0.1:8123/")), "http://127.0.0.1:8123/notosansjp/NotoSansJP%5Bwght%5D.ttf");
        assert_eq!(url(&PACKS[2], Some("http://127.0.0.1:8123/fonts")), "http://127.0.0.1:8123/fonts/notosansjp/NotoSansJP%5Bwght%5D.ttf");
        assert_eq!(page(&PACKS[1]), "https://github.com/google/fonts/tree/f8656d9819bfc7754f09a597410c58825a5efcfc/ofl/notosanssc");
        assert_eq!(page_label(&PACKS[0]), "google/fonts · ofl/inter");
    }

    #[test]
    fn only_polish_russian_chinese_and_japanese_need_a_font() {
        let names: Vec<(&str, Option<&str>)> = LANGUAGES.iter().map(|l| (l.tag, pack_for(l.tag).map(|p| PACKS[p].file))).collect();
        assert_eq!(
            names,
            [
                ("en", None),
                ("de", None),
                ("es", None),
                ("fr", None),
                ("pt-BR", None),
                ("pl", Some("Inter[opsz,wght].ttf")),
                ("ru", Some("Inter[opsz,wght].ttf")),
                ("ja", Some("NotoSansJP[wght].ttf")),
                ("zh-Hans", Some("NotoSansSC[wght].ttf")),
            ]
        );
    }

    #[test]
    fn the_cache_folder_can_be_moved() {
        let system = Some(PathBuf::from("cache"));
        assert_eq!(cache_dir_from(Some("elsewhere".into()), system.clone()), Some(PathBuf::from("elsewhere")));
        assert_eq!(cache_dir_from(None, system.clone()), Some(Path::new("cache").join("Jello").join("fonts")));
        assert_eq!(cache_dir_from(Some(OsString::new()), system), Some(Path::new("cache").join("Jello").join("fonts")));
        assert_eq!(cache_dir_from(None, None), None);
    }

    #[test]
    fn size_and_hash_must_both_match() {
        assert!(verify(&ABC, b"abc").is_ok());
        assert!(verify(&ABC, b"abd").unwrap_err().contains("SHA-256"));
        assert!(verify(&ABC, b"abcd").unwrap_err().contains("4 bytes"));
        assert!(verify(&ABC, b"").is_err());
    }

    #[test]
    fn a_bad_cached_file_is_deleted_and_a_good_one_kept() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join(ABC.file);
        assert_eq!(read_cached(dir.path(), &ABC), None);
        std::fs::write(&path, b"abd").unwrap();
        assert_eq!(read_cached(dir.path(), &ABC), None);
        assert!(!path.exists(), "a bad file is deleted");
        std::fs::write(&path, b"abc").unwrap();
        assert_eq!(read_cached(dir.path(), &ABC).as_deref(), Some(&b"abc"[..]));
        assert!(path.exists());
    }

    #[test]
    fn part_files_are_named_for_this_process() {
        let n = part_name("NotoSansJP[wght].ttf");
        assert!(n.starts_with(&format!("NotoSansJP[wght].ttf.{}-", std::process::id())), "{n}");
        assert!(n.ends_with(".part"));
        assert!(n["NotoSansJP[wght].ttf.".len()..n.len() - ".part".len()].split('-').all(|d| !d.is_empty() && d.bytes().all(|b| b.is_ascii_digit())), "{n}");
    }

    /// A one-request HTTP server on 127.0.0.1 answering with `body`; gives its base URL and the request line.
    async fn serve_once(body: &'static [u8]) -> (String, tokio::task::JoinHandle<String>) {
        use tokio::io::{AsyncReadExt, AsyncWriteExt};
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let base = format!("http://{}", listener.local_addr().unwrap());
        let task = tokio::spawn(async move {
            let (mut sock, _) = listener.accept().await.unwrap();
            let mut req = Vec::new();
            let mut buf = [0u8; 1024];
            while !req.windows(4).any(|w| w == b"\r\n\r\n") {
                let n = sock.read(&mut buf).await.unwrap();
                if n == 0 {
                    break;
                }
                req.extend_from_slice(&buf[..n]);
            }
            let head = format!("HTTP/1.1 200 OK\r\nContent-Length: {}\r\nConnection: close\r\n\r\n", body.len());
            sock.write_all(head.as_bytes()).await.unwrap();
            sock.write_all(body).await.unwrap();
            sock.shutdown().await.ok();
            String::from_utf8_lossy(&req).lines().next().unwrap_or("").to_string()
        });
        (base, task)
    }

    fn parts(dir: &Path) -> Vec<String> {
        std::fs::read_dir(dir).unwrap().flatten().map(|e| e.file_name().to_string_lossy().into_owned()).filter(|n| n.ends_with(".part")).collect()
    }

    #[tokio::test]
    async fn a_download_is_checked_before_it_takes_the_final_name() {
        let dir = tempfile::tempdir().unwrap();
        let (base, req) = serve_once(b"abc").await;
        assert_eq!(download(&ABC, dir.path(), Some(&base)).await.unwrap(), b"abc");
        assert_eq!(req.await.unwrap(), "GET /abc/abc%5Bwght%5D.ttf HTTP/1.1");
        assert_eq!(std::fs::read(dir.path().join(ABC.file)).unwrap(), b"abc");
        assert!(parts(dir.path()).is_empty());
    }

    #[tokio::test]
    async fn a_download_that_does_not_match_is_deleted_and_fails() {
        let dir = tempfile::tempdir().unwrap();
        // wrong bytes of the right size
        let (base, _) = serve_once(b"abd").await;
        assert!(download(&ABC, dir.path(), Some(&base)).await.unwrap_err().contains("SHA-256"));
        assert!(!dir.path().join(ABC.file).exists());
        assert!(parts(dir.path()).is_empty(), "{:?}", parts(dir.path()));
        // too many bytes
        let (base, _) = serve_once(b"abcabc").await;
        assert!(download(&ABC, dir.path(), Some(&base)).await.is_err());
        assert!(!dir.path().join(ABC.file).exists());
        assert!(parts(dir.path()).is_empty());
        // a good file already there is not touched by a failed download
        std::fs::write(dir.path().join(ABC.file), b"abc").unwrap();
        let (base, _) = serve_once(b"xyz").await;
        assert!(download(&ABC, dir.path(), Some(&base)).await.is_err());
        assert_eq!(std::fs::read(dir.path().join(ABC.file)).unwrap(), b"abc");
    }

    #[test]
    fn the_bundled_licences_are_the_ofl() {
        for p in &PACKS {
            let path = Path::new(env!("CARGO_MANIFEST_DIR")).join("assets").join("licenses").join(p.dir).join("OFL.txt");
            let text = std::fs::read_to_string(&path).unwrap_or_else(|e| panic!("{}: {e}", path.display()));
            assert!(text.contains("SIL OPEN FONT LICENSE Version 1.1"), "{}", path.display());
        }
    }
}
