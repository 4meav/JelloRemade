//! The signed blob URLs of the local storage backend. With S3 these routes don't exist.

use std::sync::Arc;

use axum::body::Bytes;
use axum::extract::State;
use axum::http::{StatusCode, header};
use axum::response::IntoResponse;
use jello_network_proto::error::ErrorCode;
use serde::Deserialize;

use super::{Args, Params};
use crate::auth::ClientIp;
use crate::error::{Error, Result};
use crate::ratelimit::rules;
use crate::state::Shared;
use crate::storage::{LocalStorage, Storage};
use crate::util;

#[derive(Deserialize)]
pub struct Signed {
    exp: i64,
    sig: String,
    #[serde(default)]
    size: u64,
    #[serde(default)]
    sha256: String,
}

fn local(state: &Shared) -> Result<Arc<LocalStorage>> {
    state.local.clone().ok_or_else(Error::not_found)
}

pub async fn download(
    State(state): State<Shared>,
    ClientIp(ip): ClientIp,
    Params(key): Params<String>,
    Args(signed): Args<Signed>,
) -> Result<impl IntoResponse> {
    state.limiter.check(rules::BLOB_IP, state.ip_key(ip))?;
    let storage = local(&state)?;
    if !storage.verify("GET", &key, signed.exp, 0, "", &signed.sig) {
        return Err(Error::new(ErrorCode::Forbidden));
    }
    let bytes = storage.get(&key).await?.ok_or_else(Error::not_found)?;
    Ok(([(header::CONTENT_TYPE, "application/octet-stream")], bytes))
}

pub async fn upload(
    State(state): State<Shared>,
    ClientIp(ip): ClientIp,
    Params(key): Params<String>,
    Args(signed): Args<Signed>,
    body: Bytes,
) -> Result<StatusCode> {
    state.limiter.check(rules::BLOB_IP, state.ip_key(ip))?;
    let storage = local(&state)?;
    if !storage.verify("PUT", &key, signed.exp, signed.size, &signed.sha256, &signed.sig) {
        return Err(Error::new(ErrorCode::Forbidden));
    }
    if body.len() as u64 != signed.size || util::hex(&util::sha256(&body)) != signed.sha256 {
        return Err(Error::bad("The file is not the one announced"));
    }
    storage.write(&key, &body).await?;
    Ok(StatusCode::OK)
}
