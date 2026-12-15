//! Sign-in: nonce, Mojang's `hasJoined`, then a 15-minute access token and a rotating refresh token.

use axum::Json;
use axum::extract::State;
use axum::http::StatusCode;
use jello_network_proto::account::Privacy;
use jello_network_proto::auth::{
    ChallengeRequest, ChallengeResponse, RefreshRequest, RefreshResponse, Session, VerifyRequest, VerifyResponse,
    server_id,
};
use jello_network_proto::cosmetics::Visibility;
use jello_network_proto::error::ErrorCode;
use jello_network_proto::limits::{ACCESS_TOKEN_SECS, DEVICES_MAX, NONCE_SECS, REFRESH_TOKEN_SECS};
use jello_network_proto::ws::close;
use sqlx::Row;
use subtle::ConstantTimeEq;
use uuid::Uuid;

use super::Body;
use crate::auth::{AuthedAny, ClientIp};
use crate::db;
use crate::error::{Error, Result};
use crate::features::Feature;
use crate::ratelimit::rules;
use crate::state::Shared;
use crate::util;
use crate::validate;

/// Signed-in processes one device may have at once (launcher, game, a second game, …).
const SESSIONS_PER_DEVICE: i64 = 6;
/// A rotated refresh token used again this soon is two requests racing, not theft.
const ROTATION_GRACE_MS: i64 = 30_000;

pub async fn challenge(
    State(state): State<Shared>,
    ClientIp(ip): ClientIp,
    Body(request): Body<ChallengeRequest>,
) -> Result<Json<ChallengeResponse>> {
    state.limiter.check(rules::AUTH_IP, state.ip_key(ip))?;
    Ok(Json(ChallengeResponse {
        nonce: state.challenges.create(request.uuid)?,
        expires_in: NONCE_SECS,
    }))
}

fn session(state: &Shared, user: Uuid, id: Uuid, secret: &str) -> Result<Session> {
    Ok(Session {
        access_token: state.jwt.issue(user, id)?,
        expires_in: ACCESS_TOKEN_SECS,
        refresh_token: format!("{}.{secret}", id.simple()),
        refresh_expires_in: REFRESH_TOKEN_SECS,
    })
}

pub async fn verify(
    State(state): State<Shared>,
    ClientIp(ip): ClientIp,
    Body(request): Body<VerifyRequest>,
) -> Result<Json<VerifyResponse>> {
    state.limiter.check(rules::AUTH_IP, state.ip_key(ip))?;
    if !validate::mc_name(&request.name) {
        return Err(Error::bad("That is not a Minecraft name"));
    }
    if !state.challenges.take(&request.nonce, request.uuid) {
        return Err(Error::new(ErrorCode::ChallengeExpired));
    }
    let (id, name) = state
        .mojang
        .has_joined(&request.name, &server_id(&request.nonce))
        .await?;
    if id != request.uuid || !validate::mc_name(&name) {
        return Err(Error::new(ErrorCode::MojangRejected));
    }

    let now = util::now_ms();
    let created = db::user(&state.db, id).await?.is_none();
    if created {
        state.flags.require(Feature::Signups)?;
    }
    let privacy = request.privacy.map(|p| p.apply(Privacy::default())).unwrap_or_default();
    let visible_to = if privacy.show_cosmetics {
        Visibility::Everyone
    } else {
        Visibility::Nobody
    };
    let device = &request.device;
    let device_name = validate::clean_text(&device.name, 64).unwrap_or_else(|| "PC".into());
    let os = validate::clean_text(&device.os, 64).unwrap_or_else(|| "Unknown".into());
    let session_id = Uuid::new_v4();
    let secret = util::random_token();

    let mut tx = state.db.begin().await?;
    // The privacy choices only apply to a new row; a returning player keeps theirs.
    sqlx::query(
        "INSERT INTO users (uuid, name, name_lower, created_at, last_seen_at, appear_offline, show_server, \
         share_position, cloud_sync, cosmetics_visible_to) VALUES ($1, $2, $3, $4, $4, $5, $6, $7, $8, $9) \
         ON CONFLICT (uuid) DO UPDATE SET name = EXCLUDED.name, name_lower = EXCLUDED.name_lower, \
         last_seen_at = CASE WHEN users.appear_offline THEN users.last_seen_at ELSE EXCLUDED.last_seen_at END",
    )
    .bind(id)
    .bind(&name)
    .bind(name.to_ascii_lowercase())
    .bind(now)
    .bind(privacy.appear_offline)
    .bind(privacy.show_server)
    .bind(privacy.share_position)
    .bind(privacy.cloud_sync)
    .bind(visible_to.as_str())
    .execute(&mut *tx)
    .await?;
    // A PC with the launcher on it stays listed as a launcher when the game signs in.
    sqlx::query(
        "INSERT INTO devices (user_uuid, id, name, os, app, created_at, last_seen_at) VALUES ($1, $2, $3, $4, $5, $6, $6) \
         ON CONFLICT (user_uuid, id) DO UPDATE SET name = EXCLUDED.name, os = EXCLUDED.os, \
         last_seen_at = EXCLUDED.last_seen_at, \
         app = CASE WHEN devices.app = 'launcher' THEN 'launcher' ELSE EXCLUDED.app END",
    )
    .bind(id)
    .bind(device.id)
    .bind(&device_name)
    .bind(&os)
    .bind(device.app.as_str())
    .bind(now)
    .execute(&mut *tx)
    .await?;
    sqlx::query(
        "INSERT INTO sessions (id, user_uuid, device_id, app, refresh_hash, rotated_at, created_at, expires_at) \
         VALUES ($1, $2, $3, $4, $5, $6, $6, $7)",
    )
    .bind(session_id)
    .bind(id)
    .bind(device.id)
    .bind(device.app.as_str())
    .bind(util::sha256(secret.as_bytes()).to_vec())
    .bind(now)
    .bind(now + REFRESH_TOKEN_SECS as i64 * 1000)
    .execute(&mut *tx)
    .await?;
    // Old devices and old sessions make room.
    let dropped: Vec<Uuid> = sqlx::query_scalar(
        "DELETE FROM sessions WHERE user_uuid = $1 AND (\
           id IN (SELECT id FROM sessions WHERE user_uuid = $1 AND device_id = $2 ORDER BY rotated_at DESC OFFSET $3) \
           OR device_id IN (SELECT id FROM devices WHERE user_uuid = $1 ORDER BY last_seen_at DESC OFFSET $4)) \
         RETURNING id",
    )
    .bind(id)
    .bind(device.id)
    .bind(SESSIONS_PER_DEVICE)
    .bind(DEVICES_MAX)
    .fetch_all(&mut *tx)
    .await?;
    sqlx::query(
        "DELETE FROM devices WHERE user_uuid = $1 AND id IN \
         (SELECT id FROM devices WHERE user_uuid = $1 ORDER BY last_seen_at DESC OFFSET $2)",
    )
    .bind(id)
    .bind(DEVICES_MAX)
    .execute(&mut *tx)
    .await?;
    tx.commit().await?;
    state.hub.close_sessions(&dropped, close::REVOKED);

    Ok(Json(VerifyResponse {
        session: session(&state, id, session_id, &secret)?,
        user: db::me_of(&state.db, id).await?,
        created,
    }))
}

