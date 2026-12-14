use std::fs::{self, File, OpenOptions};
use std::io::{BufRead, BufReader, Write};
use std::path::PathBuf;

use serde::{Deserialize, Serialize};

use crate::error::{Error, IoContext, Result};
use crate::fsutil::{load_tolerant, now_ms, write_json_atomic};
use crate::paths::Paths;

/// How many runs per profile are kept; older ones are pruned when a new run starts.
pub const RUNS_KEPT: usize = 10;

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "UPPERCASE")]
pub enum Level {
    Debug,
    Warn,
    Error,
    /// Also what an unknown level name reads back as.
    #[default]
    #[serde(other)]
    Info,
}

impl Level {
    pub fn as_str(self) -> &'static str {
        match self {
            Level::Debug => "DEBUG",
            Level::Info => "INFO",
            Level::Warn => "WARN",
            Level::Error => "ERROR",
        }
    }
}

/// One line of game output, as the Logs screen shows it.
#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct RunLine {
    /// "21:14:02"; empty for continuation lines.
    pub time: String,
    pub level: Level,
    pub source: String,
    pub message: String,
    /// Indented follow-on line of the previous one (a stack trace line).
    pub continuation: bool,
}

impl RunLine {
    /// "Find in log": matches source or message, case-insensitively. An empty query
    /// matches everything.
    pub fn matches(&self, query: &str) -> bool {
        let q = query.trim().to_lowercase();
        q.is_empty() || format!("{} {}", self.source, self.message).to_lowercase().contains(&q)
    }

    /// The line as plain text, for "Copy all".
    pub fn to_text(&self) -> String {
        if self.continuation {
            format!("    {}", self.message)
        } else {
            format!("{} {} {} {}", self.time, self.level.as_str(), self.source, self.message)
        }
    }
}

/// The counts on the All / Warnings / Errors tabs (continuation lines are not counted).
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct LevelCounts {
    pub all: usize,
    pub warnings: usize,
    pub errors: usize,
}

impl LevelCounts {
    pub fn of(lines: &[RunLine]) -> Self {
        let mut c = LevelCounts::default();
        for l in lines.iter().filter(|l| !l.continuation) {
            c.all += 1;
            match l.level {
                Level::Warn => c.warnings += 1,
                Level::Error => c.errors += 1,
                _ => {}
            }
        }
        c
    }
}

/// One game run, as stored in the profile's index.
#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct RunRecord {
    /// `run-<start ms>`; also the log file's stem.
    pub id: String,
    pub profile_id: String,
    pub started_ms: i64,
    /// `None` while running, or if the launcher died before the game ended.
    pub ended_ms: Option<i64>,
    pub exit_code: Option<i32>,
    pub crashed: bool,
    pub crash_report: Option<PathBuf>,
    /// "Most likely cause: ..." when the game lane worked one out.
    pub likely_cause: Option<String>,
}

impl RunRecord {
    pub fn running(&self) -> bool {
        self.ended_ms.is_none()
    }
    pub fn duration_ms(&self) -> Option<i64> {
        self.ended_ms.map(|e| (e - self.started_ms).max(0))
    }
}

/// How a run ended.
#[derive(Clone, Debug, Default)]
pub struct RunOutcome {
    pub exit_code: Option<i32>,
    pub crashed: bool,
    pub crash_report: Option<PathBuf>,
    pub likely_cause: Option<String>,
}

#[derive(Default, Serialize, Deserialize)]
#[serde(default)]
struct Index {
    /// Newest first.
    runs: Vec<RunRecord>,
}

/// Run logs under `logs/<profile id>/`: `run-<ms>.jsonl` (one JSON [`RunLine`] per line)
/// and `index.json`.
pub struct RunLogStore {
    paths: Paths,
}

impl RunLogStore {
    pub fn new(paths: &Paths) -> Self {
        RunLogStore { paths: paths.clone() }
    }

    fn index_path(&self, profile_id: &str) -> PathBuf {
        self.paths.profile_logs_dir(profile_id).join("index.json")
    }

    fn log_path(&self, profile_id: &str, run_id: &str) -> PathBuf {
        self.paths.profile_logs_dir(profile_id).join(format!("{run_id}.jsonl"))
    }

    fn load_index(&self, profile_id: &str) -> Index {
        load_tolerant(&self.index_path(profile_id))
    }

