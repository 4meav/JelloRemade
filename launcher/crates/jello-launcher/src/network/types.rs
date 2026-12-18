//! Jello Network's wire types (REST and WebSocket, JSON, snake_case, times in Unix ms). These are the
//! launcher's own copy, written against `network/PROTOCOL.md` v1; the integrator swaps them for
//! `network/proto` at merge. Every field defaults, so a server that sends less (or more) never breaks a
//! screen. All names, addresses and profile names are text another player typed: draw them, never run them.
use jello_core::t;
use serde::{Deserialize, Deserializer, Serialize};

/// `null` or a missing value becomes the default.
fn nullable<'de, D: Deserializer<'de>, T: Deserialize<'de> + Default>(d: D) -> Result<T, D::Error> {
    Ok(Option::<T>::deserialize(d)?.unwrap_or_default())
}

/// The four privacy flags of the Join screen (the fifth, cloud sync, is [`SyncPrefs::enabled`]).
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct Privacy {
    pub appear_offline: bool,
    pub show_server: bool,
    pub share_position: bool,
    pub show_cosmetics: bool,
}

impl Default for Privacy {
    fn default() -> Self {
        Privacy { appear_offline: false, show_server: true, share_position: true, show_cosmetics: true }
    }
}

/// The settings as the server keeps them.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct WirePrivacy {
    pub appear_offline: bool,
    pub show_server: bool,
    pub share_position: bool,
    pub show_cosmetics: bool,
    pub cloud_sync: bool,
}

impl WirePrivacy {
    pub fn new(p: Privacy, cloud_sync: bool) -> Self {
        WirePrivacy { appear_offline: p.appear_offline, show_server: p.show_server, share_position: p.share_position, show_cosmetics: p.show_cosmetics, cloud_sync }
    }
}

/// What cloud sync can carry. The order is the order of the Cloud sync table.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "snake_case")]
pub enum Kind {
    #[default]
    Settings,
    Keybinds,
    Hud,
    Waypoints,
    Atlas,
    Profiles,
}

impl Kind {
    pub const ALL: [Kind; 6] = [Kind::Settings, Kind::Keybinds, Kind::Hud, Kind::Waypoints, Kind::Atlas, Kind::Profiles];

    pub fn wire(self) -> &'static str {
        match self {
            Kind::Settings => "settings",
            Kind::Keybinds => "keybinds",
            Kind::Hud => "hud",
            Kind::Waypoints => "waypoints",
            Kind::Atlas => "atlas",
            Kind::Profiles => "profiles",
        }
    }

    pub fn from_wire(s: &str) -> Option<Kind> {
        Kind::ALL.into_iter().find(|k| k.wire() == s)
    }

    pub fn title(self) -> &'static str {
        match self {
            Kind::Settings => t!("sync.kind.settings"),
            Kind::Keybinds => t!("sync.kind.keybinds"),
            Kind::Hud => t!("sync.kind.hud"),
            Kind::Waypoints => t!("sync.kind.waypoints"),
            Kind::Atlas => t!("sync.kind.atlas"),
            Kind::Profiles => t!("sync.kind.profiles"),
        }
    }

    pub fn detail(self) -> &'static str {
        match self {
            Kind::Settings => t!("sync.kind.settings.sub"),
            Kind::Keybinds => t!("sync.kind.keybinds.sub"),
            Kind::Hud => t!("sync.kind.hud.sub"),
            Kind::Waypoints => t!("sync.kind.waypoints.sub"),
            Kind::Atlas => t!("sync.kind.atlas.sub"),
            Kind::Profiles => t!("sync.kind.profiles.sub"),
        }
    }

    pub fn index(self) -> usize {
        Kind::ALL.iter().position(|k| *k == self).unwrap_or(0)
    }
}

/// Cloud sync switches: the master switch and one per kind. Off until the player turns it on.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct SyncPrefs {
    pub enabled: bool,
    pub settings: bool,
    pub keybinds: bool,
    pub hud: bool,
    pub waypoints: bool,
    pub atlas: bool,
    pub profiles: bool,
}

impl Default for SyncPrefs {
    fn default() -> Self {
        SyncPrefs { enabled: false, settings: true, keybinds: true, hud: true, waypoints: true, atlas: false, profiles: true }
    }
}

