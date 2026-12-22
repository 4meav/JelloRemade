//! Replacing the launcher itself. A running exe can't be overwritten on Windows, so:
//!
//! 1. The launcher copies **itself** (the old, known-good build) to `updates/jello-update-helper.exe`, starts it
//!    with `--apply-update <pid> <new> <target> <updates dir> <version>`, and closes.
//! 2. The helper waits for that process to end, renames the target to `<target>.old`, puts the new one in
//!    place and starts it with `JELLO_UPDATE_TRIAL=<updates>/started-ok`.
//! 3. The new launcher writes its pid to that file once its first frame is drawn (`report_started`).
//! 4. If that has not happened within [`TRIAL_SECS`], the helper ends the new process, puts `.old` back, writes
//!    `rolled-back.json` (the old launcher shows "Rolled back" and skips that version) and starts the old one.
//!
//! When the user quits with an update ready, the same happens with `--no-start`: the new exe is only run with
//! `--update-probe`, which reports and exits, so a build that can't run at all is still rolled back. The `.old`
//! file is removed by the next good start.
//!
//! What is swapped ([`crate::selfbuild`]): `Jello.exe` on Windows; on a Mac the whole `Jello.app`, unzipped from the
//! update with `ditto` and checked with `codesign` and its bundle id first ([`prepare`]), its old copy kept next to
//! it as `Jello.app.old` (the same disk, so the rename can't fail for being on another volume); on Linux the
//! AppImage file (`$APPIMAGE`, not the copy mounted while it runs) or the program from the `.tar.gz`, mode 755.
use std::path::{Path, PathBuf};
use std::process::Command;
use std::time::{Duration, Instant};

use crate::selfbuild::{self, Install, Kind};
use jello_core::t;

/// Set by the helper for the new launcher: where to report a good start.
pub const TRIAL_ENV: &str = "JELLO_UPDATE_TRIAL";
/// Development: a launcher on trial never reports, to exercise the rollback.
const FAIL_START_ENV: &str = "JELLO_UPDATE_FAIL_START";
/// How long the new launcher has to report a good start.
pub const TRIAL_SECS: u64 = 15;

fn helper_path(updates: &Path) -> PathBuf {
    updates.join(if cfg!(windows) { "jello-update-helper.exe" } else { "jello-update-helper" })
}

pub fn old_path(exe: &Path) -> PathBuf {
    let mut n = exe.file_name().unwrap_or_default().to_os_string();
    n.push(".old");
    exe.with_file_name(n)
}

/// Remove a file or a folder (a Mac bundle). Nothing there is fine.
fn remove_any(p: &Path) -> std::io::Result<()> {
    match std::fs::symlink_metadata(p) {
        Ok(m) if m.is_dir() => std::fs::remove_dir_all(p),
        Ok(_) => std::fs::remove_file(p),
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(()),
        Err(e) => Err(e),
    }
}

/// The program to start for an install: inside a Mac bundle, `Contents/MacOS/jello-launcher`.
pub fn program(target: &Path) -> PathBuf {
    if target.extension().is_some_and(|e| e == "app") && target.is_dir() {
        target.join("Contents").join("MacOS").join(selfbuild::UNIX_EXE)
    } else {
        target.to_path_buf()
    }
}

/// A folder copied file by file (links kept as links), for a bundle that can't be renamed into place.
fn copy_dir(from: &Path, to: &Path) -> std::io::Result<()> {
    std::fs::create_dir(to)?;
    for e in std::fs::read_dir(from)? {
        let e = e?;
        let (src, dst, t) = (e.path(), to.join(e.file_name()), e.file_type()?);
        if t.is_dir() {
            copy_dir(&src, &dst)?;
        } else if t.is_symlink() {
            #[cfg(unix)]
            std::os::unix::fs::symlink(std::fs::read_link(&src)?, &dst)?;
            #[cfg(not(unix))]
            std::fs::copy(&src, &dst)?;
        } else {
            std::fs::copy(&src, &dst)?;
        }
    }
    Ok(())
}

/// Mode 755, so the new program can run.
fn make_runnable(p: &Path) -> Result<(), String> {
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        std::fs::set_permissions(p, std::fs::Permissions::from_mode(0o755)).map_err(|e| t!("selfupdate.error.runnable", error = e.to_string()))?;
    }
    let _ = p;
    Ok(())
}

