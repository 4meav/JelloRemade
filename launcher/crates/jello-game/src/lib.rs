//! Install and launch Minecraft + Fabric + the Jello mod.
//!
//! ```ignore
//! let spec = InstallSpec::new(root, "26.3", profile_dir);
//! let prepared = Installer::prepare(&spec, |p| println!("{:?}", p)).await?;
//! let mut game = launch(&LaunchSpec::new(prepared, Auth::offline("Dev"), 4096))?;
//! while let Some(line) = game.lines().recv().await { /* ... */ }
//! let exit = game.wait().await?;
//! ```
mod crash;
pub mod download;
mod error;
mod install;
mod launch;
mod log;
#[cfg(any(test, feature = "mock"))]
pub mod mock;
pub mod model;
mod paths;
mod rules;

pub use error::{Error, Result};
pub use install::{Endpoints, FabricApi, InstallSpec, Installer, JavaChoice, LIBRARY_RECORD, Prepared, library_path, read_library_record, write_library_record};
pub use launch::{Auth, ExitInfo, GameProcess, LaunchSpec, build_args, launch};
pub use log::{Level, LogLine, LogParser, parse_log_line};
pub use paths::{GamePaths, default_root};
pub use rules::{Features, OsInfo};

/// Matches the four rows of the Launching screen.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum Step {
    /// Resolving versions and checking what is on disk (done/total in files).
    CheckingFiles,
    /// Client jar, libraries, assets (done/total in bytes).
    GameFiles,
    /// Mojang's Java runtime (done/total in bytes; 0/0 when already present or user-supplied).
    Java,
    /// Handing over to the game process.
    Starting,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Progress {
    pub step: Step,
    pub done: u64,
    pub total: u64,
}

impl Progress {
    /// 0.0..=1.0; an empty step counts as finished.
    pub fn fraction(&self) -> f32 {
        if self.total == 0 { 1.0 } else { (self.done as f64 / self.total as f64).min(1.0) as f32 }
    }
}
