//! The WebSocket at `/v1/ws`: one JSON object per text frame, tagged by `type`.

use std::collections::HashMap;

use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Millis;
use crate::account::Me;
use crate::auth::App;
use crate::cosmetics::PublicLoadout;
use crate::error::ErrorCode;
use crate::party::{Party, PartyInvite};
use crate::ping::{PartyPing, PingSend};
use crate::social::{Activity, Friend, FriendRequest, Message, Presence, PresenceState, ServerRef};
use crate::sync::SyncItem;
use crate::waypoint::{Folder, Waypoint};

pub mod close {
    pub const GOING_AWAY: u16 = 1001;
    pub const BAD_FRAME: u16 = 4400;
    pub const UNAUTHORIZED: u16 = 4401;
    pub const REVOKED: u16 = 4403;
    pub const TIMEOUT: u16 = 4408;
    pub const FLOODING: u16 = 4429;
}

/// The kill switches: `false` means paused.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Features {
    pub signups: bool,
    pub messages: bool,
    pub parties: bool,
    pub sync: bool,
    pub cosmetics: bool,
    pub waypoints: bool,
    pub positions: bool,
    /// Look and ping (6.0 beta 5). Pings also need `positions`. Missing from an older server: on.
    #[serde(default = "on")]
    pub pings: bool,
}

fn on() -> bool {
    true
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Status {
    pub ok: bool,
    pub server_time: Millis,
    pub features: Features,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct PresenceSet {
    /// `online` or `in_game`.
    pub state: PresenceState,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub activity: Option<Activity>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub server: Option<ServerRef>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub dimension: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub players: Option<u32>,
}

/// A live position or a Ping here point.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Position {
    pub dim: String,
    pub x: f64,
    pub y: f64,
    pub z: f64,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub yaw: Option<f32>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub server: Option<String>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct MemberPosition {
    pub from: Uuid,
    #[serde(flatten)]
    pub position: Position,
    pub at: Millis,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ClientPartyEvent {
    Ready,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(tag = "type")]
pub enum ClientMessage {
    #[serde(rename = "auth")]
    Auth { token: String, app: App },
    #[serde(rename = "heartbeat")]
    Heartbeat,
    #[serde(rename = "presence.set")]
    PresenceSet(PresenceSet),
    #[serde(rename = "party.event")]
    PartyEvent { event: ClientPartyEvent, ready: bool },
    #[serde(rename = "party.pos")]
    PartyPos(Position),
    /// A ping, or an update of one of your live pings (same `id`).
    #[serde(rename = "ping")]
    Ping(PingSend),
    /// Takes back one of your pings, or all of them without an `id`.
    #[serde(rename = "ping.clear")]
    PingClear {
        #[serde(default)]
        id: Option<Uuid>,
    },
    /// `None` stops a looping emote.
    #[serde(rename = "emote.play")]
    EmotePlay {
        #[serde(default)]
        emote: Option<String>,
    },
    #[serde(rename = "watch.cosmetics")]
    WatchCosmetics { uuids: Vec<Uuid> },
}

impl ClientMessage {
    /// The `type` it was sent with.
    pub fn kind(&self) -> &'static str {
        match self {
            ClientMessage::Auth { .. } => "auth",
            ClientMessage::Heartbeat => "heartbeat",
            ClientMessage::PresenceSet(_) => "presence.set",
            ClientMessage::PartyEvent { .. } => "party.event",
            ClientMessage::PartyPos(_) => "party.pos",
            ClientMessage::Ping(_) => "ping",
            ClientMessage::PingClear { .. } => "ping.clear",
            ClientMessage::EmotePlay { .. } => "emote.play",
            ClientMessage::WatchCosmetics { .. } => "watch.cosmetics",
        }
    }
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct FriendPresence {
    pub uuid: Uuid,
    pub presence: Presence,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Ready {
    pub user: Me,
    pub presence: Vec<FriendPresence>,
    pub party: Option<Party>,
    pub invites: Vec<PartyInvite>,
    pub positions: Vec<MemberPosition>,
    /// The party's live pings, yours included, for a late join or a reconnect.
    #[serde(default)]
    pub pings: Vec<PartyPing>,
    pub features: Features,
    pub server_time: Millis,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum FriendEventKind {
    Request,
    Accepted,
    Removed,
    RequestCancelled,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct FriendEvent {
    pub event: FriendEventKind,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub request: Option<FriendRequest>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub friend: Option<Friend>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub uuid: Option<Uuid>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub request_id: Option<Uuid>,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum PartyEventKind {
    Invite,
    InviteCancelled,
    Join,
    Leave,
    Ready,
    Updated,
    Launch,
    Removed,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct PartyEvent {
    pub event: PartyEventKind,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub party: Option<Box<Party>>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub invite: Option<PartyInvite>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub party_id: Option<Uuid>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub uuid: Option<Uuid>,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum WaypointEventKind {
    Added,
    Removed,
    Folder,
    FolderRemoved,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct WaypointEvent {
    pub event: WaypointEventKind,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub waypoint: Option<Waypoint>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub folder: Option<Box<Folder>>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub folder_id: Option<Uuid>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub waypoint_id: Option<Uuid>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(tag = "type")]
pub enum ServerMessage {
    #[serde(rename = "ready")]
    Ready(Box<Ready>),
    #[serde(rename = "heartbeat_ack")]
    HeartbeatAck,
    #[serde(rename = "presence.update")]
    PresenceUpdate { uuid: Uuid, presence: Presence },
    #[serde(rename = "friend.event")]
    FriendEvent(FriendEvent),
    #[serde(rename = "message.new")]
    MessageNew { message: Message },
    #[serde(rename = "message.read")]
    MessageRead { uuid: Uuid, up_to: i64 },
    #[serde(rename = "party.event")]
    PartyEvent(PartyEvent),
    #[serde(rename = "party.pos")]
    PartyPos(MemberPosition),
    #[serde(rename = "party.pos_clear")]
    PartyPosClear { from: Uuid },
    #[serde(rename = "ping")]
    Ping(Box<PartyPing>),
    /// A ping ended early: taken back, replaced by a newer one, its target ended, or its sender left.
    #[serde(rename = "ping.clear")]
    PingClear { from: Uuid, id: Uuid },
    #[serde(rename = "emote.play")]
    EmotePlay { from: Uuid, emote: Option<String>, at: Millis },
    #[serde(rename = "cosmetics.update")]
    CosmeticsUpdate { players: HashMap<Uuid, Option<PublicLoadout>> },
    #[serde(rename = "waypoint.event")]
    WaypointEvent(WaypointEvent),
    #[serde(rename = "me.updated")]
    MeUpdated { user: Me },
    #[serde(rename = "sync.updated")]
    SyncUpdated { item: SyncItem },
    #[serde(rename = "features")]
    Features { features: Features },
    #[serde(rename = "error")]
    Error {
        code: ErrorCode,
        message: String,
        #[serde(default, rename = "for", skip_serializing_if = "Option::is_none")]
        for_type: Option<String>,
        #[serde(default, skip_serializing_if = "Option::is_none")]
        retry_after_ms: Option<u64>,
    },
}
