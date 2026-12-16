//! Cosmetics other Jello users can see. First-party ids only: nothing is uploaded.

use std::collections::HashMap;

use axum::Json;
use axum::extract::State;
use axum::http::header;
use axum::response::IntoResponse;
use jello_network_proto::catalog;
use jello_network_proto::cosmetics::{CosmeticsBatch, CosmeticsMe, CosmeticsPut, Loadout};
use jello_network_proto::limits::{COSMETICS_BATCH_MAX, EMOTES_MAX};
use jello_network_proto::ws::ServerMessage;
use serde::Deserialize;
use uuid::Uuid;

use super::{Args, Body};
use crate::auth::Authed;
use crate::error::{Error, Result};
use crate::features::Feature;
use crate::state::Shared;
use crate::{db, util, wardrobe};

pub async fn mine(State(state): State<Shared>, Authed(account): Authed) -> Result<Json<CosmeticsMe>> {
    Ok(Json(CosmeticsMe {
        loadout: wardrobe::loadout(&state.db, account.uuid()).await?,
        visible_to: account.user.visible_to,
    }))
}

fn check_item(value: &Option<String>, known: &[&str]) -> Result<()> {
    match value {
        Some(id) if !known.contains(&id.as_str()) => Err(Error::bad("Unknown cosmetic")),
        _ => Ok(()),
    }
}

fn check(loadout: &Loadout) -> Result<()> {
    check_item(&loadout.cape, catalog::CAPES)?;
    check_item(&loadout.wings, catalog::WINGS)?;
    check_item(&loadout.hat, catalog::HATS)?;
    check_item(&loadout.halo, catalog::HALOS)?;
    check_item(&loadout.pet, catalog::PETS)?;
    let emotes = &loadout.emotes;
    let repeated = emotes.iter().enumerate().any(|(i, e)| emotes[..i].contains(e));
    if emotes.len() > EMOTES_MAX || repeated || !emotes.iter().all(|e| catalog::EMOTES.contains(&e.as_str())) {
        return Err(Error::bad("Unknown or repeated emote"));
    }
    Ok(())
}

pub async fn put(
    State(state): State<Shared>,
    Authed(account): Authed,
    Body(body): Body<CosmeticsPut>,
) -> Result<Json<CosmeticsMe>> {
    let me = account.uuid();
    state.flags.require(Feature::Cosmetics)?;
    check(&body.loadout)?;
    let visible_to = body.visible_to.unwrap_or(account.user.visible_to);
    let l = &body.loadout;
    let mut tx = state.db.begin().await?;
    sqlx::query(
        "INSERT INTO loadouts (user_uuid, cape, wings, hat, halo, pet, emotes, updated_at) \
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8) ON CONFLICT (user_uuid) DO UPDATE SET cape = EXCLUDED.cape, \
         wings = EXCLUDED.wings, hat = EXCLUDED.hat, halo = EXCLUDED.halo, pet = EXCLUDED.pet, \
         emotes = EXCLUDED.emotes, updated_at = EXCLUDED.updated_at",
    )
    .bind(me)
    .bind(&l.cape)
    .bind(&l.wings)
    .bind(&l.hat)
    .bind(&l.halo)
    .bind(&l.pet)
    .bind(l.emotes.join(","))
    .bind(util::now_ms())
    .execute(&mut *tx)
    .await?;
    sqlx::query("UPDATE users SET cosmetics_visible_to = $2 WHERE uuid = $1")
        .bind(me)
        .bind(visible_to.as_str())
        .execute(&mut *tx)
        .await?;
    tx.commit().await?;
    wardrobe::refresh(&state, me).await?;
    if visible_to != account.user.visible_to {
        let user = db::me_of(&state.db, me).await?;
        state.hub.send(me, &ServerMessage::MeUpdated { user });
    }
    Ok(Json(CosmeticsMe {
        loadout: body.loadout,
        visible_to,
    }))
}

#[derive(Deserialize)]
pub struct Batch {
    uuids: String,
}

pub async fn batch(
    State(state): State<Shared>,
    Authed(account): Authed,
    Args(query): Args<Batch>,
) -> Result<impl IntoResponse> {
    state.flags.require(Feature::Cosmetics)?;
    let uuids = query
        .uuids
        .split(',')
        .filter(|s| !s.is_empty())
        .map(|s| Uuid::parse_str(s).map_err(|_| Error::bad("That is not a uuid")))
        .collect::<Result<Vec<_>>>()?;
    if uuids.len() > COSMETICS_BATCH_MAX {
        return Err(Error::bad("Too many uuids"));
    }
    let players: HashMap<Uuid, _> = wardrobe::seen_by(&state, account.uuid(), &uuids)
        .await?
        .into_iter()
        .filter_map(|(id, seen)| seen.loadout.map(|l| (id, l)))
        .collect();
    Ok(([(header::CACHE_CONTROL, "private, max-age=60")], Json(CosmeticsBatch { players })))
}
