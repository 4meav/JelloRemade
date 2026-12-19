use std::fs;
use std::path::{Path, PathBuf};

use crate::error::{Error, IoContext, Result};
use crate::folder;
use crate::profile::{Profile, Sharing};

/// The folder layout under the data root:
///
/// ```text
/// <root>/
///   settings.json  profiles.json  accounts.json
///   game/                  versions, libraries, assets, runtimes (downloaded, safe to clear)
///   profiles/<id>/         one game folder per profile: mods/ resourcepacks/ screenshots/ saves/ ...
///   shared/mods/           mods used by every 26.3 profile whose Mods is "Shared"
///   shared/mods-26.4/      the same for 26.4.x (one folder per Minecraft release line, see `versions`)
///   shared/resourcepacks/  packs used by every profile whose Packs is "Shared"
///   logs/<id>/             run logs per profile
///   skins/                 skin library
///   trash/                 deleted profiles, skins and screenshots
///   temp/                  the game's temp files, emptied before each launch
///   secrets.dat            sign-ins, encrypted for this Windows user
///   jello-folder.json      marks the folder (see `install`)
/// ```
#[derive(Clone, Debug)]
pub struct Paths {
    root: PathBuf,
    profiles_override: Option<PathBuf>,
}

impl Paths {
    pub fn new(root: impl Into<PathBuf>) -> Self {
        Paths {
            root: root.into(),
            profiles_override: None,
        }
    }

    /// The Jello folder as [`crate::install::Probe`] finds it (`JELLO_HOME` first), else the default folder.
    pub fn from_env() -> Result<Self> {
        Self::from_probe(&crate::install::Probe::from_env())
    }

    pub(crate) fn from_probe(probe: &crate::install::Probe) -> Result<Self> {
        match probe.locate() {
            crate::install::Located::Fresh(d) => Ok(Self::new(d)),
            l => l.root().map(Self::new).ok_or(Error::NoDataDir),
        }
    }

    /// Settings' "Game folder": where the profile folders live. `None` = `<root>/profiles`.
    pub fn with_game_folder(mut self, folder: Option<&Path>) -> Self {
        self.profiles_override = folder.map(Path::to_path_buf);
        self
    }

    /// Create the top-level folders. Safe to call every start.
    pub fn ensure_layout(&self) -> Result<()> {
        for dir in [
            self.root.clone(),
            self.game_dir(),
            self.profiles_dir(),
            self.shared_mods_dir(),
            self.shared_packs_dir(),
            self.logs_dir(),
            self.skins_dir(),
        ] {
            fs::create_dir_all(&dir).at(&dir)?;
        }
        Ok(())
    }

    pub fn root(&self) -> &Path {
        &self.root
    }
    pub fn settings_file(&self) -> PathBuf {
        self.root.join("settings.json")
    }
    pub fn profiles_file(&self) -> PathBuf {
        self.root.join("profiles.json")
    }
    pub fn accounts_file(&self) -> PathBuf {
        self.root.join("accounts.json")
    }
    pub fn game_dir(&self) -> PathBuf {
        self.root.join("game")
    }
    pub fn profiles_dir(&self) -> PathBuf {
        self.profiles_override
            .clone()
            .unwrap_or_else(|| self.root.join("profiles"))
    }
    pub fn shared_mods_dir(&self) -> PathBuf {
        self.root.join("shared").join("mods")
    }
    pub fn shared_packs_dir(&self) -> PathBuf {
        self.root.join("shared").join("resourcepacks")
    }
    pub fn logs_dir(&self) -> PathBuf {
        self.root.join("logs")
    }
    pub fn skins_dir(&self) -> PathBuf {
        self.root.join("skins")
    }
    pub fn trash_dir(&self) -> PathBuf {
        self.root.join("trash")
    }
    /// The game's temp folder (`-Djava.io.tmpdir`): emptied before each launch, so font copies and
    /// unpacked native libraries stay in the Jello folder and don't pile up.
    pub fn temp_dir(&self) -> PathBuf {
        self.root.join("temp")
    }

    /// The profile's game folder (what `--gameDir` points at).
    pub fn profile_dir(&self, id: &str) -> PathBuf {
        self.profiles_dir().join(id)
    }
    /// Jello's own folder in the profile's game folder, for its Minecraft version (see [`crate::folder`]).
    pub fn jello_dir_for(&self, profile: &Profile) -> PathBuf {
        folder::jello_dir(&self.profile_dir(&profile.id), &profile.version)
    }
    pub fn profile_screenshots_dir(&self, id: &str) -> PathBuf {
        self.profile_dir(id).join("screenshots")
    }
    pub fn profile_logs_dir(&self, id: &str) -> PathBuf {
        self.logs_dir().join(id)
    }

    /// The mods folder the game should load for this profile: the shared one or its own, for its Minecraft version
    /// (`mods` for 26.3, `mods-26.4` for 26.4.x; see [`crate::versions`]).
    pub fn mods_dir_for(&self, profile: &Profile) -> PathBuf {
        self.mods_dir_of(&profile.id, profile.mods, &profile.version)
    }

    /// The mods folder a profile would use with this sharing and Minecraft version.
    pub fn mods_dir_of(&self, id: &str, sharing: Sharing, version: &str) -> PathBuf {
        let name = crate::versions::mods_folder_name(version);
        match sharing {
            Sharing::Shared => self.root.join("shared").join(name),
            Sharing::Own => self.profile_dir(id).join(name),
        }
    }

    /// The resource packs folder for this profile.
    pub fn packs_dir_for(&self, profile: &Profile) -> PathBuf {
        match profile.packs {
            Sharing::Shared => self.shared_packs_dir(),
            Sharing::Own => self.profile_dir(&profile.id).join("resourcepacks"),
        }
    }

    /// Bytes under `game/` (Settings > About > "Clear downloaded files").
    pub fn downloaded_size(&self) -> u64 {
        dir_size(&self.game_dir())
    }

    /// Delete everything under `game/`. Only downloaded files live there, and they
    /// download again when needed. Profiles, skins and logs are untouched.
    pub fn clear_downloaded_files(&self) -> Result<()> {
        let dir = self.game_dir();
        if !dir.exists() {
            return Ok(());
        }
        for entry in fs::read_dir(&dir).at(&dir)? {
            let path = entry.at(&dir)?.path();
            if path.is_dir() {
                fs::remove_dir_all(&path).at(&path)?;
            } else {
                fs::remove_file(&path).at(&path)?;
            }
        }
        Ok(())
    }
}

fn dir_size(dir: &Path) -> u64 {
    let Ok(rd) = fs::read_dir(dir) else { return 0 };
    rd.flatten()
        .map(|e| match e.metadata() {
            Ok(m) if m.is_dir() => dir_size(&e.path()),
            Ok(m) => m.len(),
            Err(_) => 0,
        })
        .sum()
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::ffi::OsString;

    #[test]
    fn jello_home_wins_then_default_folder() {
        use crate::install::Probe;
        let p = Paths::from_probe(&Probe { env_home: Some("X:/custom".into()), ..Probe::default() }).unwrap();
        assert_eq!(p.root(), Path::new("X:/custom"));
        for unset in [None, Some(OsString::new())] {
            let probe = Probe { env_home: unset, default: Some("Y:/Jello".into()), ..Probe::default() };
            assert_eq!(Paths::from_probe(&probe).unwrap().root(), Path::new("Y:/Jello"));
        }
    }
}
