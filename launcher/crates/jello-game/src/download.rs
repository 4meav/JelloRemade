//! Parallel, resumable, sha1-verified downloads that skip what is already on disk.
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::{Duration, Instant};

use futures_util::stream::{self, StreamExt};
use sha1::{Digest, Sha1};
use tokio::io::AsyncWriteExt;

use crate::error::{Error, Result};
use crate::paths::part_path;
use crate::{Progress, Step};

#[derive(Debug, Clone)]
pub struct DownloadItem {
    pub url: String,
    pub dest: PathBuf,
    pub sha1: Option<String>,
    pub size: Option<u64>,
    pub executable: bool,
}

pub(crate) fn sha1_file(path: &Path) -> std::io::Result<String> {
    use std::io::Read;
    let mut f = std::fs::File::open(path)?;
    let mut h = Sha1::new();
    let mut buf = vec![0u8; 256 * 1024];
    loop {
        let n = f.read(&mut buf)?;
        if n == 0 {
            break;
        }
        h.update(&buf[..n]);
    }
    Ok(hex(&h.finalize()))
}

pub(crate) fn sha1_bytes(data: &[u8]) -> String {
    hex(&Sha1::digest(data))
}

fn hex(b: &[u8]) -> String {
    b.iter().map(|x| format!("{x:02x}")).collect()
}

/// Is the file already good? Size must match when known; the hash is checked only when `verify`.
pub fn is_present(item: &DownloadItem, verify: bool) -> bool {
    let Ok(meta) = std::fs::metadata(&item.dest) else { return false };
    if !meta.is_file() {
        return false;
    }
    if item.size.is_some_and(|s| s != meta.len()) {
        return false;
    }
    if verify
        && let Some(want) = &item.sha1 {
            return sha1_file(&item.dest).is_ok_and(|got| got.eq_ignore_ascii_case(want));
        }
    true
}

/// Throttled progress emitter (50 ms) shared by all workers.
pub(crate) struct Sink {
    f: Arc<dyn Fn(Progress) + Send + Sync>,
    start: Instant,
    last_ms: AtomicU64,
}

impl Sink {
    pub fn new(f: Arc<dyn Fn(Progress) + Send + Sync>) -> Arc<Self> {
        Arc::new(Self { f, start: Instant::now(), last_ms: AtomicU64::new(0) })
    }
    pub fn emit(&self, step: Step, done: u64, total: u64, force: bool) {
        let now = self.start.elapsed().as_millis() as u64 + 1;
        if !force {
            let last = self.last_ms.load(Ordering::Relaxed);
            if now.saturating_sub(last) < 50 {
                return;
            }
        }
        self.last_ms.store(now, Ordering::Relaxed);
        (self.f)(Progress { step, done, total });
    }
}

#[derive(Clone)]
pub struct Downloader {
    client: reqwest::Client,
    /// Set after a connection failure so cached-metadata lookups stop waiting on the network.
    offline: Arc<std::sync::atomic::AtomicBool>,
    concurrency: usize,
    attempts: u32,
}

impl Downloader {
    pub fn new(client: reqwest::Client, concurrency: usize) -> Self {
        Self { client, offline: Arc::default(), concurrency: concurrency.max(1), attempts: 3 }
    }

    pub fn client(&self) -> &reqwest::Client {
        &self.client
    }

    /// Download all items (at most `concurrency` at once). `counter` accumulates bytes written
    /// and `on_bytes` is called after every chunk.
    pub async fn download_all(
        &self,
        items: Vec<DownloadItem>,
        counter: Arc<AtomicU64>,
        on_bytes: impl Fn(u64) + Send + Sync,
    ) -> Result<()> {
        let on_bytes = &on_bytes;
        let counter = &counter;
        let mut results = stream::iter(items)
            .map(|item| async move { self.download_one(&item, counter, on_bytes).await })
            .buffer_unordered(self.concurrency);
        while let Some(r) = results.next().await {
            r?;
        }
        Ok(())
    }

    pub async fn download_one(
        &self,
        item: &DownloadItem,
        counter: &AtomicU64,
        on_bytes: &(impl Fn(u64) + Send + Sync),
    ) -> Result<()> {
        let mut attempt = 0;
        loop {
            attempt += 1;
            let mut counted = 0u64;
            match self.try_once(item, counter, on_bytes, &mut counted).await {
                Ok(()) => return Ok(()),
                Err(e) if e.retryable() && attempt < self.attempts => {
                    // Take back what this attempt reported; the next one re-reports it.
                    let _ = counter.try_update(Ordering::Relaxed, Ordering::Relaxed, |v| Some(v.saturating_sub(counted)));
                    tokio::time::sleep(Duration::from_millis(300 * u64::from(attempt))).await;
                }
                Err(e) => return Err(e),
            }
        }
    }

