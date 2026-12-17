//! Replacing the launcher's own exe. A running exe can't be overwritten on Windows, so:
//!
//! 1. The launcher copies **itself** (the old, known-good build) to `updates/jello-update-helper.exe`, starts it
//!    with `--apply-update <pid> <new exe> <target> <updates dir> <version>`, and closes.
//! 2. The helper waits for that process to end, renames the target to `<target>.old`, copies the new exe into
//!    place and starts it with `JELLO_UPDATE_TRIAL=<updates>/started-ok`.
//! 3. The new launcher writes its pid to that file once its first frame is drawn (`report_started`).
//! 4. If that has not happened within [`TRIAL_SECS`], the helper ends the new process, puts `.old` back, writes
//!    `rolled-back.json` (the old launcher shows "Rolled back" and skips that version) and starts the old one.
//!
//! When the user quits with an update ready, the same happens with `--no-start`: the new exe is only run with
//! `--update-probe`, which reports and exits, so a build that can't run at all is still rolled back. The `.old`
//! file is removed by the next good start. Not built: swapping a macOS `.app` bundle (only the binary inside).
use std::path::{Path, PathBuf};
use std::process::Command;
use std::time::{Duration, Instant};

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

/// Step 1: start the helper. The caller closes the window right after (or is closing already).
pub fn start(updates: &Path, new_exe: &Path, version: &str, relaunch: bool) -> std::io::Result<()> {
    let me = std::env::current_exe()?;
    let helper = helper_path(updates);
    let _ = std::fs::remove_file(&helper);
    std::fs::copy(&me, &helper)?;
    let mut c = Command::new(&helper);
    c.arg("--apply-update").arg(std::process::id().to_string()).arg(new_exe).arg(&me).arg(updates).arg(version);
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
    let [pid, new_exe, target, updates, version, rest @ ..] = args else { return 64 };
    let (new_exe, target, updates) = (PathBuf::from(new_exe), PathBuf::from(target), PathBuf::from(updates));
    let relaunch = !rest.iter().any(|a| a == "--no-start");
    let log = |m: &str| log(&updates, m);
    let pid: u32 = pid.parse().unwrap_or(0);
    if !wait_for_exit(pid, Duration::from_secs(60)) {
        log("helper: the old launcher did not close; nothing was changed");
        return 1;
    }
    let old = old_path(&target);
    let _ = std::fs::remove_file(&old);
    if let Err(e) = retry(|| std::fs::rename(&target, &old)) {
        log(&format!("helper: could not move the old launcher aside ({e}); nothing was changed"));
        if relaunch {
            let _ = Command::new(&target).spawn();
        }
        return 1;
    }
    if let Err(e) = retry(|| std::fs::copy(&new_exe, &target)) {
        log(&format!("helper: could not copy Jello {version} into place ({e})"));
        return roll_back(&target, &old, &updates, version, relaunch, None);
    }
    log(&format!("helper: Jello {version} copied into place, starting it on trial"));
    let marker = updates.join("started-ok");
    let _ = std::fs::remove_file(&marker);
    let mut c = Command::new(&target);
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

fn roll_back(target: &Path, old: &Path, updates: &Path, version: &str, relaunch: bool, child: Option<std::process::Child>) -> i32 {
    if let Some(mut ch) = child {
        let _ = ch.kill();
        let _ = ch.wait();
    }
    let _ = retry(|| match std::fs::remove_file(target) {
        Err(e) if e.kind() != std::io::ErrorKind::NotFound => Err(e),
        _ => Ok(()),
    });
    if let Err(e) = retry(|| std::fs::rename(old, target)) {
        log(updates, &format!("helper: could not put the old launcher back ({e}); it is at {}", old.display()));
        return 3;
    }
    let note = serde_json::json!({ "version": version, "at": crate::timefmt::now_ms() }).to_string();
    let _ = std::fs::write(updates.join("rolled-back.json"), note);
    let _ = std::fs::remove_file(updates.join("started-ok"));
    log(updates, &format!("helper: rolled back to the old launcher; Jello {version} will not be offered again until asked"));
    if relaunch {
        let mut c = Command::new(target);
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
    // the helper is finished with the old exe once it has read the marker
    if let Ok(me) = std::env::current_exe() {
        std::thread::spawn(move || {
            std::thread::sleep(Duration::from_secs(TRIAL_SECS + 5));
            let _ = std::fs::remove_file(old_path(&me));
        });
    }
    true
}

/// A normal start: tidy up after an earlier update (the old exe, the helper copy).
pub fn tidy(updates: &Path) {
    if std::env::var_os(TRIAL_ENV).is_some() {
        return;
    }
    if let Ok(me) = std::env::current_exe() {
        let _ = std::fs::remove_file(old_path(&me));
    }
    let _ = std::fs::remove_file(helper_path(updates));
}
