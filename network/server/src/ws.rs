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
    COSMETICS_BATCH_MAX, WS_AUTH_SECS, WS_FRAME_MAX_BYTES, WS_FRAMES_PER_SEC, WS_IDLE_SECS,
};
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
use crate::hub::{ConnId, Out};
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
    let party = match party::id_of(&state.db, me).await? {
        Some(id) => party::load(state, id).await?,
        None => None,
    };
    Ok(ServerMessage::Ready(Box::new(Ready {
        user: db::me(&account.user, account.sanctions),
        presence: friends,
        party,
        invites: party::invites_to(&state.db, me).await?,
        positions: state.hub.positions_for(me),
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
        ClientMessage::Ping(position) => {
            state.flags.require(Feature::Positions)?;
            state.limiter.check(rules::PING_BURST, me)?;
            state.limiter.check(rules::PING_MINUTE, me)?;
            let sent = state.hub.ping(MemberPosition {
                from: me,
                position: checked_position(position)?,
                at: util::now_ms(),
            });
            if !sent {
                return Err(Error::msg(ErrorCode::NotFound, "You are not in a party"));
            }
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
