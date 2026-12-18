//! Friends, requests and blocks.

use std::collections::HashSet;

use axum::Json;
use axum::extract::State;
use axum::http::StatusCode;
use axum::response::{IntoResponse, Response};
use jello_network_proto::Millis;
use jello_network_proto::error::ErrorCode;
use jello_network_proto::limits::{BLOCKS_MAX, FRIENDS_MAX};
use jello_network_proto::social::{
    Friend, FriendProfile, FriendRequest, FriendRequestCreate, FriendRequestResult, FriendsResponse, LastTogether,
    Presence, PresenceState, ServerRef, SharedFolderRef, UserRef,
};
use jello_network_proto::ws::{FriendEvent, FriendEventKind, ServerMessage};
use sqlx::Row;
use sqlx::postgres::PgRow;
use uuid::Uuid;

use super::{Body, Params};
use crate::auth::Authed;
use crate::error::{Error, Result};
use crate::ratelimit::rules;
use crate::state::Shared;
use crate::{db, party, util, wardrobe};

const FRIEND_SELECT: &str = "SELECT u.uuid, u.name, u.last_seen_at, \
     COALESCE(f.accepted_at, f.created_at) AS since, \
     (SELECT COUNT(*) FROM messages m WHERE m.sender = u.uuid AND m.recipient = $1 AND m.read_at IS NULL) AS unread \
     FROM friendships f JOIN users u ON u.uuid = CASE WHEN f.user_a = $1 THEN f.user_b ELSE f.user_a END \
     WHERE f.status = 'accepted' AND (f.user_a = $1 OR f.user_b = $1)";

/// The friend's presence as their friends see it. `last_seen` is frozen while they appear offline.
pub fn presence_of(state: &Shared, user: Uuid, last_seen: Millis) -> Presence {
    match state.hub.presence(user) {
        Some(p) if p.state != PresenceState::Offline => p,
        _ => Presence::offline(Some(last_seen)),
    }
}

fn read_friend(state: &Shared, row: &PgRow) -> Result<Friend> {
    let uuid = row.try_get("uuid")?;
    Ok(Friend {
        uuid,
        name: row.try_get("name")?,
        since: row.try_get("since")?,
        presence: presence_of(state, uuid, row.try_get("last_seen_at")?),
        unread: row.try_get::<i64, _>("unread")? as u32,
    })
}

/// `other` as `me` sees them in the friend list; `None` when they are not friends.
pub async fn friend(state: &Shared, me: Uuid, other: Uuid) -> Result<Option<Friend>> {
    let sql = format!("{FRIEND_SELECT} AND u.uuid = $2");
    let row = sqlx::query(&sql).bind(me).bind(other).fetch_optional(&state.db).await?;
    row.as_ref().map(|r| read_friend(state, r)).transpose()
}

fn event(event: FriendEventKind) -> FriendEvent {
    FriendEvent {
        event,
        request: None,
        friend: None,
        uuid: None,
        request_id: None,
    }
}

/// Tells one player that another is no longer their friend.
fn send_removed(state: &Shared, to: Uuid, who: Uuid) {
    state.hub.send(
        to,
        &ServerMessage::FriendEvent(FriendEvent {
            uuid: Some(who),
            ..event(FriendEventKind::Removed)
        }),
    );
}

pub async fn list(State(state): State<Shared>, Authed(account): Authed) -> Result<Json<FriendsResponse>> {
    let me = account.uuid();
    let sql = format!("{FRIEND_SELECT} ORDER BY u.name_lower");
    let friends = sqlx::query(&sql)
        .bind(me)
        .fetch_all(&state.db)
        .await?
        .iter()
        .map(|r| read_friend(&state, r))
        .collect::<Result<Vec<_>>>()?;

    let pending = sqlx::query(
        "SELECT f.id, f.created_at, a.uuid AS from_uuid, a.name AS from_name, b.uuid AS to_uuid, b.name AS to_name \
         FROM friendships f JOIN users a ON a.uuid = f.requester \
         JOIN users b ON b.uuid = CASE WHEN f.user_a = f.requester THEN f.user_b ELSE f.user_a END \
         WHERE f.status = 'pending' AND (f.user_a = $1 OR f.user_b = $1) ORDER BY f.created_at",
    )
    .bind(me)
    .fetch_all(&state.db)
    .await?;
    let mut incoming = Vec::new();
    let mut outgoing = Vec::new();
    for r in &pending {
        let request = FriendRequest {
            id: r.try_get("id")?,
            from: UserRef {
                uuid: r.try_get("from_uuid")?,
                name: r.try_get("from_name")?,
            },
            to: UserRef {
                uuid: r.try_get("to_uuid")?,
                name: r.try_get("to_name")?,
            },
            created_at: r.try_get("created_at")?,
        };
        if request.from.uuid == me {
            outgoing.push(request);
        } else {
            incoming.push(request);
        }
    }

    let blocked = sqlx::query(
        "SELECT u.uuid, u.name FROM blocks b JOIN users u ON u.uuid = b.blocked \
         WHERE b.blocker = $1 ORDER BY u.name_lower",
    )
    .bind(me)
    .fetch_all(&state.db)
    .await?
    .iter()
    .map(|r| {
        Ok(UserRef {
            uuid: r.try_get("uuid")?,
            name: r.try_get("name")?,
        })
    })
    .collect::<Result<Vec<_>>>()?;

    Ok(Json(FriendsResponse {
        friends,
        incoming,
        outgoing,
        blocked,
    }))
}

