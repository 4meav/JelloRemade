//! Data layer for the Jello Launcher: folder layout, settings, profiles, run logs,
//! the skin library, the screenshot index and mod lists.
//!
//! No UI and no network. Everything is plain files under one root (see [`Paths`]),
//! written atomically, and loaded tolerantly so a hand-edited or half-written file
//! never stops the launcher from starting.

mod error;
pub mod folder;
mod fsutil;
pub mod i18n;
pub mod install;
pub mod mods;
pub mod paths;
pub mod plugins;
pub mod profile;
pub mod runlog;
pub mod screenshots;
pub mod settings;
pub mod skins;
pub mod version_move;
pub mod versions;

pub use error::{Error, Result};
pub use folder::{JELLO_DIR, OLD_JELLO_DIR, jello_dir};
pub use mods::{BUILTIN_MODS, BuiltinMod, BuiltinModState, EXCLUSIVE_MODS, ModList, UserMod, excluded_by, jar_icon, minecraft_dependency};
pub use paths::Paths;
pub use plugins::{Choice, ConfigRead, Hold, Incompatible, PendingChanges, PluginApi, PluginMeta, PluginRun, RunState, StateFile};
pub use profile::{
    Client, Graphics, MEMORY_MAX_MB, MEMORY_MIN_MB, MEMORY_STEP_MB, MEMORY_SUGGEST_MAX_MB,
    MEMORY_SUGGEST_MIN_MB, PALETTE, Profile, ProfileStore, Sharing,
};
pub use runlog::{
    Level, LevelCounts, RUNS_KEPT, RunLine, RunLogStore, RunOutcome, RunRecord, RunWriter,
};
pub use screenshots::{Screenshot, ScreenshotIndex};
pub use settings::{
    GeneralSettings, GameSettings, Glass, JavaSettings, Motion, Settings, UpdateChannel,
    UpdateSettings, WhilePlaying, WindowMode,
};
pub use skins::{Skin, SkinLibrary, SkinModel};
pub use version_move::{MovePlan, WorldBackup};
pub use versions::{DEFAULT_VERSION, LEGACY_VERSION, MINECRAFT_VERSIONS};
