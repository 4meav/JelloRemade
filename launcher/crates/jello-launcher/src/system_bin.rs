//! The system's own bin: the Recycle Bin on Windows, the Trash on macOS and Linux. Deleted world backups go there
//! (Settings › Storage › Old world backups), so they come back the way any deleted folder does and the system empties
//! them. Remove Jello's Jello.app goes to the same Trash through Finder (`relocate::trash_app`).

use std::fs;
use std::io::{self, Write};
use std::path::{Path, PathBuf};

/// Move `path`, a file or a folder, to the system's bin. Nothing is ever deleted for good without asking: a folder too
/// big for the Recycle Bin makes Windows ask first, and its No comes back as [`io::ErrorKind::Interrupted`] with the
/// folder where it was.
pub fn move_to_bin(path: &Path) -> io::Result<()> {
    let path = std::path::absolute(path)?;
    imp::move_to_bin(&path)
}

#[cfg(windows)]
mod imp {
    use std::io;
    use std::os::windows::ffi::OsStrExt;
    use std::path::Path;

    use windows::Win32::UI::Shell::{
        FO_DELETE, FOF_ALLOWUNDO, FOF_NOCONFIRMATION, FOF_NOERRORUI, FOF_SILENT, FOF_WANTNUKEWARNING, SHFILEOPSTRUCTW, SHFileOperationW,
    };
    use windows::core::PCWSTR;

