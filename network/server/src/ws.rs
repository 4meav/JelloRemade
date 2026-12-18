//! The gateway at `/v1/ws`: `auth` first, then presence, party positions, pings and emotes.

use std::collections::HashMap;
use std::time::{Duration, Instant};

use axum::extract::State;
use axum::extract::ws::rejection::WebSocketUpgradeRejection;
use axum::extract::ws::{CloseFrame, Message, WebSocket, WebSocketUpgrade};
use axum::response::{IntoResponse, Response};
use futures_util::stream::SplitSink;
use futures_util::{SinkExt, StreamExt};
use jello_network_proto::catalog;
use jello_network_proto::error::ErrorCode;
use jello_network_proto::limits::{
    COSMETICS_BATCH_MAX, PING_COUNT_MAX, WS_AUTH_SECS, WS_FRAME_MAX_BYTES, WS_FRAMES_PER_SEC, WS_IDLE_SECS,
};
use jello_network_proto::ping::{PingKind, PingSend, PingTarget, PingWhat};
use jello_network_proto::social::PresenceState;
use jello_network_proto::ws::{
    ClientMessage, FriendPresence, MemberPosition, Position, PresenceSet, Ready, ServerMessage, close,
};
use sqlx::Row;
use tokio::sync::mpsc;
use uuid::Uuid;

use crate::auth::{Account, authenticate};
use crate::error::{Error, Result};
use crate::features::Feature;
use crate::hub::{ConnId, Out, PingCost, PingRefused};
use crate::ratelimit::rules;
use crate::routes::{presence_of, set_ready};
use crate::state::Shared;
use crate::{db, party, util, validate, wardrobe};

/// The close code for a failure on our side (RFC 6455).
const INTERNAL: u16 = 1011;
/// Refused frames after which the connection is dropped.
const FLOOD_MAX: u32 = 100;
const BAD_MAX: u32 = 10;

pub async fn upgrade(
    State(state): State<Shared>,
    upgrade: std::result::Result<WebSocketUpgrade, WebSocketUpgradeRejection>,
) -> Response {
    let upgrade = match upgrade {
        Ok(upgrade) => upgrade,
        Err(e) => return Error::bad(e.body_text()).into_response(),
    };
    upgrade
        .max_message_size(WS_FRAME_MAX_BYTES)
        .max_frame_size(WS_FRAME_MAX_BYTES)
        .on_upgrade(move |socket| serve(state, socket))
}

fn error_message(error: &Error, for_type: Option<&str>) -> ServerMessage {
    ServerMessage::Error {
        code: error.code,
        message: error.text(),
        for_type: for_type.map(str::to_string),
        retry_after_ms: error.retry_after_ms,
    }
}

fn text(message: &ServerMessage) -> Message {
    Message::Text(
        serde_json::to_string(message)
            .expect("server messages serialize")
            .into(),
    )
}

fn closing(code: u16) -> Message {
    Message::Close(Some(CloseFrame {
        code,
        reason: "".into(),
    }))
}

/// Says why, then closes.
async fn refuse(mut socket: WebSocket, error: Error, code: u16) {
    let _ = socket.send(text(&error_message(&error, Some("auth")))).await;
    let _ = socket.send(closing(code)).await;
}

/// Waits for the `auth` frame, which is the only thing allowed first.
async fn sign_in(state: &Shared, socket: &mut WebSocket) -> std::result::Result<Account, (Error, u16)> {
    let unauthorized = || (Error::new(ErrorCode::Unauthorized), close::UNAUTHORIZED);
    let deadline = Duration::from_secs(WS_AUTH_SECS);
    let Ok(Some(Ok(Message::Text(frame)))) = tokio::time::timeout(deadline, socket.recv()).await else {
        return Err(unauthorized());
    };
    let Ok(ClientMessage::Auth { token, app }) = serde_json::from_str(&frame) else {
        return Err(unauthorized());
    };
    let mut account = authenticate(state, &token).await.map_err(|e| {
        let code = match e.code {
            ErrorCode::SessionRevoked => close::REVOKED,
            ErrorCode::Unavailable | ErrorCode::Internal => INTERNAL,
            _ => close::UNAUTHORIZED,
        };
        (e, code)
    })?;
    if account.sanctions.banned {
        return Err((Error::new(ErrorCode::Banned), close::REVOKED));
    }
    // The frame says what is on this connection, which decides where positions go.
    account.app = app;
    Ok(account)
}