    /// Start a run now. Older runs beyond [`RUNS_KEPT`] (counting this one) are pruned.
    pub fn begin(&self, profile_id: &str) -> Result<RunWriter> {
        self.begin_at(profile_id, now_ms())
    }

    pub fn begin_at(&self, profile_id: &str, started_ms: i64) -> Result<RunWriter> {
        let dir = self.paths.profile_logs_dir(profile_id);
        fs::create_dir_all(&dir).at(&dir)?;
        let mut index = self.load_index(profile_id);
        let mut id = format!("run-{started_ms}");
        let mut n = 2;
        while self.log_path(profile_id, &id).exists() || index.runs.iter().any(|r| r.id == id) {
            id = format!("run-{started_ms}-{n}");
            n += 1;
        }
        let path = self.log_path(profile_id, &id);
        let file = OpenOptions::new().create_new(true).append(true).open(&path).at(&path)?;
        let record = RunRecord {
            id,
            profile_id: profile_id.to_string(),
            started_ms,
            ..RunRecord::default()
        };
        index.runs.insert(0, record.clone());
        for old in index.runs.split_off(RUNS_KEPT.min(index.runs.len())) {
            let _ = fs::remove_file(self.log_path(profile_id, &old.id));
        }
        write_json_atomic(&self.index_path(profile_id), &index)?;
        Ok(RunWriter {
            store: RunLogStore::new(&self.paths),
            record,
            file,
        })
    }

    /// Newest first.
    pub fn list(&self, profile_id: &str) -> Vec<RunRecord> {
        self.load_index(profile_id).runs
    }

    /// All lines of a run. Lines that cannot be read are skipped.
    pub fn read(&self, profile_id: &str, run_id: &str) -> Result<Vec<RunLine>> {
        self.read_from(profile_id, run_id, 0)
    }

    /// Lines from line number `from` on (0-based). For following a live run: call again
    /// with `from` = the number of lines already shown.
    pub fn read_from(&self, profile_id: &str, run_id: &str, from: usize) -> Result<Vec<RunLine>> {
        let path = self.log_path(profile_id, run_id);
        if !path.is_file() {
            return Err(Error::NotFound(format!("run {run_id}")));
        }
        let file = File::open(&path).at(&path)?;
        Ok(BufReader::new(file)
            .lines()
            .skip(from)
            .filter_map(|l| serde_json::from_str(&l.ok()?).ok())
            .collect())
    }

    /// Path of a run's log file, for "Show in folder".
    pub fn file_of(&self, profile_id: &str, run_id: &str) -> PathBuf {
        self.log_path(profile_id, run_id)
    }
}

/// Appends lines to a run's log while the game runs. Every line is written straight
/// through to the file, so a reader (or a crash) sees all lines up to the last one.
pub struct RunWriter {
    store: RunLogStore,
    record: RunRecord,
    file: File,
}

impl RunWriter {
    pub fn record(&self) -> &RunRecord {
        &self.record
    }

    pub fn append(&mut self, line: &RunLine) -> Result<()> {
        let mut buf = serde_json::to_vec(line).map_err(|source| Error::Json {
            path: self.path(),
            source,
        })?;
        buf.push(b'\n');
        let path = self.path();
        self.file.write_all(&buf).at(&path)
    }

    fn path(&self) -> PathBuf {
        self.store.log_path(&self.record.profile_id, &self.record.id)
    }

    /// Record how the run ended. Returns the final record.
    pub fn finish(self, outcome: RunOutcome) -> Result<RunRecord> {
        self.finish_at(outcome, now_ms())
    }

    pub fn finish_at(mut self, outcome: RunOutcome, ended_ms: i64) -> Result<RunRecord> {
        self.record.ended_ms = Some(ended_ms);
        self.record.exit_code = outcome.exit_code;
        self.record.crashed = outcome.crashed;
        self.record.crash_report = outcome.crash_report;
        self.record.likely_cause = outcome.likely_cause;
        let pid = self.record.profile_id.clone();
        let mut index = self.store.load_index(&pid);
        // The run may have been pruned by newer runs; then there is nothing to update.
        if let Some(slot) = index.runs.iter_mut().find(|r| r.id == self.record.id) {
            *slot = self.record.clone();
            write_json_atomic(&self.store.index_path(&pid), &index)?;
        }
        Ok(self.record)
    }
}
