//! Shared waypoint folders. A folder linked to a party takes in its members, who keep it after the party.

use std::collections::{HashMap, HashSet};

use axum::Json;
use axum::extract::State;
use axum::http::StatusCode;
use jello_network_proto::error::ErrorCode;
use jello_network_proto::limits::{FOLDERS_MAX, WAYPOINT_NAME_MAX_CHARS, WAYPOINTS_PER_FOLDER_MAX};
use jello_network_proto::social::UserRef;
use jello_network_proto::waypoint::{
    Folder, FolderCreate, FolderShare, FoldersResponse, Waypoint, WaypointCreate,
};
use jello_network_proto::ws::{ServerMessage, WaypointEvent, WaypointEventKind};
use sqlx::Row;
use sqlx::postgres::PgRow;
use uuid::Uuid;

use super::{Body, Params};
use crate::auth::Authed;
use crate::error::{Error, Result};
use crate::features::Feature;
use crate::state::Shared;
use crate::{db, party, util, validate};

const WAYPOINT_SELECT: &str = "SELECT w.id, w.folder_id, w.name, w.server, w.dim, w.x, w.y, w.z, w.color, w.icon, \
     w.expires_at, w.created_at, w.owner, u.name AS owner_name FROM waypoints w JOIN users u ON u.uuid = w.owner";

fn read_waypoint(row: &PgRow) -> Result<Waypoint> {
    Ok(Waypoint {
        id: row.try_get("id")?,
        folder_id: row.try_get("folder_id")?,
        owner: UserRef {
            uuid: row.try_get("owner")?,
            name: row.try_get("owner_name")?,
        },
        name: row.try_get("name")?,
        server: row.try_get("server")?,
        dim: row.try_get("dim")?,
        x: row.try_get("x")?,
        y: row.try_get("y")?,
        z: row.try_get("z")?,
        color: row.try_get::<i32, _>("color")? as u32,
        icon: row.try_get("icon")?,
        expires_at: row.try_get("expires_at")?,
        created_at: row.try_get("created_at")?,
    })
}

/// The folders as `viewer` sees them: nothing from anyone in a block with them.
async fn folders(state: &Shared, viewer: Uuid, ids: &[Uuid]) -> Result<Vec<Folder>> {
    let hidden: HashSet<Uuid> = db::block_set(&state.db, viewer).await?;

    let mut members: HashMap<Uuid, Vec<UserRef>> = HashMap::new();
    for r in sqlx::query(
        "SELECT m.folder_id, u.uuid, u.name FROM folder_members m JOIN users u ON u.uuid = m.user_uuid \
         WHERE m.folder_id = ANY($1) ORDER BY m.added_at, u.uuid",
    )
    .bind(ids)
    .fetch_all(&state.db)
    .await?
    {
        let uuid: Uuid = r.try_get("uuid")?;
        if !hidden.contains(&uuid) {
            members.entry(r.try_get("folder_id")?).or_default().push(UserRef {
                uuid,
                name: r.try_get("name")?,
            });
        }
    }

    let sql = format!(
        "{WAYPOINT_SELECT} WHERE w.folder_id = ANY($1) AND (w.expires_at IS NULL OR w.expires_at > $2) \
         ORDER BY w.created_at, w.id"
    );
    let mut waypoints: HashMap<Uuid, Vec<Waypoint>> = HashMap::new();
    for r in sqlx::query(&sql)
        .bind(ids)
        .bind(util::now_ms())
        .fetch_all(&state.db)
        .await?
    {
        let waypoint = read_waypoint(&r)?;
        if !hidden.contains(&waypoint.owner.uuid) {
            waypoints.entry(waypoint.folder_id).or_default().push(waypoint);
        }
    }

    sqlx::query(
        "SELECT f.id, f.name, f.owner, u.name AS owner_name, f.party_id, f.created_at FROM waypoint_folders f \
         JOIN users u ON u.uuid = f.owner WHERE f.id = ANY($1) ORDER BY f.created_at, f.id",
    )
    .bind(ids)
    .fetch_all(&state.db)
    .await?
    .iter()
    .map(|r| {
        let id: Uuid = r.try_get("id")?;
        Ok(Folder {
            id,
            name: r.try_get("name")?,
            owner: UserRef {
                uuid: r.try_get("owner")?,
                name: r.try_get("owner_name")?,
            },
            members: members.remove(&id).unwrap_or_default(),
            party_id: r.try_get("party_id")?,
            created_at: r.try_get("created_at")?,
            waypoints: waypoints.remove(&id).unwrap_or_default(),
        })
    })
    .collect()
}

