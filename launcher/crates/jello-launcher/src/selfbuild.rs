//! Which launcher build this is (system, chip, kind of install), which release asset updates it, and whether it can
//! replace itself where it runs.
//!
//! A launcher release carries, per version:
//! - `jello-launcher-<v>-windows-x64.exe`
//! - `jello-launcher-<v>-macos-universal.dmg` (for people) and `...-macos-universal.zip` (`Jello.app` zipped by
//!   `ditto`, for the updater)
//! - `jello-launcher-<v>-linux-x86_64.AppImage` and `...-linux-x86_64.tar.gz`
//! - `jello-launcher.json` ([`LauncherManifest`]): which file is for which system, chip and kind of install.
//!
//! A release without `jello-launcher.json` (every release before beta 5) is read by name. Old Windows launchers look
//! for a name with "windows" in it, and only the exe has that word, so they keep updating.
use std::path::{Path, PathBuf};
use std::sync::OnceLock;

use serde::{Deserialize, Serialize};

use crate::updater::Asset;

/// The release asset that says which file is which.
pub const MANIFEST_ASSET: &str = "jello-launcher.json";
pub const MANIFEST_SCHEMA: &str = "jello-launcher/1";
/// The Mac bundle id. An update must carry the same one (its Keychain item and macOS permissions hang on it).
pub const BUNDLE_ID: &str = "prod.meav.jello";
/// The program in `Jello.app/Contents/MacOS`, and the binary in the Linux `.tar.gz`.
pub const UNIX_EXE: &str = "jello-launcher";

/// `jello-launcher.json`.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct LauncherManifest {
    pub schema: String,
    pub version: String,
    pub builds: Vec<BuildEntry>,
}

/// One build in [`LauncherManifest`].
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct BuildEntry {
    /// `windows`, `macos` or `linux`.
    pub os: String,
    /// `x86_64`, `arm64`, or `universal` (both Mac chips).
    pub arch: String,
    /// `exe`, `app-zip`, `appimage` or `tar`.
    pub kind: String,
    /// The release asset's file name.
    pub asset: String,
    /// The oldest system it runs on, for people ("11.0", "glibc 2.31"); not checked.
    #[serde(default)]
    pub min: Option<String>,
}

impl LauncherManifest {
    /// `None` for another schema or an asset name that is not a plain file name.
    pub fn parse(bytes: &[u8]) -> Option<LauncherManifest> {
        let m: LauncherManifest = serde_json::from_slice(bytes).ok()?;
        let plain = |n: &str| !n.is_empty() && !n.contains(['/', '\\']) && n != "." && n != "..";
        (m.schema == MANIFEST_SCHEMA && m.builds.iter().all(|b| plain(&b.asset))).then_some(m)
    }

    /// The build for `this`: same system and kind, and the same chip or `universal`.
    pub fn build_for(&self, this: &This) -> Option<&BuildEntry> {
        let kind = this.install.kind()?;
        self.builds.iter().find(|b| b.os == this.os && b.kind == kind.name() && (b.arch == this.arch || b.arch == "universal"))
    }
}

/// The kind of file an update is.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Kind {
    Exe,
    AppZip,
    AppImage,
    Tar,
}

impl Kind {
    pub fn name(self) -> &'static str {
        match self {
            Kind::Exe => "exe",
            Kind::AppZip => "app-zip",
            Kind::AppImage => "appimage",
            Kind::Tar => "tar",
        }
    }

    /// The end of the asset name, for releases without `jello-launcher.json` (lowercase).
    fn suffix(self) -> &'static str {
        match self {
            Kind::Exe => ".exe",
            Kind::AppZip => ".zip",
            Kind::AppImage => ".appimage",
            Kind::Tar => ".tar.gz",
        }
    }

    /// The system's word in the asset name.
    fn os_word(self) -> &'static str {
        match self {
            Kind::Exe => "windows",
            Kind::AppZip => "mac",
            Kind::AppImage | Kind::Tar => "linux",
        }
    }
}