/// Run a tool (`ditto`, `tar`, `codesign`); its first error line on failure.
/// What a helper program run by [`run`] does, for its message.
#[derive(Clone, Copy)]
enum Step {
    CheckSignature,
    Unpack,
}

fn run(c: &mut Command, what: Step) -> Result<(), String> {
    no_window(c);
    let failed = |error: String| match what {
        Step::CheckSignature => t!("selfupdate.error.signature_check", error = error),
        Step::Unpack => t!("selfupdate.error.unpack", error = error),
    };
    let out = c.output().map_err(|e| failed(e.to_string()))?;
    if out.status.success() {
        return Ok(());
    }
    let err = String::from_utf8_lossy(&out.stderr);
    Err(failed(err.lines().next().unwrap_or(t!("selfupdate.error.no_reason")).trim().to_string()))
}

/// The first path under `dir`, at most `depth` folders down, that `want` likes. Never looks inside a bundle.
fn find(dir: &Path, depth: u32, want: &dyn Fn(&Path) -> bool) -> Option<PathBuf> {
    let mut list: Vec<PathBuf> = std::fs::read_dir(dir).ok()?.filter_map(|e| e.ok().map(|e| e.path())).collect();
    list.sort();
    if let Some(p) = list.iter().find(|p| want(p)) {
        return Some(p.clone());
    }
    if depth == 0 {
        return None;
    }
    list.iter().filter(|p| p.is_dir() && p.extension().is_none_or(|e| e != "app")).find_map(|p| find(p, depth - 1, want))
}

/// A Mac update's `Jello.app`: Jello's bundle id, its program, and (on a Mac) a good signature. Files Jello downloads
/// itself get no download mark, so Gatekeeper never looks at an update: this is the check.
fn check_app(app: &Path) -> Result<(), String> {
    let plist = std::fs::read_to_string(app.join("Contents").join("Info.plist")).map_err(|_| t!("selfupdate.error.no_plist").to_string())?;
    if selfbuild::plist_bundle_id(&plist).as_deref() != Some(selfbuild::BUNDLE_ID) {
        return Err(t!("selfupdate.error.bundle_id").into());
    }
    if !program(app).is_file() {
        return Err(t!("selfupdate.error.no_program").into());
    }
    if cfg!(target_os = "macos") {
        run(Command::new("codesign").args(["--verify", "--deep", "--strict"]).arg(app), Step::CheckSignature)
            .map_err(|e| t!("selfupdate.error.signature", error = e))?;
    }
    Ok(())
}

/// Marks an unpacked update as checked, with the path of what goes in place.
const READY: &str = "ready";

/// What the downloaded `file` puts in place: the file itself (an exe, an AppImage), or what it unpacks to next to
/// it (`unpacked/`): a Mac zip's checked `Jello.app`, a `.tar.gz`'s program. Done once; later calls give the same
/// answer. Runs on a worker thread when the user presses Restart, so a bad update fails before anything changes.
pub fn prepare(file: &Path) -> Result<PathBuf, String> {
    prepare_for(&selfbuild::this().install, file)
}

pub(crate) fn prepare_for(install: &Install, file: &Path) -> Result<PathBuf, String> {
    let kind = install.kind().ok_or_else(|| t!("selfbuild.blocked.flatpak").to_string())?;
    if matches!(kind, Kind::Exe | Kind::AppImage) {
        make_runnable(file)?;
        return Ok(file.to_path_buf());
    }
    let dir = file.with_file_name("unpacked");
    let stamp = dir.join(READY);
    if let Ok(rel) = std::fs::read_to_string(&stamp) {
        let p = dir.join(rel.trim());
        if p.exists() {
            return Ok(for_install(install, p));
        }
    }
    let _ = remove_any(&dir);
    std::fs::create_dir_all(&dir).map_err(|e| t!("selfupdate.error.unpack", error = e.to_string()))?;
    let found = if kind == Kind::Tar {
        run(Command::new("tar").arg("-xzf").arg(file).arg("-C").arg(&dir), Step::Unpack)?;
        let p = find(&dir, 2, &|p| p.is_file() && p.file_name().is_some_and(|n| n == selfbuild::UNIX_EXE))
            .ok_or_else(|| t!("selfupdate.error.no_unix_program").to_string())?;
        make_runnable(&p)?;
        p
    } else {
        run(Command::new("ditto").arg("-x").arg("-k").arg(file).arg(&dir), Step::Unpack)?;
        let app = find(&dir, 1, &|p| p.is_dir() && p.extension().is_some_and(|e| e == "app")).ok_or_else(|| t!("selfupdate.error.no_app").to_string())?;
        check_app(&app)?;
        app
    };
    let rel = found.strip_prefix(&dir).unwrap_or(&found).to_string_lossy().into_owned();
    std::fs::write(&stamp, rel).map_err(|e| t!("selfupdate.error.unpack", error = e.to_string()))?;
    Ok(for_install(install, found))
}

