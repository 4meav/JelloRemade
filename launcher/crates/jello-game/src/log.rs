//! Game console lines: log4j (`[12:34:56] [Render thread/INFO]: msg`) and Fabric
//! (`[12:34:56] [main/INFO] (FabricLoader) msg`) formats, plus stack-trace continuation lines.
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum Level {
    Trace,
    Debug,
    Info,
    Warn,
    Error,
    Fatal,
}

impl Level {
    pub fn parse(s: &str) -> Option<Level> {
        Some(match s.to_ascii_uppercase().as_str() {
            "TRACE" => Level::Trace,
            "DEBUG" => Level::Debug,
            "INFO" => Level::Info,
            "WARN" | "WARNING" => Level::Warn,
            "ERROR" => Level::Error,
            "FATAL" => Level::Fatal,
            _ => return None,
        })
    }
    pub fn as_str(self) -> &'static str {
        match self {
            Level::Trace => "TRACE",
            Level::Debug => "DEBUG",
            Level::Info => "INFO",
            Level::Warn => "WARN",
            Level::Error => "ERROR",
            Level::Fatal => "FATAL",
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct LogLine {
    /// `HH:MM:SS` as printed by the game; `None` on continuation lines.
    pub time: Option<String>,
    pub level: Level,
    /// The thread (`Render thread`, `main`).
    pub source: Option<String>,
    /// The logger in parentheses, if the line has one (`FabricLoader`).
    pub logger: Option<String>,
    pub message: String,
    /// Part of the previous entry (stack trace, multi-line message).
    pub continuation: bool,
}

fn is_time(s: &str) -> bool {
    let b = s.as_bytes();
    b.len() == 8 && b[2] == b':' && b[5] == b':' && b.iter().enumerate().all(|(i, c)| i == 2 || i == 5 || c.is_ascii_digit())
}

fn parse_header(raw: &str) -> Option<LogLine> {
    let rest = raw.strip_prefix('[')?;
    let (time, rest) = rest.split_once("] ")?;
    if !is_time(time) {
        return None;
    }
    let rest = rest.strip_prefix('[')?;
    let (tl, rest) = rest.split_once(']')?;
    let (thread, level) = tl.rsplit_once('/')?;
    let level = Level::parse(level)?;
    let rest = rest.strip_prefix(':').unwrap_or(rest);
    let rest = rest.strip_prefix(' ').unwrap_or(rest);
    let (logger, message) = match rest.strip_prefix('(').and_then(|r| r.split_once(") ")) {
        Some((l, m)) if !l.contains(' ') => (Some(l.to_string()), m),
        _ => (None, rest),
    };
    Some(LogLine {
        time: Some(time.to_string()),
        level,
        source: Some(thread.to_string()),
        logger,
        message: message.to_string(),
        continuation: false,
    })
}

/// Stateless parse. A line without a log header comes back as `continuation: true` with a
/// placeholder `Info` level; use [`LogParser`] to inherit the previous entry's level.
pub fn parse_log_line(raw: &str) -> LogLine {
    let raw = raw.trim_end_matches(['\r', '\n']);
    parse_header(raw).unwrap_or_else(|| LogLine {
        time: None,
        level: Level::Info,
        source: None,
        logger: None,
        message: raw.to_string(),
        continuation: true,
    })
}

fn looks_like_trace_continuation(s: &str) -> bool {
    s.starts_with(char::is_whitespace)
        || s.starts_with("Caused by:")
        || s.starts_with("Suppressed:")
        || (s.starts_with("... ") && s.ends_with(" more"))
}

/// One per output stream: carries the previous entry's level to continuation lines.
#[derive(Debug)]
pub struct LogParser {
    stderr: bool,
    prev: Option<(Level, Option<String>)>,
}

impl LogParser {
    pub fn new(stderr: bool) -> Self {
        Self { stderr, prev: None }
    }

    pub fn push(&mut self, raw: &str) -> LogLine {
        let raw = raw.trim_end_matches(['\r', '\n']);
        if let Some(l) = parse_header(raw) {
            self.prev = Some((l.level, l.source.clone()));
            return l;
        }
        let continues = looks_like_trace_continuation(raw) || (!self.stderr && self.prev.is_some());
        if continues
            && let Some((level, source)) = self.prev.clone() {
                return LogLine { time: None, level, source, logger: None, message: raw.to_string(), continuation: true };
            }
        // A fresh entry with no header (JVM warnings, uncaught exceptions on stderr).
        let level = if raw.starts_with("WARNING") {
            Level::Warn
        } else if self.stderr {
            Level::Error
        } else {
            Level::Info
        };
        self.prev = Some((level, None));
        LogLine { time: None, level, source: None, logger: None, message: raw.to_string(), continuation: false }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn log4j_format() {
        let l = parse_log_line("[18:02:24] [Render thread/INFO]: Setting user: Steve");
        assert_eq!(l.time.as_deref(), Some("18:02:24"));
        assert_eq!(l.level, Level::Info);
        assert_eq!(l.source.as_deref(), Some("Render thread"));
        assert_eq!(l.logger, None);
        assert_eq!(l.message, "Setting user: Steve");
        assert!(!l.continuation);
    }

    #[test]
    fn fabric_format() {
        let l = parse_log_line("[18:02:24] [main/WARN] (FabricLoader/Mixin) Mod foo is old\r\n");
        assert_eq!(l.level, Level::Warn);
        assert_eq!(l.source.as_deref(), Some("main"));
        assert_eq!(l.logger.as_deref(), Some("FabricLoader/Mixin"));
        assert_eq!(l.message, "Mod foo is old");
    }

    #[test]
    fn thread_names_with_slashes_and_digits() {
        let l = parse_log_line("[01:02:03] [Worker-Main-12/ERROR]: boom");
        assert_eq!(l.level, Level::Error);
        assert_eq!(l.source.as_deref(), Some("Worker-Main-12"));
    }

    #[test]
    fn message_starting_with_paren_but_no_logger() {
        let l = parse_log_line("[01:02:03] [main/INFO]: (not a logger) text");
        assert_eq!(l.logger, None);
        assert_eq!(l.message, "(not a logger) text");
    }

    #[test]
    fn continuation_inherits_level() {
        let mut p = LogParser::new(false);
        p.push("[18:02:24] [Render thread/ERROR]: Exception in render loop");
        let a = p.push("java.lang.NullPointerException: x");
        let b = p.push("\tat foo.Bar.baz(Bar.java:1)");
        for l in [a, b] {
            assert!(l.continuation);
            assert_eq!(l.level, Level::Error);
            assert_eq!(l.source.as_deref(), Some("Render thread"));
            assert_eq!(l.time, None);
        }
    }

    #[test]
    fn stderr_headerless_starts_new_entry() {
        let mut p = LogParser::new(true);
        p.push("[18:02:24] [main/INFO]: hi");
        let l = p.push("Exception in thread \"main\" java.lang.Error");
        assert!(!l.continuation);
        assert_eq!(l.level, Level::Error);
        let t = p.push("\tat a.B.c(B.java:2)");
        assert!(t.continuation);
        assert_eq!(t.level, Level::Error);
        let w = LogParser::new(true).push("WARNING: A restricted method was called");
        assert_eq!(w.level, Level::Warn);
    }

    #[test]
    fn stateless_unknown_is_continuation() {
        let l = parse_log_line("\tat a.B.c(B.java:2)");
        assert!(l.continuation);
    }
}
