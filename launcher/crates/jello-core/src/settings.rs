use std::path::PathBuf;

use serde::{Deserialize, Serialize};

use crate::error::Result;
use crate::fsutil::{load_tolerant, write_json_atomic};
use crate::paths::Paths;
use crate::profile::{MEMORY_MAX_MB, MEMORY_MIN_MB};

/// What the launcher does once the game starts.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum WhilePlaying {
    #[default]
    Hide,
    Close,
    StayOpen,
}

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Glass {
    #[default]
    Clear,
    Tinted,
}

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Motion {
    #[default]
    Full,
    Reduced,
}

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum WindowMode {
    #[default]
    Window,
    FullScreen,
}

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum UpdateChannel {
    #[default]
    Stable,
    Beta,
}

/// Settings > General.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct GeneralSettings {
    pub while_playing: WhilePlaying,
    pub glass: Glass,
    pub motion: Motion,
    /// "Open Jello when your computer starts" (starts hidden in the tray).
    pub start_with_computer: bool,
    /// Language tag such as "en"; empty follows the system.
    pub language: String,
    /// The old "Game folder": where profile folders lived. Only an install from before the one Jello
    /// folder still uses it; moving into one folder brings those profiles in and clears it.
    pub game_folder: Option<PathBuf>,
    /// The "Jello now keeps everything in one folder" prompt was answered (moved, or Not now).
    pub one_folder_asked: bool,
}

impl Default for GeneralSettings {
    fn default() -> Self {
        GeneralSettings {
            while_playing: WhilePlaying::Hide,
            glass: Glass::Clear,
            motion: Motion::Full,
            start_with_computer: false,
            language: String::new(),
            game_folder: None,
            one_folder_asked: false,
        }
    }
}

/// Settings > Game.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct GameSettings {
    /// Memory for profiles that do not set their own.
    pub memory_mb: u32,
    pub window_mode: WindowMode,
    pub window_width: u32,
    pub window_height: u32,
    /// "Open Logs when the game starts".
    pub open_logs_on_start: bool,
}

impl Default for GameSettings {
    fn default() -> Self {
        GameSettings {
            memory_mb: 6 * 1024,
            window_mode: WindowMode::Window,
            window_width: 1280,
            window_height: 720,
            open_logs_on_start: false,
        }
    }
}

/// Settings > Java.
#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct JavaSettings {
    /// "Use my own Java". `None` uses the Java Jello includes for the version.
    pub custom_path: Option<PathBuf>,
    /// Extra JVM arguments; empty means "Default".
    pub args: String,
}

/// Settings > Updates.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct UpdateSettings {
    pub channel: UpdateChannel,
    /// "Update automatically": a quiet check once a day when the launcher starts, and the download
    /// that follows. Installing always waits for the user. (Was `background` before Jello 6.)
    #[serde(alias = "background")]
    pub auto_update: bool,
    /// Unix ms of the last finished check, automatic or not.
    pub last_checked: Option<i64>,
    /// The newest version whose "what's new" card was seen.
    pub seen_version: Option<String>,
    /// A version that was rolled back: not offered again until the user checks by hand.
    pub skipped_version: Option<String>,
}

impl Default for UpdateSettings {
    fn default() -> Self {
        UpdateSettings {
            channel: UpdateChannel::Stable,
            auto_update: true,
            last_checked: None,
            seen_version: None,
            skipped_version: None,
        }
    }
}

/// Everything on the Settings screen that is stored. The Accounts tab is owned by the
/// account store, and About has nothing to store.
#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct Settings {
    pub general: GeneralSettings,
    pub game: GameSettings,
    pub java: JavaSettings,
    pub updates: UpdateSettings,
}

const WINDOW_MIN: u32 = 320;
const WINDOW_MAX: u32 = 16384;

impl Settings {
    /// Load `settings.json`. Never fails: a missing file gives defaults, a file that is
    /// not JSON is moved to `settings.json.bad` and gives defaults, and any single
    /// field that is missing, unknown or the wrong type falls back to its default.
    pub fn load(paths: &Paths) -> Settings {
        let mut s: Settings = load_tolerant(&paths.settings_file());
        s.normalize();
        s
    }

    /// Save atomically (temp file, then rename).
    pub fn save(&self, paths: &Paths) -> Result<()> {
        let mut s = self.clone();
        s.normalize();
        write_json_atomic(&paths.settings_file(), &s)
    }

    /// Clamp values to what the screens allow.
    pub fn normalize(&mut self) {
        self.game.memory_mb = self.game.memory_mb.clamp(MEMORY_MIN_MB, MEMORY_MAX_MB);
        self.game.window_width = self.game.window_width.clamp(WINDOW_MIN, WINDOW_MAX);
        self.game.window_height = self.game.window_height.clamp(WINDOW_MIN, WINDOW_MAX);
        self.java.args = self.java.args.trim().to_string();
    }

    /// `Paths` that honour the "Game folder" setting.
    pub fn apply_to(&self, paths: &Paths) -> Paths {
        paths.clone().with_game_folder(self.general.game_folder.as_deref())
    }
}
