use std::fmt;
use std::time::{Instant, SystemTime};

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "lowercase")]
pub enum AccountKind {
    #[default]
    Microsoft,
}

/// A saved account. Holds no secrets; the refresh token lives in the [`SecretStore`](crate::SecretStore).
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Account {
    /// Stable key for the account list and the secret store. Equal to `uuid`.
    pub id: String,
    /// Minecraft player name at the time of the last sign-in.
    pub name: String,
    /// Minecraft profile UUID, 32 hex digits without dashes.
    pub uuid: String,
    #[serde(default)]
    pub kind: AccountKind,
}

impl Account {
    pub fn from_session(session: &Session) -> Self {
        Account {
            id: session.uuid.clone(),
            name: session.name.clone(),
            uuid: session.uuid.clone(),
            kind: AccountKind::Microsoft,
        }
    }
}

/// What the sign-in screen shows: "open `verification_uri` and type `user_code`".
#[derive(Clone)]
pub struct DeviceCode {
    pub user_code: String,
    pub verification_uri: String,
    /// Seconds from the moment it was issued.
    pub expires_in: u64,
    /// Seconds between polls.
    pub interval: u64,
    pub(crate) device_code: String,
    pub(crate) deadline: Instant,
}

impl fmt::Debug for DeviceCode {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.debug_struct("DeviceCode")
            .field("user_code", &self.user_code)
            .field("verification_uri", &self.verification_uri)
            .field("expires_in", &self.expires_in)
            .field("interval", &self.interval)
            .field("device_code", &"<redacted>")
            .finish()
    }
}

/// A live Minecraft session, ready to pass to the game.
#[derive(Clone)]
pub struct Session {
    pub name: String,
    /// 32 hex digits, no dashes.
    pub uuid: String,
    /// Xbox user ID for the game's `--xuid` argument. `None` if Microsoft did not report one.
    pub xuid: Option<String>,
    pub access_token: String,
    pub expires_at: SystemTime,
}

impl fmt::Debug for Session {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.debug_struct("Session")
            .field("name", &self.name)
            .field("uuid", &self.uuid)
            .field("xuid", &self.xuid)
            .field("access_token", &"<redacted>")
            .field("expires_at", &self.expires_at)
            .finish()
    }
}
