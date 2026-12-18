//! Installing into the one Jello folder, moving it and removing it (boards I1, I2, I4, I5).
//!
//! The running launcher can't move or delete its own exe, nor a folder it runs from. So the work
//! that can run while it is open (copying, keeping worlds) happens in the launcher, with progress,
//! and the rest is handed to a copy of the launcher started as `--finish <plan.json>` from %TEMP%:
//! it waits for the launcher to close, renames or deletes the old folder, moves the exe, fixes the
//! shortcuts, starts the new launcher (Move), then deletes its own copy.
//!
//! For tests every place outside the folder can be moved: `JELLO_START_MENU`, `JELLO_DESKTOP`,
//! `JELLO_DOCUMENTS`.
//!
//! Per system: Windows has Start menu and desktop shortcuts. Linux has one apps-menu entry,
//! `~/.local/share/applications/jello.desktop`, with the icon under `~/.local/share/icons/hicolor` (board P3), and the
//! launcher moves into the folder as `Jello.AppImage` or `jello-launcher`. A Mac keeps `Jello.app` in Applications
//! ([`app_to_applications`]); Remove Jello moves it to the Trash (board P2).
use std::fs;
use std::io;
use std::path::{Path, PathBuf};
use std::process::Command;
use std::sync::Arc;
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::Duration;

use jello_core::install::{self, EXE_NAME, MARKER};
#[cfg(target_os = "linux")]
use std::os::unix::fs::PermissionsExt;
use serde::{Deserialize, Serialize};

/// The shortcut's file name: in the Start menu and on the desktop (Windows), the apps-menu entry (Linux).
pub const LINK_NAME: &str = if cfg!(windows) { "Jello.lnk" } else { "jello.desktop" };
/// Where Remove keeps worlds, in Documents.
pub const WORLDS_FOLDER: &str = "Jello worlds";

fn env_path(k: &str) -> Option<PathBuf> {
    std::env::var_os(k).filter(|v| !v.is_empty()).map(PathBuf::from)
}

/// The folders Jello may put a shortcut in. Linux: `start` is the apps-menu folder; a Mac has none (Launchpad and
/// Spotlight find Jello.app in Applications).
#[derive(Clone, Debug, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct ShortcutDirs {
    pub start: Option<PathBuf>,
    pub desktop: Option<PathBuf>,
}

impl ShortcutDirs {
    pub fn from_env() -> ShortcutDirs {
        if cfg!(target_os = "linux") {
            return ShortcutDirs { start: env_path("JELLO_START_MENU").or_else(|| dirs::data_dir().map(|d| d.join("applications"))), desktop: None };
        }
        if !cfg!(windows) {
            return ShortcutDirs::default();
        }
        ShortcutDirs {
            start: env_path("JELLO_START_MENU").or_else(|| dirs::data_dir().map(|d| d.join("Microsoft").join("Windows").join("Start Menu").join("Programs"))),
            desktop: env_path("JELLO_DESKTOP").or_else(dirs::desktop_dir),
        }
    }

    fn links(&self) -> impl Iterator<Item = PathBuf> + '_ {
        [&self.start, &self.desktop].into_iter().flatten().map(|d| d.join(LINK_NAME))
    }

    /// Make the shortcuts asked for, pointing at `exe`.
    pub fn create(&self, exe: &Path, start: bool, desktop: bool) -> io::Result<()> {
        for (dir, on) in [(&self.start, start), (&self.desktop, desktop)] {
            if let (Some(d), true) = (dir, on) {
                fs::create_dir_all(d)?;
                make_link(&d.join(LINK_NAME), exe)?;
            }
        }
        Ok(())
    }

    /// The shortcuts that exist.
    pub fn existing(&self) -> Vec<PathBuf> {
        self.links().filter(|l| l.is_file()).collect()
    }

    /// Point every existing shortcut at `exe` (after a move).
    pub fn retarget(&self, exe: &Path) -> io::Result<()> {
        for l in self.existing() {
            make_link(&l, exe)?;
        }
        Ok(())
    }

    /// Delete the shortcuts (and on Linux the entry's icons).
    pub fn remove(&self) {
        for l in self.links() {
            let _ = fs::remove_file(&l);
            #[cfg(target_os = "linux")]
            if let Some(share) = l.parent().and_then(Path::parent) {
                for (n, _) in ICONS {
                    let _ = fs::remove_file(icon_path(share, n));
                }
            }
        }
    }
}