pub async fn refresh(
    State(state): State<Shared>,
    ClientIp(ip): ClientIp,
    Body(request): Body<RefreshRequest>,
) -> Result<Json<RefreshResponse>> {
    state.limiter.check(rules::AUTH_IP, state.ip_key(ip))?;
    let unauthorized = || Error::new(ErrorCode::Unauthorized);
    let revoked = || Error::new(ErrorCode::SessionRevoked);
    let (id, secret) = request.refresh_token.split_once('.').ok_or_else(unauthorized)?;
    let id = Uuid::parse_str(id).map_err(|_| unauthorized())?;
    let presented = util::sha256(secret.as_bytes());
    let now = util::now_ms();

    let mut tx = state.db.begin().await?;
    let row = sqlx::query(
        "SELECT user_uuid, device_id, refresh_hash, prev_hash, rotated_at FROM sessions \
         WHERE id = $1 AND expires_at > $2 FOR UPDATE",
    )
    .bind(id)
    .bind(now)
    .fetch_optional(&mut *tx)
    .await?
    .ok_or_else(revoked)?;
    let user: Uuid = row.try_get("user_uuid")?;
    let device: Uuid = row.try_get("device_id")?;
    let current: Vec<u8> = row.try_get("refresh_hash")?;
    let previous: Option<Vec<u8>> = row.try_get("prev_hash")?;
    let matches = |hash: &[u8]| bool::from(hash.ct_eq(&presented));

    if !matches(&current) {
        if previous.as_deref().is_some_and(matches) {
            if now - row.try_get::<i64, _>("rotated_at")? < ROTATION_GRACE_MS {
                return Err(unauthorized());
            }
            // An old token is in use somewhere: end the session for everyone holding it.
            sqlx::query("DELETE FROM sessions WHERE id = $1").bind(id).execute(&mut *tx).await?;
            tx.commit().await?;
            state.hub.close_sessions(&[id], close::REVOKED);
            return Err(revoked());
        }
        return Err(unauthorized());
    }

    let next = util::random_token();
    sqlx::query(
        "UPDATE sessions SET prev_hash = refresh_hash, refresh_hash = $2, rotated_at = $3, expires_at = $4 \
         WHERE id = $1",
    )
    .bind(id)
    .bind(util::sha256(next.as_bytes()).to_vec())
    .bind(now)
    .bind(now + REFRESH_TOKEN_SECS as i64 * 1000)
    .execute(&mut *tx)
    .await?;
    sqlx::query("UPDATE devices SET last_seen_at = $3 WHERE user_uuid = $1 AND id = $2")
        .bind(user)
        .bind(device)
        .bind(now)
        .execute(&mut *tx)
        .await?;
    tx.commit().await?;

    Ok(Json(RefreshResponse {
        session: session(&state, user, id, &next)?,
    }))
}

pub async fn logout(State(state): State<Shared>, AuthedAny(account): AuthedAny) -> Result<StatusCode> {
    sqlx::query("DELETE FROM sessions WHERE id = $1")
        .bind(account.session)
        .execute(&state.db)
        .await?;
    state.hub.close_sessions(&[account.session], close::REVOKED);
    Ok(StatusCode::NO_CONTENT)
}
