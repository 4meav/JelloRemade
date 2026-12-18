//! The one Jello folder: how the launcher finds it, the file that marks it, and the checks and
//! copies that Move and Remove use.
//!
//! Everything Jello keeps lives in one folder (see [`crate::Paths`]). `jello-folder.json` in it marks
//! it as a Jello folder: Remove Jello deletes only a folder that has one. The same file name next
//! to a launcher kept outside the folder is a pointer: `{"jello":1,"folder":"D:\\Games\\Jello"}`.
//!
//! Where the launcher looks, in order:
//! 1. `JELLO_HOME` (development and tests, as before);
//! 2. `jello-folder.json` next to the running exe: that folder, or the one it points at;
//! 3. a Jello folder at the default place (`%LOCALAPPDATA%\Jello`), or a pointer there (a Mac keeps its pointer
//!    there, never inside `Jello.app`: see [`pointer_dir`]);
//! 4. the old `%APPDATA%\Jello`, from before the one-folder install;
//! 5. nothing: first start.
//!
//! The default and old places can be moved for tests with `JELLO_DEFAULT_HOME` and `JELLO_LEGACY_HOME`.
use std::ffi::OsString;
use std::fs;
use std::io;
use std::path::{Component, Path, PathBuf};

use serde::{Deserialize, Serialize};

/// Marks a Jello folder; next to a launcher outside the folder, points at it.
pub const MARKER: &str = "jello-folder.json";
/// The launcher's name inside the folder.
pub const EXE_NAME: &str = if cfg!(windows) { "Jello.exe" } else { "jello-launcher" };
/// What a folder that isn't empty gets inside it.
pub const SUBFOLDER: &str = "Jello";
/// The Linux AppImage's name inside the folder.
pub const APPIMAGE_NAME: &str = "Jello.AppImage";

#[derive(Serialize, Deserialize, Default, Debug)]
struct Marker {
    #[serde(default)]
    jello: u32,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    folder: Option<PathBuf>,
}

/// Where this launcher's data is.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Located {
    /// `JELLO_HOME`: a development or test folder. It is used as it is.
    Env(PathBuf),
    /// A Jello folder. `exe_inside`: the running launcher is the folder's own.
    Folder { root: PathBuf, exe_inside: bool },
    /// The old `%APPDATA%\Jello`, not moved into one folder yet.
    Legacy(PathBuf),
    /// No Jello on this PC yet: first start, offering this folder.
    Fresh(PathBuf),
}

impl Located {
    /// The data root, if there is one yet.
    pub fn root(&self) -> Option<&Path> {
        match self {
            Located::Env(p) | Located::Legacy(p) => Some(p),
            Located::Folder { root, .. } => Some(root),
            Located::Fresh(_) => None,
        }
    }
}

/// What [`Probe::locate`] looks at; every field can be set by tests.
#[derive(Clone, Debug, Default)]
pub struct Probe {
    pub env_home: Option<OsString>,
    /// The folder the running exe is in.
    pub exe_dir: Option<PathBuf>,
    /// The old data folder (`%APPDATA%\Jello`).
    pub legacy: Option<PathBuf>,
    /// The default Jello folder (`%LOCALAPPDATA%\Jello`).
    pub default: Option<PathBuf>,
}

fn env_path(k: &str) -> Option<PathBuf> {
    std::env::var_os(k).filter(|v| !v.is_empty()).map(PathBuf::from)
}

/// `%LOCALAPPDATA%\Jello` on Windows (no admin rights, not roamed), the data folder elsewhere.
pub fn default_folder() -> Option<PathBuf> {
    if let Some(p) = env_path("JELLO_DEFAULT_HOME") {
        return Some(p);
    }
    let base = if cfg!(windows) { dirs::data_local_dir() } else { dirs::data_dir() };
    base.map(|d| d.join("Jello"))
}

/// The launcher file the user has. Inside an AppImage the program runs from a temporary mount; the file is
/// `$APPIMAGE`.
pub fn launcher_file() -> Option<PathBuf> {
    if cfg!(target_os = "linux")
        && let Some(p) = env_path("APPIMAGE").filter(|p| p.has_root())
    {
        return Some(p);
    }
    std::env::current_exe().ok()
}

/// The launcher's name inside the Jello folder: `Jello.exe`, `jello-launcher`, or `Jello.AppImage` for an AppImage.
pub fn name_in_folder(launcher: &Path) -> &'static str {
    if launcher.extension().is_some_and(|e| e.eq_ignore_ascii_case("appimage")) { APPIMAGE_NAME } else { EXE_NAME }
}