#[cfg(windows)]
fn make_link(link: &Path, exe: &Path) -> io::Result<()> {
    use windows::Win32::System::Com::{CLSCTX_INPROC_SERVER, COINIT_APARTMENTTHREADED, CoCreateInstance, CoInitializeEx, IPersistFile};
    use windows::Win32::UI::Shell::{IShellLinkW, ShellLink};
    use windows::core::{HSTRING, Interface};
    let err = |e: windows::core::Error| io::Error::other(format!("shortcut: {e}"));
    // SAFETY: COM calls on this thread; the interfaces are released when they drop.
    unsafe {
        // S_FALSE (already initialised) is fine; a different apartment is also fine for an in-proc object
        let _ = CoInitializeEx(None, COINIT_APARTMENTTHREADED);
        let sl: IShellLinkW = CoCreateInstance(&ShellLink, None, CLSCTX_INPROC_SERVER).map_err(err)?;
        sl.SetPath(&HSTRING::from(exe.as_os_str())).map_err(err)?;
        if let Some(dir) = exe.parent() {
            sl.SetWorkingDirectory(&HSTRING::from(dir.as_os_str())).map_err(err)?;
        }
        sl.SetDescription(&HSTRING::from("Jello Launcher")).map_err(err)?;
        let pf: IPersistFile = sl.cast().map_err(err)?;
        pf.Save(&HSTRING::from(link.as_os_str()), true).map_err(err)?;
    }
    Ok(())
}

/// The apps-menu entry's icon, in the sizes desktops ask for (Jello Launcher's own art).
#[cfg(target_os = "linux")]
const ICONS: [(u32, &[u8]); 4] = [
    (32, include_bytes!("../../../release/icons/jello-32.png")),
    (64, include_bytes!("../../../release/icons/jello-64.png")),
    (128, include_bytes!("../../../release/icons/jello-128.png")),
    (256, include_bytes!("../../../release/icons/jello-256.png")),
];

/// `~/.local/share/icons/hicolor/<n>x<n>/apps/jello.png`, for `share` = `~/.local/share`.
#[cfg(target_os = "linux")]
fn icon_path(share: &Path, n: u32) -> PathBuf {
    share.join("icons").join("hicolor").join(format!("{n}x{n}")).join("apps").join("jello.png")
}

/// The apps-menu entry for `exe` (the freedesktop Desktop Entry format; `StartupWMClass` matches the window's app id,
/// so docks show it as Jello).
#[cfg_attr(not(target_os = "linux"), allow(dead_code))]
fn desktop_entry(exe: &Path) -> String {
    // Exec: one quoted argument; inside quotes ", `, $ and \ take a backslash, then the file's own escaping doubles
    // every backslash, and % is written %%
    let mut arg = String::new();
    for c in exe.to_string_lossy().chars() {
        match c {
            '"' | '`' | '$' => arg.push_str(&format!("\\\\{c}")),
            '\\' => arg.push_str("\\\\\\\\"),
            '%' => arg.push_str("%%"),
            c => arg.push(c),
        }
    }
    format!("[Desktop Entry]\nType=Application\nName=Jello\nGenericName=Minecraft launcher\nComment=Play Minecraft with the Jello client\nExec=\"{arg}\"\nIcon=jello\nTerminal=false\nCategories=Game;\nStartupWMClass={}\n", jello_ui::app::LINUX_APP_ID)
}

#[cfg(target_os = "linux")]
fn make_link(link: &Path, exe: &Path) -> io::Result<()> {
    if let Some(share) = link.parent().and_then(Path::parent) {
        for (n, png) in ICONS {
            let p = icon_path(share, n);
            fs::create_dir_all(p.parent().unwrap_or(share))?;
            fs::write(p, png)?;
        }
    }
    fs::write(link, desktop_entry(exe))?;
    // some desktops only start an entry that may run
    fs::set_permissions(link, fs::Permissions::from_mode(0o755))
}

#[cfg(not(any(windows, target_os = "linux")))]
fn make_link(_link: &Path, _exe: &Path) -> io::Result<()> {
    Ok(())
}

// ---- first start ---------------------------------------------------------------------------------

/// What the first-start screen asks.
#[derive(Clone, Debug)]
pub struct InstallChoice {
    pub root: PathBuf,
    /// "Move the launcher into this folder".
    pub move_exe: bool,
    pub start_menu: bool,
    pub desktop: bool,
}

