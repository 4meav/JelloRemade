//! Parties: loading them, telling members what changed, and leaving.

use std::time::Duration;

use jello_network_proto::limits::PARTY_IDLE_SECS;
use jello_network_proto::party::{LaunchProfile, Party, PartyInvite, PartyMember};
use jello_network_proto::social::{ServerRef, UserRef};
use jello_network_proto::ws::{PartyEvent, PartyEventKind, ServerMessage};
use sqlx::postgres::PgRow;
use sqlx::{PgPool, Row};
use uuid::Uuid;

use crate::db;
use crate::error::Result;
use crate::state::Shared;
use crate::util;

fn json_column<T: serde::de::DeserializeOwned>(row: &PgRow, name: &str) -> Result<Option<T>> {
    let text: Option<String> = row.try_get(name)?;
    Ok(text.and_then(|t| serde_json::from_str(&t).ok()))
}

pub async fn id_of(db: &PgPool, user: Uuid) -> Result<Option<Uuid>> {
    Ok(sqlx::query_scalar("SELECT party_id FROM party_members WHERE user_uuid = $1")
        .bind(user)
        .fetch_optional(db)
        .await?)
}

/// Live invites of one party, or sent to one player.
async fn invites(db: &PgPool, column: &str, id: Uuid) -> Result<Vec<PartyInvite>> {
    let sql = format!(
        "SELECT i.party_id, i.created_at, i.expires_at, i.inviter, a.name AS inviter_name, i.invitee, \
         b.name AS invitee_name, p.profile, p.server FROM party_invites i \
         JOIN users a ON a.uuid = i.inviter JOIN users b ON b.uuid = i.invitee \
         JOIN parties p ON p.id = i.party_id \
         WHERE i.{column} = $1 AND i.expires_at > $2 ORDER BY i.created_at"
    );
    let rows = sqlx::query(&sql).bind(id).bind(util::now_ms()).fetch_all(db).await?;
    rows.iter()
        .map(|r| {
            Ok(PartyInvite {
                party_id: r.try_get("party_id")?,
                from: UserRef {
                    uuid: r.try_get("inviter")?,
                    name: r.try_get("inviter_name")?,
                },
                to: UserRef {
                    uuid: r.try_get("invitee")?,
                    name: r.try_get("invitee_name")?,
                },
                created_at: r.try_get("created_at")?,
                expires_at: r.try_get("expires_at")?,
                profile: json_column::<LaunchProfile>(r, "profile")?,
                server: json_column::<ServerRef>(r, "server")?,
            })
        })
        .collect()
}

pub async fn invites_to(db: &PgPool, user: Uuid) -> Result<Vec<PartyInvite>> {
    invites(db, "invitee", user).await
}

pub async fn load(state: &Shared, id: Uuid) -> Result<Option<Party>> {
    let Some(row) = sqlx::query("SELECT leader, profile, server, created_at, launched_at FROM parties WHERE id = $1")
        .bind(id)
        .fetch_optional(&state.db)
        .await?
    else {
        return Ok(None);
    };
    let members = sqlx::query(
        "SELECT m.user_uuid, u.name, m.ready, m.joined_at FROM party_members m \
         JOIN users u ON u.uuid = m.user_uuid WHERE m.party_id = $1 ORDER BY m.joined_at, m.user_uuid",
    )
    .bind(id)
    .fetch_all(&state.db)
    .await?
    .iter()
    .map(|r| {
        let uuid = r.try_get("user_uuid")?;
        Ok(PartyMember {
            uuid,
            name: r.try_get("name")?,
            ready: r.try_get("ready")?,
            online: state.hub.online(uuid),
            joined_at: r.try_get("joined_at")?,
        })
    })
    .collect::<Result<Vec<_>>>()?;
    Ok(Some(Party {
        id,
        leader: row.try_get("leader")?,
        members,
        invites: invites(&state.db, "party_id", id).await?,
        profile: json_column(&row, "profile")?,
        server: json_column(&row, "server")?,
        created_at: row.try_get("created_at")?,
        launched_at: row.try_get("launched_at")?,
    }))
}