/// The unpacked file this install swaps in: a development build outside a bundle swaps only the app's program.
fn for_install(install: &Install, unpacked: PathBuf) -> PathBuf {
    if matches!(install, Install::MacBinary(_)) && unpacked.extension().is_some_and(|e| e == "app") {
        program(&unpacked)
    } else {
        unpacked
    }
}

fn log(updates: &Path, msg: &str) {
    use std::io::Write;
    let _ = std::fs::create_dir_all(updates);
    if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open(updates.join("update.log")) {
        let _ = writeln!(f, "{} {msg}", crate::timefmt::now_ms());
    }
}

#[cfg(windows)]
pub(crate) fn no_window(c: &mut Command) {
    use std::os::windows::process::CommandExt;
    const CREATE_NO_WINDOW: u32 = 0x0800_0000;
    c.creation_flags(CREATE_NO_WINDOW);
}
#[cfg(not(windows))]
pub(crate) fn no_window(_c: &mut Command) {}

/// Step 1: start the helper for the downloaded `file`. The caller closes the window right after (or is closing
/// already).
pub fn start(updates: &Path, file: &Path, version: &str, relaunch: bool) -> std::io::Result<()> {
    let target = selfbuild::this().install.target().ok_or_else(|| std::io::Error::other("Flathub updates this copy"))?;
    let new = prepare(file).map_err(std::io::Error::other)?;
    // the program itself, also inside a bundle or a mounted AppImage: it runs on its own
    let me = std::env::current_exe()?;
    let helper = helper_path(updates);
    let _ = std::fs::remove_file(&helper);
    std::fs::copy(&me, &helper)?;
    let mut c = Command::new(&helper);
    c.arg("--apply-update").arg(std::process::id().to_string()).arg(&new).arg(target).arg(updates).arg(version);
    if !relaunch {
        c.arg("--no-start");
    }
    c.env_remove(TRIAL_ENV);
    no_window(&mut c);
    c.spawn()?;
    log(updates, &format!("launcher {}: helper started for Jello {version} (relaunch: {relaunch})", crate::updater::VERSION));
    Ok(())
}

/// Wait for a process to end. False if it is still running after `max`.
pub(crate) fn wait_for_exit(pid: u32, max: Duration) -> bool {
    #[cfg(windows)]
    {
        use windows_sys::Win32::Foundation::{CloseHandle, WAIT_OBJECT_0};
        use windows_sys::Win32::System::Threading::{OpenProcess, PROCESS_SYNCHRONIZE, WaitForSingleObject};
        // SAFETY: plain Win32 calls on a handle we own and close.
        unsafe {
            let h = OpenProcess(PROCESS_SYNCHRONIZE, 0, pid);
            if h.is_null() {
                return true; // gone already
            }
            let r = WaitForSingleObject(h, max.as_millis().min(u32::MAX as u128) as u32);
            CloseHandle(h);
            r == WAIT_OBJECT_0
        }
    }
    #[cfg(not(windows))]
    {
        let t0 = Instant::now();
        while t0.elapsed() < max {
            let alive = Command::new("kill").args(["-0", &pid.to_string()]).status().is_ok_and(|s| s.success());
            if !alive {
                return true;
            }
            std::thread::sleep(Duration::from_millis(200));
        }
        false
    }
}