/// Where the pointer of a launcher kept outside its folder goes: next to it, but for a Mac app at the default place
/// (`~/Library/Application Support/Jello`), never inside `Jello.app` (that would break its signature).
pub fn pointer_dir(launcher: &Path) -> Option<PathBuf> {
    if in_app_bundle(launcher) { default_folder() } else { launcher.parent().map(Path::to_path_buf) }
}

/// `Jello.app` itself, or a file inside it.
fn in_app_bundle(p: &Path) -> bool {
    p.ancestors().any(|a| a.extension().is_some_and(|e| e.eq_ignore_ascii_case("app")))
}

/// Where the launcher kept its data before the one-folder install.
pub fn legacy_folder() -> Option<PathBuf> {
    env_path("JELLO_LEGACY_HOME").or_else(|| dirs::data_dir().map(|d| d.join("Jello")))
}

impl Probe {
    pub fn from_env() -> Probe {
        Probe {
            env_home: std::env::var_os("JELLO_HOME"),
            exe_dir: launcher_file().and_then(|e| e.parent().map(Path::to_path_buf)),
            legacy: legacy_folder(),
            default: default_folder(),
        }
    }

    pub fn locate(&self) -> Located {
        if let Some(h) = self.env_home.clone().filter(|h| !h.is_empty()) {
            return Located::Env(h.into());
        }
        if let Some(dir) = &self.exe_dir {
            match read_marker(&dir.join(MARKER)) {
                Some(Marker { folder: None, .. }) => return Located::Folder { root: dir.clone(), exe_inside: true },
                Some(Marker { folder: Some(f), .. }) if is_jello_folder(&f) => return Located::Folder { root: f, exe_inside: false },
                _ => {}
            }
        }
        if let Some(d) = &self.default {
            match read_marker(&d.join(MARKER)) {
                Some(Marker { folder: None, .. }) => return Located::Folder { root: d.clone(), exe_inside: false },
                Some(Marker { folder: Some(f), .. }) if is_jello_folder(&f) => return Located::Folder { root: f, exe_inside: false },
                _ => {}
            }
        }
        if let Some(l) = &self.legacy
            && (l.join("settings.json").is_file() || l.join("profiles.json").is_file())
        {
            return Located::Legacy(l.clone());
        }
        Located::Fresh(self.default.clone().unwrap_or_else(|| PathBuf::from(SUBFOLDER)))
    }
}

fn read_marker(path: &Path) -> Option<Marker> {
    let text = fs::read_to_string(path).ok()?;
    serde_json::from_str(&text).ok()
}

/// The folder has `jello-folder.json` and that file is a marker, not a pointer.
pub fn is_jello_folder(dir: &Path) -> bool {
    matches!(read_marker(&dir.join(MARKER)), Some(Marker { folder: None, .. }))
}

/// Mark `root` as a Jello folder.
pub fn write_marker(root: &Path) -> io::Result<()> {
    fs::create_dir_all(root)?;
    let m = Marker { jello: 1, folder: None };
    fs::write(root.join(MARKER), serde_json::to_vec_pretty(&m).map_err(io::Error::other)?)
}

/// Next to a launcher kept outside the folder: point it at `root`. Never over the folder's own marker.
pub fn write_pointer(exe_dir: &Path, root: &Path) -> io::Result<()> {
    if exe_dir == root {
        return Ok(());
    }
    fs::create_dir_all(exe_dir)?;
    let m = Marker { jello: 1, folder: Some(root.to_path_buf()) };
    fs::write(exe_dir.join(MARKER), serde_json::to_vec_pretty(&m).map_err(io::Error::other)?)
}

/// The folder a pointer next to `exe_dir` names, if there is one.
pub fn pointer_at(exe_dir: &Path) -> Option<PathBuf> {
    read_marker(&exe_dir.join(MARKER)).and_then(|m| m.folder)
}

/// A folder the user picked, checked.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Target {
    /// Where Jello will go: the folder picked, or a `Jello` folder inside it when it isn't empty.
    pub path: PathBuf,
    /// Shown under the field but doesn't stop the move (OneDrive).
    pub warning: Option<String>,
}