    pub fn move_to_bin(path: &Path) -> io::Result<()> {
        // SHFileOperation takes a plain full path (no \\?\ prefix, backslashes) that ends in two NULs
        let wide: Vec<u16> = path.as_os_str().encode_wide().map(|c| if c == u16::from(b'/') { u16::from(b'\\') } else { c }).collect();
        let plain = match String::from_utf16_lossy(&wide[..wide.len().min(8)]) {
            s if s.starts_with(r"\\?\UNC\") => [&[u16::from(b'\\'); 2][..], &wide[8..]].concat(),
            s if s.starts_with(r"\\?\") => wide[4..].to_vec(),
            _ => wide,
        };
        let from: Vec<u16> = plain.into_iter().chain([0, 0]).collect();
        // ALLOWUNDO is the Recycle Bin. WANTNUKEWARNING: when something can't be recycled (too big, or a drive
        // without a bin) Windows asks before deleting it for good, which NOCONFIRMATION alone would do silently.
        let flags = FOF_ALLOWUNDO | FOF_NOCONFIRMATION | FOF_WANTNUKEWARNING | FOF_SILENT | FOF_NOERRORUI;
        let mut op = SHFILEOPSTRUCTW { wFunc: FO_DELETE, pFrom: PCWSTR(from.as_ptr()), fFlags: flags.0 as u16, ..Default::default() };
        // SAFETY: `op` and the double-NUL path it points to live across the call
        let code = unsafe { SHFileOperationW(&mut op) };
        if op.fAnyOperationsAborted.as_bool() {
            return Err(io::ErrorKind::Interrupted.into());
        }
        if code != 0 {
            // its own DE_* codes (0x71-0x88, 0x402, 0x10000 and up) are not Windows error numbers
            let own = (0x71..=0x88).contains(&code) || code == 0x402 || code >= 0x10000;
            return Err(if own { io::Error::other(format!("{code:#x}")) } else { io::Error::from_raw_os_error(code) });
        }
        if path.exists() {
            return Err(io::ErrorKind::Interrupted.into());
        }
        Ok(())
    }
}

#[cfg(target_os = "macos")]
mod imp {
    use std::io;
    use std::path::Path;
    use std::process::Command;

    /// NSFileManager's trashItemAtURL through osascript's JavaScript. It isn't Finder, so macOS asks no permission to
    /// control another app, and the path comes in as an argument, never as part of the script.
    const SCRIPT: &str = "function run(argv) { ObjC.import('Foundation'); const e = $(); \
        if (!$.NSFileManager.defaultManager.trashItemAtURLResultingItemURLError($.NSURL.fileURLWithPath(argv[0]), null, e)) { \
        let m = 'not moved'; try { m = ObjC.unwrap(e.localizedDescription); } catch (_) {} throw new Error(m); } }";

    pub fn move_to_bin(path: &Path) -> io::Result<()> {
        let out = Command::new("/usr/bin/osascript").args(["-l", "JavaScript", "-e", SCRIPT]).arg(path).output()?;
        if out.status.success() {
            Ok(())
        } else {
            Err(io::Error::other(String::from_utf8_lossy(&out.stderr).trim().to_string()))
        }
    }
}

#[cfg(all(unix, not(target_os = "macos")))]
mod imp {
    use std::io;
    use std::path::Path;
    use std::process::{Command, Stdio};

    pub fn move_to_bin(path: &Path) -> io::Result<()> {
        // the desktop's own way first: gio knows each drive's trash folder
        let gio = Command::new("gio").arg("trash").arg("--").arg(path).stdin(Stdio::null()).stdout(Stdio::null()).stderr(Stdio::null()).status();
        if gio.is_ok_and(|s| s.success()) && !path.exists() {
            return Ok(());
        }
        // without gio: the home Trash of the freedesktop.org spec, which every Linux file manager shows
        let trash = dirs::data_dir().ok_or_else(|| io::Error::other("no home folder"))?.join("Trash");
        super::freedesktop_trash(path, &trash, &crate::timefmt::iso_local(crate::timefmt::now_ms())).map(|_| ())
    }
}

/// The freedesktop.org Trash spec's way into `trash` (a `Trash` folder): `info/<name>.trashinfo` is made first, which
/// reserves the name, then the item is renamed into `files/<name>`. A rename that fails (the item is on another drive)
/// takes the info file back and leaves the item where it was. Returns where it went.
#[cfg_attr(not(all(unix, not(target_os = "macos"))), allow(dead_code))]
fn freedesktop_trash(item: &Path, trash: &Path, deleted: &str) -> io::Result<PathBuf> {
    let (files, info) = (trash.join("files"), trash.join("info"));
    private_dir(&files)?;
    private_dir(&info)?;
    let base = item.file_name().ok_or_else(|| io::Error::other("nothing to move"))?.to_string_lossy().into_owned();
    for n in 1..1000 {
        let name = if n == 1 { base.clone() } else { format!("{base}.{n}") };
        let note = info.join(format!("{name}.trashinfo"));
        let to = files.join(&name);
        let mut f = match fs::OpenOptions::new().write(true).create_new(true).open(&note) {
            Ok(f) => f,
            Err(e) if e.kind() == io::ErrorKind::AlreadyExists => continue,
            Err(e) => return Err(e),
        };
        let moved = if to.exists() {
            Err(io::ErrorKind::AlreadyExists.into())
        } else {
            f.write_all(trash_info(item, deleted).as_bytes()).and_then(|()| f.sync_all()).and_then(|()| fs::rename(item, &to))
        };
        drop(f);
        match moved {
            Ok(()) => return Ok(to),
            Err(e) => {
                let _ = fs::remove_file(&note);
                if e.kind() != io::ErrorKind::AlreadyExists {
                    return Err(e);
                }
            }
        }
    }
    Err(io::Error::other("the Trash has too many items of this name"))
}

/// A `.trashinfo` file: the item's full path, URL-escaped, and when it was deleted (local time, no zone).
fn trash_info(item: &Path, deleted: &str) -> String {
    let mut path = String::new();
    for &b in path_bytes(item).iter() {
        if b.is_ascii_alphanumeric() || b"-._~/".contains(&b) {
            path.push(char::from(b));
        } else {
            path.push_str(&format!("%{b:02X}"));
        }
    }
    format!("[Trash Info]\nPath={path}\nDeletionDate={deleted}\n")
}

#[cfg(unix)]
fn path_bytes(p: &Path) -> Vec<u8> {
    use std::os::unix::ffi::OsStrExt;
    p.as_os_str().as_bytes().to_vec()
}

#[cfg(not(unix))]
fn path_bytes(p: &Path) -> Vec<u8> {
    p.to_string_lossy().into_owned().into_bytes()
}

/// The spec's trash folders are the user's alone (0700).
fn private_dir(dir: &Path) -> io::Result<()> {
    let mut b = fs::DirBuilder::new();
    b.recursive(true);
    #[cfg(unix)]
    std::os::unix::fs::DirBuilderExt::mode(&mut b, 0o700);
    b.create(dir)
}

#[cfg(test)]
mod tests {
    use super::*;

    /// This PC's real bin, run by hand (`cargo test -p jello-launcher -- --ignored a_folder_goes`): it leaves one small
    /// `jello-bin-check-*` folder there.
    #[test]
    #[ignore]
    fn a_folder_goes_to_this_pcs_bin() {
        let dir = std::env::temp_dir().join(format!("jello-bin-check-{}", std::process::id()));
        fs::create_dir_all(dir.join("Pinegrove")).unwrap();
        fs::write(dir.join("Pinegrove/level.dat"), "blocks").unwrap();
        move_to_bin(&dir).unwrap();
        assert!(!dir.exists());
    }

    #[test]
    fn a_trash_info_escapes_the_path() {
        let info = trash_info(Path::new("/home/nova/.local/share/Jello/profiles/my world/backups/saves-26.3-2026-12-17"), "2026-12-18T09:12:05");
        assert_eq!(info, "[Trash Info]\nPath=/home/nova/.local/share/Jello/profiles/my%20world/backups/saves-26.3-2026-12-17\nDeletionDate=2026-12-18T09:12:05\n");
        assert!(trash_info(Path::new("/tmp/Café"), "x").contains("Path=/tmp/Caf%C3%A9\n"));
    }

    #[test]
    fn the_freedesktop_trash_keeps_both_of_two_same_names() {
        let root = std::env::temp_dir().join(format!("jello-bin-test-{}", std::process::id()));
        let _ = fs::remove_dir_all(&root);
        let (trash, item) = (root.join("Trash"), root.join("backups").join("saves-26.3-2026-12-17"));
        let mut went = Vec::new();
        for world in ["Pinegrove", "Skyblock"] {
            fs::create_dir_all(item.join(world)).unwrap();
            fs::write(item.join(world).join("level.dat"), world).unwrap();
            went.push(freedesktop_trash(&item, &trash, "2026-12-18T09:12:05").unwrap());
            assert!(!item.exists());
        }
        assert_eq!(went, [trash.join("files/saves-26.3-2026-12-17"), trash.join("files/saves-26.3-2026-12-17.2")]);
        assert_eq!(fs::read(went[1].join("Skyblock/level.dat")).unwrap(), b"Skyblock");
        let note = fs::read_to_string(trash.join("info/saves-26.3-2026-12-17.2.trashinfo")).unwrap();
        assert!(note.starts_with("[Trash Info]\nPath=") && note.ends_with("saves-26.3-2026-12-17\nDeletionDate=2026-12-18T09:12:05\n"));
        // a failed move leaves the item and no info file behind
        assert!(freedesktop_trash(&root.join("backups/missing"), &trash, "x").is_err());
        assert!(!trash.join("info/missing.trashinfo").exists());
        let _ = fs::remove_dir_all(&root);
    }
}