/// What is running, and the file or bundle an update replaces.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Install {
    /// Windows: `Jello.exe`.
    Exe(PathBuf),
    /// Mac: the `Jello.app` around this program.
    MacApp(PathBuf),
    /// Mac: a program outside any bundle (a development build).
    MacBinary(PathBuf),
    /// Linux: the AppImage file (`$APPIMAGE`), not the copy mounted while it runs.
    AppImage(PathBuf),
    /// Linux: the binary from the `.tar.gz` (or a development build).
    Binary(PathBuf),
    /// Linux Flatpak: Flathub updates it.
    Flatpak,
}

impl Install {
    pub fn kind(&self) -> Option<Kind> {
        match self {
            Install::Exe(_) => Some(Kind::Exe),
            Install::MacApp(_) | Install::MacBinary(_) => Some(Kind::AppZip),
            Install::AppImage(_) => Some(Kind::AppImage),
            Install::Binary(_) => Some(Kind::Tar),
            Install::Flatpak => None,
        }
    }

    /// The file or bundle an update replaces.
    pub fn target(&self) -> Option<&Path> {
        match self {
            Install::Exe(p) | Install::MacApp(p) | Install::MacBinary(p) | Install::AppImage(p) | Install::Binary(p) => Some(p),
            Install::Flatpak => None,
        }
    }
}

/// Why this launcher can't replace itself where it is.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Blocked {
    /// Linux Flatpak: updates come from Flathub.
    Flatpak,
    /// Mac: it runs from the disk image.
    DiskImage,
    /// Mac: it runs from the hidden read-only copy macOS makes of an app opened straight from Downloads.
    Translocated,
    /// This account can't write the folder it is in (an Applications folder of another account, `/opt/Jello`).
    ReadOnly(PathBuf),
}

/// This build.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct This {
    /// `windows`, `macos` or `linux`.
    pub os: &'static str,
    /// `x86_64` or `arm64`.
    pub arch: &'static str,
    pub install: Install,
}

impl This {
    pub fn detect() -> This {
        let os = if cfg!(windows) {
            "windows"
        } else if cfg!(target_os = "macos") {
            "macos"
        } else {
            "linux"
        };
        let arch = match std::env::consts::ARCH {
            "aarch64" => "arm64",
            "x86_64" => "x86_64",
            other => other,
        };
        let exe = std::env::current_exe().unwrap_or_default();
        let appimage = std::env::var_os("APPIMAGE").filter(|v| !v.is_empty()).map(PathBuf::from);
        This { os, arch, install: install_of(os, &exe, appimage, std::env::var_os("FLATPAK_ID").is_some()) }
    }

    /// Why it can't update itself here, if it can't. Asks the file system (a test write).
    pub fn blocked(&self) -> Option<Blocked> {
        blocked_for(&self.install, &|dir| writable(dir))
    }

    /// The build line in Settings › Updates (boards P4, P5), so a bug report names the build.
    pub fn platform_line(&self) -> String {
        match &self.install {
            Install::Exe(_) => "Windows".into(),
            Install::MacApp(_) | Install::MacBinary(_) => "macOS · Apple silicon and Intel".into(),
            Install::AppImage(_) => "Linux · AppImage".into(),
            Install::Binary(_) => format!("Linux · {}", self.arch),
            Install::Flatpak => "Flatpak · updates come from Flathub".into(),
        }
    }

    /// What a `--snapshot --platform mac|linux` picture shows: an install in the usual place.
    pub fn example(os: &'static str) -> This {
        let install = match os {
            "macos" => Install::MacApp("/Applications/Jello.app".into()),
            "linux" => Install::AppImage("/home/you/.local/share/Jello/Jello.AppImage".into()),
            _ => Install::Exe("C:/Jello/Jello.exe".into()),
        };
        This { os, arch: if os == "macos" { "arm64" } else { "x86_64" }, install }
    }
}

/// This build, looked at once.
pub fn this() -> &'static This {
    static THIS: OnceLock<This> = OnceLock::new();
    THIS.get_or_init(This::detect)
}

/// Why this build can't replace itself where it runs, looked at once (a move restarts the launcher).
pub fn blocked() -> Option<&'static Blocked> {
    static BLOCKED: OnceLock<Option<Blocked>> = OnceLock::new();
    BLOCKED.get_or_init(|| this().blocked()).as_ref()
}

static SHOWN: OnceLock<This> = OnceLock::new();
static SHOWN_BLOCKED: OnceLock<Blocked> = OnceLock::new();

