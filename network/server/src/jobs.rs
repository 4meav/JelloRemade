//! Background work: presence once a second, cleaning up every half minute.

use std::time::Duration;

use jello_network_proto::limits::{MESSAGE_KEEP_DAYS, REPORT_KEEP_DAYS};
use jello_network_proto::social::PresenceState;
use jello_network_proto::ws::ServerMessage;
use sqlx::Row;
use tokio::time::MissedTickBehavior;

use crate::error::Result;
use crate::state::Shared;
use crate::{db, party, util};

const DAY_MS: i64 = 24 * 3600 * 1000;

pub fn spawn(state: Shared) {
    let presence = state.clone();
    tokio::spawn(async move {
        let mut tick = tokio::time::interval(Duration::from_secs(1));
        tick.set_missed_tick_behavior(MissedTickBehavior::Delay);
        loop {
            tick.tick().await;
            if let Err(e) = publish_presence(&presence).await {
                tracing::warn!("presence: {}", e.text());
            }
        }
    });
    tokio::spawn(async move {
        let mut tick = tokio::time::interval(Duration::from_secs(30));
        tick.set_missed_tick_behavior(MissedTickBehavior::Delay);
        loop {
            tick.tick().await;
            if let Err(e) = clean_up(&state).await {
                tracing::warn!("cleanup: {}", e.text());
            }
        }
    });
}

/// Tells friends what changed since the last tick.
async fn publish_presence(state: &Shared) -> Result<()> {
    for change in state.hub.changes() {
        let mut presence = change.presence;
        if presence.state == PresenceState::Offline {
            // Frozen while a player appears offline.
            if change.left && !change.hidden {
                sqlx::query("UPDATE users SET last_seen_at = $2 WHERE uuid = $1")
                    .bind(change.user)
                    .bind(util::now_ms())
                    .execute(&state.db)
                    .await?;
            }
            presence.last_seen_at = sqlx::query_scalar("SELECT last_seen_at FROM users WHERE uuid = $1")
                .bind(change.user)
                .fetch_optional(&state.db)
                .await?;
        }
        let friends = db::friend_ids(&state.db, change.user).await?;
        state.hub.send_many(
            friends,
            &ServerMessage::PresenceUpdate {
                uuid: change.user,
                presence,
            },
        );
    }
    Ok(())
}

async fn clean_up(state: &Shared) -> Result<()> {
    party::drop_idle(state).await?;
    let now = util::now_ms();
    for (sql, before) in [
        ("DELETE FROM party_invites WHERE expires_at <= $1", now),
        ("DELETE FROM sessions WHERE expires_at <= $1", now),
        ("DELETE FROM waypoints WHERE expires_at <= $1", now),
        ("DELETE FROM messages WHERE created_at < $1", now - MESSAGE_KEEP_DAYS * DAY_MS),
        ("DELETE FROM reports WHERE created_at < $1", now - REPORT_KEEP_DAYS * DAY_MS),
        (
            "WITH old AS (DELETE FROM sync_uploads WHERE expires_at <= $1 RETURNING object_key, expires_at) \
             INSERT INTO object_deletions (object_key, not_before) SELECT object_key, expires_at FROM old",
            now,
        ),
    ] {
        sqlx::query(sql).bind(before).execute(&state.db).await?;
    }

    let due = sqlx::query("SELECT id, object_key FROM object_deletions WHERE not_before <= $1 ORDER BY id LIMIT 100")
        .bind(now)
        .fetch_all(&state.db)
        .await?;
    for row in &due {
        let id: i64 = row.try_get("id")?;
        match state.storage.delete(row.try_get("object_key")?).await {
            Ok(()) => {
                sqlx::query("DELETE FROM object_deletions WHERE id = $1")
                    .bind(id)
                    .execute(&state.db)
                    .await?;
            }
            // Tried again later; the object is unreachable meanwhile.
            Err(_) => {
                sqlx::query("UPDATE object_deletions SET attempts = attempts + 1, not_before = $2 WHERE id = $1")
                    .bind(id)
                    .bind(now + 10 * 60 * 1000)
                    .execute(&state.db)
                    .await?;
            }
        }
    }

    state.challenges.prune();
    state.limiter.prune();
    Ok(())
}