impl SyncPrefs {
    pub fn get(&self, k: Kind) -> bool {
        match k {
            Kind::Settings => self.settings,
            Kind::Keybinds => self.keybinds,
            Kind::Hud => self.hud,
            Kind::Waypoints => self.waypoints,
            Kind::Atlas => self.atlas,
            Kind::Profiles => self.profiles,
        }
    }
    pub fn set(&mut self, k: Kind, on: bool) {
        match k {
            Kind::Settings => self.settings = on,
            Kind::Keybinds => self.keybinds = on,
            Kind::Hud => self.hud = on,
            Kind::Waypoints => self.waypoints = on,
            Kind::Atlas => self.atlas = on,
            Kind::Profiles => self.profiles = on,
        }
    }
}

// ---- people --------------------------------------------------------------------------------------

#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct UserRef {
    pub uuid: String,
    pub name: String,
}

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum PresenceState {
    #[default]
    Offline,
    /// Has the launcher open, or is at a menu.
    Online,
    /// In a world or on a server.
    InGame,
    #[serde(other)]
    Unknown,
}

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Activity {
    #[default]
    Launcher,
    Menu,
    Singleplayer,
    Multiplayer,
    #[serde(other)]
    Unknown,
}

#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct ServerRef {
    pub address: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub name: Option<String>,
}

impl ServerRef {
    /// The name, or the address when the server has no name.
    pub fn label(&self) -> &str {
        self.name.as_deref().filter(|n| !n.is_empty()).unwrap_or(&self.address)
    }
}

#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct Presence {
    pub state: PresenceState,
    pub activity: Option<Activity>,
    pub server: Option<ServerRef>,
    pub dimension: Option<String>,
    pub players: Option<u32>,
    /// Unix ms; sent only for offline friends.
    pub last_seen_at: Option<i64>,
}

#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct Friend {
    pub uuid: String,
    pub name: String,
    /// Unix ms the friendship started.
    pub since: Option<i64>,
    pub presence: Presence,
}

#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct FriendRequest {
    pub id: String,
    pub from: UserRef,
    pub to: UserRef,
}

#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct Friends {
    pub friends: Vec<Friend>,
    pub incoming: Vec<FriendRequest>,
    pub outgoing: Vec<FriendRequest>,
    pub blocked: Vec<UserRef>,
}

#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct SharedFolder {
    pub id: String,
    pub name: String,
    pub waypoint_count: u32,
}

/// `GET /friends/{uuid}`: the profile card.
#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct FriendProfile {
    pub friend: Friend,
    pub mutual_count: u32,
    #[serde(deserialize_with = "nullable")]
    pub mutual: Vec<UserRef>,
    #[serde(deserialize_with = "nullable")]
    pub shared_folders: Vec<SharedFolder>,
}

// ---- party ---------------------------------------------------------------------------------------

/// Which game everyone in a party launches.
#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct LaunchProfile {
    /// The leader's profile name, e.g. "Default".
    pub name: String,
    pub version: String,
    /// "jello", "jello_legit" or "no_addons" ([`jello_core::Client::key`]). A launcher before beta 5 reads "no_addons" as
    /// "jello".
    pub client: String,
}

#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct Member {
    pub uuid: String,
    pub name: String,
    /// "Start my game when the leader presses Launch together".
    pub ready: bool,
    pub online: bool,
}

pub const PARTY_MAX: usize = 8;

#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct PartyInvite {
    pub party_id: String,
    pub from: UserRef,
    pub to: UserRef,
    /// Unix ms; invites last 5 minutes.
    pub expires_at: Option<i64>,
    pub server: Option<ServerRef>,
}

#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct Party {
    pub id: String,
    pub leader: String,
    pub members: Vec<Member>,
    #[serde(deserialize_with = "nullable")]
    pub invites: Vec<PartyInvite>,
    pub profile: Option<LaunchProfile>,
    pub server: Option<ServerRef>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct PartyState {
    pub party: Option<Party>,
    pub invites: Vec<PartyInvite>,
}

// ---- account -------------------------------------------------------------------------------------

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Me {
    pub uuid: String,
    pub name: String,
    pub privacy: WirePrivacy,
    pub banned: bool,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Challenge {
    pub nonce: String,
}

/// This PC, as the server's device list shows it.
#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct DeviceInfo {
    pub id: String,
    pub name: String,
    pub os: String,
    pub app: String,
}

