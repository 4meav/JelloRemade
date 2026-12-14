use std::path::PathBuf;

#[derive(Debug, thiserror::Error)]
pub enum Error {
    #[error("i/o error: {0}")]
    Io(#[from] std::io::Error),
    #[error("network error: {0}")]
    Http(#[from] reqwest::Error),
    #[error("bad json: {0}")]
    Json(#[from] serde_json::Error),
    #[error("{url} answered HTTP {status}")]
    Status { url: String, status: u16 },
    #[error("checksum mismatch for {path}: expected {expected}, got {actual}")]
    Sha1Mismatch {
        path: PathBuf,
        expected: String,
        actual: String,
    },
    #[error("size mismatch for {path}: expected {expected} bytes, got {actual}")]
    SizeMismatch {
        path: PathBuf,
        expected: u64,
        actual: u64,
    },
    #[error("{0} not found")]
    NotFound(String),
    #[error("java: {0}")]
    Java(String),
    #[error("{0}")]
    Other(String),
}

pub type Result<T> = std::result::Result<T, Error>;

impl Error {
    /// Worth another attempt (network trouble, truncated or corrupt download).
    pub(crate) fn retryable(&self) -> bool {
        match self {
            Error::Http(_) | Error::Io(_) | Error::Sha1Mismatch { .. } | Error::SizeMismatch { .. } => true,
            Error::Status { status, .. } => *status >= 500 || *status == 408 || *status == 429 || *status == 416,
            _ => false,
        }
    }
}