/// Make the Jello folder. Returns the launcher to start next: the folder's own `Jello.exe` (`Jello.AppImage`,
/// `jello-launcher`; the caller then has the downloaded copy deleted), or this one, now pointing at the folder.
/// `exe`: the launcher file ([`install::launcher_file`]: an AppImage's own file, not its mounted program).
pub fn install(c: &InstallChoice, exe: &Path, links: &ShortcutDirs) -> io::Result<PathBuf> {
    install::write_marker(&c.root)?;
    let target = if c.move_exe {
        let t = c.root.join(install::name_in_folder(exe));
        copy_exe(exe, &t)?;
        t
    } else {
        install::write_pointer(&install::pointer_dir(exe).ok_or_else(|| io::Error::other("no folder"))?, &c.root)?;
        exe.to_path_buf()
    };
    links.create(&target, c.start_menu, c.desktop)?;
    Ok(target)
}

/// Copies the launcher into the Jello folder as a new file: its bytes only. `fs::copy` would also carry Windows'
/// downloaded-from-the-internet mark (the `Zone.Identifier` stream), and Explorer then runs SmartScreen before every
/// start of the installed copy. The launcher never deletes that mark from a file (antivirus reads that as hiding a
/// download), so a launcher left in Downloads keeps it, as Windows intends.
fn copy_exe(from: &Path, to: &Path) -> io::Result<()> {
    let mut src = fs::File::open(from)?;
    let mut dst = fs::File::create(to)?;
    io::copy(&mut src, &mut dst)?;
    dst.sync_all()?;
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        fs::set_permissions(to, fs::Permissions::from_mode(0o755))?;
    }
    Ok(())
}

/// Mac: copy `app` (this Jello.app, maybe macOS's read-only copy of a download) into Applications: the one for every
/// account when this account can write it, else `~/Applications`. The download mark is cleared on the copy only, so
/// Gatekeeper doesn't ask again. Returns the new bundle.
#[cfg_attr(not(target_os = "macos"), allow(dead_code))]
pub fn app_to_applications(app: &Path) -> io::Result<PathBuf> {
    let home = dirs::home_dir().map(|h| h.join("Applications"));
    let dir = applications_dir(&[Some(PathBuf::from("/Applications")), home].into_iter().flatten().collect::<Vec<_>>(), &|d| {
        let _ = fs::create_dir_all(d);
        crate::selfbuild::writable(d)
    })
    .ok_or_else(|| io::Error::other("no Applications folder can be written"))?;
    let dest = dir.join("Jello.app");
    if dest == app {
        return Ok(dest);
    }
    if dest.exists() {
        // only ever over an older Jello
        let plist = fs::read_to_string(dest.join("Contents/Info.plist")).unwrap_or_default();
        if crate::selfbuild::plist_bundle_id(&plist).as_deref() != Some(crate::selfbuild::BUNDLE_ID) {
            return Err(io::Error::other(format!("{} is another app, so Jello left it alone", dest.display())));
        }
        fs::remove_dir_all(&dest)?;
    }
    let ok = Command::new("ditto").arg(app).arg(&dest).status()?;
    if !ok.success() {
        let _ = fs::remove_dir_all(&dest);
        return Err(io::Error::other("ditto could not copy Jello.app"));
    }
    let _ = Command::new("xattr").args(["-dr", "com.apple.quarantine"]).arg(&dest).status();
    Ok(dest)
}

/// The blocked updates row's Move button (boards P4, P5): put this launcher where it can replace itself. A Mac copies
/// Jello.app to Applications; Linux copies the launcher into the Jello folder `root` and points its apps-menu entry at
/// it. The read-only copy stays where it was. Returns the launcher to start.
pub fn move_home(root: &Path, links: &ShortcutDirs) -> io::Result<PathBuf> {
    match &crate::selfbuild::this().install {
        crate::selfbuild::Install::MacApp(app) => app_to_applications(app),
        crate::selfbuild::Install::AppImage(f) | crate::selfbuild::Install::Binary(f) => {
            let t = root.join(install::name_in_folder(f));
            copy_exe(f, &t)?;
            links.retarget(&t)?;
            Ok(t)
        }
        _ => Err(io::Error::other("this copy of Jello can't be moved")),
    }
}

/// The first of `dirs` that can be written.
fn applications_dir(dirs: &[PathBuf], writable: &dyn Fn(&Path) -> bool) -> Option<PathBuf> {
    dirs.iter().find(|d| writable(d)).cloned()
}

/// Mac: ask Finder to move `app` to the Trash (Remove Jello). macOS may ask once whether Jello may control Finder.
#[cfg_attr(not(target_os = "macos"), allow(dead_code))]
fn trash_app(app: &Path) -> io::Result<()> {
    let p = app.to_string_lossy().replace('\\', "\\\\").replace('"', "\\\"");
    let script = format!("tell application \"Finder\" to delete (POSIX file \"{p}\" as alias)");
    let ok = Command::new("osascript").arg("-e").arg(script).status()?;
    if ok.success() { Ok(()) } else { Err(io::Error::other("Finder did not move Jello.app to the Trash")) }
}

