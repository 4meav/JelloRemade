//! Cloud sync: one opaque blob per kind, moved through signed URLs, with versions for conflicts.

use axum::Json;
use axum::extract::State;
use axum::http::{HeaderMap, StatusCode, header};
use jello_network_proto::error::ErrorCode;
use jello_network_proto::limits::{SYNC_NOTE_MAX_CHARS, SYNC_QUOTA_BYTES};
use jello_network_proto::sync::{
    ActivityAction, CommitRequest, Device, DevicesResponse, SyncActivity, SyncDownload, SyncItem, SyncKind,
    SyncOverview, UploadRequest, UploadTicket,
};
use jello_network_proto::ws::{ServerMessage, close};
use sqlx::postgres::PgRow;
use sqlx::{PgConnection, PgPool, Row};
use uuid::Uuid;

use super::{Body, Params};
use crate::auth::{Account, Authed, app_from};
use crate::error::{Error, Result};
use crate::features::Feature;
use crate::ratelimit::rules;
use crate::state::Shared;
use crate::{util, validate};

const COLUMNS: &str = "kind, version, size, sha256, device_id, device_name, note, updated_at";
/// Activity rows kept per player.
const ACTIVITY_KEPT: i64 = 50;

fn kind_of(text: &str) -> Result<SyncKind> {
    SyncKind::parse(text).ok_or_else(Error::not_found)
}

fn read_item(row: &PgRow) -> Result<SyncItem> {
    Ok(SyncItem {
        kind: kind_of(row.try_get("kind")?)?,
        version: row.try_get("version")?,
        size: row.try_get::<i64, _>("size")? as u64,
        sha256: row.try_get("sha256")?,
        device_id: row.try_get("device_id")?,
        device_name: row.try_get("device_name")?,
        note: row.try_get("note")?,
        updated_at: row.try_get("updated_at")?,
    })
}

async fn item(db: &PgPool, user: Uuid, kind: SyncKind) -> Result<Option<SyncItem>> {
    let sql = format!("SELECT {COLUMNS} FROM sync_blobs WHERE user_uuid = $1 AND kind = $2");
    let row = sqlx::query(&sql).bind(user).bind(kind.as_str()).fetch_optional(db).await?;
    row.as_ref().map(read_item).transpose()
}

async fn devices_of(db: &PgPool, account: &Account) -> Result<Vec<Device>> {
    sqlx::query("SELECT id, name, os, app, last_seen_at FROM devices WHERE user_uuid = $1 ORDER BY last_seen_at DESC")
        .bind(account.uuid())
        .fetch_all(db)
        .await?
        .iter()
        .map(|r| {
            let id: Uuid = r.try_get("id")?;
            Ok(Device {
                id,
                name: r.try_get("name")?,
                os: r.try_get("os")?,
                app: app_from(r.try_get("app")?),
                last_seen_at: r.try_get("last_seen_at")?,
                current: id == account.device,
            })
        })
        .collect()
}

pub async fn overview(State(state): State<Shared>, Authed(account): Authed) -> Result<Json<SyncOverview>> {
    let me = account.uuid();
    let sql = format!("SELECT {COLUMNS} FROM sync_blobs WHERE user_uuid = $1 ORDER BY kind");
    let items = sqlx::query(&sql)
        .bind(me)
        .fetch_all(&state.db)
        .await?
        .iter()
        .map(read_item)
        .collect::<Result<Vec<_>>>()?;
    let activity = sqlx::query(
        "SELECT device_id, device_name, action, kind, at FROM sync_activity WHERE user_uuid = $1 \
         ORDER BY id DESC LIMIT 20",
    )
    .bind(me)
    .fetch_all(&state.db)
    .await?
    .iter()
    .map(|r| {
        Ok(SyncActivity {
            device_id: r.try_get("device_id")?,
            device_name: r.try_get("device_name")?,
            action: if r.try_get::<&str, _>("action")? == "delete" {
                ActivityAction::Delete
            } else {
                ActivityAction::Upload
            },
            kind: kind_of(r.try_get("kind")?)?,
            at: r.try_get("at")?,
        })
    })
    .collect::<Result<Vec<_>>>()?;
    Ok(Json(SyncOverview {
        enabled: account.user.privacy.cloud_sync,
        quota_bytes: SYNC_QUOTA_BYTES,
        used_bytes: items.iter().map(|i| i.size).sum(),
        items,
        devices: devices_of(&state.db, &account).await?,
        activity,
    }))
}

