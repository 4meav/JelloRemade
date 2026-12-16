//! Friend-to-friend text messages, kept for 30 days.

use axum::Json;
use axum::extract::State;
use axum::http::StatusCode;
use axum::response::{IntoResponse, Response};
use jello_network_proto::error::ErrorCode;
use jello_network_proto::limits::MESSAGE_MAX_CHARS;
use jello_network_proto::social::{Message, MessageCreate, MessagesRead, MessagesResponse};
use jello_network_proto::ws::ServerMessage;
use serde::Deserialize;
use sqlx::Row;
use sqlx::postgres::PgRow;
use uuid::Uuid;

use super::{Args, Body, Params};
use crate::auth::Authed;
use crate::error::{Error, Result};
use crate::features::Feature;
use crate::ratelimit::rules;
use crate::state::Shared;
use crate::{db, util, validate};

const COLUMNS: &str = "id, sender, recipient, body, client_id, created_at, read_at";

fn read(row: &PgRow) -> Result<Message> {
    Ok(Message {
        id: row.try_get("id")?,
        from: row.try_get("sender")?,
        to: row.try_get("recipient")?,
        text: row.try_get("body")?,
        created_at: row.try_get("created_at")?,
        read_at: row.try_get("read_at")?,
        client_id: row.try_get("client_id")?,
    })
}

async fn require_friend(state: &Shared, me: Uuid, other: Uuid) -> Result<()> {
    if db::are_friends(&state.db, me, other).await? {
        Ok(())
    } else {
        Err(Error::new(ErrorCode::NotFriends))
    }
}

pub async fn send(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(other): Params<Uuid>,
    Body(body): Body<MessageCreate>,
) -> Result<Response> {
    let me = account.uuid();
    state.flags.require(Feature::Messages)?;
    if account.sanctions.muted_until.is_some() {
        return Err(Error::new(ErrorCode::Muted));
    }
    require_friend(&state, me, other).await?;
    let text = validate::text(&body.text, MESSAGE_MAX_CHARS, "A message")?;
    state.limiter.check(rules::MESSAGE_PAIR, format!("{me}:{other}"))?;

    let sql = format!(
        "INSERT INTO messages (sender, recipient, body, client_id, created_at) VALUES ($1, $2, $3, $4, $5) \
         ON CONFLICT (sender, client_id) DO NOTHING RETURNING {COLUMNS}"
    );
    let inserted = sqlx::query(&sql)
        .bind(me)
        .bind(other)
        .bind(&text)
        .bind(body.client_id)
        .bind(util::now_ms())
        .fetch_optional(&state.db)
        .await?;
    let Some(row) = inserted else {
        // A retry of a message that already arrived.
        let sql = format!("SELECT {COLUMNS} FROM messages WHERE sender = $1 AND client_id = $2 AND recipient = $3");
        let row = sqlx::query(&sql)
            .bind(me)
            .bind(body.client_id)
            .bind(other)
            .fetch_optional(&state.db)
            .await?
            .ok_or_else(|| Error::new(ErrorCode::Conflict))?;
        return Ok((StatusCode::CREATED, Json(read(&row)?)).into_response());
    };
    let message = read(&row)?;
    state.hub.send_many([other, me], &ServerMessage::MessageNew { message: message.clone() });
    Ok((StatusCode::CREATED, Json(message)).into_response())
}

#[derive(Deserialize)]
pub struct Page {
    before: Option<i64>,
    limit: Option<i64>,
}

pub async fn list(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(other): Params<Uuid>,
    Args(page): Args<Page>,
) -> Result<Json<MessagesResponse>> {
    let me = account.uuid();
    require_friend(&state, me, other).await?;
    let sql = format!(
        "SELECT {COLUMNS} FROM messages \
         WHERE ((sender = $1 AND recipient = $2) OR (sender = $2 AND recipient = $1)) AND id < $3 \
         ORDER BY id DESC LIMIT $4"
    );
    let mut messages = sqlx::query(&sql)
        .bind(me)
        .bind(other)
        .bind(page.before.unwrap_or(i64::MAX))
        .bind(page.limit.unwrap_or(50).clamp(1, 100))
        .fetch_all(&state.db)
        .await?
        .iter()
        .map(read)
        .collect::<Result<Vec<_>>>()?;
    messages.reverse();
    Ok(Json(MessagesResponse { messages }))
}

pub async fn mark_read(
    State(state): State<Shared>,
    Authed(account): Authed,
    Params(other): Params<Uuid>,
    Body(body): Body<MessagesRead>,
) -> Result<StatusCode> {
    let me = account.uuid();
    let updated = sqlx::query(
        "UPDATE messages SET read_at = $4 WHERE recipient = $1 AND sender = $2 AND id <= $3 AND read_at IS NULL",
    )
    .bind(me)
    .bind(other)
    .bind(body.up_to)
    .bind(util::now_ms())
    .execute(&state.db)
    .await?;
    if updated.rows_affected() > 0 {
        state.hub.send(other, &ServerMessage::MessageRead { uuid: me, up_to: body.up_to });
    }
    Ok(StatusCode::NO_CONTENT)
}
