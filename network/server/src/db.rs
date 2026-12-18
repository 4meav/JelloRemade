//! Queries several parts of the service share. All runtime-checked, so the build needs no database.

use jello_network_proto::account::{Me, Privacy};
use jello_network_proto::cosmetics::Visibility;
use jello_network_proto::social::UserRef;
use jello_network_proto::Millis;
use sqlx::postgres::PgRow;
use sqlx::{PgPool, Row};
use uuid::Uuid;

use crate::error::{Error, Result};
use crate::util;

/// The columns of `users` that [`UserRow::read`] wants.
pub const USER_COLUMNS: &str = "u.uuid, u.name, u.created_at, u.appear_offline, u.show_server, \
     u.share_position, u.cloud_sync, u.cosmetics_visible_to";

#[derive(Clone, Debug)]
pub struct UserRow {
    pub uuid: Uuid,
    pub name: String,
    pub created_at: Millis,
    pub privacy: Privacy,
    pub visible_to: Visibility,
}

impl UserRow {
    pub fn read(row: &PgRow) -> Result<UserRow> {
        let visible_to = Visibility::parse(row.try_get::<&str, _>("cosmetics_visible_to")?);
        Ok(UserRow {
            uuid: row.try_get("uuid")?,
            name: row.try_get("name")?,
            created_at: row.try_get("created_at")?,
            privacy: Privacy {
                appear_offline: row.try_get("appear_offline")?,
                show_server: row.try_get("show_server")?,
                share_position: row.try_get("share_position")?,
                show_cosmetics: visible_to != Visibility::Nobody,
                cloud_sync: row.try_get("cloud_sync")?,
            },
            visible_to,
        })
    }
}

#[derive(Clone, Copy, Debug, Default)]
pub struct Sanctions {
    pub banned: bool,
    pub muted_until: Option<Millis>,
    pub warnings: u32,
}

pub fn me(user: &UserRow, sanctions: Sanctions) -> Me {
    Me {
        uuid: user.uuid,
        name: user.name.clone(),
        created_at: user.created_at,
        privacy: user.privacy,
        muted_until: sanctions.muted_until,
        banned: sanctions.banned,
        warnings: sanctions.warnings,
    }
}

pub async fn user(db: &PgPool, uuid: Uuid) -> Result<Option<UserRow>> {
    let sql = format!("SELECT {USER_COLUMNS} FROM users u WHERE u.uuid = $1");
    let row = sqlx::query(&sql).bind(uuid).fetch_optional(db).await?;
    row.as_ref().map(UserRow::read).transpose()
}

pub async fn sanctions(db: &PgPool, uuid: Uuid) -> Result<Sanctions> {
    let row = sqlx::query(
        "SELECT COALESCE(bool_or(kind = 'ban'), FALSE) AS banned, \
         MAX(until) FILTER (WHERE kind = 'mute' AND until > $2) AS muted_until, \
         COUNT(*) FILTER (WHERE kind = 'warning') AS warnings \
         FROM sanctions WHERE user_uuid = $1",
    )
    .bind(uuid)
    .bind(util::now_ms())
    .fetch_one(db)
    .await?;
    Ok(Sanctions {
        banned: row.try_get("banned")?,
        muted_until: row.try_get("muted_until")?,
        warnings: row.try_get::<i64, _>("warnings")? as u32,
    })
}

pub async fn me_of(db: &PgPool, uuid: Uuid) -> Result<Me> {
    let user = user(db, uuid).await?.ok_or_else(Error::not_found)?;
    Ok(me(&user, sanctions(db, uuid).await?))
}

pub async fn user_ref(db: &PgPool, uuid: Uuid) -> Result<Option<UserRef>> {
    let name: Option<String> = sqlx::query_scalar("SELECT name FROM users WHERE uuid = $1")
        .bind(uuid)
        .fetch_optional(db)
        .await?;
    Ok(name.map(|name| UserRef { uuid, name }))
}

/// The order `friendships` stores a pair in (bytewise, as Postgres compares UUIDs).
pub fn pair(a: Uuid, b: Uuid) -> (Uuid, Uuid) {
    if a < b { (a, b) } else { (b, a) }
}

pub async fn friend_ids(db: &PgPool, uuid: Uuid) -> Result<Vec<Uuid>> {
    Ok(sqlx::query_scalar(
        "SELECT CASE WHEN user_a = $1 THEN user_b ELSE user_a END FROM friendships \
         WHERE status = 'accepted' AND (user_a = $1 OR user_b = $1)",
    )
    .bind(uuid)
    .fetch_all(db)
    .await?)
}

pub async fn are_friends(db: &PgPool, a: Uuid, b: Uuid) -> Result<bool> {
    let (a, b) = pair(a, b);
    Ok(sqlx::query_scalar(
        "SELECT EXISTS (SELECT 1 FROM friendships WHERE user_a = $1 AND user_b = $2 AND status = 'accepted')",
    )
    .bind(a)
    .bind(b)
    .fetch_one(db)
    .await?)
}

/// Whether either of the two blocked the other.
pub async fn blocked(db: &PgPool, a: Uuid, b: Uuid) -> Result<bool> {
    Ok(sqlx::query_scalar(
        "SELECT EXISTS (SELECT 1 FROM blocks WHERE (blocker = $1 AND blocked = $2) OR (blocker = $2 AND blocked = $1))",
    )
    .bind(a)
    .bind(b)
    .fetch_one(db)
    .await?)
}

/// The blocks between the players, as (blocker, blocked).
pub async fn blocks_among(db: &PgPool, players: &[Uuid]) -> Result<Vec<(Uuid, Uuid)>> {
    if players.len() < 2 {
        return Ok(Vec::new());
    }
    Ok(sqlx::query_as("SELECT blocker, blocked FROM blocks WHERE blocker = ANY($1) AND blocked = ANY($1)")
        .bind(players)
        .fetch_all(db)
        .await?)
}

/// Everyone in a block with `uuid`, whichever way round.
pub async fn block_set(db: &PgPool, uuid: Uuid) -> Result<std::collections::HashSet<Uuid>> {
    let ids: Vec<Uuid> = sqlx::query_scalar(
        "SELECT CASE WHEN blocker = $1 THEN blocked ELSE blocker END FROM blocks WHERE blocker = $1 OR blocked = $1",
    )
    .bind(uuid)
    .fetch_all(db)
    .await?;
    Ok(ids.into_iter().collect())
}
