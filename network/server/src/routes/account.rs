//! The account itself: `/me`, the privacy switches, export and delete.

use std::io::{Cursor, Write};

use axum::Json;
use axum::extract::State;
use axum::http::{StatusCode, header};
use axum::response::IntoResponse;
use jello_network_proto::account::{Me, PrivacyPatch};
use jello_network_proto::cosmetics::Visibility;
use jello_network_proto::ws::{
    FriendEvent, FriendEventKind, ServerMessage, WaypointEvent, WaypointEventKind, close,
};
use sqlx::Row;
use uuid::Uuid;
use zip::CompressionMethod;
use zip::write::{SimpleFileOptions, ZipWriter};

use super::Body;
use crate::auth::{Authed, AuthedAny};
use crate::error::{Error, Result};
use crate::ratelimit::rules;
use crate::state::Shared;
use crate::{db, party, util, wardrobe};

pub async fn me(AuthedAny(account): AuthedAny) -> Json<Me> {
    Json(db::me(&account.user, account.sanctions))
}

pub async fn privacy(
    State(state): State<Shared>,
    Authed(account): Authed,
    Body(patch): Body<PrivacyPatch>,
) -> Result<Json<Me>> {
    let uuid = account.uuid();
    let old = account.user.privacy;
    let new = patch.apply(old);
    // "Friends" stays as it was unless the switch itself moved.
    let visible_to = match patch.show_cosmetics {
        Some(false) => Visibility::Nobody,
        Some(true) if account.user.visible_to == Visibility::Nobody => Visibility::Everyone,
        _ => account.user.visible_to,
    };
    sqlx::query(
        "UPDATE users SET appear_offline = $2, show_server = $3, share_position = $4, cloud_sync = $5, \
         cosmetics_visible_to = $6, \
         last_seen_at = CASE WHEN $2 AND NOT appear_offline THEN $7 ELSE last_seen_at END WHERE uuid = $1",
    )
    .bind(uuid)
    .bind(new.appear_offline)
    .bind(new.show_server)
    .bind(new.share_position)
    .bind(new.cloud_sync)
    .bind(visible_to.as_str())
    .bind(util::now_ms())
    .execute(&state.db)
    .await?;
    let me = db::me_of(&state.db, uuid).await?;
    state.hub.set_privacy(uuid, me.privacy);
    if visible_to != account.user.visible_to {
        wardrobe::refresh(&state, uuid).await?;
    }
    state.hub.send(uuid, &ServerMessage::MeUpdated { user: me.clone() });
    Ok(Json(me))
}

/// One query's rows as a JSON array, built by Postgres.
async fn rows(state: &Shared, select: &str, user: Uuid) -> Result<String> {
    let sql = format!("SELECT COALESCE(json_agg(t), '[]')::text FROM ({select}) t");
    Ok(sqlx::query_scalar(&sql).bind(user).fetch_one(&state.db).await?)
}

/// Every table that holds the player's data. Who blocked them is another player's data and stays out.
const EXPORT: &[(&str, &str)] = &[
    ("account.json", "SELECT * FROM users WHERE uuid = $1"),
    ("devices.json", "SELECT id, name, os, app, created_at, last_seen_at FROM devices WHERE user_uuid = $1"),
    ("sessions.json", "SELECT id, device_id, app, created_at, expires_at FROM sessions WHERE user_uuid = $1"),
    (
        "friends.json",
        "SELECT u.uuid, u.name, f.status, f.requester, f.created_at, f.accepted_at, f.last_together_at, \
         f.last_together_server FROM friendships f \
         JOIN users u ON u.uuid = CASE WHEN f.user_a = $1 THEN f.user_b ELSE f.user_a END \
         WHERE f.user_a = $1 OR f.user_b = $1",
    ),
    ("blocks.json", "SELECT blocked, created_at FROM blocks WHERE blocker = $1"),
    (
        "messages.json",
        "SELECT id, sender, recipient, body, created_at, read_at FROM messages \
         WHERE sender = $1 OR recipient = $1 ORDER BY id",
    ),
    (
        "reports_you_sent.json",
        "SELECT id, target, target_name, reason, note, thread, status, created_at FROM reports WHERE reporter = $1",
    ),
    ("sanctions.json", "SELECT kind, until, reason, created_at FROM sanctions WHERE user_uuid = $1"),
    (
        "party.json",
        "SELECT p.id, p.leader, p.profile, p.server, m.ready, m.joined_at FROM party_members m \
         JOIN parties p ON p.id = m.party_id WHERE m.user_uuid = $1",
    ),
    (
        "cosmetics.json",
        "SELECT cape, wings, hat, halo, pet, emotes, updated_at FROM loadouts WHERE user_uuid = $1",
    ),
    (
        "waypoint_folders.json",
        "SELECT f.id, f.name, f.owner, f.created_at, m.added_at FROM folder_members m \
         JOIN waypoint_folders f ON f.id = m.folder_id WHERE m.user_uuid = $1",
    ),
    (
        "waypoints.json",
        "SELECT id, folder_id, name, server, dim, x, y, z, color, icon, expires_at, created_at \
         FROM waypoints WHERE owner = $1",
    ),
    (
        "sync.json",
        "SELECT kind, version, device_id, device_name, sha256, size, note, updated_at FROM sync_blobs \
         WHERE user_uuid = $1",
    ),
    (
        "sync_activity.json",
        "SELECT device_id, device_name, action, kind, at FROM sync_activity WHERE user_uuid = $1 ORDER BY id",
    ),
];

