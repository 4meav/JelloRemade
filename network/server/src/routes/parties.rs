//! Parties: up to eight friends, one profile and server, launched together.

use axum::Json;
use axum::extract::State;
use axum::http::StatusCode;
use jello_network_proto::error::ErrorCode;
use jello_network_proto::limits::{PARTY_INVITE_SECS, PARTY_MAX_MEMBERS};
use jello_network_proto::party::{InviteCreate, Party, PartyCreate, PartyInvite, PartyMe, PartyPatch, ReadySet};
use jello_network_proto::social::UserRef;
use jello_network_proto::ws::{PartyEvent, PartyEventKind, ServerMessage};
use uuid::Uuid;

use super::{Body, Params, waypoints};
use crate::auth::{Account, Authed};
use crate::error::{Error, Result};
use crate::features::Feature;
use crate::ratelimit::rules;
use crate::state::Shared;
use crate::{db, party, util, validate};

/// The caller's party id must be the one in the path.
async fn require_member(state: &Shared, user: Uuid, id: Uuid) -> Result<()> {
    if party::id_of(&state.db, user).await? == Some(id) {
        Ok(())
    } else {
        Err(Error::not_found())
    }
}

async fn require_leader(state: &Shared, user: Uuid, id: Uuid) -> Result<()> {
    require_member(state, user, id).await?;
    let leader: Uuid = sqlx::query_scalar("SELECT leader FROM parties WHERE id = $1")
        .bind(id)
        .fetch_one(&state.db)
        .await?;
    if leader == user {
        Ok(())
    } else {
        Err(Error::msg(ErrorCode::Forbidden, "Only the party leader can do that"))
    }
}

async fn loaded(state: &Shared, id: Uuid) -> Result<Json<Party>> {
    party::load(state, id).await?.map(Json).ok_or_else(Error::not_found)
}

/// Friends only, and never past a block.
async fn may_invite(state: &Shared, me: Uuid, target: Uuid) -> Result<UserRef> {
    if target == me {
        return Err(Error::bad("That is you"));
    }
    if db::blocked(&state.db, me, target).await? {
        return Err(Error::not_found());
    }
    if !db::are_friends(&state.db, me, target).await? {
        return Err(Error::new(ErrorCode::NotFriends));
    }
    db::user_ref(&state.db, target).await?.ok_or_else(Error::not_found)
}

async fn send_invite(state: &Shared, account: &Account, id: Uuid, to: UserRef) -> Result<PartyInvite> {
    state.limiter.check(rules::INVITE, account.uuid())?;
    let now = util::now_ms();
    let expires = now + PARTY_INVITE_SECS as i64 * 1000;
    sqlx::query(
        "INSERT INTO party_invites (party_id, invitee, inviter, created_at, expires_at) VALUES ($1, $2, $3, $4, $5) \
         ON CONFLICT (party_id, invitee) DO UPDATE SET inviter = EXCLUDED.inviter, \
         created_at = EXCLUDED.created_at, expires_at = EXCLUDED.expires_at",
    )
    .bind(id)
    .bind(to.uuid)
    .bind(account.uuid())
    .bind(now)
    .bind(expires)
    .execute(&state.db)
    .await?;
    let invite = party::invites_to(&state.db, to.uuid)
        .await?
        .into_iter()
        .find(|i| i.party_id == id)
        .ok_or_else(|| Error::new(ErrorCode::Conflict))?;
    state.hub.send(
        to.uuid,
        &ServerMessage::PartyEvent(PartyEvent {
            event: PartyEventKind::Invite,
            party: None,
            invite: Some(invite.clone()),
            party_id: Some(id),
            uuid: Some(account.uuid()),
        }),
    );
    Ok(invite)
}

pub async fn mine(State(state): State<Shared>, Authed(account): Authed) -> Result<Json<PartyMe>> {
    let me = account.uuid();
    let party = match party::id_of(&state.db, me).await? {
        Some(id) => party::load(&state, id).await?,
        None => None,
    };
    Ok(Json(PartyMe {
        party,
        invites: party::invites_to(&state.db, me).await?,
    }))
}