/// Rename with a few retries: a virus scanner may hold a fresh exe for a moment.
fn retry<T>(mut f: impl FnMut() -> std::io::Result<T>) -> std::io::Result<T> {
    let mut last = None;
    for _ in 0..40 {
        match f() {
            Ok(v) => return Ok(v),
            Err(e) => last = Some(e),
        }
        std::thread::sleep(Duration::from_millis(250));
    }
    Err(last.unwrap_or_else(|| std::io::Error::other("retry")))
}

/// Steps 2 and 4: run as `--apply-update`. Returns the process exit code.
pub fn run_helper(args: &[String]) -> i32 {
    let [pid, new, target, updates, version, rest @ ..] = args else { return 64 };
    let (new, target, updates) = (PathBuf::from(new), PathBuf::from(target), PathBuf::from(updates));
    let relaunch = !rest.iter().any(|a| a == "--no-start");
    let log = |m: &str| log(&updates, m);
    let pid: u32 = pid.parse().unwrap_or(0);
    if !wait_for_exit(pid, Duration::from_secs(60)) {
        log("helper: the old launcher did not close; nothing was changed");
        return 1;
    }
    let old = old_path(&target);
    let _ = remove_any(&old);
    if let Err(e) = retry(|| std::fs::rename(&target, &old)) {
        log(&format!("helper: could not move the old launcher aside ({e}); nothing was changed"));
        if relaunch {
            let _ = Command::new(program(&target)).spawn();
        }
        return 1;
    }
    if let Err(e) = put_in_place(&new, &target) {
        log(&format!("helper: could not put Jello {version} in place ({e})"));
        return roll_back(&target, &old, &updates, version, relaunch, None);
    }
    log(&format!("helper: Jello {version} put in place, starting it on trial"));
    let marker = updates.join("started-ok");
    let _ = std::fs::remove_file(&marker);
    let mut c = Command::new(program(&target));
    c.env(TRIAL_ENV, &marker);
    if !relaunch {
        c.arg("--update-probe");
    }
    let mut child = match c.spawn() {
        Ok(ch) => ch,
        Err(e) => {
            log(&format!("helper: Jello {version} could not be started ({e})"));
            return roll_back(&target, &old, &updates, version, relaunch, None);
        }
    };
    let want = child.id().to_string();
    let t0 = Instant::now();
    loop {
        if std::fs::read_to_string(&marker).is_ok_and(|s| s.trim() == want) {
            log(&format!("helper: Jello {version} reported a good start"));
            let _ = std::fs::remove_file(&marker);
            return 0;
        }
        if let Ok(Some(st)) = child.try_wait() {
            // a probe exits once it has reported; give the file system a moment
            if std::fs::read_to_string(&marker).is_ok_and(|s| s.trim() == want) {
                continue;
            }
            log(&format!("helper: Jello {version} closed without a good start ({st})"));
            return roll_back(&target, &old, &updates, version, relaunch, Some(child));
        }
        if t0.elapsed() > Duration::from_secs(TRIAL_SECS) {
            log(&format!("helper: Jello {version} did not report a good start in {TRIAL_SECS} s"));
            return roll_back(&target, &old, &updates, version, relaunch, Some(child));
        }
        std::thread::sleep(Duration::from_millis(100));
    }
}

/// The new file is copied (the download stays until the next good start tidies `updates/`); a new bundle is moved,
/// or copied when it is on another disk.
fn put_in_place(new: &Path, target: &Path) -> std::io::Result<()> {
    if new.is_dir() {
        return std::fs::rename(new, target).or_else(|_| {
            let _ = remove_any(target);
            copy_dir(new, target)
        });
    }
    retry(|| std::fs::copy(new, target))?;
    make_runnable(target).map_err(std::io::Error::other)
}

fn roll_back(target: &Path, old: &Path, updates: &Path, version: &str, relaunch: bool, child: Option<std::process::Child>) -> i32 {
    if let Some(mut ch) = child {
        let _ = ch.kill();
        let _ = ch.wait();
    }
    let _ = retry(|| remove_any(target));
    if let Err(e) = retry(|| std::fs::rename(old, target)) {
        log(updates, &format!("helper: could not put the old launcher back ({e}); it is at {}", old.display()));
        return 3;
    }
    let note = serde_json::json!({ "version": version, "at": crate::timefmt::now_ms() }).to_string();
    let _ = std::fs::write(updates.join("rolled-back.json"), note);
    let _ = std::fs::remove_file(updates.join("started-ok"));
    log(updates, &format!("helper: rolled back to the old launcher; Jello {version} will not be offered again until asked"));
    if relaunch {
        let mut c = Command::new(program(target));
        c.env_remove(TRIAL_ENV);
        let _ = c.spawn();
    }
    2
}