async fn folder(state: &Shared, viewer: Uuid, id: Uuid) -> Result<Folder> {
    folders(state, viewer, &[id]).await?.pop().ok_or_else(Error::not_found)
}

async fn member_ids(state: &Shared, folder: Uuid) -> Result<Vec<Uuid>> {
    Ok(sqlx::query_scalar("SELECT user_uuid FROM folder_members WHERE folder_id = $1")
        .bind(folder)
        .fetch_all(&state.db)
        .await?)
}

fn event(kind: WaypointEventKind) -> WaypointEvent {
    WaypointEvent {
        event: kind,
        waypoint: None,
        folder: None,
        folder_id: None,
        waypoint_id: None,
    }
}

/// Sends each member the folder as they see it.
pub async fn announce_folder(state: &Shared, id: Uuid) -> Result<()> {
    for member in member_ids(state, id).await? {
        let folder = folder(state, member, id).await?;
        state.hub.send(
            member,
            &ServerMessage::WaypointEvent(WaypointEvent {
                folder: Some(Box::new(folder)),
                folder_id: Some(id),
                ..event(WaypointEventKind::Folder)
            }),
        );
    }
    Ok(())
}

fn send_folder_removed(state: &Shared, to: impl IntoIterator<Item = Uuid>, id: Uuid) {
    state.hub.send_many(
        to,
        &ServerMessage::WaypointEvent(WaypointEvent {
            folder_id: Some(id),
            ..event(WaypointEventKind::FolderRemoved)
        }),
    );
}

async fn require_my_party(state: &Shared, me: Uuid, party_id: Uuid) -> Result<()> {
    if party::id_of(&state.db, me).await? == Some(party_id) {
        Ok(())
    } else {
        Err(Error::msg(ErrorCode::Forbidden, "You are not in that party"))
    }
}

/// Puts every member of the party into the folder.
async fn add_party(state: &Shared, folder: Uuid, party_id: Uuid) -> Result<()> {
    sqlx::query(
        "INSERT INTO folder_members (folder_id, user_uuid, added_at) \
         SELECT $1, user_uuid, $3 FROM party_members WHERE party_id = $2 ON CONFLICT DO NOTHING",
    )
    .bind(folder)
    .bind(party_id)
    .bind(util::now_ms())
    .execute(&state.db)
    .await?;
    Ok(())
}

/// The folder's owner, when the player is in it.
async fn owner_of(state: &Shared, me: Uuid, folder: Uuid) -> Result<Uuid> {
    sqlx::query_scalar(
        "SELECT f.owner FROM waypoint_folders f JOIN folder_members m ON m.folder_id = f.id \
         WHERE f.id = $1 AND m.user_uuid = $2",
    )
    .bind(folder)
    .bind(me)
    .fetch_optional(&state.db)
    .await?
    .ok_or_else(Error::not_found)
}

pub async fn list(State(state): State<Shared>, Authed(account): Authed) -> Result<Json<FoldersResponse>> {
    let me = account.uuid();
    let ids: Vec<Uuid> = sqlx::query_scalar("SELECT folder_id FROM folder_members WHERE user_uuid = $1")
        .bind(me)
        .fetch_all(&state.db)
        .await?;
    Ok(Json(FoldersResponse {
        folders: folders(&state, me, &ids).await?,
    }))
}