async fn room_for_friend(state: &Shared, users: [Uuid; 2]) -> Result<()> {
    for user in users {
        let count: i64 = sqlx::query_scalar(
            "SELECT COUNT(*) FROM friendships WHERE status = 'accepted' AND (user_a = $1 OR user_b = $1)",
        )
        .bind(user)
        .fetch_one(&state.db)
        .await?;
        if count >= FRIENDS_MAX {
            return Err(Error::msg(ErrorCode::Conflict, "The friend list is full"));
        }
    }
    Ok(())
}

/// Turns a pending request from `requester` into a friendship and tells them.
async fn befriend(state: &Shared, me: Uuid, request: Uuid, requester: Uuid) -> Result<Friend> {
    room_for_friend(state, [me, requester]).await?;
    let updated = sqlx::query("UPDATE friendships SET status = 'accepted', accepted_at = $2 WHERE id = $1 AND status = 'pending'")
        .bind(request)
        .bind(util::now_ms())
        .execute(&state.db)
        .await?;
    if updated.rows_affected() == 0 {
        return Err(Error::not_found());
    }
    if let Some(mine) = friend(state, requester, me).await? {
        state.hub.send(
            requester,
            &ServerMessage::FriendEvent(FriendEvent {
                friend: Some(mine),
                request_id: Some(request),
                ..event(FriendEventKind::Accepted)
            }),
        );
    }
    wardrobe::refresh(state, me).await?;
    wardrobe::refresh(state, requester).await?;
    friend(state, me, requester).await?.ok_or_else(Error::not_found)
}

pub async fn request(
    State(state): State<Shared>,
    Authed(account): Authed,
    Body(body): Body<FriendRequestCreate>,
) -> Result<Response> {
    let me = account.uuid();
    state.limiter.check(rules::FRIEND_REQUEST, me)?;
    let absent = || Error::msg(ErrorCode::NotFound, "That player isn't on Jello Network.");
    let target: Uuid = match (body.uuid, body.name.as_deref()) {
        (Some(uuid), _) => uuid,
        (None, Some(name)) => sqlx::query_scalar(
            "SELECT uuid FROM users WHERE name_lower = $1 ORDER BY last_seen_at DESC LIMIT 1",
        )
        .bind(name.trim().to_ascii_lowercase())
        .fetch_optional(&state.db)
        .await?
        .ok_or_else(absent)?,
        (None, None) => return Err(Error::bad("Give a name or a uuid")),
    };
    if target == me {
        return Err(Error::bad("That is you"));
    }
    let to = db::user_ref(&state.db, target).await?.ok_or_else(absent)?;
    // A block answers like an unknown player, so it is never revealed.
    if db::blocked(&state.db, me, target).await? || db::sanctions(&state.db, target).await?.banned {
        return Err(absent());
    }

    let (a, b) = db::pair(me, target);
    let existing = sqlx::query("SELECT id, status, requester FROM friendships WHERE user_a = $1 AND user_b = $2")
        .bind(a)
        .bind(b)
        .fetch_optional(&state.db)
        .await?;
    if let Some(row) = existing {
        let requester: Uuid = row.try_get("requester")?;
        if row.try_get::<&str, _>("status")? == "pending" && requester == target {
            let friend = befriend(&state, me, row.try_get("id")?, target).await?;
            return Ok(Json(FriendRequestResult {
                request: None,
                friend: Some(friend),
            })
            .into_response());
        }
        return Err(Error::msg(ErrorCode::Conflict, "You already asked, or you are already friends."));
    }

    room_for_friend(&state, [me, target]).await?;
    let request = FriendRequest {
        id: Uuid::new_v4(),
        from: UserRef {
            uuid: me,
            name: account.user.name.clone(),
        },
        to,
        created_at: util::now_ms(),
    };
    sqlx::query(
        "INSERT INTO friendships (id, user_a, user_b, requester, status, created_at) \
         VALUES ($1, $2, $3, $4, 'pending', $5)",
    )
    .bind(request.id)
    .bind(a)
    .bind(b)
    .bind(me)
    .bind(request.created_at)
    .execute(&state.db)
    .await?;
    state.hub.send(
        target,
        &ServerMessage::FriendEvent(FriendEvent {
            request: Some(request.clone()),
            ..event(FriendEventKind::Request)
        }),
    );
    let body = FriendRequestResult {
        request: Some(request),
        friend: None,
    };
    Ok((StatusCode::CREATED, Json(body)).into_response())
}