/// The Jello session. The access token is short-lived; the refresh token rotates.
#[derive(Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Session {
    pub access_token: String,
    pub expires_in: u64,
    pub refresh_token: String,
}

impl std::fmt::Debug for Session {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("Session").field("expires_in", &self.expires_in).finish_non_exhaustive()
    }
}

#[derive(Debug, Default, Deserialize)]
#[serde(default)]
pub struct SessionReply {
    pub session: Session,
}

// ---- cloud sync ----------------------------------------------------------------------------------

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct SyncItem {
    pub kind: Kind,
    pub version: u64,
    pub size: u64,
    pub sha256: String,
    pub device_id: Option<String>,
    pub device_name: Option<String>,
    /// Unix ms.
    pub updated_at: i64,
}

#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct Device {
    pub id: String,
    pub name: String,
    pub os: String,
    /// "launcher" or "mod".
    pub app: String,
    /// Unix ms.
    pub last_seen_at: i64,
    pub current: bool,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct SyncActivity {
    pub device_name: String,
    /// "upload" or "delete".
    pub action: String,
    /// A [`Kind`]'s wire name (kept as text so a new kind cannot break the list).
    pub kind: String,
    /// Unix ms.
    pub at: i64,
}

/// `GET /sync`. Items of a kind this launcher does not know are dropped.
#[derive(Clone, Debug, Default, Deserialize)]
#[serde(default)]
pub struct SyncList {
    pub quota_bytes: u64,
    pub used_bytes: u64,
    #[serde(deserialize_with = "known_items")]
    pub items: Vec<SyncItem>,
    pub devices: Vec<Device>,
    pub activity: Vec<SyncActivity>,
}

fn known_items<'de, D: Deserializer<'de>>(d: D) -> Result<Vec<SyncItem>, D::Error> {
    let raw = Vec::<serde_json::Value>::deserialize(d)?;
    Ok(raw.into_iter().filter_map(|v| serde_json::from_value(v).ok()).collect())
}

#[derive(Clone, Default, Deserialize)]
#[serde(default)]
pub struct SignedUrl {
    pub url: String,
}

#[derive(Default, Deserialize)]
#[serde(default)]
pub struct SyncDownload {
    pub item: SyncItem,
    pub download: SignedUrl,
}

#[derive(Default, Deserialize)]
#[serde(default)]
pub struct SyncUpload {
    pub upload_id: String,
    pub upload: SignedUrl,
}

// ---- WebSocket -----------------------------------------------------------------------------------

#[derive(Debug, Default, Deserialize)]
#[serde(default)]
pub struct PresenceEntry {
    pub uuid: String,
    pub presence: Presence,
}

/// Server to client. Only what the launcher acts on; the rest lands in `Other`.
#[derive(Debug, Deserialize)]
#[serde(tag = "type")]
pub enum ServerMsg {
    #[serde(rename = "ready")]
    Ready {
        #[serde(default)]
        presence: Vec<PresenceEntry>,
        #[serde(default)]
        party: Option<Party>,
        #[serde(default)]
        invites: Vec<PartyInvite>,
    },
    #[serde(rename = "heartbeat_ack")]
    HeartbeatAck,
    #[serde(rename = "presence.update")]
    PresenceUpdate { uuid: String, presence: Presence },
    #[serde(rename = "friend.event")]
    FriendEvent {},
    #[serde(rename = "party.event")]
    PartyEvent {
        /// invite, invite_cancelled, join, leave, ready, updated, launch, removed.
        #[serde(default)]
        event: String,
        #[serde(default)]
        party: Option<Party>,
    },
    #[serde(rename = "sync.updated")]
    SyncUpdated {},
    #[serde(rename = "me.updated")]
    MeUpdated {
        #[serde(default)]
        user: Me,
    },
    #[serde(rename = "error")]
    Error {
        #[serde(default)]
        message: String,
    },
    #[serde(other)]
    Other,
}

/// Client to server.
#[derive(Serialize)]
#[serde(tag = "type")]
pub enum ClientMsg<'a> {
    #[serde(rename = "auth")]
    Auth { token: &'a str, app: &'static str },
    #[serde(rename = "heartbeat")]
    Heartbeat,
    #[serde(rename = "presence.set")]
    PresenceSet { state: PresenceState, activity: Activity },
}
