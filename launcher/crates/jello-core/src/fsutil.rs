use std::fs::{self, File};
use std::io::Write;
use std::path::{Path, PathBuf};
use std::time::{SystemTime, UNIX_EPOCH};

use serde::Serialize;
use serde::de::DeserializeOwned;
use serde_json::Value;

use crate::error::{Error, IoContext, Result};
use crate::paths::Paths;

pub(crate) fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

/// Write `data` to a temp file next to `path`, flush it, then rename over `path`.
/// A crash mid-write leaves either the old file or the new one, never half of each.
pub(crate) fn write_atomic(path: &Path, data: &[u8]) -> Result<()> {
    if let Some(dir) = path.parent() {
        fs::create_dir_all(dir).at(dir)?;
    }
    let mut name = path.file_name().unwrap_or_default().to_os_string();
    name.push(format!(".{}.tmp", std::process::id()));
    let tmp = path.with_file_name(name);
    let write = || -> std::io::Result<()> {
        let mut f = File::create(&tmp)?;
        f.write_all(data)?;
        f.sync_all()
    };
    if let Err(e) = write() {
        let _ = fs::remove_file(&tmp);
        return Err(e).at(&tmp);
    }
    if let Err(e) = fs::rename(&tmp, path) {
        let _ = fs::remove_file(&tmp);
        return Err(e).at(path);
    }
    Ok(())
}

pub(crate) fn write_json_atomic<T: Serialize>(path: &Path, value: &T) -> Result<()> {
    let bytes = serde_json::to_vec_pretty(value).map_err(|source| Error::Json {
        path: path.to_path_buf(),
        source,
    })?;
    write_atomic(path, &bytes)
}

/// Read a JSON file as a loose value. Missing file: `None`. Unparseable file: it is
/// moved aside to `<name>.bad` and `None` is returned, so the next save starts clean.
pub(crate) fn read_json_lenient(path: &Path) -> Option<Value> {
    let bytes = fs::read(path).ok()?;
    match serde_json::from_slice::<Value>(&bytes) {
        Ok(v) => Some(v),
        Err(_) => {
            let mut bad = path.as_os_str().to_os_string();
            bad.push(".bad");
            let _ = fs::rename(path, PathBuf::from(bad));
            None
        }
    }
}

/// Build a `T` from a loose JSON value, keeping every field that is valid and falling
/// back to `T::default()` for fields that are missing, unknown or of the wrong type.
/// It never fails.
pub(crate) fn tolerant<T>(loaded: &Value) -> T
where
    T: Serialize + DeserializeOwned + Default,
{
    let mut cur = serde_json::to_value(T::default()).unwrap_or(Value::Null);
    let mut leaves = Vec::new();
    collect_leaves(&cur, loaded, &mut Vec::new(), &mut leaves);
    for (path, value) in leaves {
        let mut candidate = cur.clone();
        set_path(&mut candidate, &path, value);
        if serde_json::from_value::<T>(candidate.clone()).is_ok() {
            cur = candidate;
        }
    }
    serde_json::from_value(cur).unwrap_or_default()
}

fn collect_leaves(
    default: &Value,
    loaded: &Value,
    path: &mut Vec<String>,
    out: &mut Vec<(Vec<String>, Value)>,
) {
    match (default, loaded) {
        (Value::Object(d), Value::Object(l)) => {
            for (k, lv) in l {
                path.push(k.clone());
                collect_leaves(d.get(k).unwrap_or(&Value::Null), lv, path, out);
                path.pop();
            }
        }
        _ => out.push((path.clone(), loaded.clone())),
    }
}

fn set_path(root: &mut Value, path: &[String], value: Value) {
    let Some((first, rest)) = path.split_first() else {
        *root = value;
        return;
    };
    if !root.is_object() {
        *root = Value::Object(Default::default());
    }
    if let Value::Object(map) = root {
        let slot = map.entry(first.clone()).or_insert(Value::Null);
        set_path(slot, rest, value);
    }
}

pub(crate) fn load_tolerant<T>(path: &Path) -> T
where
    T: Serialize + DeserializeOwned + Default,
{
    match read_json_lenient(path) {
        Some(v) => tolerant(&v),
        None => T::default(),
    }
}

/// Move `src` (file or folder) into `<root>/trash/<category>/<name>-<unix secs>`.
/// Nothing the user made is ever hard-deleted. Returns where it went.
pub(crate) fn move_to_trash(paths: &Paths, src: &Path, category: &str) -> Result<PathBuf> {
    let dir = paths.trash_dir().join(category);
    fs::create_dir_all(&dir).at(&dir)?;
    let name = src
        .file_name()
        .map(|n| n.to_string_lossy().into_owned())
        .unwrap_or_else(|| "item".into());
    let secs = now_ms() / 1000;
    let mut dest = dir.join(format!("{name}-{secs}"));
    let mut n = 2;
    while dest.exists() {
        dest = dir.join(format!("{name}-{secs}-{n}"));
        n += 1;
    }
    if let Err(e) = fs::rename(src, &dest) {
        // a file on another drive (Studio's export folder can be anywhere) is copied, then removed
        if e.kind() != std::io::ErrorKind::CrossesDevices || !src.is_file() {
            return Err(e).at(src);
        }
        fs::copy(src, &dest).at(&dest)?;
        fs::remove_file(src).at(src)?;
    }
    Ok(dest)
}

/// Lowercase letters, digits and dashes only, never empty.
pub(crate) fn slug(name: &str, fallback: &str) -> String {
    let mut out = String::new();
    for c in name.chars() {
        if c.is_ascii_alphanumeric() {
            out.push(c.to_ascii_lowercase());
        } else if !out.is_empty() && !out.ends_with('-') {
            out.push('-');
        }
    }
    let out = out.trim_matches('-').to_string();
    if out.is_empty() { fallback.to_string() } else { out }
}

/// True for ids this crate could have generated: safe as a single path component.
pub(crate) fn is_safe_id(id: &str) -> bool {
    !id.is_empty()
        && id.len() <= 64
        && id
            .chars()
            .all(|c| c.is_ascii_lowercase() || c.is_ascii_digit() || c == '-' || c == '_')
}

pub(crate) fn copy_dir(src: &Path, dst: &Path) -> Result<()> {
    fs::create_dir_all(dst).at(dst)?;
    for entry in fs::read_dir(src).at(src)? {
        let entry = entry.at(src)?;
        let to = dst.join(entry.file_name());
        if entry.file_type().at(src)?.is_dir() {
            copy_dir(&entry.path(), &to)?;
        } else {
            fs::copy(entry.path(), &to).at(&to)?;
        }
    }
    Ok(())
}