async fn ready(state: &Shared, account: &Account) -> Result<ServerMessage> {
    let me = account.uuid();
    let friends = sqlx::query(
        "SELECT u.uuid, u.last_seen_at FROM friendships f \
         JOIN users u ON u.uuid = CASE WHEN f.user_a = $1 THEN f.user_b ELSE f.user_a END \
         WHERE f.status = 'accepted' AND (f.user_a = $1 OR f.user_b = $1)",
    )
    .bind(me)
    .fetch_all(&state.db)
    .await?
    .iter()
    .map(|r| {
        let uuid = r.try_get("uuid")?;
        Ok(FriendPresence {
            uuid,
            presence: presence_of(state, uuid, r.try_get("last_seen_at")?),
        })
    })
    .collect::<Result<Vec<_>>>()?;
    // Refreshing tells the hub who is in the party, which it forgets on a restart.
    let party = match party::id_of(&state.db, me).await? {
        Some(id) => party::refresh(state, id).await?,
        None => None,
    };
    Ok(ServerMessage::Ready(Box::new(Ready {
        user: db::me(&account.user, account.sanctions),
        presence: friends,
        party,
        invites: party::invites_to(&state.db, me).await?,
        positions: state.hub.positions_for(me),
        pings: state.hub.pings_for(me, util::now_ms()),
        features: state.flags.snapshot(),
        server_time: util::now_ms(),
    })))
}

async fn write(mut sink: SplitSink<WebSocket, Message>, mut queue: mpsc::Receiver<Out>) {
    while let Some(out) = queue.recv().await {
        match out {
            Out::Text(t) => {
                if sink.send(Message::Text(t.to_string().into())).await.is_err() {
                    return;
                }
            }
            Out::Close(code) => {
                let _ = sink.send(closing(code)).await;
                return;
            }
        }
    }
    let _ = sink.send(closing(close::GOING_AWAY)).await;
}

/// A token bucket for one connection's incoming frames.
struct Frames {
    tokens: f64,
    last: Instant,
}

impl Frames {
    fn take(&mut self) -> bool {
        let max = f64::from(WS_FRAMES_PER_SEC);
        let now = Instant::now();
        self.tokens = (self.tokens + now.duration_since(self.last).as_secs_f64() * max).min(max);
        self.last = now;
        if self.tokens >= 1.0 {
            self.tokens -= 1.0;
            true
        } else {
            false
        }
    }
}

async fn serve(state: Shared, mut socket: WebSocket) {
    let account = match sign_in(&state, &mut socket).await {
        Ok(account) => account,
        Err((error, code)) => return refuse(socket, error, code).await,
    };
    let me = account.uuid();
    let Some((conn, queue)) = state
        .hub
        .register(me, account.session, account.app, account.user.privacy)
    else {
        let error = Error::msg(ErrorCode::RateLimited, "Too many connections");
        return refuse(socket, error, close::FLOODING).await;
    };
    // `ready` goes out before anything queued since registering.
    let first = match ready(&state, &account).await {
        Ok(message) => message,
        Err(error) => {
            state.hub.unregister(conn);
            return refuse(socket, error, INTERNAL).await;
        }
    };
    if socket.send(text(&first)).await.is_err() {
        state.hub.unregister(conn);
        return;
    }

    let (sink, mut stream) = socket.split();
    let mut writer = tokio::spawn(write(sink, queue));
    let mut frames = Frames {
        tokens: f64::from(WS_FRAMES_PER_SEC),
        last: Instant::now(),
    };
    let (mut flooded, mut bad) = (0u32, 0u32);

    loop {
        let next = tokio::select! {
            // The writer ends when the service closes the connection.
            _ = &mut writer => break,
            next = tokio::time::timeout(Duration::from_secs(WS_IDLE_SECS), stream.next()) => next,
        };
        let message = match next {
            Err(_) => {
                state.hub.close_conn(conn, close::TIMEOUT);
                break;
            }
            Ok(None | Some(Err(_))) => break,
            Ok(Some(Ok(message))) => message,
        };
        match message {
            Message::Text(frame) => {
                if !frames.take() {
                    flooded += 1;
                    if flooded > FLOOD_MAX {
                        state.hub.close_conn(conn, close::FLOODING);
                        break;
                    }
                    state.hub.send_conn(conn, &error_message(&Error::limited(1000), None));
                    continue;
                }
                match serde_json::from_str::<ClientMessage>(&frame) {
                    Ok(message) => {
                        let kind = message.kind();
                        if let Err(error) = handle(&state, conn, &account, message).await {
                            state.hub.send_conn(conn, &error_message(&error, Some(kind)));
                        }
                    }
                    Err(_) => {
                        bad += 1;
                        if bad > BAD_MAX {
                            state.hub.close_conn(conn, close::BAD_FRAME);
                            break;
                        }
                        let error = Error::bad("That message was not understood");
                        state.hub.send_conn(conn, &error_message(&error, None));
                    }
                }
            }
            Message::Binary(_) => {
                state.hub.close_conn(conn, close::BAD_FRAME);
                break;
            }
            Message::Ping(_) | Message::Pong(_) => {}
            Message::Close(_) => break,
        }
    }

    state.hub.unregister(conn);
    // Lets a queued close frame leave, then reads what the client still sends: dropping a socket with unread
    // bytes resets it, and the client would never see why it was closed.
    let _ = tokio::time::timeout(Duration::from_secs(2), async {
        if !writer.is_finished() {
            let _ = writer.await;
        }
        while let Some(Ok(_)) = stream.next().await {}
    })
    .await;
}