pub async fn download(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(kind): Params<String>,
) -> Result<Json<SyncDownload>> {
    state.flags.require(Feature::Sync)?;
    let kind = kind_of(&kind)?;
    let item = item(&state.db, account.uuid(), kind).await?.ok_or_else(Error::not_found)?;
    let key: String = sqlx::query_scalar("SELECT object_key FROM sync_blobs WHERE user_uuid = $1 AND kind = $2")
        .bind(account.uuid())
        .bind(kind.as_str())
        .fetch_one(&state.db)
        .await?;
    Ok(Json(SyncDownload {
        download: state.storage.download_url(&key),
        item,
    }))
}

/// `If-Match: "5"` (or `5`).
fn if_match(headers: &HeaderMap) -> Result<i64> {
    let value = headers
        .get(header::IF_MATCH)
        .ok_or_else(|| Error::new(ErrorCode::PreconditionRequired))?;
    value
        .to_str()
        .ok()
        .and_then(|v| v.trim().trim_matches('"').parse().ok())
        .ok_or_else(|| Error::bad("If-Match must be a version number"))
}

fn require_sync(state: &Shared, account: &Account) -> Result<()> {
    state.flags.require(Feature::Sync)?;
    if account.user.privacy.cloud_sync {
        Ok(())
    } else {
        Err(Error::new(ErrorCode::SyncOff))
    }
}

pub async fn upload(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(kind): Params<String>,
    headers: HeaderMap,
    Body(body): Body<UploadRequest>,
) -> Result<Json<UploadTicket>> {
    let me = account.uuid();
    let kind = kind_of(&kind)?;
    require_sync(&state, &account)?;
    state.limiter.check(rules::SYNC_UPLOAD, me)?;
    let expected = if_match(&headers)?;
    if body.size == 0 || !validate::sha256_hex(&body.sha256) {
        return Err(Error::bad("Give the size and the lowercase SHA-256 of the file"));
    }
    if body.size > SYNC_QUOTA_BYTES {
        return Err(Error::new(ErrorCode::QuotaExceeded));
    }
    let current = item(&state.db, me, kind).await?;
    if current.as_ref().map_or(0, |i| i.version) != expected {
        return Err(Error::version_conflict(current));
    }
    // What the other kinds hold or are about to.
    let others: i64 = sqlx::query_scalar(
        "SELECT (COALESCE((SELECT SUM(size) FROM sync_blobs WHERE user_uuid = $1 AND kind <> $2), 0) \
         + COALESCE((SELECT SUM(size) FROM sync_uploads WHERE user_uuid = $1 AND kind <> $2 AND expires_at > $3), 0))::bigint",
    )
    .bind(me)
    .bind(kind.as_str())
    .bind(util::now_ms())
    .fetch_one(&state.db)
    .await?;
    if others as u64 + body.size > SYNC_QUOTA_BYTES {
        return Err(Error::new(ErrorCode::QuotaExceeded));
    }
    let note = body
        .note
        .as_deref()
        .and_then(|n| validate::clean_text(n, SYNC_NOTE_MAX_CHARS));

    let id = Uuid::new_v4();
    let key = format!("sync/{}/{}/{}", me.simple(), kind.as_str(), id.simple());
    let upload = state.storage.upload_url(&key, body.size, &body.sha256);
    let mut tx = state.db.begin().await?;
    // A newer upload from this device replaces its older one.
    sqlx::query(
        "WITH old AS (DELETE FROM sync_uploads WHERE user_uuid = $1 AND kind = $2 AND device_id = $3 \
         RETURNING object_key, expires_at) \
         INSERT INTO object_deletions (object_key, not_before) SELECT object_key, expires_at FROM old",
    )
    .bind(me)
    .bind(kind.as_str())
    .bind(account.device)
    .execute(&mut *tx)
    .await?;
    sqlx::query(
        "INSERT INTO sync_uploads (id, user_uuid, kind, base_version, device_id, sha256, size, object_key, note, expires_at) \
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10)",
    )
    .bind(id)
    .bind(me)
    .bind(kind.as_str())
    .bind(expected)
    .bind(account.device)
    .bind(&body.sha256)
    .bind(body.size as i64)
    .bind(&key)
    .bind(note)
    .bind(upload.expires_at)
    .execute(&mut *tx)
    .await?;
    tx.commit().await?;
    Ok(Json(UploadTicket { upload_id: id, upload }))
}