fn starts_with_ci(path: &Path, base: &Path) -> bool {
    let (p, b) = (path.to_string_lossy().to_lowercase().replace('/', "\\"), base.to_string_lossy().to_lowercase().replace('/', "\\"));
    let b = b.trim_end_matches('\\');
    !b.is_empty() && (p == b || p.starts_with(&format!("{b}\\")))
}

fn is_empty_dir(p: &Path) -> bool {
    fs::read_dir(p).map(|mut r| r.next().is_none()).unwrap_or(false)
}

/// Check a folder picked for Jello. `current`: where Jello is now (Move), `None` on first start.
/// `program_files`: the folders that need admin rights (from the environment).
pub fn check_target(picked: &Path, current: Option<&Path>, program_files: &[PathBuf]) -> Result<Target, String> {
    if !picked.is_absolute() {
        let eg = if cfg!(windows) { "D:\\Games\\Jello" } else { "/home/you/Games/Jello" };
        return Err(format!("Pick a whole folder path, such as {eg}."));
    }
    if picked.to_string_lossy().starts_with("\\\\") && !picked.to_string_lossy().starts_with("\\\\?\\") {
        return Err("Jello can't live on a network drive. Pick a folder on this PC.".into());
    }
    if program_files.iter().any(|pf| starts_with_ci(picked, pf)) {
        return Err("Program Files needs admin rights, so Jello couldn't update itself there. Pick another folder.".into());
    }
    let mut path = picked.to_path_buf();
    if path.is_file() {
        return Err("That is a file. Pick a folder.".into());
    }
    // a folder with things in it (a drive, Documents, ...) gets a Jello folder inside, so Remove never touches what was there
    let drive_root = path.parent().is_none();
    if (path.is_dir() && !is_empty_dir(&path) && !is_jello_folder(&path)) || drive_root {
        path = path.join(SUBFOLDER);
        if path.is_file() || (path.is_dir() && !is_empty_dir(&path) && !is_jello_folder(&path)) {
            return Err(format!("{} already has things in it. Pick an empty folder.", path.display()));
        }
    }
    if let Some(cur) = current {
        if starts_with_ci(&path, cur) {
            return Err("That is inside the Jello folder. Pick a folder outside it.".into());
        }
        if starts_with_ci(cur, &path) {
            return Err("That folder holds the Jello folder. Pick a new, empty folder.".into());
        }
    }
    if is_jello_folder(&path) {
        return Err("That folder already has Jello in it. Use “I already have a Jello folder” for it.".into());
    }
    let warning = path
        .components()
        .any(|c| matches!(c, Component::Normal(n) if n.to_string_lossy().to_lowercase().starts_with("onedrive")))
        .then(|| "This folder is in OneDrive. Minecraft's thousands of small files will sync too, which is slow. A folder outside OneDrive is better.".to_string());
    Ok(Target { path, warning })
}

/// Program Files folders from the environment (Windows), for [`check_target`].
pub fn program_files() -> Vec<PathBuf> {
    ["ProgramFiles", "ProgramFiles(x86)", "ProgramW6432"].iter().filter_map(|k| env_path(k)).collect()
}

/// `a` and `b` are on the same drive, so moving is a rename.
#[cfg(not(unix))]
pub fn same_drive(a: &Path, b: &Path) -> bool {
    fn prefix(p: &Path) -> Option<String> {
        match p.components().next()? {
            Component::Prefix(x) => Some(x.as_os_str().to_string_lossy().to_lowercase()),
            Component::RootDir => Some("/".into()),
            _ => None,
        }
    }
    prefix(a).is_some() && prefix(a) == prefix(b)
}

/// Mac and Linux: every path starts at `/`, so the drive is the file system's device number (`st_dev`) of the
/// nearest folder that exists.
#[cfg(unix)]
pub fn same_drive(a: &Path, b: &Path) -> bool {
    use std::os::unix::fs::MetadataExt;
    fn dev(p: &Path) -> Option<u64> {
        let mut p = p;
        loop {
            if let Ok(m) = fs::metadata(p) {
                return Some(m.dev());
            }
            p = p.parent()?;
        }
    }
    a.is_absolute() && b.is_absolute() && matches!((dev(a), dev(b)), (Some(x), Some(y)) if x == y)
}