fn checked_position(position: Position) -> Result<Position> {
    let inside = |v: f64, max: f64| v.is_finite() && v.abs() <= max;
    if !inside(position.x, 30_000_000.0) || !inside(position.z, 30_000_000.0) || !inside(position.y, 100_000.0) {
        return Err(Error::bad("That position is out of range"));
    }
    Ok(Position {
        dim: validate::dimension(&position.dim)?,
        x: position.x,
        y: position.y,
        z: position.z,
        yaw: position.yaw.filter(|y| y.is_finite()),
        server: position.server.as_deref().map(validate::address).transpose()?,
    })
}

fn checked_target(target: PingTarget) -> Result<PingTarget> {
    if target.what == PingWhat::Unknown {
        return Err(Error::bad("Unknown ping target"));
    }
    if target.count.is_some_and(|c| !(1..=PING_COUNT_MAX).contains(&c)) {
        return Err(Error::bad(format!("count is 1 to {PING_COUNT_MAX}")));
    }
    Ok(PingTarget {
        what: target.what,
        key: target.key.as_deref().map(validate::registry_key).transpose()?,
        entity: target.entity,
        uuid: target.uuid,
        count: target.count,
        ping: target.ping,
    })
}

/// A ping as the hub takes it: a known kind, a position in range, a target with a registry id and no free text.
fn checked_ping(ping: PingSend) -> Result<PingSend> {
    if ping.kind == Some(PingKind::Unknown) {
        return Err(Error::bad("Unknown ping kind"));
    }
    Ok(PingSend {
        id: ping.id,
        kind: ping.kind,
        position: checked_position(ping.position)?,
        target: ping.target.map(checked_target).transpose()?,
        far: ping.far,
    })
}

fn refused(why: PingRefused) -> Error {
    match why {
        PingRefused::NoParty => Error::msg(ErrorCode::NotFound, "You are not in a party"),
        PingRefused::Hidden => Error::msg(ErrorCode::Forbidden, "Pings are off while you appear offline"),
        PingRefused::NotYours => Error::msg(ErrorCode::Conflict, "That ping id is taken"),
        PingRefused::TargetGone => Error::msg(ErrorCode::NotFound, "That ping has ended"),
        PingRefused::BadTarget => Error::bad("Only another member's ping can be joined"),
        PingRefused::AlreadyOnWay => Error::msg(ErrorCode::Conflict, "You are already on your way to that ping"),
    }
}

fn checked_presence(presence: PresenceSet) -> Result<PresenceSet> {
    if presence.state == PresenceState::Offline {
        return Err(Error::bad("state is online or in_game"));
    }
    Ok(PresenceSet {
        state: presence.state,
        activity: presence.activity,
        server: presence.server.as_ref().map(validate::server).transpose()?,
        dimension: presence.dimension.as_deref().map(validate::dimension).transpose()?,
        players: presence.players.map(|p| p.min(100_000)),
    })
}