pub async fn accept(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(id): Params<Uuid>,
) -> Result<Json<Friend>> {
    let me = account.uuid();
    let requester: Uuid = sqlx::query_scalar(
        "SELECT requester FROM friendships WHERE id = $1 AND status = 'pending' AND requester <> $2 \
         AND (user_a = $2 OR user_b = $2)",
    )
    .bind(id)
    .bind(me)
    .fetch_optional(&state.db)
    .await?
    .ok_or_else(Error::not_found)?;
    Ok(Json(befriend(&state, me, id, requester).await?))
}

/// Declines a request sent to you, or takes back one you sent.
pub async fn cancel(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(id): Params<Uuid>,
) -> Result<StatusCode> {
    let me = account.uuid();
    let row = sqlx::query(
        "DELETE FROM friendships WHERE id = $1 AND status = 'pending' AND (user_a = $2 OR user_b = $2) \
         RETURNING user_a, user_b",
    )
    .bind(id)
    .bind(me)
    .fetch_optional(&state.db)
    .await?
    .ok_or_else(Error::not_found)?;
    let (a, b): (Uuid, Uuid) = (row.try_get("user_a")?, row.try_get("user_b")?);
    state.hub.send(
        if a == me { b } else { a },
        &ServerMessage::FriendEvent(FriendEvent {
            request_id: Some(id),
            ..event(FriendEventKind::RequestCancelled)
        }),
    );
    Ok(StatusCode::NO_CONTENT)
}