/// Step 3: a launcher on trial says it started well. True when it was on trial.
pub fn report_started() -> bool {
    let Some(marker) = std::env::var_os(TRIAL_ENV).map(PathBuf::from) else { return false };
    if std::env::var_os(FAIL_START_ENV).is_some() {
        eprintln!("update: {FAIL_START_ENV} is set, so this start is not reported (the helper will roll back)");
        return true;
    }
    let tmp = marker.with_extension("tmp");
    let _ = std::fs::write(&tmp, std::process::id().to_string()).and_then(|_| std::fs::rename(&tmp, &marker));
    // the helper is finished with the old one once it has read the marker
    if let Some(target) = selfbuild::this().install.target().map(Path::to_path_buf) {
        std::thread::spawn(move || {
            std::thread::sleep(Duration::from_secs(TRIAL_SECS + 5));
            let _ = remove_any(&old_path(&target));
        });
    }
    true
}

/// A normal start: tidy up after an earlier update (the old exe or bundle, the helper copy).
pub fn tidy(updates: &Path) {
    if std::env::var_os(TRIAL_ENV).is_some() {
        return;
    }
    if let Some(target) = selfbuild::this().install.target() {
        let _ = remove_any(&old_path(target));
    }
    let _ = std::fs::remove_file(helper_path(updates));
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tmp(name: &str) -> PathBuf {
        let d = std::env::temp_dir().join(format!("jello-selfupdate-{name}-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&d);
        std::fs::create_dir_all(&d).unwrap();
        d
    }

    /// A small `Jello.app` with `id` as its bundle id.
    fn fake_app(at: &Path, id: &str) -> PathBuf {
        let app = at.join("Jello.app");
        let macos = app.join("Contents").join("MacOS");
        std::fs::create_dir_all(&macos).unwrap();
        let tpl = include_str!("../../../release/mac/Info.plist");
        std::fs::write(app.join("Contents").join("Info.plist"), tpl.replace(selfbuild::BUNDLE_ID, id)).unwrap();
        // a real program on a Mac, so it can be signed; any bytes elsewhere
        if cfg!(target_os = "macos") {
            std::fs::copy("/usr/bin/true", macos.join(selfbuild::UNIX_EXE)).unwrap();
            let ok = Command::new("codesign").args(["--force", "--deep", "-s", "-"]).arg(&app).status().unwrap();
            assert!(ok.success());
        } else {
            std::fs::write(macos.join(selfbuild::UNIX_EXE), b"program").unwrap();
        }
        app
    }

    #[test]
    fn a_bundle_is_swapped_and_put_back() {
        let d = tmp("swap");
        let target = fake_app(&d.join("Applications"), selfbuild::BUNDLE_ID);
        let new = fake_app(&d.join("updates"), selfbuild::BUNDLE_ID);
        std::fs::write(program(&new), b"new program").unwrap();
        assert_eq!(program(&target), target.join("Contents/MacOS/jello-launcher"));
        assert_eq!(program(&d.join("Jello.AppImage")), d.join("Jello.AppImage"));

        let old = old_path(&target);
        assert_eq!(old.file_name().unwrap(), "Jello.app.old");
        std::fs::rename(&target, &old).unwrap();
        put_in_place(&new, &target).unwrap();
        assert_eq!(std::fs::read(program(&target)).unwrap(), b"new program");
        assert!(!new.exists(), "a bundle is moved, not copied");
        // a failed trial puts the old one back
        assert_eq!(roll_back(&target, &old, &d.join("updates"), "6.0.0-beta.5", false, None), 2);
        assert_ne!(std::fs::read(program(&target)).unwrap(), b"new program");
        assert!(!old.exists());
        assert!(d.join("updates/rolled-back.json").is_file());

        // a bundle on another disk is copied
        let src = fake_app(&d.join("elsewhere"), selfbuild::BUNDLE_ID);
        let to = d.join("copy").join("Jello.app");
        std::fs::create_dir_all(to.parent().unwrap()).unwrap();
        copy_dir(&src, &to).unwrap();
        assert_eq!(std::fs::read(program(&to)).unwrap(), std::fs::read(program(&src)).unwrap());
        remove_any(&to).unwrap();
        remove_any(&to).unwrap();
        assert!(!to.exists());
        let _ = std::fs::remove_dir_all(&d);
    }

    #[test]
    fn an_update_must_be_jello() {
        let d = tmp("check");
        let good = fake_app(&d.join("a"), selfbuild::BUNDLE_ID);
        assert_eq!(check_app(&good), Ok(()));
        let other = fake_app(&d.join("b"), "com.example.other");
        assert!(check_app(&other).unwrap_err().contains("bundle id"));
        std::fs::remove_file(program(&good)).unwrap();
        assert!(check_app(&good).is_err());
        // the program is found below the top folder, never inside a bundle
        std::fs::create_dir_all(d.join("t/jello-launcher-6.0.0-linux-x86_64")).unwrap();
        std::fs::write(d.join("t/jello-launcher-6.0.0-linux-x86_64/jello-launcher"), b"x").unwrap();
        let want = |p: &Path| p.is_file() && p.file_name().is_some_and(|n| n == selfbuild::UNIX_EXE);
        assert_eq!(find(&d.join("t"), 2, &want), Some(d.join("t/jello-launcher-6.0.0-linux-x86_64/jello-launcher")));
        assert_eq!(find(&d.join("b"), 4, &want), None);
        // an exe or an AppImage is put in place as it is; Flathub updates a Flatpak
        let f = d.join("jello-launcher-6.0.0-windows-x64.exe");
        std::fs::write(&f, b"exe").unwrap();
        assert_eq!(prepare_for(&Install::Exe(d.join("Jello.exe")), &f), Ok(f.clone()));
        assert!(prepare_for(&Install::Flatpak, &f).is_err());
        let _ = std::fs::remove_dir_all(&d);
    }

    /// The real tools: `tar` on Linux, `ditto` and `codesign` on a Mac (CI runs these).
    #[cfg(unix)]
    #[test]
    fn a_download_unpacks_once() {
        let d = tmp("unpack");
        let ver = d.join("updates/6.0.0-beta.5");
        std::fs::create_dir_all(&ver).unwrap();
        if cfg!(target_os = "macos") {
            let src = fake_app(&d.join("build"), selfbuild::BUNDLE_ID);
            let zip = ver.join("jello-launcher-6.0.0-beta.5-macos-universal.zip");
            run(Command::new("ditto").args(["-c", "-k", "--keepParent"]).arg(&src).arg(&zip), Step::Unpack).unwrap();
            let install = Install::MacApp(d.join("Applications/Jello.app"));
            let app = prepare_for(&install, &zip).unwrap();
            assert_eq!(app, ver.join("unpacked/Jello.app"));
            assert_eq!(prepare_for(&install, &zip).unwrap(), app);
            assert_eq!(prepare_for(&Install::MacBinary(d.join("jello-launcher")), &zip).unwrap(), program(&app));
        } else {
            let top = d.join("build/jello-launcher-6.0.0-beta.5-linux-x86_64");
            std::fs::create_dir_all(&top).unwrap();
            std::fs::write(top.join("jello-launcher"), b"#!/bin/sh\n").unwrap();
            std::fs::write(top.join("jello.desktop"), b"[Desktop Entry]\n").unwrap();
            let tgz = ver.join("jello-launcher-6.0.0-beta.5-linux-x86_64.tar.gz");
            run(Command::new("tar").arg("-czf").arg(&tgz).arg("-C").arg(d.join("build")).arg("jello-launcher-6.0.0-beta.5-linux-x86_64"), Step::Unpack).unwrap();
            let install = Install::Binary(d.join("jello-launcher"));
            let p = prepare_for(&install, &tgz).unwrap();
            assert_eq!(p, ver.join("unpacked/jello-launcher-6.0.0-beta.5-linux-x86_64/jello-launcher"));
            use std::os::unix::fs::PermissionsExt;
            assert_eq!(std::fs::metadata(&p).unwrap().permissions().mode() & 0o777, 0o755);
            assert_eq!(prepare_for(&install, &tgz).unwrap(), p);
        }
        let _ = std::fs::remove_dir_all(&d);
    }
}