/// "I already have a Jello folder": the launcher that folder should start with.
pub fn adopt(root: &Path, exe: &Path) -> io::Result<PathBuf> {
    if !install::is_jello_folder(root) {
        return Err(io::Error::other("That folder has no jello-folder.json, so it isn't a Jello folder."));
    }
    for name in [install::name_in_folder(exe), EXE_NAME] {
        let own = root.join(name);
        if own.is_file() && !cfg!(target_os = "macos") {
            return Ok(own);
        }
    }
    install::write_pointer(&install::pointer_dir(exe).ok_or_else(|| io::Error::other("no folder"))?, root)?;
    Ok(exe.to_path_buf())
}

/// Start a launcher, detached (a Mac bundle's program inside it). `delete_after`: this launcher's exe, deleted once it
/// has closed.
pub fn start_launcher(exe: &Path, delete_after: Option<&Path>) -> io::Result<()> {
    let exe = &crate::selfupdate::program(exe);
    let mut c = Command::new(exe);
    if let Some(old) = delete_after {
        c.arg("--delete-download").arg(std::process::id().to_string()).arg(old);
    }
    c.current_dir(exe.parent().unwrap_or(Path::new(".")));
    c.spawn().map(|_| ())
}

/// Run by the new launcher for `--delete-download <pid> <path>`: wait for the old one to close, then delete it.
pub fn delete_download_later(pid: u32, path: PathBuf) {
    std::thread::spawn(move || {
        crate::selfupdate::wait_for_exit(pid, Duration::from_secs(60));
        let _ = install::remove_file_retry(&path);
        let _ = fs::remove_file(crate::selfupdate::old_path(&path));
    });
}

// ---- move and remove -----------------------------------------------------------------------------

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq, Eq)]
pub enum Finish {
    /// `rename`: same drive, the helper renames the folder; else the launcher has copied it already
    /// and the helper deletes the old one. `delete`: other old folders to delete (profiles from the
    /// old "Game folder"). `move_exe`: a launcher outside the folder moves in.
    Move { to: PathBuf, rename: bool, delete: Vec<PathBuf>, move_exe: bool },
    Remove,
}

/// Handed to the helper as JSON.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Plan {
    pub pid: u32,
    pub root: PathBuf,
    /// The running launcher.
    pub exe: PathBuf,
    pub exe_inside: bool,
    /// The launcher outside the folder is Jello's own (its pointer names this folder, or it ran the
    /// old install): Move (with the launcher option) and Remove delete it. A launcher that only
    /// found the folder at the default place is left alone.
    pub delete_exe: bool,
    pub links: ShortcutDirs,
    pub finish: Finish,
}