pub async fn create(
    State(state): State<Shared>,
    Authed(account): Authed,
    Body(body): Body<PartyCreate>,
) -> Result<(StatusCode, Json<Party>)> {
    let me = account.uuid();
    state.flags.require(Feature::Parties)?;
    if party::id_of(&state.db, me).await?.is_some() {
        return Err(Error::msg(ErrorCode::Conflict, "Leave your party first"));
    }
    if body.invite.len() >= PARTY_MAX_MEMBERS {
        return Err(Error::new(ErrorCode::PartyFull));
    }
    let profile = body.profile.as_ref().map(validate::profile).transpose()?;
    let server = body.server.as_ref().map(validate::server).transpose()?;
    // Check every invitee before anything is created.
    let mut invitees = Vec::new();
    for target in body.invite {
        invitees.push(may_invite(&state, me, target).await?);
    }

    let id = Uuid::new_v4();
    let now = util::now_ms();
    let mut tx = state.db.begin().await?;
    sqlx::query("INSERT INTO parties (id, leader, profile, server, created_at) VALUES ($1, $2, $3, $4, $5)")
        .bind(id)
        .bind(me)
        .bind(profile.map(|p| serde_json::to_string(&p)).transpose().map_err(Error::internal)?)
        .bind(server.map(|s| serde_json::to_string(&s)).transpose().map_err(Error::internal)?)
        .bind(now)
        .execute(&mut *tx)
        .await?;
    // One party per player: a second create racing this one fails on the unique user.
    sqlx::query("INSERT INTO party_members (party_id, user_uuid, joined_at) VALUES ($1, $2, $3)")
        .bind(id)
        .bind(me)
        .bind(now)
        .execute(&mut *tx)
        .await?;
    tx.commit().await?;

    // The party exists now: an invite that hits the rate limit is left out, which the answer's `invites` shows.
    for to in invitees {
        if send_invite(&state, &account, id, to).await.is_err() {
            break;
        }
    }
    let party = party::announce(&state, id, PartyEventKind::Updated, me)
        .await?
        .ok_or_else(Error::not_found)?;
    Ok((StatusCode::CREATED, Json(party)))
}

pub async fn update(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(id): Params<Uuid>,
    Body(body): Body<PartyPatch>,
) -> Result<Json<Party>> {
    let me = account.uuid();
    state.flags.require(Feature::Parties)?;
    require_leader(&state, me, id).await?;
    let profile = body.profile.as_ref().map(validate::profile).transpose()?;
    let server = body.server.as_ref().map(validate::server).transpose()?;
    sqlx::query("UPDATE parties SET profile = COALESCE($2, profile), server = COALESCE($3, server) WHERE id = $1")
        .bind(id)
        .bind(profile.map(|p| serde_json::to_string(&p)).transpose().map_err(Error::internal)?)
        .bind(server.map(|s| serde_json::to_string(&s)).transpose().map_err(Error::internal)?)
        .execute(&state.db)
        .await?;
    party::announce(&state, id, PartyEventKind::Updated, me).await?;
    loaded(&state, id).await
}

pub async fn invite(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(id): Params<Uuid>,
    Body(body): Body<InviteCreate>,
) -> Result<(StatusCode, Json<PartyInvite>)> {
    let me = account.uuid();
    state.flags.require(Feature::Parties)?;
    require_member(&state, me, id).await?;
    let to = may_invite(&state, me, body.uuid).await?;
    let party = party::load(&state, id).await?.ok_or_else(Error::not_found)?;
    if party.members.iter().any(|m| m.uuid == to.uuid) {
        return Err(Error::msg(ErrorCode::Conflict, "Already in the party"));
    }
    if party.members.len() >= PARTY_MAX_MEMBERS {
        return Err(Error::new(ErrorCode::PartyFull));
    }
    let invite = send_invite(&state, &account, id, to).await?;
    party::announce(&state, id, PartyEventKind::Updated, me).await?;
    Ok((StatusCode::CREATED, Json(invite)))
}

