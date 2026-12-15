//! Cloud sync.

use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Millis;
use crate::auth::App;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum SyncKind {
    Settings,
    Keybinds,
    Hud,
    Waypoints,
    Atlas,
    Profiles,
}

impl SyncKind {
    pub const ALL: [SyncKind; 6] = [
        SyncKind::Settings,
        SyncKind::Keybinds,
        SyncKind::Hud,
        SyncKind::Waypoints,
        SyncKind::Atlas,
        SyncKind::Profiles,
    ];

    pub fn as_str(self) -> &'static str {
        match self {
            SyncKind::Settings => "settings",
            SyncKind::Keybinds => "keybinds",
            SyncKind::Hud => "hud",
            SyncKind::Waypoints => "waypoints",
            SyncKind::Atlas => "atlas",
            SyncKind::Profiles => "profiles",
        }
    }

    pub fn parse(s: &str) -> Option<SyncKind> {
        SyncKind::ALL.into_iter().find(|k| k.as_str() == s)
    }
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct SyncItem {
    pub kind: SyncKind,
    /// Only grows; `0` means nothing.
    pub version: i64,
    pub size: u64,
    /// Lowercase hex.
    pub sha256: String,
    pub device_id: Uuid,
    pub device_name: String,
    pub note: Option<String>,
    pub updated_at: Millis,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Device {
    pub id: Uuid,
    pub name: String,
    pub os: String,
    pub app: App,
    pub last_seen_at: Millis,
    /// The device asking.
    pub current: bool,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ActivityAction {
    Upload,
    Delete,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct SyncActivity {
    pub device_id: Uuid,
    pub device_name: String,
    pub action: ActivityAction,
    pub kind: SyncKind,
    pub at: Millis,
}

/// Use the URL as given, with no `Authorization` header.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct SignedUrl {
    pub url: String,
    /// `PUT` or `GET`.
    pub method: String,
    pub expires_at: Millis,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct SyncOverview {
    pub enabled: bool,
    pub quota_bytes: u64,
    pub used_bytes: u64,
    pub items: Vec<SyncItem>,
    pub devices: Vec<Device>,
    pub activity: Vec<SyncActivity>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct SyncDownload {
    pub item: SyncItem,
    pub download: SignedUrl,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct UploadRequest {
    pub size: u64,
    pub sha256: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub note: Option<String>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct UploadTicket {
    pub upload_id: Uuid,
    pub upload: SignedUrl,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct CommitRequest {
    pub upload_id: Uuid,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct DevicesResponse {
    pub devices: Vec<Device>,
}
