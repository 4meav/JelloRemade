use axum::Json;
use axum::http::{HeaderValue, StatusCode, header};
use axum::response::{IntoResponse, Response};
use jello_network_proto::error::{ApiError, ErrorBody, ErrorCode};
use jello_network_proto::sync::SyncItem;

#[derive(Debug)]
pub struct Error {
    pub code: ErrorCode,
    pub message: Option<String>,
    pub retry_after_ms: Option<u64>,
    /// Only for `version_conflict`.
    pub current: Option<Option<SyncItem>>,
}

pub type Result<T> = std::result::Result<T, Error>;

impl Error {
    pub fn new(code: ErrorCode) -> Self {
        Error {
            code,
            message: None,
            retry_after_ms: None,
            current: None,
        }
    }

    pub fn msg(code: ErrorCode, message: impl Into<String>) -> Self {
        Error {
            message: Some(message.into()),
            ..Error::new(code)
        }
    }

    pub fn bad(message: impl Into<String>) -> Self {
        Error::msg(ErrorCode::BadRequest, message)
    }

    pub fn not_found() -> Self {
        Error::new(ErrorCode::NotFound)
    }

    pub fn limited(retry_after_ms: u64) -> Self {
        Error {
            retry_after_ms: Some(retry_after_ms.max(1)),
            ..Error::new(ErrorCode::RateLimited)
        }
    }

    pub fn version_conflict(current: Option<SyncItem>) -> Self {
        Error {
            current: Some(current),
            ..Error::new(ErrorCode::VersionConflict)
        }
    }

    /// Logs the cause and answers `internal`: the client never sees it.
    pub fn internal(cause: impl std::fmt::Display) -> Self {
        tracing::error!("internal error: {cause}");
        Error::new(ErrorCode::Internal)
    }

    pub fn text(&self) -> String {
        self.message
            .clone()
            .unwrap_or_else(|| self.code.default_message().to_string())
    }
}

impl From<ErrorCode> for Error {
    fn from(code: ErrorCode) -> Self {
        Error::new(code)
    }
}

impl From<sqlx::Error> for Error {
    fn from(e: sqlx::Error) -> Self {
        match &e {
            sqlx::Error::Io(_) | sqlx::Error::PoolTimedOut | sqlx::Error::PoolClosed | sqlx::Error::Tls(_) => {
                tracing::warn!("database unavailable: {e}");
                Error::new(ErrorCode::Unavailable)
            }
            // Two requests raced for the same row, or a row it points at just went away.
            sqlx::Error::Database(d) if d.is_unique_violation() || d.is_foreign_key_violation() => {
                Error::new(ErrorCode::Conflict)
            }
            _ => Error::internal(e),
        }
    }
}

impl IntoResponse for Error {
    fn into_response(self) -> Response {
        let status = StatusCode::from_u16(self.code.status()).unwrap_or(StatusCode::INTERNAL_SERVER_ERROR);
        let body = ErrorBody {
            error: ApiError {
                code: self.code,
                message: self.text(),
                retry_after_ms: self.retry_after_ms,
            },
            current: self.current,
        };
        let mut response = (status, Json(body)).into_response();
        if let Some(ms) = self.retry_after_ms {
            response
                .headers_mut()
                .insert(header::RETRY_AFTER, HeaderValue::from(ms.div_ceil(1000)));
        }
        response
    }
}