async fn add_activity(
    tx: &mut PgConnection,
    account: &Account,
    device_name: &str,
    action: &str,
    kind: SyncKind,
) -> Result<()> {
    sqlx::query(
        "INSERT INTO sync_activity (user_uuid, device_id, device_name, action, kind, at) VALUES ($1, $2, $3, $4, $5, $6)",
    )
    .bind(account.uuid())
    .bind(account.device)
    .bind(device_name)
    .bind(action)
    .bind(kind.as_str())
    .bind(util::now_ms())
    .execute(&mut *tx)
    .await?;
    sqlx::query(
        "DELETE FROM sync_activity WHERE user_uuid = $1 AND id NOT IN \
         (SELECT id FROM sync_activity WHERE user_uuid = $1 ORDER BY id DESC LIMIT $2)",
    )
    .bind(account.uuid())
    .bind(ACTIVITY_KEPT)
    .execute(&mut *tx)
    .await?;
    Ok(())
}

async fn device_name(db: &PgPool, account: &Account) -> Result<String> {
    Ok(sqlx::query_scalar("SELECT name FROM devices WHERE user_uuid = $1 AND id = $2")
        .bind(account.uuid())
        .bind(account.device)
        .fetch_optional(db)
        .await?
        .unwrap_or_else(|| "PC".to_string()))
}

pub async fn commit(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(kind): Params<String>,
    Body(body): Body<CommitRequest>,
) -> Result<Json<SyncItem>> {
    let me = account.uuid();
    let kind = kind_of(&kind)?;
    require_sync(&state, &account)?;
    let upload = sqlx::query(
        "SELECT base_version, sha256, size, object_key, note FROM sync_uploads \
         WHERE id = $1 AND user_uuid = $2 AND kind = $3 AND expires_at > $4",
    )
    .bind(body.upload_id)
    .bind(me)
    .bind(kind.as_str())
    .bind(util::now_ms())
    .fetch_optional(&state.db)
    .await?
    .ok_or_else(Error::not_found)?;
    let base: i64 = upload.try_get("base_version")?;
    let sha256: String = upload.try_get("sha256")?;
    let size: i64 = upload.try_get("size")?;
    let key: String = upload.try_get("object_key")?;
    let note: Option<String> = upload.try_get("note")?;
    if state.storage.size(&key).await? != Some(size as u64) {
        return Err(Error::new(ErrorCode::UploadMissing));
    }
    let name = device_name(&state.db, &account).await?;

    let mut tx = state.db.begin().await?;
    // Claims the upload, so it is committed once.
    let claimed = sqlx::query("DELETE FROM sync_uploads WHERE id = $1")
        .bind(body.upload_id)
        .execute(&mut *tx)
        .await?;
    if claimed.rows_affected() == 0 {
        return Err(Error::not_found());
    }
    let old = sqlx::query("SELECT version, object_key FROM sync_blobs WHERE user_uuid = $1 AND kind = $2 FOR UPDATE")
        .bind(me)
        .bind(kind.as_str())
        .fetch_optional(&mut *tx)
        .await?;
    let (old_version, old_key) = match &old {
        Some(r) => (r.try_get::<i64, _>("version")?, Some(r.try_get::<String, _>("object_key")?)),
        None => (0, None),
    };
    if old_version != base {
        tx.rollback().await?;
        return Err(Error::version_conflict(item(&state.db, me, kind).await?));
    }
    let now = util::now_ms();
    // With no row to lock, two first uploads can race: the second changes nothing and conflicts.
    let conflict = if old_key.is_some() {
        "DO UPDATE SET version = EXCLUDED.version, device_id = EXCLUDED.device_id, device_name = EXCLUDED.device_name, \
         sha256 = EXCLUDED.sha256, size = EXCLUDED.size, object_key = EXCLUDED.object_key, note = EXCLUDED.note, \
         updated_at = EXCLUDED.updated_at"
    } else {
        "DO NOTHING"
    };
    let sql = format!(
        "INSERT INTO sync_blobs (user_uuid, kind, version, device_id, device_name, sha256, size, object_key, note, updated_at) \
         VALUES ($1, $2, nextval('sync_version'), $3, $4, $5, $6, $7, $8, $9) ON CONFLICT (user_uuid, kind) {conflict} \
         RETURNING {COLUMNS}"
    );
    let row = sqlx::query(&sql)
        .bind(me)
        .bind(kind.as_str())
        .bind(account.device)
        .bind(&name)
        .bind(&sha256)
        .bind(size)
        .bind(&key)
        .bind(&note)
        .bind(now)
        .fetch_optional(&mut *tx)
        .await?;
    let Some(row) = row else {
        tx.rollback().await?;
        return Err(Error::version_conflict(item(&state.db, me, kind).await?));
    };
    let saved = read_item(&row)?;
    if let Some(old_key) = old_key {
        sqlx::query("INSERT INTO object_deletions (object_key, not_before) VALUES ($1, $2)")
            .bind(old_key)
            .bind(now)
            .execute(&mut *tx)
            .await?;
    }
    add_activity(&mut tx, &account, &name, "upload", kind).await?;
    tx.commit().await?;

    state.hub.send(me, &ServerMessage::SyncUpdated { item: saved.clone() });
    Ok(Json(saved))
}