/// `--platform mac|linux` (development, snapshots): Settings and Updates describe that system's build.
pub fn show_as(os: &'static str) {
    let _ = SHOWN.set(This::example(os));
}

/// The build Settings and Updates describe.
pub fn shown() -> &'static This {
    SHOWN.get().unwrap_or_else(this)
}

/// `--demo blocked` (snapshots): the example install can't replace itself (a Mac's disk image, Linux's `/opt/Jello`).
pub fn show_blocked() {
    let b = if shown().os == "macos" { Blocked::DiskImage } else { Blocked::ReadOnly(PathBuf::from("/opt/Jello")) };
    let _ = SHOWN_BLOCKED.set(b);
}

/// [`blocked`] for [`shown`]: an example install is blocked only by [`show_blocked`].
pub fn shown_blocked() -> Option<&'static Blocked> {
    if SHOWN.get().is_some() { SHOWN_BLOCKED.get() } else { blocked() }
}

/// The sentence under the launcher's row when it can't update itself (boards P4, P5).
pub fn blocked_sentence(b: &Blocked, os: &str) -> String {
    let fix = if os == "macos" { "Move it to Applications" } else { "Move Jello into its folder" };
    match b {
        Blocked::Flatpak => "Updates for this copy come from Flathub.".into(),
        Blocked::DiskImage => format!("It is running from the disk image. {fix} and updates work again."),
        Blocked::Translocated => format!("macOS runs it from a hidden read-only copy because it was opened from Downloads. {fix} and updates work again."),
        Blocked::ReadOnly(dir) => format!("{} is read-only for you. {fix} to get updates.", dir.display()),
    }
}

/// What kind of install `exe` is on `os`. `appimage` is `$APPIMAGE`; `flatpak` whether `$FLATPAK_ID` is set.
pub fn install_of(os: &str, exe: &Path, appimage: Option<PathBuf>, flatpak: bool) -> Install {
    match os {
        "windows" => Install::Exe(exe.to_path_buf()),
        "macos" => match bundle_of(exe) {
            Some(app) => Install::MacApp(app),
            None => Install::MacBinary(exe.to_path_buf()),
        },
        _ if flatpak => Install::Flatpak,
        _ => match appimage.filter(|p| p.has_root()) {
            Some(p) => Install::AppImage(p),
            None => Install::Binary(exe.to_path_buf()),
        },
    }
}

/// `/Applications/Jello.app/Contents/MacOS/jello-launcher` → `/Applications/Jello.app`.
pub fn bundle_of(exe: &Path) -> Option<PathBuf> {
    let macos = exe.parent()?;
    let contents = macos.parent()?;
    let app = contents.parent()?;
    (macos.file_name()? == "MacOS" && contents.file_name()? == "Contents" && app.extension()? == "app").then(|| app.to_path_buf())
}

/// [`This::blocked`] with the write test passed in (tests).
pub fn blocked_for(install: &Install, writable: &dyn Fn(&Path) -> bool) -> Option<Blocked> {
    let target = match install {
        Install::Flatpak => return Some(Blocked::Flatpak),
        // Windows: unchanged (the one-folder install keeps Jello.exe where it can write)
        Install::Exe(_) => return None,
        Install::MacApp(p) | Install::MacBinary(p) | Install::AppImage(p) | Install::Binary(p) => p,
    };
    let text = target.to_string_lossy();
    if matches!(install, Install::MacApp(_)) && text.contains("/AppTranslocation/") {
        return Some(Blocked::Translocated);
    }
    let dir = target.parent()?;
    if writable(dir) {
        return None;
    }
    if matches!(install, Install::MacApp(_)) && text.starts_with("/Volumes/") {
        return Some(Blocked::DiskImage);
    }
    Some(Blocked::ReadOnly(dir.to_path_buf()))
}

/// Whether this account can make a file in `dir`.
pub fn writable(dir: &Path) -> bool {
    let probe = dir.join(format!(".jello-write-test-{}", std::process::id()));
    match std::fs::OpenOptions::new().write(true).create_new(true).open(&probe) {
        Ok(_) => {
            let _ = std::fs::remove_file(&probe);
            true
        }
        Err(e) => e.kind() == std::io::ErrorKind::AlreadyExists,
    }
}