pub async fn create_folder(
    State(state): State<Shared>,
    Authed(account): Authed,
    Body(body): Body<FolderCreate>,
) -> Result<(StatusCode, Json<Folder>)> {
    let me = account.uuid();
    state.flags.require(Feature::Waypoints)?;
    let name = validate::text(&body.name, WAYPOINT_NAME_MAX_CHARS, "A folder name")?;
    let owned: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM waypoint_folders WHERE owner = $1")
        .bind(me)
        .fetch_one(&state.db)
        .await?;
    if owned >= FOLDERS_MAX {
        return Err(Error::msg(ErrorCode::Conflict, "Too many folders"));
    }
    if let Some(party_id) = body.party_id {
        require_my_party(&state, me, party_id).await?;
    }
    let id = Uuid::new_v4();
    let now = util::now_ms();
    let mut tx = state.db.begin().await?;
    sqlx::query("INSERT INTO waypoint_folders (id, owner, name, party_id, created_at) VALUES ($1, $2, $3, $4, $5)")
        .bind(id)
        .bind(me)
        .bind(&name)
        .bind(body.party_id)
        .bind(now)
        .execute(&mut *tx)
        .await?;
    sqlx::query("INSERT INTO folder_members (folder_id, user_uuid, added_at) VALUES ($1, $2, $3)")
        .bind(id)
        .bind(me)
        .bind(now)
        .execute(&mut *tx)
        .await?;
    tx.commit().await?;
    if let Some(party_id) = body.party_id {
        add_party(&state, id, party_id).await?;
    }
    announce_folder(&state, id).await?;
    Ok((StatusCode::CREATED, Json(folder(&state, me, id).await?)))
}

pub async fn share_folder(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(id): Params<Uuid>,
    Body(body): Body<FolderShare>,
) -> Result<Json<Folder>> {
    let me = account.uuid();
    state.flags.require(Feature::Waypoints)?;
    if owner_of(&state, me, id).await? != me {
        return Err(Error::msg(ErrorCode::Forbidden, "Only the folder's owner can share it"));
    }
    if let Some(party_id) = body.party_id {
        require_my_party(&state, me, party_id).await?;
    }
    sqlx::query("UPDATE waypoint_folders SET party_id = $2 WHERE id = $1")
        .bind(id)
        .bind(body.party_id)
        .execute(&state.db)
        .await?;
    if let Some(party_id) = body.party_id {
        add_party(&state, id, party_id).await?;
    }
    announce_folder(&state, id).await?;
    Ok(Json(folder(&state, me, id).await?))
}

/// The owner deletes the folder; a member leaves it.
pub async fn delete_folder(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(id): Params<Uuid>,
) -> Result<StatusCode> {
    let me = account.uuid();
    if owner_of(&state, me, id).await? == me {
        let members = member_ids(&state, id).await?;
        sqlx::query("DELETE FROM waypoint_folders WHERE id = $1")
            .bind(id)
            .execute(&state.db)
            .await?;
        send_folder_removed(&state, members, id);
    } else {
        sqlx::query("DELETE FROM folder_members WHERE folder_id = $1 AND user_uuid = $2")
            .bind(id)
            .bind(me)
            .execute(&state.db)
            .await?;
        send_folder_removed(&state, [me], id);
        announce_folder(&state, id).await?;
    }
    Ok(StatusCode::NO_CONTENT)
}