/// The folder for one profile's kept worlds: `Documents\Jello worlds\<name>`, numbered if taken.
fn free_name(base: &Path, name: &str) -> PathBuf {
    let clean: String = name.chars().map(|c| if r#"<>:"/\|?*"#.contains(c) || c.is_control() { '_' } else { c }).collect();
    let clean = clean.trim().trim_end_matches('.').to_string();
    let clean = if clean.is_empty() { "Profile".to_string() } else { clean };
    let mut p = base.join(&clean);
    let mut n = 2;
    while p.exists() {
        p = base.join(format!("{clean} ({n})"));
        n += 1;
    }
    p
}

/// Where Remove keeps worlds.
pub fn worlds_dir() -> Option<PathBuf> {
    env_path("JELLO_DOCUMENTS").or_else(dirs::document_dir).map(|d| d.join(WORLDS_FOLDER))
}

/// Copy `saves` and `screenshots` of each `(name, profile folder)` into `to`. Returns bytes copied.
pub fn keep_worlds(profiles: &[(String, PathBuf)], to: &Path, done: &AtomicU64) -> io::Result<u64> {
    let mut total = 0;
    for (name, dir) in profiles {
        let parts: Vec<&str> = ["saves", "screenshots"].into_iter().filter(|p| dir.join(p).is_dir() && install::tree_size(&dir.join(p)).0 > 0).collect();
        if parts.is_empty() {
            continue;
        }
        let dst = free_name(to, name);
        for part in parts {
            let base = total;
            let (_, b) = install::copy_tree(&dir.join(part), &dst.join(part), &[], &mut |x| done.store(base + x, Ordering::Relaxed))?;
            install::verify_copy(&dir.join(part), &dst.join(part), &[])?;
            total += b;
        }
    }
    Ok(total)
}

/// Bytes of `saves` and `screenshots` over these profile folders (for "Keep my worlds").
pub fn worlds_size(profiles: &[(String, PathBuf)]) -> (usize, u64) {
    let mut worlds = 0;
    let mut bytes = 0;
    for (_, d) in profiles {
        if let Ok(rd) = fs::read_dir(d.join("saves")) {
            worlds += rd.flatten().filter(|e| e.path().is_dir()).count();
        }
        bytes += install::tree_size(&d.join("saves")).1 + install::tree_size(&d.join("screenshots")).1;
    }
    (worlds, bytes)
}

/// Top-level folders a copy leaves out: temp files, and the update downloads (they come again).
pub const NOT_COPIED: [&str; 2] = ["temp", "updates"];

/// The copy part of a Move to another drive, run in the launcher with progress. On failure the
/// half-made copy is deleted and the old folder is untouched.
pub fn copy_for_move(from: &Path, to: &Path, leave_game: bool, extra: &[(PathBuf, String)], done: &Arc<AtomicU64>) -> io::Result<()> {
    let made = !to.exists();
    let r = (|| {
        let mut skip: Vec<&str> = NOT_COPIED.to_vec();
        if leave_game {
            skip.push("game");
        }
        let (_, base) = install::copy_tree(from, to, &skip, &mut |b| done.store(b, Ordering::Relaxed))?;
        install::verify_copy(from, to, &skip)?;
        let mut base = base;
        for (dir, id) in extra {
            let dst = to.join("profiles").join(id);
            let b0 = base;
            let (_, b) = install::copy_tree(dir, &dst, &[], &mut |b| done.store(b0 + b, Ordering::Relaxed))?;
            install::verify_copy(dir, &dst, &[])?;
            base += b;
        }
        install::write_marker(to)
    })();
    if r.is_err() && made {
        let _ = install::remove_dir_retry(to);
    }
    r
}

fn plan_paths() -> (PathBuf, PathBuf, PathBuf) {
    let t = std::env::temp_dir();
    let id = std::process::id();
    let exe = if cfg!(windows) { format!("jello-helper-{id}.exe") } else { format!("jello-helper-{id}") };
    (t.join(exe), t.join(format!("jello-helper-{id}.json")), t.join(format!("jello-helper-{id}.log")))
}

/// Hand the rest to a copy of this launcher in %TEMP%. The caller closes the window right after.
pub fn start_finish(plan: &Plan) -> io::Result<()> {
    let (helper, json, _) = plan_paths();
    fs::copy(std::env::current_exe()?, &helper)?;
    fs::write(&json, serde_json::to_vec_pretty(plan).map_err(io::Error::other)?)?;
    let mut c = Command::new(&helper);
    c.arg("--finish").arg(&json);
    crate::selfupdate::no_window(&mut c);
    c.spawn()?;
    Ok(())
}

/// `--finish <plan.json>`: the helper. Returns the exit code.
pub fn run_finish(args: &[String]) -> i32 {
    let Some(json) = args.first().map(PathBuf::from) else { return 2 };
    let log_path = json.with_extension("log");
    let mut log = String::new();
    let code = match fs::read(&json).ok().and_then(|d| serde_json::from_slice::<Plan>(&d).ok()) {
        Some(plan) => {
            if !crate::selfupdate::wait_for_exit(plan.pid, Duration::from_secs(60)) {
                log.push_str("the launcher did not close\n");
                3
            } else {
                match finish(&plan, &mut log) {
                    Ok(()) => 0,
                    Err(e) => {
                        log.push_str(&format!("failed: {e}\n"));
                        1
                    }
                }
            }
        }
        None => {
            log.push_str("no plan\n");
            2
        }
    };
    let keep_log = code != 0 || std::env::var_os("JELLO_KEEP_HELPER_LOG").is_some();
    if keep_log {
        let _ = fs::write(&log_path, &log);
    }
    let _ = fs::remove_file(&json);
    delete_self();
    code
}

fn finish(plan: &Plan, log: &mut String) -> io::Result<()> {
    // where this launcher's pointer is (on a Mac the default place, never inside Jello.app)
    let exe_dir = install::pointer_dir(&plan.exe).unwrap_or_default();
    match &plan.finish {
        Finish::Move { to, rename, delete, move_exe } => {
            if *rename {
                if to.is_dir() {
                    let _ = fs::remove_dir(to); // only if empty
                }
                if let Some(parent) = to.parent() {
                    fs::create_dir_all(parent)?;
                }
                if let Err(e) = retry(|| fs::rename(&plan.root, to)) {
                    // nothing moved: start the launcher where it was
                    log.push_str(&format!("rename {} -> {}: {e}\n", plan.root.display(), to.display()));
                    let _ = start_launcher(&plan.exe, None);
                    return Err(e);
                }
                install::write_marker(to)?;
                log.push_str(&format!("renamed {} -> {}\n", plan.root.display(), to.display()));
            } else {
                // the copy is checked and complete; a failure here only leaves the old folder behind
                match install::remove_dir_retry(&plan.root) {
                    Ok(()) => log.push_str(&format!("deleted {}\n", plan.root.display())),
                    Err(e) => log.push_str(&format!("could not delete {}: {e}\n", plan.root.display())),
                }
            }
            for d in delete {
                let _ = install::remove_dir_retry(d);
            }
            let new_exe = if plan.exe_inside {
                to.join(plan.exe.strip_prefix(&plan.root).unwrap_or(Path::new(EXE_NAME)))
            } else if *move_exe {
                let t = to.join(install::name_in_folder(&plan.exe));
                retry(|| copy_exe(&plan.exe, &t))?;
                if plan.delete_exe {
                    let _ = install::remove_file_retry(&plan.exe);
                    let _ = fs::remove_file(crate::selfupdate::old_path(&plan.exe));
                }
                if install::pointer_at(&exe_dir).as_deref() == Some(plan.root.as_path()) {
                    let _ = fs::remove_file(exe_dir.join(MARKER));
                }
                t
            } else {
                install::write_pointer(&exe_dir, to)?;
                plan.exe.clone()
            };
            if let Err(e) = plan.links.retarget(&new_exe) {
                log.push_str(&format!("shortcuts: {e}\n"));
            }
            log.push_str(&format!("starting {}\n", new_exe.display()));
            start_launcher(&new_exe, None)
        }
        Finish::Remove => {
            if !install::is_jello_folder(&plan.root) {
                return Err(io::Error::other(format!("{} has no {MARKER}; not deleting it", plan.root.display())));
            }
            install::remove_dir_retry(&plan.root)?;
            log.push_str(&format!("deleted {}\n", plan.root.display()));
            if !plan.exe_inside {
                if plan.delete_exe && plan.exe.is_dir() {
                    // Jello.app
                    if let Err(e) = trash_app(&plan.exe) {
                        log.push_str(&format!("{e}\n"));
                    }
                } else if plan.delete_exe {
                    let _ = install::remove_file_retry(&plan.exe);
                    let _ = fs::remove_file(crate::selfupdate::old_path(&plan.exe));
                }
                if install::pointer_at(&exe_dir).as_deref() == Some(plan.root.as_path()) {
                    let _ = fs::remove_file(exe_dir.join(MARKER));
                    // a Mac's pointer had the default place to itself (never a Downloads folder left empty)
                    if install::default_folder().as_deref() == Some(exe_dir.as_path()) {
                        let _ = fs::remove_dir(&exe_dir);
                    }
                }
            }
            plan.links.remove();
            Ok(())
        }
    }
}

fn retry<T>(mut f: impl FnMut() -> io::Result<T>) -> io::Result<T> {
    let mut last = None;
    for _ in 0..40 {
        match f() {
            Ok(v) => return Ok(v),
            Err(e) => last = Some(e),
        }
        std::thread::sleep(Duration::from_millis(250));
    }
    Err(last.unwrap_or_else(|| io::Error::other("retry")))
}

/// A running exe can't delete itself: a hidden `cmd` deletes this helper once it has exited.
fn delete_self() {
    let Ok(me) = std::env::current_exe() else { return };
    #[cfg(windows)]
    {
        let mut c = Command::new("cmd");
        c.args(["/C", "ping -n 3 127.0.0.1 >nul & del /f /q"]).arg(&me);
        crate::selfupdate::no_window(&mut c);
        let _ = c.spawn();
    }
    #[cfg(not(windows))]
    {
        let _ = fs::remove_file(&me);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn install_moves_exe_or_points_at_folder() {
        let t = tempfile::tempdir().unwrap();
        let t = t.path();
        fs::create_dir_all(t.join("Downloads")).unwrap();
        let exe = t.join("Downloads/jello-launcher-6.0.0.exe");
        fs::write(&exe, b"exe").unwrap();
        let links = ShortcutDirs { start: Some(t.join("Start")), desktop: Some(t.join("Desktop")) };
        // option on: the exe goes into the folder
        let c = InstallChoice { root: t.join("Local/Jello"), move_exe: true, start_menu: true, desktop: false };
        let next = install(&c, &exe, &links).unwrap();
        assert_eq!(next, t.join("Local/Jello").join(EXE_NAME));
        assert!(install::is_jello_folder(&t.join("Local/Jello")));
        assert!(!t.join("Downloads").join(MARKER).exists());
        if cfg!(windows) {
            assert_eq!(links.existing(), vec![t.join("Start").join(LINK_NAME)]);
        }
        // option off: the exe stays and a pointer sits next to it
        let c = InstallChoice { root: t.join("D/Jello"), move_exe: false, start_menu: false, desktop: false };
        assert_eq!(install(&c, &exe, &links).unwrap(), exe);
        assert_eq!(install::pointer_at(&t.join("Downloads")), Some(t.join("D/Jello")));
        links.remove();
        assert!(links.existing().is_empty());
    }

    #[cfg(windows)]
    #[test]
    fn installed_launcher_is_a_fresh_copy_without_the_download_mark() {
        let t = tempfile::tempdir().unwrap();
        let t = t.path();
        fs::create_dir_all(t.join("Downloads")).unwrap();
        let exe = t.join("Downloads/jello-launcher-6.0.0.exe");
        fs::write(&exe, b"exe").unwrap();
        let mark = |p: &Path| {
            let mut s = p.as_os_str().to_os_string();
            s.push(":Zone.Identifier");
            PathBuf::from(s)
        };
        fs::write(mark(&exe), "[ZoneTransfer]\r\nZoneId=3\r\n").unwrap();
        let links = ShortcutDirs { start: None, desktop: None };
        let c = InstallChoice { root: t.join("Local/Jello"), move_exe: true, start_menu: false, desktop: false };
        let next = install(&c, &exe, &links).unwrap();
        assert_eq!(fs::read(&next).unwrap(), b"exe");
        assert!(!mark(&next).exists(), "the copy in the Jello folder has no mark");
        assert!(mark(&exe).exists(), "the download itself is left alone");
        // left where it is, the download is the launcher the shortcuts start, and keeps its mark
        let c = InstallChoice { root: t.join("D/Jello"), move_exe: false, start_menu: false, desktop: false };
        assert_eq!(install(&c, &exe, &links).unwrap(), exe);
        assert!(mark(&exe).exists());
    }

    #[test]
    fn apps_menu_entry_and_applications() {
        let e = desktop_entry(Path::new("/home/n/My Games/Jello/Jello.AppImage"));
        assert!(e.contains("\nExec=\"/home/n/My Games/Jello/Jello.AppImage\"\n"), "{e}");
        assert!(e.contains("\nStartupWMClass=jello\n") && e.contains("\nIcon=jello\n") && e.starts_with("[Desktop Entry]\n"));
        let odd = desktop_entry(Path::new("/home/n/100% \"$x`\\/Jello.AppImage"));
        assert!(odd.contains(r#"Exec="/home/n/100%% \\"\\$x\\`\\\\/Jello.AppImage""#), "{odd}");
        let dirs = [PathBuf::from("/Applications"), PathBuf::from("/Users/n/Applications")];
        assert_eq!(applications_dir(&dirs, &|_| true), Some(dirs[0].clone()));
        assert_eq!(applications_dir(&dirs, &|d| d != Path::new("/Applications")), Some(dirs[1].clone()));
        assert_eq!(applications_dir(&dirs, &|_| false), None);
    }

    #[cfg(target_os = "linux")]
    #[test]
    fn linux_apps_menu_entry_comes_and_goes() {
        let t = tempfile::tempdir().unwrap();
        let t = t.path();
        let links = ShortcutDirs { start: Some(t.join("share/applications")), desktop: None };
        links.create(Path::new("/opt/x/Jello.AppImage"), true, false).unwrap();
        assert_eq!(links.existing(), vec![t.join("share/applications/jello.desktop")]);
        assert!(t.join("share/icons/hicolor/256x256/apps/jello.png").is_file());
        links.retarget(Path::new("/home/n/Jello/Jello.AppImage")).unwrap();
        assert!(fs::read_to_string(t.join("share/applications/jello.desktop")).unwrap().contains("Exec=\"/home/n/Jello/Jello.AppImage\""));
        links.remove();
        assert!(links.existing().is_empty() && !t.join("share/icons/hicolor/256x256/apps/jello.png").exists());
    }

    #[test]
    fn keep_worlds_copies_saves_and_screenshots() {
        let t = tempfile::tempdir().unwrap();
        let t = t.path();
        let p = t.join("profiles/abc");
        fs::create_dir_all(p.join("saves/World 1")).unwrap();
        fs::write(p.join("saves/World 1/level.dat"), b"lvl").unwrap();
        fs::create_dir_all(p.join("screenshots")).unwrap();
        fs::write(p.join("screenshots/a.png"), b"png!").unwrap();
        fs::create_dir_all(p.join("mods")).unwrap();
        fs::write(p.join("mods/x.jar"), b"jar").unwrap();
        let empty = t.join("profiles/empty");
        fs::create_dir_all(&empty).unwrap();
        let profiles = vec![("PvP: main".to_string(), p.clone()), ("Empty".to_string(), empty)];
        assert_eq!(worlds_size(&profiles), (1, 7));
        let out = t.join("Docs").join(WORLDS_FOLDER);
        fs::create_dir_all(out.join("PvP_ main")).unwrap();
        let n = AtomicU64::new(0);
        assert_eq!(keep_worlds(&profiles, &out, &n).unwrap(), 7);
        // the name was taken, so it is numbered; mods are not kept; empty profiles make no folder
        assert!(out.join("PvP_ main (2)/saves/World 1/level.dat").is_file());
        assert!(out.join("PvP_ main (2)/screenshots/a.png").is_file());
        assert!(!out.join("PvP_ main (2)/mods").exists());
        assert!(!out.join("Empty").exists());
    }

    #[test]
    fn copy_for_move_leaves_out_and_cleans_up() {
        let t = tempfile::tempdir().unwrap();
        let t = t.path();
        let from = t.join("Old");
        fs::create_dir_all(from.join("game/versions")).unwrap();
        fs::write(from.join("game/versions/v.jar"), b"jar").unwrap();
        fs::create_dir_all(from.join("temp")).unwrap();
        fs::write(from.join("temp/+~JF1.tmp"), b"font").unwrap();
        fs::write(from.join("settings.json"), b"{}").unwrap();
        let elsewhere = t.join("Games/abc");
        fs::create_dir_all(elsewhere.join("saves")).unwrap();
        fs::write(elsewhere.join("saves/w.dat"), b"w").unwrap();
        let done = Arc::new(AtomicU64::new(0));
        let to = t.join("New/Jello");
        copy_for_move(&from, &to, true, &[(elsewhere.clone(), "abc".into())], &done).unwrap();
        assert!(install::is_jello_folder(&to));
        assert!(to.join("settings.json").is_file() && to.join("profiles/abc/saves/w.dat").is_file());
        assert!(!to.join("game").exists() && !to.join("temp").exists());
        assert_eq!(done.load(Ordering::Relaxed), 3);
        // a failed copy leaves nothing behind
        let bad = t.join("Bad");
        assert!(copy_for_move(&t.join("missing"), &bad, false, &[], &done).is_err());
        assert!(!bad.exists());
    }

    /// The helper's work without the helper process: rename on the same drive, exe moved in, pointer removed.
    #[test]
    fn finish_move_and_remove() {
        let t = tempfile::tempdir().unwrap();
        let t = t.path();
        let root = t.join("Roaming/Jello");
        fs::create_dir_all(root.join("profiles/p/saves")).unwrap();
        fs::write(root.join("settings.json"), b"{}").unwrap();
        fs::create_dir_all(t.join("Downloads")).unwrap();
        let exe = t.join("Downloads/Jello.exe");
        fs::write(&exe, b"exe").unwrap();
        let links = ShortcutDirs { start: Some(t.join("Start")), desktop: None };
        let to = t.join("Local/Jello");
        let plan = Plan { pid: 0, root: root.clone(), exe: exe.clone(), exe_inside: false, delete_exe: true, links: links.clone(), finish: Finish::Move { to: to.clone(), rename: true, delete: vec![], move_exe: true } };
        let mut log = String::new();
        // starting the "new launcher" fails in a test (it is not a real exe); everything before it is done
        let _ = finish(&plan, &mut log);
        assert!(!root.exists(), "{log}");
        assert!(install::is_jello_folder(&to) && to.join("settings.json").is_file() && to.join(EXE_NAME).is_file());
        assert!(!exe.exists());
        // Remove: the folder, the exe outside it and its pointer, the shortcuts
        let exe2 = t.join("Downloads/Jello.exe");
        fs::write(&exe2, b"exe").unwrap();
        install::write_pointer(&t.join("Downloads"), &to).unwrap();
        let plan = Plan { pid: 0, root: to.clone(), exe: exe2.clone(), exe_inside: false, delete_exe: true, links, finish: Finish::Remove };
        finish(&plan, &mut log).unwrap();
        assert!(!to.exists() && !exe2.exists() && !t.join("Downloads").join(MARKER).exists());
        // never a folder without the marker
        fs::create_dir_all(t.join("Other")).unwrap();
        let plan = Plan { root: t.join("Other"), ..plan };
        assert!(finish(&plan, &mut log).is_err());
        assert!(t.join("Other").exists());
    }
}
