//! Friends, presence, messages and reports.

use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Millis;
use crate::cosmetics::PublicLoadout;

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct UserRef {
    pub uuid: Uuid,
    pub name: String,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct ServerRef {
    pub address: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub name: Option<String>,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum PresenceState {
    Offline,
    Online,
    InGame,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Activity {
    Launcher,
    Menu,
    Singleplayer,
    Multiplayer,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Presence {
    pub state: PresenceState,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub activity: Option<Activity>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub server: Option<ServerRef>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub dimension: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub players: Option<u32>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub last_seen_at: Option<Millis>,
}

impl Presence {
    pub fn offline(last_seen_at: Option<Millis>) -> Self {
        Presence {
            state: PresenceState::Offline,
            activity: None,
            server: None,
            dimension: None,
            players: None,
            last_seen_at,
        }
    }
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Friend {
    pub uuid: Uuid,
    pub name: String,
    pub since: Millis,
    pub presence: Presence,
    pub unread: u32,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct FriendRequest {
    pub id: Uuid,
    pub from: UserRef,
    pub to: UserRef,
    pub created_at: Millis,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct FriendsResponse {
    pub friends: Vec<Friend>,
    pub incoming: Vec<FriendRequest>,
    pub outgoing: Vec<FriendRequest>,
    pub blocked: Vec<UserRef>,
}

/// One of `name` or `uuid`.
#[derive(Clone, Debug, Default, Serialize, Deserialize)]
pub struct FriendRequestCreate {
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub name: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub uuid: Option<Uuid>,
}

/// `request` when one was sent, `friend` when the other player had already asked.
#[derive(Clone, Debug, Default, Serialize, Deserialize)]
pub struct FriendRequestResult {
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub request: Option<FriendRequest>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub friend: Option<Friend>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct SharedFolderRef {
    pub id: Uuid,
    pub name: String,
    pub waypoint_count: u32,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct LastTogether {
    pub at: Millis,
    pub server: Option<ServerRef>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct FriendProfile {
    pub friend: Friend,
    pub mutual_count: u32,
    pub mutual: Vec<UserRef>,
    pub shared_folders: Vec<SharedFolderRef>,
    pub last_together: Option<LastTogether>,
    pub loadout: Option<PublicLoadout>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Message {
    pub id: i64,
    pub from: Uuid,
    pub to: Uuid,
    pub text: String,
    pub created_at: Millis,
    pub read_at: Option<Millis>,
    pub client_id: Uuid,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct MessageCreate {
    pub text: String,
    /// Sending the same id again returns the first message.
    pub client_id: Uuid,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct MessagesResponse {
    pub messages: Vec<Message>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct MessagesRead {
    pub up_to: i64,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ReportReason {
    Harassment,
    Spam,
    OffensiveName,
    Cheating,
    Other,
}

impl ReportReason {
    pub fn as_str(self) -> &'static str {
        match self {
            ReportReason::Harassment => "harassment",
            ReportReason::Spam => "spam",
            ReportReason::OffensiveName => "offensive_name",
            ReportReason::Cheating => "cheating",
            ReportReason::Other => "other",
        }
    }
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct ReportCreate {
    pub uuid: Uuid,
    pub reason: ReportReason,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub note: Option<String>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct ReportCreated {
    pub id: Uuid,
}
