//! Look and ping: what a party ping carries on the WebSocket (`ping`, `ping.clear`, `ready.pings`).
//! Every field added in 6.0 beta 5 is optional on the way in, so a beta 2 client's plain `ping` still works.

use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Millis;
use crate::ws::Position;

/// What a ping means. Its shape and glyph on screen; the sender's colour says who.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum PingKind {
    Go,
    Danger,
    Loot,
    Help,
    Omw,
    Look,
    /// A kind this build does not know; the server refuses it.
    #[serde(other)]
    Unknown,
}

impl PingKind {
    pub const ALL: [PingKind; 6] = [
        PingKind::Go,
        PingKind::Danger,
        PingKind::Loot,
        PingKind::Help,
        PingKind::Omw,
        PingKind::Look,
    ];

    /// How long the server keeps it live. On my way with a target lasts as long as the target instead.
    pub fn lifetime_ms(self) -> Millis {
        match self {
            PingKind::Go => 15_000,
            PingKind::Look => 10_000,
            PingKind::Danger => 8_000,
            PingKind::Loot | PingKind::Help => 30_000,
            PingKind::Omw | PingKind::Unknown => 15_000,
        }
    }
}

/// What the ping was aimed at.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum PingWhat {
    Block,
    Entity,
    Player,
    Item,
    /// On my way: another member's ping.
    Ping,
    /// Help: where the sender stands.
    #[serde(rename = "self")]
    Myself,
    #[serde(other)]
    Unknown,
}

/// The thing under the crosshair. `key` is a registry id (`minecraft:zombie`), translated on each client:
/// a ping never carries free text.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct PingTarget {
    pub what: PingWhat,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub key: Option<String>,
    /// The entity id on the sender's server, for following a mob.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub entity: Option<i32>,
    /// A player's Minecraft uuid.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub uuid: Option<Uuid>,
    /// A dropped item stack's size.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub count: Option<u32>,
    /// On my way: the id of the ping it joins.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub ping: Option<Uuid>,
}

/// Client to server `ping`. A beta 2 client sends only the position: the server makes an id and reads it as Go here.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct PingSend {
    /// Made by the client, so a second tap can change the same ping. The same id from the same sender is an update.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub id: Option<Uuid>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub kind: Option<PingKind>,
    #[serde(flatten)]
    pub position: Position,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub target: Option<PingTarget>,
    /// Past the sender's render distance (found on the Atlas map).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub far: Option<bool>,
}

/// Server to client `ping`, and an entry of `ready.pings`. Clients time it from when it arrives:
/// it is live for `expires_at - at`, so clock skew does not matter.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct PartyPing {
    pub from: Uuid,
    pub id: Uuid,
    pub kind: PingKind,
    #[serde(flatten)]
    pub position: Position,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub target: Option<PingTarget>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub far: Option<bool>,
    pub at: Millis,
    pub expires_at: Millis,
}

#[cfg(test)]
mod tests {
    use serde_json::{Value, json};

    use super::*;
    use crate::ws::{ClientMessage, Features, Ready, ServerMessage};

    fn client(value: Value) -> ClientMessage {
        serde_json::from_value(value).expect("client message parses")
    }

    #[test]
    fn beta2_ping_still_parses() {
        let ClientMessage::Ping(ping) = client(json!({
            "type": "ping", "dim": "minecraft:overworld", "x": 1.5, "y": 64.0, "z": -3.0, "server": "play.example.net"
        })) else {
            panic!("not a ping")
        };
        assert_eq!(ping.id, None);
        assert_eq!(ping.kind, None);
        assert_eq!(ping.target, None);
        assert_eq!(ping.position.dim, "minecraft:overworld");
        assert_eq!(ping.position.server.as_deref(), Some("play.example.net"));
    }

    #[test]
    fn full_ping_round_trips() {
        let id = Uuid::from_u128(1);
        let value = json!({
            "type": "ping", "id": id, "kind": "danger", "dim": "minecraft:overworld",
            "x": 412.5, "y": 71.0, "z": -88.5, "server": "play.example.net",
            "target": { "what": "entity", "key": "minecraft:zombie", "entity": 4211 },
            "far": true
        });
        let message = client(value.clone());
        let ClientMessage::Ping(ping) = &message else { panic!("not a ping") };
        assert_eq!(ping.id, Some(id));
        assert_eq!(ping.kind, Some(PingKind::Danger));
        let target = ping.target.as_ref().unwrap();
        assert_eq!(target.what, PingWhat::Entity);
        assert_eq!(target.key.as_deref(), Some("minecraft:zombie"));
        assert_eq!(target.entity, Some(4211));
        assert_eq!(ping.far, Some(true));
        assert_eq!(serde_json::to_value(&message).unwrap(), value);
    }