pub async fn remove(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(other): Params<Uuid>,
) -> Result<StatusCode> {
    let me = account.uuid();
    let (a, b) = db::pair(me, other);
    let removed = sqlx::query("DELETE FROM friendships WHERE user_a = $1 AND user_b = $2 AND status = 'accepted'")
        .bind(a)
        .bind(b)
        .execute(&state.db)
        .await?;
    if removed.rows_affected() == 0 {
        return Err(Error::not_found());
    }
    send_removed(&state, other, me);
    wardrobe::refresh(&state, me).await?;
    wardrobe::refresh(&state, other).await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn profile(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(other): Params<Uuid>,
) -> Result<Json<FriendProfile>> {
    let me = account.uuid();
    let friend = friend(&state, me, other).await?.ok_or_else(Error::not_found)?;

    let theirs: HashSet<Uuid> = db::friend_ids(&state.db, other).await?.into_iter().collect();
    let shared: Vec<Uuid> = db::friend_ids(&state.db, me)
        .await?
        .into_iter()
        .filter(|id| theirs.contains(id))
        .collect();
    let mutual = sqlx::query("SELECT uuid, name FROM users WHERE uuid = ANY($1) ORDER BY name_lower LIMIT 5")
        .bind(&shared)
        .fetch_all(&state.db)
        .await?
        .iter()
        .map(|r| {
            Ok(UserRef {
                uuid: r.try_get("uuid")?,
                name: r.try_get("name")?,
            })
        })
        .collect::<Result<Vec<_>>>()?;

    let shared_folders = sqlx::query(
        "SELECT f.id, f.name, (SELECT COUNT(*) FROM waypoints w WHERE w.folder_id = f.id \
         AND (w.expires_at IS NULL OR w.expires_at > $3)) AS waypoints FROM waypoint_folders f \
         WHERE EXISTS (SELECT 1 FROM folder_members m WHERE m.folder_id = f.id AND m.user_uuid = $1) \
         AND EXISTS (SELECT 1 FROM folder_members m WHERE m.folder_id = f.id AND m.user_uuid = $2) \
         ORDER BY f.name",
    )
    .bind(me)
    .bind(other)
    .bind(util::now_ms())
    .fetch_all(&state.db)
    .await?
    .iter()
    .map(|r| {
        Ok(SharedFolderRef {
            id: r.try_get("id")?,
            name: r.try_get("name")?,
            waypoint_count: r.try_get::<i64, _>("waypoints")? as u32,
        })
    })
    .collect::<Result<Vec<_>>>()?;

    let (a, b) = db::pair(me, other);
    let row = sqlx::query(
        "SELECT last_together_at, last_together_server FROM friendships WHERE user_a = $1 AND user_b = $2",
    )
    .bind(a)
    .bind(b)
    .fetch_one(&state.db)
    .await?;
    let server: Option<String> = row.try_get("last_together_server")?;
    let last_together = row
        .try_get::<Option<Millis>, _>("last_together_at")?
        .map(|at| LastTogether {
            at,
            server: server.and_then(|s| serde_json::from_str::<ServerRef>(&s).ok()),
        });

    let loadout = wardrobe::seen_by(&state, me, &[other])
        .await?
        .remove(&other)
        .and_then(|s| s.loadout);

    Ok(Json(FriendProfile {
        friend,
        mutual_count: shared.len() as u32,
        mutual,
        shared_folders,
        last_together,
        loadout,
    }))
}

pub async fn block(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(other): Params<Uuid>,
) -> Result<StatusCode> {
    let me = account.uuid();
    if other == me {
        return Err(Error::bad("That is you"));
    }
    if db::user_ref(&state.db, other).await?.is_none() {
        return Err(Error::not_found());
    }
    let count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM blocks WHERE blocker = $1")
        .bind(me)
        .fetch_one(&state.db)
        .await?;
    if count >= BLOCKS_MAX {
        return Err(Error::msg(ErrorCode::Conflict, "The block list is full"));
    }
    let (a, b) = db::pair(me, other);
    let mut tx = state.db.begin().await?;
    sqlx::query("INSERT INTO blocks (blocker, blocked, created_at) VALUES ($1, $2, $3) ON CONFLICT DO NOTHING")
        .bind(me)
        .bind(other)
        .bind(util::now_ms())
        .execute(&mut *tx)
        .await?;
    let status: Option<String> =
        sqlx::query_scalar("DELETE FROM friendships WHERE user_a = $1 AND user_b = $2 RETURNING status")
            .bind(a)
            .bind(b)
            .fetch_optional(&mut *tx)
            .await?;
    sqlx::query("DELETE FROM party_invites WHERE (inviter = $1 AND invitee = $2) OR (inviter = $2 AND invitee = $1)")
        .bind(me)
        .bind(other)
        .execute(&mut *tx)
        .await?;
    tx.commit().await?;

    // Two players in a block don't stay in one party.
    let mine = party::id_of(&state.db, me).await?;
    if let Some(id) = mine
        && party::id_of(&state.db, other).await? == Some(id)
    {
        let leader: Option<Uuid> = sqlx::query_scalar("SELECT leader FROM parties WHERE id = $1")
            .bind(id)
            .fetch_optional(&state.db)
            .await?;
        party::leave(&state, if leader == Some(me) { other } else { me }).await?;
    }
    if status.as_deref() == Some("accepted") {
        send_removed(&state, other, me);
    }
    wardrobe::refresh(&state, me).await?;
    wardrobe::refresh(&state, other).await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn unblock(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(other): Params<Uuid>,
) -> Result<StatusCode> {
    let me = account.uuid();
    sqlx::query("DELETE FROM blocks WHERE blocker = $1 AND blocked = $2")
        .bind(me)
        .bind(other)
        .execute(&state.db)
        .await?;
    // In one party, pings and positions pass between the two again (unless the other one blocks too).
    if let Some(id) = party::id_of(&state.db, me).await?
        && party::id_of(&state.db, other).await? == Some(id)
    {
        party::refresh(&state, id).await?;
    }
    wardrobe::refresh(&state, me).await?;
    wardrobe::refresh(&state, other).await?;
    Ok(StatusCode::NO_CONTENT)
}