/// Files and bytes under a folder.
pub fn tree_size(dir: &Path) -> (u64, u64) {
    let Ok(rd) = fs::read_dir(dir) else { return (0, 0) };
    rd.flatten().fold((0, 0), |(n, b), e| match e.file_type() {
        Ok(t) if t.is_dir() => {
            let (n2, b2) = tree_size(&e.path());
            (n + n2, b + b2)
        }
        Ok(_) => (n + 1, b + e.metadata().map(|m| m.len()).unwrap_or(0)),
        Err(_) => (n, b),
    })
}

/// Copy `from` into `to` (made if missing), leaving out top-level entries `skip` names. `progress`
/// gets the bytes copied so far. Returns the files and bytes copied. Links are not followed.
pub fn copy_tree(from: &Path, to: &Path, skip: &[&str], progress: &mut dyn FnMut(u64)) -> io::Result<(u64, u64)> {
    fn walk(from: &Path, to: &Path, skip: &[&str], done: &mut (u64, u64), progress: &mut dyn FnMut(u64)) -> io::Result<()> {
        fs::create_dir_all(to)?;
        for e in fs::read_dir(from)? {
            let e = e?;
            let name = e.file_name();
            if skip.iter().any(|s| name.to_string_lossy().eq_ignore_ascii_case(s)) {
                continue;
            }
            let t = e.file_type()?;
            let dst = to.join(&name);
            if t.is_dir() {
                walk(&e.path(), &dst, &[], done, progress)?;
            } else if t.is_file() {
                let n = fs::copy(e.path(), &dst)?;
                *done = (done.0 + 1, done.1 + n);
                progress(done.1);
            }
        }
        Ok(())
    }
    let mut done = (0, 0);
    walk(from, to, skip, &mut done, progress)?;
    Ok(done)
}

/// Every file under `from` (less `skip`) is in `to` with the same size.
pub fn verify_copy(from: &Path, to: &Path, skip: &[&str]) -> io::Result<()> {
    for e in fs::read_dir(from)? {
        let e = e?;
        let name = e.file_name();
        if skip.iter().any(|s| name.to_string_lossy().eq_ignore_ascii_case(s)) {
            continue;
        }
        let t = e.file_type()?;
        let dst = to.join(&name);
        if t.is_dir() {
            verify_copy(&e.path(), &dst, &[])?;
        } else if t.is_file() {
            let (a, b) = (e.metadata()?.len(), fs::metadata(&dst).map(|m| m.len()).map_err(|_| io::Error::other(format!("{} was not copied", dst.display())))?);
            if a != b {
                return Err(io::Error::other(format!("{} is {b} bytes, not {a}", dst.display())));
            }
        }
    }
    Ok(())
}

/// Delete a folder, trying again for a few seconds while Windows lets go of files that were just closed.
pub fn remove_dir_retry(dir: &Path) -> io::Result<()> {
    let mut last = None;
    for _ in 0..40 {
        match fs::remove_dir_all(dir) {
            Ok(()) => return Ok(()),
            Err(e) if e.kind() == io::ErrorKind::NotFound => return Ok(()),
            Err(e) => last = Some(e),
        }
        std::thread::sleep(std::time::Duration::from_millis(250));
    }
    Err(last.unwrap_or_else(|| io::Error::other("could not delete")))
}

/// Delete a file, trying again for a few seconds (an exe that just exited stays locked briefly).
pub fn remove_file_retry(path: &Path) -> io::Result<()> {
    let mut last = None;
    for _ in 0..40 {
        match fs::remove_file(path) {
            Ok(()) => return Ok(()),
            Err(e) if e.kind() == io::ErrorKind::NotFound => return Ok(()),
            Err(e) => last = Some(e),
        }
        std::thread::sleep(std::time::Duration::from_millis(250));
    }
    Err(last.unwrap_or_else(|| io::Error::other("could not delete")))
}

/// Free bytes on the drive that holds `path` (or its nearest existing parent). `None` where unknown.
pub fn free_space(path: &Path) -> Option<u64> {
    let mut p = path;
    while !p.exists() {
        p = p.parent()?;
    }
    free_space_at(p)
}

#[cfg(windows)]
fn free_space_at(p: &Path) -> Option<u64> {
    // GetDiskFreeSpaceExW through the C runtime-free kernel32 import: declared here to keep jello-core free of extra crates
    use std::os::windows::ffi::OsStrExt;
    #[link(name = "kernel32")]
    unsafe extern "system" {
        fn GetDiskFreeSpaceExW(dir: *const u16, avail: *mut u64, total: *mut u64, free: *mut u64) -> i32;
    }
    let w: Vec<u16> = p.as_os_str().encode_wide().chain(Some(0)).collect();
    let mut avail = 0u64;
    // SAFETY: `w` is a NUL-terminated wide string that outlives the call; the out pointers are valid u64s or null.
    let ok = unsafe { GetDiskFreeSpaceExW(w.as_ptr(), &mut avail, std::ptr::null_mut(), std::ptr::null_mut()) };
    (ok != 0).then_some(avail)
}