    #[test]
    fn kinds_and_targets_use_the_wire_names() {
        let names: Vec<Value> = PingKind::ALL.iter().map(|k| serde_json::to_value(k).unwrap()).collect();
        assert_eq!(names, vec![json!("go"), json!("danger"), json!("loot"), json!("help"), json!("omw"), json!("look")]);
        assert_eq!(serde_json::to_value(PingWhat::Myself).unwrap(), json!("self"));
        assert_eq!(serde_json::from_value::<PingWhat>(json!("self")).unwrap(), PingWhat::Myself);
    }

    #[test]
    fn unknown_kind_and_target_parse_so_the_server_can_say_why() {
        let ClientMessage::Ping(ping) = client(json!({
            "type": "ping", "kind": "wave", "dim": "minecraft:overworld", "x": 0, "y": 0, "z": 0,
            "target": { "what": "cloud" }
        })) else {
            panic!("not a ping")
        };
        assert_eq!(ping.kind, Some(PingKind::Unknown));
        assert_eq!(ping.target.unwrap().what, PingWhat::Unknown);
    }

    #[test]
    fn clear_with_and_without_id() {
        let id = Uuid::from_u128(2);
        assert!(matches!(client(json!({"type": "ping.clear"})), ClientMessage::PingClear { id: None }));
        assert!(matches!(client(json!({"type": "ping.clear", "id": id})), ClientMessage::PingClear { id: Some(x) } if x == id));
        let out = ServerMessage::PingClear { from: id, id };
        assert_eq!(serde_json::to_value(&out).unwrap(), json!({"type": "ping.clear", "from": id, "id": id}));
    }

    fn party_ping() -> PartyPing {
        PartyPing {
            from: Uuid::from_u128(3),
            id: Uuid::from_u128(4),
            kind: PingKind::Loot,
            position: Position {
                dim: "minecraft:overworld".into(),
                x: 1.0,
                y: 2.0,
                z: 3.0,
                yaw: None,
                server: None,
            },
            target: Some(PingTarget {
                what: PingWhat::Item,
                key: Some("minecraft:diamond".into()),
                entity: None,
                uuid: None,
                count: Some(3),
                ping: None,
            }),
            far: None,
            at: 1_000,
            expires_at: 31_000,
        }
    }

    #[test]
    fn relayed_ping_keeps_the_beta2_fields_flat() {
        let ping = party_ping();
        let value = serde_json::to_value(ServerMessage::Ping(Box::new(ping.clone()))).unwrap();
        // A beta 2 client reads these and ignores the rest.
        for field in ["from", "dim", "x", "y", "z", "at"] {
            assert!(value.get(field).is_some(), "{field} missing");
        }
        assert_eq!(value["type"], "ping");
        assert_eq!(value["kind"], "loot");
        assert_eq!(value["expires_at"], 31_000);
        assert_eq!(value["target"]["count"], 3);
        assert!(value.get("far").is_none() && value.get("server").is_none());
        let back: ServerMessage = serde_json::from_value(value).unwrap();
        let ServerMessage::Ping(back) = back else { panic!("not a ping") };
        assert_eq!(back.id, ping.id);
        assert_eq!(back.target, ping.target);
    }

    #[test]
    fn features_and_ready_from_an_older_server_mean_pings_on_and_none_live() {
        let features: Features = serde_json::from_value(json!({
            "signups": true, "messages": true, "parties": true, "sync": true,
            "cosmetics": true, "waypoints": true, "positions": true
        }))
        .unwrap();
        assert!(features.pings);
        let ready: Ready = serde_json::from_value(json!({
            "user": {
                "uuid": Uuid::nil(), "name": "Nova_K", "created_at": 0,
                "privacy": { "appear_offline": false, "show_server": true, "share_position": true,
                             "show_cosmetics": true, "cloud_sync": false },
                "muted_until": null, "banned": false, "warnings": 0
            },
            "presence": [], "party": null, "invites": [], "positions": [],
            "features": features, "server_time": 0
        }))
        .unwrap_or_else(|e| panic!("ready parses: {e}"));
        assert!(ready.pings.is_empty());
    }
}