/// Removes the cloud copy of one kind, and any upload still on its way.
async fn delete_one(state: &Shared, account: &Account, kind: SyncKind, name: &str) -> Result<bool> {
    let me = account.uuid();
    let mut tx = state.db.begin().await?;
    sqlx::query(
        "WITH old AS (DELETE FROM sync_uploads WHERE user_uuid = $1 AND kind = $2 RETURNING object_key, expires_at) \
         INSERT INTO object_deletions (object_key, not_before) SELECT object_key, expires_at FROM old",
    )
    .bind(me)
    .bind(kind.as_str())
    .execute(&mut *tx)
    .await?;
    let removed = sqlx::query(
        "WITH old AS (DELETE FROM sync_blobs WHERE user_uuid = $1 AND kind = $2 RETURNING object_key) \
         INSERT INTO object_deletions (object_key, not_before) SELECT object_key, $3 FROM old",
    )
    .bind(me)
    .bind(kind.as_str())
    .bind(util::now_ms())
    .execute(&mut *tx)
    .await?
    .rows_affected()
        > 0;
    if removed {
        add_activity(&mut tx, account, name, "delete", kind).await?;
    }
    tx.commit().await?;
    Ok(removed)
}

pub async fn delete_kind(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(kind): Params<String>,
) -> Result<StatusCode> {
    let kind = kind_of(&kind)?;
    let name = device_name(&state.db, &account).await?;
    delete_one(&state, &account, kind, &name).await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn delete_all(State(state): State<Shared>, Authed(account): Authed) -> Result<StatusCode> {
    let name = device_name(&state.db, &account).await?;
    for kind in SyncKind::ALL {
        delete_one(&state, &account, kind, &name).await?;
    }
    Ok(StatusCode::NO_CONTENT)
}

pub async fn devices(State(state): State<Shared>, Authed(account): Authed) -> Result<Json<DevicesResponse>> {
    Ok(Json(DevicesResponse {
        devices: devices_of(&state.db, &account).await?,
    }))
}

pub async fn remove_device(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(id): Params<Uuid>,
) -> Result<StatusCode> {
    let me = account.uuid();
    let mut tx = state.db.begin().await?;
    let sessions: Vec<Uuid> = sqlx::query_scalar("DELETE FROM sessions WHERE user_uuid = $1 AND device_id = $2 RETURNING id")
        .bind(me)
        .bind(id)
        .fetch_all(&mut *tx)
        .await?;
    let removed = sqlx::query("DELETE FROM devices WHERE user_uuid = $1 AND id = $2")
        .bind(me)
        .bind(id)
        .execute(&mut *tx)
        .await?;
    if removed.rows_affected() == 0 {
        return Err(Error::not_found());
    }
    tx.commit().await?;
    state.hub.close_sessions(&sessions, close::REVOKED);
    Ok(StatusCode::NO_CONTENT)
}
