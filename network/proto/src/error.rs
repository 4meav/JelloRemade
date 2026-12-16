use serde::{Deserialize, Serialize};

use crate::sync::SyncItem;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ErrorCode {
    BadRequest,
    Unauthorized,
    TokenExpired,
    SessionRevoked,
    ChallengeExpired,
    MojangRejected,
    Forbidden,
    Banned,
    Muted,
    NotFriends,
    SyncOff,
    NotFound,
    Conflict,
    PartyFull,
    UploadMissing,
    VersionConflict,
    PayloadTooLarge,
    QuotaExceeded,
    PreconditionRequired,
    RateLimited,
    Internal,
    FeatureDisabled,
    MojangUnavailable,
    Unavailable,
    /// A code this build does not know.
    #[serde(other)]
    Unknown,
}

impl ErrorCode {
    /// The HTTP status the code is sent with.
    pub fn status(self) -> u16 {
        use ErrorCode::*;
        match self {
            BadRequest => 400,
            Unauthorized | TokenExpired | SessionRevoked | ChallengeExpired | MojangRejected => 401,
            Forbidden | Banned | Muted | NotFriends | SyncOff => 403,
            NotFound => 404,
            Conflict | PartyFull | UploadMissing => 409,
            VersionConflict => 412,
            PayloadTooLarge | QuotaExceeded => 413,
            PreconditionRequired => 428,
            RateLimited => 429,
            Internal | Unknown => 500,
            FeatureDisabled | MojangUnavailable | Unavailable => 503,
        }
    }

    /// Plain English, safe to show to the player.
    pub fn default_message(self) -> &'static str {
        use ErrorCode::*;
        match self {
            BadRequest => "That request was not understood.",
            Unauthorized => "Sign in to Jello Network first.",
            TokenExpired => "The session needs refreshing.",
            SessionRevoked => "This session was signed out. Sign in again.",
            ChallengeExpired => "Sign-in took too long. Try again.",
            MojangRejected => "Mojang could not confirm your Minecraft account.",
            Forbidden => "You can't do that.",
            Banned => "This account is banned from Jello Network.",
            Muted => "Messaging is paused for this account.",
            NotFriends => "You need to be friends to do that.",
            SyncOff => "Cloud sync is off.",
            NotFound => "Not found.",
            Conflict => "That doesn't fit the current state.",
            PartyFull => "The party is full.",
            UploadMissing => "The upload did not arrive.",
            VersionConflict => "The cloud copy changed on another PC.",
            PayloadTooLarge => "That is too large.",
            QuotaExceeded => "Cloud storage is full.",
            PreconditionRequired => "An If-Match header is required.",
            RateLimited => "Too many requests. Wait a moment.",
            Internal | Unknown => "Something went wrong.",
            FeatureDisabled => "This feature is paused.",
            MojangUnavailable => "Mojang's session server is not answering. Try again soon.",
            Unavailable => "Jello Network is not available right now.",
        }
    }
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct ApiError {
    pub code: ErrorCode,
    pub message: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub retry_after_ms: Option<u64>,
}

/// The body of every non-2xx answer.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct ErrorBody {
    pub error: ApiError,
    /// Only with `version_conflict`: what the cloud holds now (`null` when it was deleted).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub current: Option<Option<SyncItem>>,
}
