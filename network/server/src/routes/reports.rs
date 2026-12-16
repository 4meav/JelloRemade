//! Report a player: their name and the recent thread go to the review queue.

use axum::Json;
use axum::extract::State;
use axum::http::StatusCode;
use jello_network_proto::limits::REPORT_NOTE_MAX_CHARS;
use jello_network_proto::social::{ReportCreate, ReportCreated};
use uuid::Uuid;

use super::Body;
use crate::auth::Authed;
use crate::error::{Error, Result};
use crate::ratelimit::rules;
use crate::state::Shared;
use crate::{db, util, validate};

pub async fn create(
    State(state): State<Shared>,
    Authed(account): Authed,
    Body(body): Body<ReportCreate>,
) -> Result<(StatusCode, Json<ReportCreated>)> {
    let me = account.uuid();
    state.limiter.check(rules::REPORT, me)?;
    if body.uuid == me {
        return Err(Error::bad("That is you"));
    }
    let target = db::user_ref(&state.db, body.uuid).await?.ok_or_else(Error::not_found)?;
    let note = body
        .note
        .as_deref()
        .and_then(|n| validate::clean_text(n, REPORT_NOTE_MAX_CHARS));
    // The last 50 messages between the two, as evidence.
    let thread: String = sqlx::query_scalar(
        "SELECT COALESCE(json_agg(t ORDER BY t.id), '[]')::text FROM (\
           SELECT id, sender, body, created_at FROM messages \
           WHERE (sender = $1 AND recipient = $2) OR (sender = $2 AND recipient = $1) \
           ORDER BY id DESC LIMIT 50) t",
    )
    .bind(me)
    .bind(target.uuid)
    .fetch_one(&state.db)
    .await?;
    let id = Uuid::new_v4();
    sqlx::query(
        "INSERT INTO reports (id, reporter, target, target_name, reason, note, thread, created_at) \
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8)",
    )
    .bind(id)
    .bind(me)
    .bind(target.uuid)
    .bind(&target.name)
    .bind(body.reason.as_str())
    .bind(note)
    .bind(thread)
    .bind(util::now_ms())
    .execute(&state.db)
    .await?;
    Ok((StatusCode::ACCEPTED, Json(ReportCreated { id })))
}