/// The asset that updates `this`: by `jello-launcher.json` when the release has one, else by name (system word,
/// chip on Linux, and the file ending of its kind).
pub fn pick<'a>(manifest: Option<&LauncherManifest>, assets: &'a [Asset], this: &This) -> Option<&'a Asset> {
    let kind = this.install.kind()?;
    if let Some(m) = manifest {
        let b = m.build_for(this)?;
        return assets.iter().find(|a| a.name == b.asset);
    }
    assets.iter().find(|a| {
        let n = a.name.to_ascii_lowercase();
        n.starts_with("jello-launcher")
            && n.contains(kind.os_word())
            && n.ends_with(kind.suffix())
            // Mojang has no ARM Linux Java, so Linux builds are x86_64 only; an ARM Linux takes none
            && (this.os != "linux" || n.contains(this.arch))
    })
}

/// `CFBundleIdentifier` from an `Info.plist` written as XML (as the release build writes it).
pub fn plist_bundle_id(xml: &str) -> Option<String> {
    let after = &xml[xml.find("<key>CFBundleIdentifier</key>")? + "<key>CFBundleIdentifier</key>".len()..];
    let start = after.find("<string>")? + "<string>".len();
    let end = after[start..].find("</string>")? + start;
    // nothing but white space may stand between the key and its value
    after[..start - "<string>".len()].trim().is_empty().then(|| after[start..end].trim().to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn a(n: &str) -> Asset {
        Asset { name: n.into(), url: String::new(), size: 1, sha256: None }
    }

    const V5: [&str; 9] = [
        "jello-launcher-6.0.0-beta.5-windows-x64.exe",
        "jello-launcher-6.0.0-beta.5-windows-x64.exe.sha256",
        "jello-launcher-6.0.0-beta.5-macos-universal.dmg",
        "jello-launcher-6.0.0-beta.5-macos-universal.zip",
        "jello-launcher-6.0.0-beta.5-macos-universal.zip.sha256",
        "jello-launcher-6.0.0-beta.5-linux-x86_64.AppImage",
        "jello-launcher-6.0.0-beta.5-linux-x86_64.tar.gz",
        "jello-launcher.json",
        "jello-release.json",
    ];

    /// The manifest `make-release.ps1` writes for these asset names.
    fn manifest_for(version: &str, asset_names: &[&str]) -> LauncherManifest {
        let mut builds = Vec::new();
        for name in asset_names {
            let n = name.to_ascii_lowercase();
            if !n.starts_with("jello-launcher") || n.ends_with(".sha256") {
                continue;
            }
            let entry = |os: &str, arch: &str, kind: Kind, min: Option<&str>| BuildEntry {
                os: os.into(),
                arch: arch.into(),
                kind: kind.name().into(),
                asset: name.to_string(),
                min: min.map(str::to_string),
            };
            if n.contains("windows") && n.ends_with(".exe") {
                builds.push(entry("windows", "x86_64", Kind::Exe, None));
            } else if n.contains("macos") && n.ends_with(".zip") {
                builds.push(entry("macos", "universal", Kind::AppZip, Some("11.0")));
            } else if n.contains("linux") && n.ends_with(".appimage") {
                builds.push(entry("linux", "x86_64", Kind::AppImage, Some("glibc 2.31")));
            } else if n.contains("linux") && n.ends_with(".tar.gz") {
                builds.push(entry("linux", "x86_64", Kind::Tar, Some("glibc 2.31")));
            }
        }
        LauncherManifest { schema: MANIFEST_SCHEMA.into(), version: version.into(), builds }
    }

    fn this(os: &'static str, arch: &'static str, install: Install) -> This {
        This { os, arch, install }
    }

    fn all() -> Vec<This> {
        vec![
            this("windows", "x86_64", Install::Exe("C:/Jello/Jello.exe".into())),
            this("macos", "arm64", Install::MacApp("/Applications/Jello.app".into())),
            this("macos", "x86_64", Install::MacApp("/Applications/Jello.app".into())),
            this("linux", "x86_64", Install::AppImage("/home/n/.local/share/Jello/Jello.AppImage".into())),
            this("linux", "x86_64", Install::Binary("/home/n/jello/jello-launcher".into())),
        ]
    }

    #[test]
    fn every_build_gets_its_own_file() {
        let assets: Vec<Asset> = V5.iter().map(|n| a(n)).collect();
        let m = manifest_for("6.0.0-beta.5", &V5);
        assert_eq!(m.builds.len(), 4);
        let json = serde_json::to_vec(&m).unwrap();
        let m = LauncherManifest::parse(&json).unwrap();
        let want = [V5[0], V5[3], V5[3], V5[5], V5[6]];
        for (t, w) in all().iter().zip(want) {
            assert_eq!(pick(Some(&m), &assets, t).map(|x| x.name.as_str()), Some(w), "{t:?} by the manifest");
            assert_eq!(pick(None, &assets, t).map(|x| x.name.as_str()), Some(w), "{t:?} by name");
        }
        // ARM Linux and Flatpak take nothing
        assert_eq!(pick(Some(&m), &assets, &this("linux", "arm64", Install::AppImage("/x/J.AppImage".into()))), None);
        assert_eq!(pick(None, &assets, &this("linux", "arm64", Install::AppImage("/x/J.AppImage".into()))), None);
        assert_eq!(pick(Some(&m), &assets, &this("linux", "x86_64", Install::Flatpak)), None);
    }

    #[test]
    fn old_releases_are_read_by_name() {
        // before beta 5: one exe and a Mac zip
        let assets = [a("jello-release.json"), a("jello-launcher-6.0.0-windows-x64.exe.sha256"), a("jello-launcher-6.0.0-windows-x64.exe"), a("jello-launcher-6.0.0-mac.zip")];
        assert_eq!(pick(None, &assets, &all()[0]).map(|x| x.name.as_str()), Some("jello-launcher-6.0.0-windows-x64.exe"));
        assert_eq!(pick(None, &assets, &all()[1]).map(|x| x.name.as_str()), Some("jello-launcher-6.0.0-mac.zip"));
        assert_eq!(pick(None, &assets, &all()[3]), None);
        // what an old Windows launcher does with a beta 5 release (substring "windows", not .sha256): still the exe
        let old = V5.iter().find(|n| n.starts_with("jello-launcher") && n.contains("windows") && !n.ends_with(".sha256"));
        assert_eq!(old, Some(&V5[0]));
    }

    #[test]
    fn manifest_checks() {
        assert!(LauncherManifest::parse(br#"{"schema":"jello-launcher/2","version":"1","builds":[]}"#).is_none());
        assert!(LauncherManifest::parse(br#"{"schema":"jello-launcher/1","version":"1","builds":[{"os":"linux","arch":"x86_64","kind":"tar","asset":"../x"}]}"#).is_none());
        let m = LauncherManifest::parse(br#"{"schema":"jello-launcher/1","version":"6.0.0-beta.5","builds":[{"os":"macos","arch":"universal","kind":"app-zip","asset":"j.zip","min":"11.0"}]}"#).unwrap();
        assert_eq!(m.builds[0].min.as_deref(), Some("11.0"));
        // as make-release.ps1 writes it (ConvertTo-Json: indented, "min": null)
        let ps = "{\r\n  \"schema\": \"jello-launcher/1\",\r\n  \"version\": \"6.0.0-beta.5\",\r\n  \"builds\": [\r\n    {\r\n      \"os\": \"windows\",\r\n      \"arch\": \"x86_64\",\r\n      \"kind\": \"exe\",\r\n      \"asset\": \"jello-launcher-6.0.0-beta.5-windows-x64.exe\",\r\n      \"min\": null\r\n    }\r\n  ]\r\n}\n";
        let w = LauncherManifest::parse(ps.as_bytes()).unwrap();
        assert_eq!(w.build_for(&all()[0]).map(|b| b.asset.as_str()), Some("jello-launcher-6.0.0-beta.5-windows-x64.exe"));
        assert_eq!(w.builds[0].min, None);
        // a manifest that lists no build for this computer: nothing, even if a name would match
        let assets = [a("jello-launcher-6.0.0-beta.5-windows-x64.exe")];
        assert_eq!(pick(Some(&m), &assets, &all()[0]), None);
    }

    #[test]
    fn what_kind_of_install() {
        let mac = Path::new("/Applications/Jello.app/Contents/MacOS/jello-launcher");
        assert_eq!(install_of("macos", mac, None, false), Install::MacApp("/Applications/Jello.app".into()));
        assert_eq!(install_of("macos", Path::new("/Users/n/dev/target/release/jello-launcher"), None, false), Install::MacBinary("/Users/n/dev/target/release/jello-launcher".into()));
        let inner = Path::new("/tmp/.mount_JelloXy/usr/bin/jello-launcher");
        assert_eq!(install_of("linux", inner, Some("/home/n/Jello.AppImage".into()), false), Install::AppImage("/home/n/Jello.AppImage".into()));
        assert_eq!(install_of("linux", inner, Some("relative.AppImage".into()), false), Install::Binary(inner.into()));
        assert_eq!(install_of("linux", inner, None, true), Install::Flatpak);
        assert_eq!(install_of("windows", Path::new("C:/J/Jello.exe"), None, false), Install::Exe("C:/J/Jello.exe".into()));
        assert_eq!(bundle_of(Path::new("/x/Jello.app/Contents/Resources/jello-launcher")), None);
    }

    #[test]
    fn where_it_cannot_update_itself() {
        let yes = |_: &Path| true;
        let no = |_: &Path| false;
        let app = |p: &str| Install::MacApp(p.into());
        assert_eq!(blocked_for(&app("/Applications/Jello.app"), &yes), None);
        assert_eq!(blocked_for(&app("/Volumes/Jello/Jello.app"), &no), Some(Blocked::DiskImage));
        // an external drive that can be written is fine
        assert_eq!(blocked_for(&app("/Volumes/Games/Jello.app"), &yes), None);
        assert_eq!(blocked_for(&app("/private/var/folders/x/T/AppTranslocation/ABC/d/Jello.app"), &yes), Some(Blocked::Translocated));
        assert_eq!(blocked_for(&app("/Applications/Jello.app"), &no), Some(Blocked::ReadOnly("/Applications".into())));
        assert_eq!(blocked_for(&Install::AppImage("/opt/Jello/Jello.AppImage".into()), &no), Some(Blocked::ReadOnly("/opt/Jello".into())));
        assert_eq!(blocked_for(&Install::Flatpak, &yes), Some(Blocked::Flatpak));
        assert_eq!(blocked_for(&Install::Exe("C:/Program Files/Jello/Jello.exe".into()), &no), None);
        let d = std::env::temp_dir();
        assert!(writable(&d));
        assert!(!writable(&d.join("jello-no-such-folder-here")));
    }

    #[test]
    fn platform_lines() {
        let t = all();
        assert_eq!(t[0].platform_line(), "Windows");
        assert_eq!(t[1].platform_line(), "macOS · Apple silicon and Intel");
        assert_eq!(t[3].platform_line(), "Linux · AppImage");
        assert_eq!(t[4].platform_line(), "Linux · x86_64");
        assert_eq!(This::example("macos").platform_line(), t[1].platform_line());
        assert_eq!(This::example("linux").platform_line(), t[3].platform_line());
        assert_eq!(
            blocked_sentence(&Blocked::ReadOnly("/opt/Jello".into()), "linux"),
            "/opt/Jello is read-only for you. Move Jello into its folder to get updates."
        );
        assert_eq!(blocked_sentence(&Blocked::DiskImage, "macos"), "It is running from the disk image. Move it to Applications and updates work again.");
    }

    #[test]
    fn bundle_id_from_info_plist() {
        let xml = "<plist><dict>\n<key>CFBundleName</key><string>Jello</string>\n<key>CFBundleIdentifier</key>\n\t<string>prod.meav.jello</string>\n</dict></plist>";
        assert_eq!(plist_bundle_id(xml).as_deref(), Some(BUNDLE_ID));
        assert_eq!(plist_bundle_id("<key>CFBundleIdentifier</key><key>x</key><string>evil</string>"), None);
        assert_eq!(plist_bundle_id("<dict></dict>"), None);
        // the template the release build fills in
        let tpl = include_str!("../../../release/mac/Info.plist");
        assert_eq!(plist_bundle_id(tpl).as_deref(), Some(BUNDLE_ID));
    }
}
