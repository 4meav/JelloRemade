//! Who may see whose cosmetics, and telling the clients that are watching.

use std::collections::HashMap;

use jello_network_proto::cosmetics::{Loadout, PublicLoadout, Visibility};
use jello_network_proto::ws::ServerMessage;
use sqlx::postgres::PgRow;
use sqlx::{PgPool, Row};
use uuid::Uuid;

use crate::error::Result;
use crate::features::Feature;
use crate::state::Shared;

fn read_loadout(row: &PgRow) -> Result<Loadout> {
    let emotes: String = row.try_get("emotes")?;
    Ok(Loadout {
        cape: row.try_get("cape")?,
        wings: row.try_get("wings")?,
        hat: row.try_get("hat")?,
        halo: row.try_get("halo")?,
        pet: row.try_get("pet")?,
        emotes: emotes.split(',').filter(|e| !e.is_empty()).map(str::to_string).collect(),
    })
}

pub async fn loadout(db: &PgPool, user: Uuid) -> Result<Loadout> {
    let row = sqlx::query("SELECT cape, wings, hat, halo, pet, emotes FROM loadouts WHERE user_uuid = $1")
        .bind(user)
        .fetch_optional(db)
        .await?;
    Ok(row.as_ref().map(read_loadout).transpose()?.unwrap_or_default())
}

pub struct Seen {
    /// Whether the viewer may see this player's cosmetics and emotes.
    pub allowed: bool,
    /// The loadout, when allowed and one is saved.
    pub loadout: Option<PublicLoadout>,
}

/// What `viewer` may see of each target. Players who are not on the network are left out.
pub async fn seen_by(state: &Shared, viewer: Uuid, targets: &[Uuid]) -> Result<HashMap<Uuid, Seen>> {
    let enabled = state.flags.enabled(Feature::Cosmetics);
    let rows = sqlx::query(
        "SELECT u.uuid, u.cosmetics_visible_to, l.user_uuid IS NOT NULL AS saved, \
         l.cape, l.wings, l.hat, l.halo, l.pet, COALESCE(l.emotes, '') AS emotes, \
         EXISTS (SELECT 1 FROM friendships f WHERE f.status = 'accepted' \
                 AND f.user_a = LEAST(u.uuid, $1) AND f.user_b = GREATEST(u.uuid, $1)) AS friend, \
         EXISTS (SELECT 1 FROM blocks b WHERE (b.blocker = u.uuid AND b.blocked = $1) \
                 OR (b.blocker = $1 AND b.blocked = u.uuid)) AS blocked, \
         EXISTS (SELECT 1 FROM sanctions s WHERE s.user_uuid = u.uuid AND s.kind = 'ban') AS banned \
         FROM users u LEFT JOIN loadouts l ON l.user_uuid = u.uuid WHERE u.uuid = ANY($2)",
    )
    .bind(viewer)
    .bind(targets)
    .fetch_all(&state.db)
    .await?;
    let mut seen = HashMap::new();
    for row in &rows {
        let uuid: Uuid = row.try_get("uuid")?;
        let allowed = enabled
            && (uuid == viewer
                || (!row.try_get::<bool, _>("blocked")?
                    && !row.try_get::<bool, _>("banned")?
                    && match Visibility::parse(row.try_get("cosmetics_visible_to")?) {
                        Visibility::Everyone => true,
                        Visibility::Friends => row.try_get("friend")?,
                        Visibility::Nobody => false,
                    }));
        let loadout = if allowed && row.try_get::<bool, _>("saved")? {
            Some(PublicLoadout::from(&read_loadout(row)?))
        } else {
            None
        };
        seen.insert(uuid, Seen { allowed, loadout });
    }
    Ok(seen)
}

/// After anything that changes what others may see of `target`: tell each client watching them.
pub async fn refresh(state: &Shared, target: Uuid) -> Result<()> {
    for (conn, viewer) in state.hub.watchers(target) {
        let seen = seen_by(state, viewer, &[target]).await?.remove(&target);
        state.hub.set_allowed(conn, target, seen.as_ref().is_some_and(|s| s.allowed));
        let players = HashMap::from([(target, seen.and_then(|s| s.loadout))]);
        state.hub.send_conn(conn, &ServerMessage::CosmeticsUpdate { players });
    }
    Ok(())
}