/// Mac and Linux: what statvfs gives an unprivileged user (blocks free to non-root times the block size).
#[cfg(unix)]
#[allow(clippy::unnecessary_cast)] // the field types differ between Mac and Linux
fn free_space_at(p: &Path) -> Option<u64> {
    use std::os::unix::ffi::OsStrExt;
    let c = std::ffi::CString::new(p.as_os_str().as_bytes()).ok()?;
    // SAFETY: `c` is a NUL-terminated path that outlives the call; `st` is a zeroed struct the call fills.
    unsafe {
        let mut st: libc::statvfs = std::mem::zeroed();
        (libc::statvfs(c.as_ptr(), &mut st) == 0).then(|| st.f_bavail as u64 * st.f_frsize as u64)
    }
}

#[cfg(not(any(windows, unix)))]
fn free_space_at(_p: &Path) -> Option<u64> {
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    fn probe(t: &Path) -> Probe {
        Probe { env_home: None, exe_dir: Some(t.join("Downloads")), legacy: Some(t.join("Roaming/Jello")), default: Some(t.join("Local/Jello")) }
    }

    #[test]
    fn locate_order() {
        let t = tempfile::tempdir().unwrap();
        let t = t.path();
        fs::create_dir_all(t.join("Downloads")).unwrap();
        let p = probe(t);
        assert_eq!(p.locate(), Located::Fresh(t.join("Local/Jello")));
        // an old install
        fs::create_dir_all(t.join("Roaming/Jello")).unwrap();
        fs::write(t.join("Roaming/Jello/profiles.json"), "{}").unwrap();
        assert_eq!(p.locate(), Located::Legacy(t.join("Roaming/Jello")));
        // a Jello folder at the default place wins over the old one
        write_marker(&t.join("Local/Jello")).unwrap();
        assert_eq!(p.locate(), Located::Folder { root: t.join("Local/Jello"), exe_inside: false });
        // a pointer next to the exe wins over the default
        write_marker(&t.join("D/Jello")).unwrap();
        write_pointer(&t.join("Downloads"), &t.join("D/Jello")).unwrap();
        assert_eq!(p.locate(), Located::Folder { root: t.join("D/Jello"), exe_inside: false });
        // a pointer to a folder that was deleted by hand is ignored
        fs::remove_dir_all(t.join("D")).unwrap();
        assert_eq!(p.locate(), Located::Folder { root: t.join("Local/Jello"), exe_inside: false });
        // a pointer at the default place (a Mac's, whose launcher is in Applications)
        write_marker(&t.join("E/Jello")).unwrap();
        fs::remove_dir_all(t.join("Local/Jello")).unwrap();
        write_pointer(&t.join("Local/Jello"), &t.join("E/Jello")).unwrap();
        assert_eq!(p.locate(), Located::Folder { root: t.join("E/Jello"), exe_inside: false });
        // never a pointer over the folder's own marker
        write_pointer(&t.join("E/Jello"), &t.join("E/Jello")).unwrap();
        assert!(is_jello_folder(&t.join("E/Jello")));
        fs::remove_dir_all(t.join("Local/Jello")).unwrap();
        write_marker(&t.join("Local/Jello")).unwrap();
        assert_eq!(name_in_folder(Path::new("/home/n/Downloads/jello-launcher-6.0.0-linux-x86_64.AppImage")), APPIMAGE_NAME);
        assert_eq!(name_in_folder(Path::new("/home/n/Downloads/jello-launcher")), EXE_NAME);
        assert!(in_app_bundle(Path::new("/Applications/Jello.app")) && in_app_bundle(Path::new("/Applications/Jello.app/Contents/MacOS/jello-launcher")));
        assert_eq!(pointer_dir(Path::new("/home/n/Downloads/jello-launcher")), Some(PathBuf::from("/home/n/Downloads")));
        // the exe inside its folder
        let inside = Probe { exe_dir: Some(t.join("Local/Jello")), ..probe(t) };
        assert_eq!(inside.locate(), Located::Folder { root: t.join("Local/Jello"), exe_inside: true });
        // JELLO_HOME first
        let env = Probe { env_home: Some(t.join("dev").into()), ..probe(t) };
        assert_eq!(env.locate(), Located::Env(t.join("dev")));
        assert_eq!(Probe { env_home: Some(OsString::new()), ..probe(t) }.locate(), Located::Folder { root: t.join("Local/Jello"), exe_inside: false });
    }

    #[test]
    fn pointer_is_not_a_marker() {
        let t = tempfile::tempdir().unwrap();
        write_pointer(t.path(), Path::new("X:/Jello")).unwrap();
        assert!(!is_jello_folder(t.path()));
        assert_eq!(pointer_at(t.path()), Some(PathBuf::from("X:/Jello")));
        write_marker(t.path()).unwrap();
        assert!(is_jello_folder(t.path()));
        assert_eq!(pointer_at(t.path()), None);
    }

    #[test]
    fn targets() {
        let t = tempfile::tempdir().unwrap();
        let t = t.path();
        let pf = [t.join("Program Files")];
        // new folder: as picked
        assert_eq!(check_target(&t.join("Games/Jello"), None, &pf).unwrap().path, t.join("Games/Jello"));
        // empty folder: as picked
        fs::create_dir_all(t.join("Empty")).unwrap();
        assert_eq!(check_target(&t.join("Empty"), None, &pf).unwrap().path, t.join("Empty"));
        // a folder with things in it: a Jello folder inside
        fs::create_dir_all(t.join("Games")).unwrap();
        fs::write(t.join("Games/other.txt"), "x").unwrap();
        assert_eq!(check_target(&t.join("Games"), None, &pf).unwrap().path, t.join("Games").join(SUBFOLDER));
        // ... unless that is taken too
        fs::create_dir_all(t.join("Games/Jello")).unwrap();
        fs::write(t.join("Games/Jello/x.txt"), "x").unwrap();
        assert!(check_target(&t.join("Games"), None, &pf).is_err());
        assert!(check_target(&t.join("Program Files/Jello"), None, &pf).is_err());
        assert!(check_target(Path::new("relative"), None, &pf).is_err());
        assert!(check_target(Path::new("\\\\server\\share\\Jello"), None, &pf).is_err());
        // not inside the current folder, and not a folder that holds it
        let cur = t.join("Cur/Jello");
        assert!(check_target(&cur.join("sub"), Some(&cur), &pf).is_err());
        // a drive root gets a Jello folder inside
        if cfg!(windows) {
            assert_eq!(check_target(Path::new("Q:\\"), None, &pf).unwrap().path, PathBuf::from("Q:\\Jello"));
        }
        assert!(check_target(&t.join("OneDrive/Jello"), None, &pf).unwrap().warning.is_some());
    }

    #[test]
    fn copy_and_verify() {
        let t = tempfile::tempdir().unwrap();
        let a = t.path().join("a");
        fs::create_dir_all(a.join("game/x")).unwrap();
        fs::create_dir_all(a.join("profiles/p/saves")).unwrap();
        fs::write(a.join("game/x/big.bin"), vec![1u8; 5000]).unwrap();
        fs::write(a.join("profiles/p/saves/level.dat"), b"world").unwrap();
        fs::write(a.join("settings.json"), b"{}").unwrap();
        let mut seen = 0;
        let (n, b) = copy_tree(&a, &t.path().join("b"), &["game"], &mut |x| seen = x).unwrap();
        assert_eq!((n, b, seen), (2, 7, 7));
        assert!(!t.path().join("b/game").exists());
        verify_copy(&a, &t.path().join("b"), &["game"]).unwrap();
        assert!(verify_copy(&a, &t.path().join("b"), &[]).is_err());
        assert_eq!(tree_size(&a), (3, 5007));
        if cfg!(windows) {
            assert!(same_drive(Path::new("C:\\a"), Path::new("c:\\b")));
            assert!(!same_drive(Path::new("C:\\a"), Path::new("D:\\b")));
        }
        #[cfg(unix)]
        {
            assert!(same_drive(&t.path().join("a"), &t.path().join("not/made/yet")));
            assert!(!same_drive(t.path(), Path::new("/dev")), "/dev is a file system of its own");
            assert!(!same_drive(Path::new("relative"), t.path()));
        }
        assert!(free_space(&t.path().join("nope/deeper")).is_some_and(|b| b > 0));
    }
}
