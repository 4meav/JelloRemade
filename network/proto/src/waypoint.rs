//! Shared waypoint folders.

use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Millis;
use crate::social::UserRef;

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Waypoint {
    pub id: Uuid,
    pub folder_id: Uuid,
    pub owner: UserRef,
    pub name: String,
    /// The server it belongs to; `None` means any.
    pub server: Option<String>,
    pub dim: String,
    pub x: i32,
    pub y: i32,
    pub z: i32,
    /// `0xRRGGBB`.
    pub color: u32,
    pub icon: Option<String>,
    pub expires_at: Option<Millis>,
    pub created_at: Millis,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Folder {
    pub id: Uuid,
    pub name: String,
    pub owner: UserRef,
    pub members: Vec<UserRef>,
    /// The party it is linked to right now.
    pub party_id: Option<Uuid>,
    pub created_at: Millis,
    pub waypoints: Vec<Waypoint>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct FoldersResponse {
    pub folders: Vec<Folder>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct FolderCreate {
    pub name: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub party_id: Option<Uuid>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct FolderShare {
    pub party_id: Option<Uuid>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct WaypointCreate {
    pub folder_id: Uuid,
    pub name: String,
    pub dim: String,
    pub x: i32,
    pub y: i32,
    pub z: i32,
    pub color: u32,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub server: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub icon: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub expires_at: Option<Millis>,
}