    async fn try_once(
        &self,
        item: &DownloadItem,
        counter: &AtomicU64,
        on_bytes: &(impl Fn(u64) + Send + Sync),
        counted: &mut u64,
    ) -> Result<()> {
        if let Some(parent) = item.dest.parent() {
            tokio::fs::create_dir_all(parent).await?;
        }
        let part = part_path(&item.dest);
        let mut existing = tokio::fs::metadata(&part).await.map(|m| m.len()).unwrap_or(0);
        if item.size.is_some_and(|s| existing > s) {
            let _ = tokio::fs::remove_file(&part).await;
            existing = 0;
        }

        let mut hasher = None;
        let complete_already = item.size == Some(existing) && existing > 0;
        if !complete_already {
            let mut req = self.client.get(&item.url);
            if existing > 0 {
                req = req.header(reqwest::header::RANGE, format!("bytes={existing}-"));
            }
            let resp = req.send().await?;
            let status = resp.status().as_u16();
            let mut file = match status {
                206 if existing > 0 => {
                    *counted += existing;
                    counter.fetch_add(existing, Ordering::Relaxed);
                    tokio::fs::OpenOptions::new().append(true).open(&part).await?
                }
                200 => {
                    existing = 0;
                    if item.sha1.is_some() {
                        hasher = Some(Sha1::new());
                    }
                    tokio::fs::File::create(&part).await?
                }
                416 => {
                    let _ = tokio::fs::remove_file(&part).await;
                    return Err(Error::Status { url: item.url.clone(), status });
                }
                _ => return Err(Error::Status { url: item.url.clone(), status }),
            };
            let mut body = resp.bytes_stream();
            let mut written = existing;
            while let Some(chunk) = body.next().await {
                let chunk = chunk?;
                file.write_all(&chunk).await?;
                if let Some(h) = hasher.as_mut() {
                    h.update(&chunk);
                }
                written += chunk.len() as u64;
                let n = chunk.len() as u64;
                *counted += n;
                counter.fetch_add(n, Ordering::Relaxed);
                on_bytes(n);
            }
            file.flush().await?;
            drop(file);
            if let Some(expected) = item.size
                && written != expected {
                    // Truncated: keep the .part so the next attempt resumes it.
                    if written > expected {
                        let _ = tokio::fs::remove_file(&part).await;
                    }
                    return Err(Error::SizeMismatch { path: item.dest.clone(), expected, actual: written });
                }
        } else {
            *counted += existing;
            counter.fetch_add(existing, Ordering::Relaxed);
        }

        if let Some(want) = &item.sha1 {
            let got = match hasher {
                Some(h) => hex(&h.finalize()),
                None => {
                    let p = part.clone();
                    tokio::task::spawn_blocking(move || sha1_file(&p))
                        .await
                        .map_err(|e| Error::Other(e.to_string()))??
                }
            };
            if !got.eq_ignore_ascii_case(want) {
                let _ = tokio::fs::remove_file(&part).await;
                return Err(Error::Sha1Mismatch { path: item.dest.clone(), expected: want.clone(), actual: got });
            }
        }

        if tokio::fs::metadata(&item.dest).await.is_ok() {
            let _ = tokio::fs::remove_file(&item.dest).await;
        }
        tokio::fs::rename(&part, &item.dest).await?;
        #[cfg(unix)]
        if item.executable {
            use std::os::unix::fs::PermissionsExt;
            tokio::fs::set_permissions(&item.dest, std::fs::Permissions::from_mode(0o755)).await?;
        }
        Ok(())
    }

    /// One short attempt, for metadata we already have a cached copy of. After the first
    /// connection failure it answers instantly (we are offline).
    pub async fn get_bytes_quick(&self, url: &str) -> Result<Vec<u8>> {
        if self.offline.load(Ordering::Relaxed) {
            return Err(Error::Other("offline".into()));
        }
        let r = self.client.get(url).timeout(Duration::from_secs(6)).send().await;
        match r {
            Ok(r) if r.status().is_success() => Ok(r.bytes().await?.to_vec()),
            Ok(r) => Err(Error::Status { url: url.to_string(), status: r.status().as_u16() }),
            Err(e) => {
                if e.is_connect() || e.is_timeout() {
                    self.offline.store(true, Ordering::Relaxed);
                }
                Err(Error::Http(e))
            }
        }
    }

    /// Content-Length of a file, for downloads whose metadata gives no size.
    pub async fn head_len(&self, url: &str) -> Option<u64> {
        let r = self.client.head(url).send().await.ok()?;
        if !r.status().is_success() {
            return None;
        }
        r.headers().get(reqwest::header::CONTENT_LENGTH)?.to_str().ok()?.parse().ok()
    }

    /// GET a small document as bytes (metadata).
    pub async fn get_bytes(&self, url: &str) -> Result<Vec<u8>> {
        let mut last = None;
        for attempt in 0..self.attempts {
            if attempt > 0 {
                tokio::time::sleep(Duration::from_millis(300 * u64::from(attempt))).await;
            }
            match self.client.get(url).send().await {
                Ok(r) if r.status().is_success() => match r.bytes().await {
                    Ok(b) => return Ok(b.to_vec()),
                    Err(e) => last = Some(Error::Http(e)),
                },
                Ok(r) => {
                    let e = Error::Status { url: url.to_string(), status: r.status().as_u16() };
                    if !e.retryable() {
                        return Err(e);
                    }
                    last = Some(e);
                }
                Err(e) => last = Some(Error::Http(e)),
            }
        }
        Err(last.unwrap_or_else(|| Error::Other("no attempts".into())))
    }
}
