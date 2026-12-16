use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Millis;
use crate::social::{ServerRef, UserRef};

/// The launcher profile's `client`.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum LaunchClient {
    Jello,
    JelloLegit,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct LaunchProfile {
    pub name: String,
    /// Minecraft version.
    pub version: String,
    pub client: LaunchClient,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct PartyMember {
    pub uuid: Uuid,
    pub name: String,
    pub ready: bool,
    pub online: bool,
    pub joined_at: Millis,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct PartyInvite {
    pub party_id: Uuid,
    pub from: UserRef,
    pub to: UserRef,
    pub created_at: Millis,
    pub expires_at: Millis,
    pub profile: Option<LaunchProfile>,
    pub server: Option<ServerRef>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Party {
    pub id: Uuid,
    pub leader: Uuid,
    pub members: Vec<PartyMember>,
    pub invites: Vec<PartyInvite>,
    pub profile: Option<LaunchProfile>,
    pub server: Option<ServerRef>,
    pub created_at: Millis,
    pub launched_at: Option<Millis>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct PartyMe {
    pub party: Option<Party>,
    /// Invites sent to you.
    pub invites: Vec<PartyInvite>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
pub struct PartyCreate {
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub profile: Option<LaunchProfile>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub server: Option<ServerRef>,
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub invite: Vec<Uuid>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
pub struct PartyPatch {
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub profile: Option<LaunchProfile>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub server: Option<ServerRef>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct InviteCreate {
    pub uuid: Uuid,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct ReadySet {
    pub ready: bool,
}
