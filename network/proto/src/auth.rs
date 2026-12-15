use serde::{Deserialize, Serialize};
use sha1::{Digest, Sha1};
use uuid::Uuid;

use crate::account::{Me, PrivacyPatch};

/// The server id of the Mojang `join`/`hasJoined` handshake: hex SHA-1 of `"jello-network:" + nonce`.
///
/// Both sides derive it from the nonce. A client must never take a server id from the service: that
/// would let it be used to join a real Minecraft server in the player's name.
pub fn server_id(nonce: &str) -> String {
    let mut h = Sha1::new();
    h.update(b"jello-network:");
    h.update(nonce.as_bytes());
    h.finalize().iter().map(|b| format!("{b:02x}")).collect()
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum App {
    Launcher,
    Mod,
}

impl App {
    pub fn as_str(self) -> &'static str {
        match self {
            App::Launcher => "launcher",
            App::Mod => "mod",
        }
    }
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct ChallengeRequest {
    pub uuid: Uuid,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct ChallengeResponse {
    pub nonce: String,
    pub expires_in: u64,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct DeviceInfo {
    /// Random, made once per PC and kept.
    pub id: Uuid,
    pub name: String,
    pub os: String,
    pub app: App,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct VerifyRequest {
    pub uuid: Uuid,
    pub name: String,
    pub nonce: String,
    pub device: DeviceInfo,
    /// The Join screen's choices; used only when the account is created.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub privacy: Option<PrivacyPatch>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Session {
    pub access_token: String,
    /// Seconds.
    pub expires_in: u64,
    /// Rotates on every refresh.
    pub refresh_token: String,
    /// Seconds.
    pub refresh_expires_in: u64,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct VerifyResponse {
    pub session: Session,
    pub user: Me,
    pub created: bool,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct RefreshRequest {
    pub refresh_token: String,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct RefreshResponse {
    pub session: Session,
}
