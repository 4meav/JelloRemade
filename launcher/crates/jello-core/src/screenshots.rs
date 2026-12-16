use std::fs::{self, File};
use std::io::Read;
use std::path::{Path, PathBuf};
use std::time::UNIX_EPOCH;

use crate::error::{Error, Result};
use crate::fsutil::move_to_trash;
use crate::paths::Paths;
use crate::profile::Profile;

/// One image in a profile's `screenshots/` folder.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Screenshot {
    pub profile_id: String,
    pub profile_name: String,
    pub path: PathBuf,
    /// "2026-12-13_21.42.10.png"
    pub file_name: String,
    pub size_bytes: u64,
    /// File modification time, seconds since the Unix epoch (UTC). The UI groups this
    /// into Today / Yesterday in local time.
    pub modified_secs: i64,
    /// Pixel size; only read for PNGs.
    pub width: Option<u32>,
    pub height: Option<u32>,
}

pub struct ScreenshotIndex;

impl ScreenshotIndex {
    /// Every screenshot of every given profile, newest first.
    pub fn scan(paths: &Paths, profiles: &[Profile]) -> Vec<Screenshot> {
        let mut all: Vec<Screenshot> = profiles
            .iter()
            .flat_map(|p| Self::scan_profile(paths, p))
            .collect();
        sort_newest_first(&mut all);
        all
    }

    /// One profile's screenshots, newest first. A missing folder is an empty list.
    pub fn scan_profile(paths: &Paths, profile: &Profile) -> Vec<Screenshot> {
        let dir = paths.profile_screenshots_dir(&profile.id);
        let Ok(rd) = fs::read_dir(&dir) else {
            return Vec::new();
        };
        let mut out: Vec<Screenshot> = rd
            .flatten()
            .filter_map(|e| {
                let path = e.path();
                if !is_image(&path) {
                    return None;
                }
                let meta = e.metadata().ok().filter(|m| m.is_file())?;
                let modified_secs = meta
                    .modified()
                    .ok()
                    .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
                    .map(|d| d.as_secs() as i64)
                    .unwrap_or(0);
                let (width, height) = png_dimensions(&path).unzip();
                Some(Screenshot {
                    profile_id: profile.id.clone(),
                    profile_name: profile.name.clone(),
                    file_name: e.file_name().to_string_lossy().into_owned(),
                    path,
                    size_bytes: meta.len(),
                    modified_secs,
                    width,
                    height,
                })
            })
            .collect();
        sort_newest_first(&mut out);
        out
    }

    /// "Move to Bin": the file goes to `trash/screenshots/`. Returns where it went.
    /// Only files inside a profile's screenshots folder can be deleted this way.
    pub fn delete(paths: &Paths, shot: &Screenshot) -> Result<PathBuf> {
        let dir = paths.profile_screenshots_dir(&shot.profile_id);
        if shot.path.parent() != Some(dir.as_path()) || !shot.path.is_file() {
            return Err(Error::NotFound(format!("screenshot {}", shot.file_name)));
        }
        move_to_trash(paths, &shot.path, "screenshots")
    }

    /// "Move to Bin" for Studio's replays, clips, projects and videos. The caller checks that the
    /// path really is one of those; this only moves what exists to `trash/media/`.
    pub fn bin_file(paths: &Paths, file: &Path) -> Result<PathBuf> {
        if !file.is_absolute() || !file.exists() {
            return Err(Error::NotFound("media file".into()));
        }
        move_to_trash(paths, file, "media")
    }
}

fn sort_newest_first(v: &mut [Screenshot]) {
    v.sort_by(|a, b| {
        b.modified_secs
            .cmp(&a.modified_secs)
            .then_with(|| b.file_name.cmp(&a.file_name))
    });
}

fn is_image(path: &Path) -> bool {
    path.extension()
        .map(|e| e.to_string_lossy().to_ascii_lowercase())
        .is_some_and(|e| e == "png" || e == "jpg" || e == "jpeg")
}

/// Width and height from the PNG header (the first 24 bytes), without decoding pixels.
fn png_dimensions(path: &Path) -> Option<(u32, u32)> {
    let mut head = [0u8; 24];
    File::open(path).ok()?.read_exact(&mut head).ok()?;
    if head[..8] != [0x89, b'P', b'N', b'G', 0x0d, 0x0a, 0x1a, 0x0a] || &head[12..16] != b"IHDR" {
        return None;
    }
    let w = u32::from_be_bytes(head[16..20].try_into().ok()?);
    let h = u32::from_be_bytes(head[20..24].try_into().ok()?);
    Some((w, h))
}