pub async fn create(
    State(state): State<Shared>,
    Authed(account): Authed,
    Body(body): Body<WaypointCreate>,
) -> Result<(StatusCode, Json<Waypoint>)> {
    let me = account.uuid();
    state.flags.require(Feature::Waypoints)?;
    owner_of(&state, me, body.folder_id).await?;
    let name = validate::text(&body.name, WAYPOINT_NAME_MAX_CHARS, "A waypoint name")?;
    let dim = validate::dimension(&body.dim)?;
    let server = body.server.as_deref().map(validate::address).transpose()?;
    let icon = body.icon.filter(|i| {
        !i.is_empty() && i.len() <= 32 && i.chars().all(|c| c.is_ascii_alphanumeric() || c == '_' || c == '-')
    });
    let in_world = body.x.unsigned_abs() <= 30_000_000 && body.z.unsigned_abs() <= 30_000_000 && body.y.unsigned_abs() <= 4096;
    if !in_world || body.color > 0x00FF_FFFF {
        return Err(Error::bad("That position or colour is out of range"));
    }
    if body.expires_at.is_some_and(|t| t <= util::now_ms()) {
        return Err(Error::bad("expires_at is in the past"));
    }
    let count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM waypoints WHERE folder_id = $1")
        .bind(body.folder_id)
        .fetch_one(&state.db)
        .await?;
    if count >= WAYPOINTS_PER_FOLDER_MAX {
        return Err(Error::msg(ErrorCode::Conflict, "The folder is full"));
    }
    let waypoint = Waypoint {
        id: Uuid::new_v4(),
        folder_id: body.folder_id,
        owner: UserRef {
            uuid: me,
            name: account.user.name.clone(),
        },
        name,
        server,
        dim,
        x: body.x,
        y: body.y,
        z: body.z,
        color: body.color,
        icon,
        expires_at: body.expires_at,
        created_at: util::now_ms(),
    };
    sqlx::query(
        "INSERT INTO waypoints (id, folder_id, owner, name, server, dim, x, y, z, color, icon, expires_at, created_at) \
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13)",
    )
    .bind(waypoint.id)
    .bind(waypoint.folder_id)
    .bind(me)
    .bind(&waypoint.name)
    .bind(&waypoint.server)
    .bind(&waypoint.dim)
    .bind(waypoint.x)
    .bind(waypoint.y)
    .bind(waypoint.z)
    .bind(waypoint.color as i32)
    .bind(&waypoint.icon)
    .bind(waypoint.expires_at)
    .bind(waypoint.created_at)
    .execute(&state.db)
    .await?;
    let hidden = db::block_set(&state.db, me).await?;
    let members = member_ids(&state, waypoint.folder_id).await?;
    state.hub.send_many(
        members.into_iter().filter(|m| !hidden.contains(m)),
        &ServerMessage::WaypointEvent(WaypointEvent {
            waypoint: Some(waypoint.clone()),
            folder_id: Some(waypoint.folder_id),
            ..event(WaypointEventKind::Added)
        }),
    );
    Ok((StatusCode::CREATED, Json(waypoint)))
}

pub async fn delete(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(id): Params<Uuid>,
) -> Result<StatusCode> {
    let me = account.uuid();
    let deleted: Option<Uuid> = sqlx::query_scalar(
        "DELETE FROM waypoints w USING waypoint_folders f WHERE w.id = $1 AND f.id = w.folder_id \
         AND (w.owner = $2 OR f.owner = $2) RETURNING w.folder_id",
    )
    .bind(id)
    .bind(me)
    .fetch_optional(&state.db)
    .await?;
    let Some(folder_id) = deleted else {
        // A member sees it, so is told why; to anyone else it does not exist.
        let member: bool = sqlx::query_scalar(
            "SELECT EXISTS (SELECT 1 FROM waypoints w JOIN folder_members m ON m.folder_id = w.folder_id \
             WHERE w.id = $1 AND m.user_uuid = $2)",
        )
        .bind(id)
        .bind(me)
        .fetch_one(&state.db)
        .await?;
        return Err(if member {
            Error::msg(ErrorCode::Forbidden, "Only its owner or the folder's owner can delete it")
        } else {
            Error::not_found()
        });
    };
    let members = member_ids(&state, folder_id).await?;
    state.hub.send_many(
        members,
        &ServerMessage::WaypointEvent(WaypointEvent {
            folder_id: Some(folder_id),
            waypoint_id: Some(id),
            ..event(WaypointEventKind::Removed)
        }),
    );
    Ok(StatusCode::NO_CONTENT)
}