fn zip_files(files: Vec<(String, Vec<u8>)>) -> std::result::Result<Vec<u8>, String> {
    let mut zip = ZipWriter::new(Cursor::new(Vec::new()));
    let options = SimpleFileOptions::default().compression_method(CompressionMethod::Deflated);
    for (name, bytes) in files {
        zip.start_file(name, options).map_err(|e| e.to_string())?;
        zip.write_all(&bytes).map_err(|e| e.to_string())?;
    }
    Ok(zip.finish().map_err(|e| e.to_string())?.into_inner())
}

pub async fn export(State(state): State<Shared>, AuthedAny(account): AuthedAny) -> Result<impl IntoResponse> {
    let uuid = account.uuid();
    state.limiter.check(rules::EXPORT, uuid)?;
    let mut files = Vec::new();
    for (name, select) in EXPORT {
        files.push((name.to_string(), rows(&state, select, uuid).await?.into_bytes()));
    }
    let blobs = sqlx::query("SELECT kind, object_key FROM sync_blobs WHERE user_uuid = $1")
        .bind(uuid)
        .fetch_all(&state.db)
        .await?;
    for blob in &blobs {
        let kind: String = blob.try_get("kind")?;
        if let Some(bytes) = state.storage.get(blob.try_get("object_key")?).await? {
            files.push((format!("sync/{kind}.bin"), bytes));
        }
    }
    let zip = tokio::task::spawn_blocking(move || zip_files(files))
        .await
        .map_err(Error::internal)?
        .map_err(Error::internal)?;
    Ok((
        [
            (header::CONTENT_TYPE, "application/zip"),
            (header::CONTENT_DISPOSITION, "attachment; filename=\"jello-network-export.zip\""),
        ],
        zip,
    ))
}

pub async fn delete(State(state): State<Shared>, AuthedAny(account): AuthedAny) -> Result<StatusCode> {
    let uuid = account.uuid();
    party::leave(&state, uuid).await?;
    let friends = db::friend_ids(&state.db, uuid).await?;
    // Others lose the folders this player owns.
    let folders: Vec<(Uuid, Uuid)> = sqlx::query_as(
        "SELECT f.id, m.user_uuid FROM waypoint_folders f JOIN folder_members m ON m.folder_id = f.id \
         WHERE f.owner = $1 AND m.user_uuid <> $1",
    )
    .bind(uuid)
    .fetch_all(&state.db)
    .await?;

    let mut tx = state.db.begin().await?;
    // A signed upload URL still works until it expires, so those objects are removed after that.
    sqlx::query(
        "INSERT INTO object_deletions (object_key, not_before) \
         SELECT object_key, $2 FROM sync_blobs WHERE user_uuid = $1 \
         UNION ALL SELECT object_key, expires_at FROM sync_uploads WHERE user_uuid = $1",
    )
    .bind(uuid)
    .bind(util::now_ms())
    .execute(&mut *tx)
    .await?;
    sqlx::query("DELETE FROM users WHERE uuid = $1")
        .bind(uuid)
        .execute(&mut *tx)
        .await?;
    tx.commit().await?;

    state.hub.close_user(uuid, close::REVOKED);
    wardrobe::refresh(&state, uuid).await?;
    state.hub.send_many(
        friends,
        &ServerMessage::FriendEvent(FriendEvent {
            event: FriendEventKind::Removed,
            request: None,
            friend: None,
            uuid: Some(uuid),
            request_id: None,
        }),
    );
    for (folder, member) in folders {
        state.hub.send(
            member,
            &ServerMessage::WaypointEvent(WaypointEvent {
                event: WaypointEventKind::FolderRemoved,
                waypoint: None,
                folder: None,
                folder_id: Some(folder),
                waypoint_id: None,
            }),
        );
    }
    Ok(StatusCode::NO_CONTENT)
}