async fn handle(state: &Shared, conn: ConnId, account: &Account, message: ClientMessage) -> Result<()> {
    let me = account.uuid();
    match message {
        ClientMessage::Auth { .. } => return Err(Error::bad("Already signed in")),
        ClientMessage::Heartbeat => state.hub.send_conn(conn, &ServerMessage::HeartbeatAck),
        ClientMessage::PresenceSet(presence) => {
            state.limiter.check(rules::PRESENCE_SET, conn)?;
            state.hub.set_presence(conn, checked_presence(presence)?);
        }
        ClientMessage::PartyEvent { event: _, ready } => {
            let id = party::id_of(&state.db, me).await?.ok_or_else(Error::not_found)?;
            set_ready(state, me, id, ready).await?;
        }
        ClientMessage::PartyPos(position) => {
            state.flags.require(Feature::Positions)?;
            state.limiter.check(rules::PARTY_POS, me)?;
            // Relayed to the party and kept in memory only; dropped unless the player shares it.
            state.hub.position(MemberPosition {
                from: me,
                position: checked_position(position)?,
                at: util::now_ms(),
            });
        }
        ClientMessage::Ping(ping) => {
            state.flags.require(Feature::Positions)?;
            state.flags.require(Feature::Pings)?;
            let ping = checked_ping(ping)?;
            let now = util::now_ms();
            let kind = ping.kind.unwrap_or(PingKind::Go);
            match state.hub.ping_cost(me, ping.id, kind, now) {
                PingCost::New => {
                    state.limiter.check(rules::PING_BURST, me)?;
                    state.limiter.check(rules::PING_MINUTE, me)?;
                }
                PingCost::Light => state.limiter.check(rules::PING_UPDATE, me)?,
            }
            state.hub.ping(me, ping, now).map_err(refused)?;
        }
        ClientMessage::PingClear { id } => {
            // Allowed with the switches off: there is nothing live then, and a take-back never hurts.
            state.limiter.check(rules::PING_UPDATE, me)?;
            state.hub.ping_clear(me, id, util::now_ms());
        }
        ClientMessage::EmotePlay { emote } => {
            state.flags.require(Feature::Cosmetics)?;
            if let Some(name) = &emote {
                if !catalog::EMOTES.contains(&name.as_str()) {
                    return Err(Error::bad("Unknown emote"));
                }
                state.limiter.check(rules::EMOTE, me)?;
            } else {
                // Counted apart, so a stop right after a start is not lost.
                state.limiter.check(rules::EMOTE_STOP, me)?;
            }
            state.hub.emote(
                me,
                &ServerMessage::EmotePlay {
                    from: me,
                    emote,
                    at: util::now_ms(),
                },
            );
        }
        ClientMessage::WatchCosmetics { uuids } => {
            state.limiter.check(rules::WATCH, conn)?;
            if uuids.len() > COSMETICS_BATCH_MAX {
                return Err(Error::bad("Too many uuids"));
            }
            let mut seen = wardrobe::seen_by(state, me, &uuids).await?;
            let mut allowed: HashMap<Uuid, bool> = HashMap::new();
            let mut players = HashMap::new();
            for uuid in uuids {
                let entry = seen.remove(&uuid);
                allowed.insert(uuid, entry.as_ref().is_some_and(|s| s.allowed));
                if let Some(loadout) = entry.and_then(|s| s.loadout) {
                    players.insert(uuid, Some(loadout));
                }
            }
            state.hub.watch(conn, allowed);
            state.hub.send_conn(conn, &ServerMessage::CosmeticsUpdate { players });
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use jello_network_proto::ping::{PingKind, PingSend, PingTarget, PingWhat};
    use jello_network_proto::ws::Position;

    use super::*;

    fn target(what: PingWhat) -> PingTarget {
        PingTarget {
            what,
            key: None,
            entity: None,
            uuid: None,
            count: None,
            ping: None,
        }
    }

    fn ping(kind: PingKind, x: f64, target: Option<PingTarget>) -> PingSend {
        PingSend {
            id: Some(Uuid::new_v4()),
            kind: Some(kind),
            position: Position {
                dim: "minecraft:overworld".into(),
                x,
                y: 64.0,
                z: -88.5,
                yaw: None,
                server: Some("play.example.net".into()),
            },
            target,
            far: None,
        }
    }

    #[test]
    fn a_good_ping_passes_unchanged() {
        let t = PingTarget {
            key: Some("minecraft:zombie".into()),
            entity: Some(4211),
            ..target(PingWhat::Entity)
        };
        let checked = checked_ping(ping(PingKind::Danger, 412.5, Some(t.clone()))).unwrap();
        assert_eq!(checked.target, Some(t));
        assert_eq!(checked.kind, Some(PingKind::Danger));
        let item = PingTarget {
            key: Some("minecraft:diamond".into()),
            count: Some(999),
            ..target(PingWhat::Item)
        };
        assert!(checked_ping(ping(PingKind::Loot, 0.0, Some(item))).is_ok());
        assert!(checked_ping(ping(PingKind::Help, 0.0, Some(target(PingWhat::Myself)))).is_ok());
    }

    #[test]
    fn refuses_an_unknown_kind_or_target() {
        assert!(checked_ping(ping(PingKind::Unknown, 0.0, None)).is_err());
        assert!(checked_ping(ping(PingKind::Go, 0.0, Some(target(PingWhat::Unknown)))).is_err());
    }

    #[test]
    fn refuses_out_of_range_positions_and_bad_dimensions() {
        assert!(checked_ping(ping(PingKind::Go, 30_000_001.0, None)).is_err());
        assert!(checked_ping(ping(PingKind::Go, f64::NAN, None)).is_err());
        assert!(checked_ping(ping(PingKind::Go, f64::INFINITY, None)).is_err());
        let mut high = ping(PingKind::Go, 0.0, None);
        high.position.y = 100_001.0;
        assert!(checked_ping(high).is_err());
        let mut dim = ping(PingKind::Go, 0.0, None);
        dim.position.dim = "Overworld".into();
        assert!(checked_ping(dim).is_err());
        let mut server = ping(PingKind::Go, 0.0, None);
        server.position.server = Some("play.example.net; rm -rf".into());
        assert!(checked_ping(server).is_err());
    }

    #[test]
    fn refuses_free_text_in_the_target_key() {
        for key in [
            "Zombie",
            "minecraft:zombie ",
            "minecraft:Zombie",
            "zombie",
            "minecraft:",
            ":zombie",
            "hello world:x",
            "minecraft:zombie\u{202e}",
            "§cminecraft:zombie",
        ] {
            let t = PingTarget {
                key: Some(key.into()),
                ..target(PingWhat::Entity)
            };
            assert!(checked_ping(ping(PingKind::Danger, 0.0, Some(t))).is_err(), "{key:?} passed");
        }
        let long = PingTarget {
            key: Some(format!("minecraft:{}", "a".repeat(87))),
            ..target(PingWhat::Block)
        };
        assert!(checked_ping(ping(PingKind::Go, 0.0, Some(long))).is_err(), "97 characters");
        let max = PingTarget {
            key: Some(format!("minecraft:{}", "a".repeat(86))),
            ..target(PingWhat::Block)
        };
        assert!(checked_ping(ping(PingKind::Go, 0.0, Some(max))).is_ok(), "96 characters");
        let path = PingTarget {
            key: Some("mymod:ores/deep_iron.v2".into()),
            ..target(PingWhat::Block)
        };
        assert!(checked_ping(ping(PingKind::Loot, 0.0, Some(path))).is_ok());
    }

    #[test]
    fn refuses_counts_outside_1_to_999() {
        for count in [0, 1_000, u32::MAX] {
            let t = PingTarget {
                count: Some(count),
                ..target(PingWhat::Item)
            };
            assert!(checked_ping(ping(PingKind::Loot, 0.0, Some(t))).is_err(), "{count}");
        }
    }

    #[test]
    fn refusals_say_why_with_the_right_code() {
        assert_eq!(refused(PingRefused::NoParty).code, ErrorCode::NotFound);
        assert_eq!(refused(PingRefused::Hidden).code, ErrorCode::Forbidden);
        assert_eq!(refused(PingRefused::NotYours).code, ErrorCode::Conflict);
        assert_eq!(refused(PingRefused::TargetGone).code, ErrorCode::NotFound);
        assert_eq!(refused(PingRefused::BadTarget).code, ErrorCode::BadRequest);
        assert_eq!(refused(PingRefused::AlreadyOnWay).code, ErrorCode::Conflict);
    }
}
