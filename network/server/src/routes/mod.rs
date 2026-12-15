//! The REST API under `/v1`, the extractors that turn bad input into JSON errors, and the middleware.

mod account;
mod auth;
mod blobs;
mod cosmetics;
mod friends;
mod messages;
mod parties;
mod reports;
mod sync;
mod waypoints;

use std::net::SocketAddr;
use std::time::{Duration, Instant};

use axum::extract::{ConnectInfo, DefaultBodyLimit, FromRequest, FromRequestParts, Path, Query, Request, State};
use axum::http::StatusCode;
use axum::http::request::Parts;
use axum::middleware::{self, Next};
use axum::response::{IntoResponse, Response};
use axum::routing::{delete, get, patch, post, put};
use axum::{Json, Router};
use jello_network_proto::error::ErrorCode;
use jello_network_proto::limits::{BODY_MAX_BYTES, SYNC_QUOTA_BYTES};
use jello_network_proto::ws::Status;
use serde::de::DeserializeOwned;

use crate::auth::client_ip;
use crate::error::{Error, Result};
use crate::ratelimit::rules;
use crate::state::Shared;
use crate::{admin, util, ws};

pub use friends::presence_of;
pub use parties::set_ready;

/// `Json<T>` whose refusal is the API's own error body.
pub struct Body<T>(pub T);

impl<T: DeserializeOwned> FromRequest<Shared> for Body<T> {
    type Rejection = Error;

    async fn from_request(request: Request, state: &Shared) -> Result<Self> {
        match Json::<T>::from_request(request, state).await {
            Ok(Json(value)) => Ok(Body(value)),
            Err(e) if e.status() == StatusCode::PAYLOAD_TOO_LARGE => Err(Error::new(ErrorCode::PayloadTooLarge)),
            Err(e) => Err(Error::bad(e.body_text())),
        }
    }
}

/// `Path<T>` with the same.
pub struct Params<T>(pub T);

impl<T: DeserializeOwned + Send> FromRequestParts<Shared> for Params<T> {
    type Rejection = Error;

    async fn from_request_parts(parts: &mut Parts, state: &Shared) -> Result<Self> {
        match Path::<T>::from_request_parts(parts, state).await {
            Ok(Path(value)) => Ok(Params(value)),
            Err(e) => Err(Error::bad(e.body_text())),
        }
    }
}

/// `Query<T>` with the same.
pub struct Args<T>(pub T);

impl<T: DeserializeOwned> FromRequestParts<Shared> for Args<T> {
    type Rejection = Error;

    async fn from_request_parts(parts: &mut Parts, state: &Shared) -> Result<Self> {
        match Query::<T>::from_request_parts(parts, state).await {
            Ok(Query(value)) => Ok(Args(value)),
            Err(e) => Err(Error::bad(e.body_text())),
        }
    }
}

async fn status(State(state): State<Shared>) -> Json<Status> {
    Json(Status {
        ok: true,
        server_time: util::now_ms(),
        features: state.flags.snapshot(),
    })
}

async fn per_ip_limit(State(state): State<Shared>, request: Request, next: Next) -> Response {
    let peer = request.extensions().get::<ConnectInfo<SocketAddr>>().map(|c| c.0.ip());
    if let Some(peer) = peer {
        let ip = client_ip(request.headers(), peer, state.config.trust_proxy);
        if let Err(e) = state.limiter.check(rules::REST_IP, state.ip_key(ip)) {
            return e.into_response();
        }
    }
    next.run(request).await
}

/// Nothing keeps a client waiting: every answer comes, or `unavailable`, within 30 s.
async fn deadline(request: Request, next: Next) -> Response {
    match tokio::time::timeout(Duration::from_secs(30), next.run(request)).await {
        Ok(response) => response,
        Err(_) => Error::new(ErrorCode::Unavailable).into_response(),
    }
}

/// Method, path and status only: never a query string (signed URLs), a header or an address.
async fn log(request: Request, next: Next) -> Response {
    let method = request.method().clone();
    let path = request.uri().path().to_string();
    let start = Instant::now();
    let response = next.run(request).await;
    tracing::debug!(%method, path, status = response.status().as_u16(), ms = start.elapsed().as_millis() as u64);
    response
}

async fn no_route() -> Error {
    Error::not_found()
}

async fn wrong_method() -> Error {
    Error::bad("That method does not work here")
}

pub fn router(state: Shared) -> Router {
    let mut api = Router::new()
        .route("/status", get(status))
        .route("/auth/challenge", post(auth::challenge))
        .route("/auth/verify", post(auth::verify))
        .route("/auth/refresh", post(auth::refresh))
        .route("/auth/logout", post(auth::logout))
        .route("/me", get(account::me).delete(account::delete))
        .route("/me/privacy", patch(account::privacy))
        .route("/me/export", get(account::export))
        .route("/friends", get(friends::list))
        .route("/friends/requests", post(friends::request))
        .route("/friends/requests/{id}", delete(friends::cancel))
        .route("/friends/requests/{id}/accept", post(friends::accept))
        .route("/friends/{uuid}", get(friends::profile).delete(friends::remove))
        .route("/blocks/{uuid}", post(friends::block).delete(friends::unblock))
        .route("/messages/{uuid}", get(messages::list).post(messages::send))
        .route("/messages/{uuid}/read", post(messages::mark_read))
        .route("/reports", post(reports::create))
        .route("/parties", post(parties::create))
        .route("/parties/me", get(parties::mine))
        .route("/parties/{id}", patch(parties::update))
        .route("/parties/{id}/invites", post(parties::invite))
        .route("/parties/{id}/invites/me", delete(parties::decline))
        .route("/parties/{id}/join", post(parties::join))
        .route("/parties/{id}/ready", post(parties::ready))
        .route("/parties/{id}/launch", post(parties::launch))
        .route("/parties/{id}/members/me", delete(parties::leave))
        .route("/sync", get(sync::overview).delete(sync::delete_all))
        .route("/sync/{kind}", get(sync::download).put(sync::upload).delete(sync::delete_kind))
        .route("/sync/{kind}/commit", post(sync::commit))
        .route("/devices", get(sync::devices))
        .route("/devices/{id}", delete(sync::remove_device))
        .route("/cosmetics", get(cosmetics::batch))
        .route("/cosmetics/me", get(cosmetics::mine).put(cosmetics::put))
        .route("/waypoints", get(waypoints::list).post(waypoints::create))
        .route("/waypoints/{id}", delete(waypoints::delete))
        .route("/waypoints/folders", post(waypoints::create_folder))
        .route("/waypoints/folders/{id}", delete(waypoints::delete_folder))
        .route("/waypoints/folders/{id}/party", put(waypoints::share_folder))
        .route("/ws", get(ws::upgrade))
        .layer(DefaultBodyLimit::max(BODY_MAX_BYTES));
    if state.local.is_some() {
        // Only the local storage backend moves blobs through this process.
        api = api.route(
            "/blobs/{*key}",
            get(blobs::download)
                .put(blobs::upload)
                .layer(DefaultBodyLimit::max(SYNC_QUOTA_BYTES as usize)),
        );
    }
    let api = api
        .method_not_allowed_fallback(wrong_method)
        .layer(middleware::from_fn_with_state(state.clone(), per_ip_limit));

    Router::new()
        .route("/healthz", get(|| async { "ok" }))
        .nest("/v1", api)
        .merge(admin::router())
        .fallback(no_route)
        .layer(middleware::from_fn(deadline))
        .layer(middleware::from_fn(log))
        .with_state(state)
}