pub async fn decline(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(id): Params<Uuid>,
) -> Result<StatusCode> {
    let me = account.uuid();
    let inviter: Uuid =
        sqlx::query_scalar("DELETE FROM party_invites WHERE party_id = $1 AND invitee = $2 RETURNING inviter")
            .bind(id)
            .bind(me)
            .fetch_optional(&state.db)
            .await?
            .ok_or_else(Error::not_found)?;
    state.hub.send(
        inviter,
        &ServerMessage::PartyEvent(PartyEvent {
            event: PartyEventKind::InviteCancelled,
            party: None,
            invite: None,
            party_id: Some(id),
            uuid: Some(me),
        }),
    );
    party::announce(&state, id, PartyEventKind::Updated, me).await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn join(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(id): Params<Uuid>,
) -> Result<Json<Party>> {
    let me = account.uuid();
    state.flags.require(Feature::Parties)?;
    if party::id_of(&state.db, me).await? == Some(id) {
        return loaded(&state, id).await;
    }
    let invited: bool = sqlx::query_scalar(
        "SELECT EXISTS (SELECT 1 FROM party_invites WHERE party_id = $1 AND invitee = $2 AND expires_at > $3)",
    )
    .bind(id)
    .bind(me)
    .bind(util::now_ms())
    .fetch_one(&state.db)
    .await?;
    if !invited {
        return Err(Error::msg(ErrorCode::NotFound, "That invite has expired"));
    }
    // Looked at before leaving, so a full party does not cost you the one you are in.
    let count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM party_members WHERE party_id = $1")
        .bind(id)
        .fetch_one(&state.db)
        .await?;
    if count >= PARTY_MAX_MEMBERS as i64 {
        return Err(Error::new(ErrorCode::PartyFull));
    }
    party::leave(&state, me).await?;

    let now = util::now_ms();
    let mut tx = state.db.begin().await?;
    // Locks the party so two joins can't both take the last place.
    sqlx::query("SELECT id FROM parties WHERE id = $1 FOR UPDATE")
        .bind(id)
        .fetch_optional(&mut *tx)
        .await?
        .ok_or_else(Error::not_found)?;
    let count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM party_members WHERE party_id = $1")
        .bind(id)
        .fetch_one(&mut *tx)
        .await?;
    if count >= PARTY_MAX_MEMBERS as i64 {
        return Err(Error::new(ErrorCode::PartyFull));
    }
    sqlx::query("INSERT INTO party_members (party_id, user_uuid, joined_at) VALUES ($1, $2, $3)")
        .bind(id)
        .bind(me)
        .bind(now)
        .execute(&mut *tx)
        .await?;
    sqlx::query("DELETE FROM party_invites WHERE party_id = $1 AND invitee = $2")
        .bind(id)
        .bind(me)
        .execute(&mut *tx)
        .await?;
    // Folders linked to the party open to the new member.
    let folders: Vec<Uuid> = sqlx::query_scalar(
        "INSERT INTO folder_members (folder_id, user_uuid, added_at) \
         SELECT id, $2, $3 FROM waypoint_folders WHERE party_id = $1 \
         ON CONFLICT DO NOTHING RETURNING folder_id",
    )
    .bind(id)
    .bind(me)
    .bind(now)
    .fetch_all(&mut *tx)
    .await?;
    tx.commit().await?;

    let party = party::announce(&state, id, PartyEventKind::Join, me)
        .await?
        .ok_or_else(Error::not_found)?;
    party::played_together(&state, &party).await?;
    for position in state.hub.positions_for(me) {
        state.hub.send(me, &ServerMessage::PartyPos(position));
    }
    for folder in folders {
        // Every member sees the new name on the list.
        waypoints::announce_folder(&state, folder).await?;
    }
    Ok(Json(party))
}

pub async fn ready(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(id): Params<Uuid>,
    Body(body): Body<ReadySet>,
) -> Result<Json<Party>> {
    let me = account.uuid();
    require_member(&state, me, id).await?;
    set_ready(&state, me, id, body.ready).await?;
    loaded(&state, id).await
}

/// Also how the WebSocket's `party.event` `ready` lands.
pub async fn set_ready(state: &Shared, me: Uuid, id: Uuid, ready: bool) -> Result<()> {
    sqlx::query("UPDATE party_members SET ready = $3 WHERE party_id = $1 AND user_uuid = $2")
        .bind(id)
        .bind(me)
        .bind(ready)
        .execute(&state.db)
        .await?;
    party::announce(state, id, PartyEventKind::Ready, me).await?;
    Ok(())
}

pub async fn launch(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(id): Params<Uuid>,
) -> Result<Json<Party>> {
    let me = account.uuid();
    state.flags.require(Feature::Parties)?;
    require_leader(&state, me, id).await?;
    let updated = sqlx::query(
        "UPDATE parties SET launched_at = $2 WHERE id = $1 AND (profile IS NOT NULL OR server IS NOT NULL)",
    )
    .bind(id)
    .bind(util::now_ms())
    .execute(&state.db)
    .await?;
    if updated.rows_affected() == 0 {
        return Err(Error::bad("Choose a profile or a server first"));
    }
    sqlx::query("UPDATE party_members SET ready = FALSE WHERE party_id = $1")
        .bind(id)
        .execute(&state.db)
        .await?;
    let party = party::announce(&state, id, PartyEventKind::Launch, me)
        .await?
        .ok_or_else(Error::not_found)?;
    party::played_together(&state, &party).await?;
    Ok(Json(party))
}

pub async fn leave(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(id): Params<Uuid>,
) -> Result<StatusCode> {
    let me = account.uuid();
    require_member(&state, me, id).await?;
    party::leave(&state, me).await?;
    Ok(StatusCode::NO_CONTENT)
}