/// Loads the party and tells the hub who is in it, and which members are in a block (nothing passes between them).
pub async fn refresh(state: &Shared, id: Uuid) -> Result<Option<Party>> {
    let party = load(state, id).await?;
    let members: Vec<Uuid> = party.iter().flat_map(|p| p.members.iter().map(|m| m.uuid)).collect();
    let blocks = db::blocks_among(&state.db, &members).await?;
    state.hub.set_party(id, &members, &blocks, util::now_ms());
    Ok(party)
}

/// Sends every member a `party.event` with the party as it is now.
pub async fn announce(state: &Shared, id: Uuid, event: PartyEventKind, who: Uuid) -> Result<Option<Party>> {
    let party = refresh(state, id).await?;
    if let Some(party) = &party {
        let message = ServerMessage::PartyEvent(PartyEvent {
            event,
            party: Some(Box::new(party.clone())),
            invite: None,
            party_id: Some(id),
            uuid: Some(who),
        });
        state.hub.send_many(party.members.iter().map(|m| m.uuid), &message);
    }
    Ok(party)
}

/// Takes the player out of their party, if any. The longest-standing member leads next; an empty party ends.
pub async fn leave(state: &Shared, user: Uuid) -> Result<()> {
    let Some(id) = id_of(&state.db, user).await? else {
        return Ok(());
    };
    let mut tx = state.db.begin().await?;
    let leader: Option<Uuid> = sqlx::query_scalar("SELECT leader FROM parties WHERE id = $1 FOR UPDATE")
        .bind(id)
        .fetch_optional(&mut *tx)
        .await?;
    sqlx::query("DELETE FROM party_members WHERE party_id = $1 AND user_uuid = $2")
        .bind(id)
        .bind(user)
        .execute(&mut *tx)
        .await?;
    let next: Option<Uuid> = sqlx::query_scalar(
        "SELECT user_uuid FROM party_members WHERE party_id = $1 ORDER BY joined_at, user_uuid LIMIT 1",
    )
    .bind(id)
    .fetch_optional(&mut *tx)
    .await?;
    match next {
        None => {
            sqlx::query("DELETE FROM parties WHERE id = $1").bind(id).execute(&mut *tx).await?;
        }
        Some(next) => {
            if leader == Some(user) {
                sqlx::query("UPDATE parties SET leader = $2 WHERE id = $1")
                    .bind(id)
                    .bind(next)
                    .execute(&mut *tx)
                    .await?;
            }
            sqlx::query("DELETE FROM party_invites WHERE party_id = $1 AND inviter = $2")
                .bind(id)
                .bind(user)
                .execute(&mut *tx)
                .await?;
        }
    }
    tx.commit().await?;

    state.hub.send(
        user,
        &ServerMessage::PartyEvent(PartyEvent {
            event: PartyEventKind::Removed,
            party: None,
            invite: None,
            party_id: Some(id),
            uuid: Some(user),
        }),
    );
    announce(state, id, PartyEventKind::Leave, user).await?;
    Ok(())
}

/// Remembers, per friend pair, when they were last in a party together (and where, if both show their server).
pub async fn played_together(state: &Shared, party: &Party) -> Result<()> {
    let ids: Vec<Uuid> = party.members.iter().map(|m| m.uuid).collect();
    let server = party.server.as_ref().and_then(|s| serde_json::to_string(s).ok());
    sqlx::query(
        "UPDATE friendships f SET last_together_at = $2, last_together_server = \
         CASE WHEN a.show_server AND b.show_server THEN $3 ELSE NULL END \
         FROM users a, users b WHERE a.uuid = f.user_a AND b.uuid = f.user_b \
         AND f.status = 'accepted' AND f.user_a = ANY($1) AND f.user_b = ANY($1)",
    )
    .bind(&ids)
    .bind(util::now_ms())
    .bind(server)
    .execute(&state.db)
    .await?;
    Ok(())
}

/// Puts the parties that survived a restart into the hub.
pub async fn load_all(state: &Shared) -> Result<()> {
    let ids: Vec<Uuid> = sqlx::query_scalar("SELECT id FROM parties").fetch_all(&state.db).await?;
    for id in ids {
        refresh(state, id).await?;
    }
    Ok(())
}

/// Removes members who have had no client connected for a while.
pub async fn drop_idle(state: &Shared) -> Result<()> {
    for user in state.hub.idle_members(Duration::from_secs(PARTY_IDLE_SECS)) {
        leave(state, user).await?;
    }
    Ok(())
}
