//! Sessions: the nonce challenge, Mojang's `hasJoined`, access tokens and the request extractors.

use std::collections::HashMap;
use std::net::{IpAddr, SocketAddr};
use std::sync::Mutex;
use std::time::{Duration, Instant};

use axum::extract::{ConnectInfo, FromRequestParts};
use axum::http::request::Parts;
use axum::http::{HeaderMap, header};
use jello_network_proto::auth::App;
use jello_network_proto::error::ErrorCode;
use jello_network_proto::limits::{ACCESS_TOKEN_SECS, NONCE_SECS};
use jsonwebtoken::{Algorithm, DecodingKey, EncodingKey, Header, Validation};
use serde::{Deserialize, Serialize};
use sqlx::Row;
use uuid::Uuid;

use crate::db::{self, Sanctions, UserRow};
use crate::error::{Error, Result};
use crate::ratelimit::rules;
use crate::state::Shared;
use crate::util;

#[derive(Serialize, Deserialize)]
pub struct Claims {
    /// The user.
    pub sub: Uuid,
    /// The session.
    pub sid: Uuid,
    pub iat: u64,
    pub exp: u64,
}

pub struct Jwt {
    encoding: EncodingKey,
    decoding: DecodingKey,
}

impl Jwt {
    pub fn new(secret: &[u8]) -> Jwt {
        Jwt {
            encoding: EncodingKey::from_secret(secret),
            decoding: DecodingKey::from_secret(secret),
        }
    }

    pub fn issue(&self, user: Uuid, session: Uuid) -> Result<String> {
        let now = (util::now_ms() / 1000) as u64;
        let claims = Claims {
            sub: user,
            sid: session,
            iat: now,
            exp: now + ACCESS_TOKEN_SECS,
        };
        jsonwebtoken::encode(&Header::new(Algorithm::HS256), &claims, &self.encoding).map_err(Error::internal)
    }

    pub fn check(&self, token: &str) -> Result<Claims> {
        let mut validation = Validation::new(Algorithm::HS256);
        validation.leeway = 5;
        jsonwebtoken::decode::<Claims>(token, &self.decoding, &validation)
            .map(|data| data.claims)
            .map_err(|e| match e.kind() {
                jsonwebtoken::errors::ErrorKind::ExpiredSignature => Error::new(ErrorCode::TokenExpired),
                _ => Error::new(ErrorCode::Unauthorized),
            })
    }
}

/// Outstanding nonces. Each works once, for [`NONCE_SECS`].
#[derive(Default)]
pub struct Challenges {
    open: Mutex<HashMap<String, (Uuid, Instant)>>,
}

const CHALLENGES_MAX: usize = 50_000;

impl Challenges {
    pub fn create(&self, user: Uuid) -> Result<String> {
        let nonce = util::random_token();
        let mut open = self.open.lock().unwrap();
        if open.len() >= CHALLENGES_MAX {
            return Err(Error::new(ErrorCode::Unavailable));
        }
        open.insert(nonce.clone(), (user, Instant::now()));
        Ok(nonce)
    }

    /// Uses the nonce up; true when it was fresh and made for this user.
    pub fn take(&self, nonce: &str, user: Uuid) -> bool {
        let found = self.open.lock().unwrap().remove(nonce);
        found.is_some_and(|(for_user, at)| for_user == user && at.elapsed() < Duration::from_secs(NONCE_SECS))
    }

    pub fn prune(&self) {
        let ttl = Duration::from_secs(NONCE_SECS);
        self.open.lock().unwrap().retain(|_, (_, at)| at.elapsed() < ttl);
    }
}

/// Mojang's session server. Only `hasJoined` is called: no token ever reaches this service.
pub struct Mojang {
    http: reqwest::Client,
    base: String,
}

#[derive(Deserialize)]
struct Joined {
    id: String,
    name: String,
}

impl Mojang {
    pub fn new(base: &str) -> std::result::Result<Mojang, reqwest::Error> {
        Ok(Mojang {
            http: reqwest::Client::builder().timeout(Duration::from_secs(5)).build()?,
            base: base.to_string(),
        })
    }

    pub async fn has_joined(&self, name: &str, server_id: &str) -> Result<(Uuid, String)> {
        let down = || Error::new(ErrorCode::MojangUnavailable);
        let response = self
            .http
            .get(format!("{}/session/minecraft/hasJoined", self.base))
            .query(&[("username", name), ("serverId", server_id)])
            .send()
            .await
            .map_err(|e| {
                tracing::warn!("session server: {}", e.without_url());
                down()
            })?;
        let status = response.status();
        if status == reqwest::StatusCode::TOO_MANY_REQUESTS || status.is_server_error() {
            return Err(down());
        }
        if status != reqwest::StatusCode::OK {
            return Err(Error::new(ErrorCode::MojangRejected));
        }
        let joined: Joined = response.json().await.map_err(|_| down())?;
        let id = Uuid::parse_str(&joined.id).map_err(|_| down())?;
        Ok((id, joined.name))
    }
}

/// The signed-in caller.
#[derive(Clone, Debug)]
pub struct Account {
    pub user: UserRow,
    pub session: Uuid,
    pub device: Uuid,
    pub app: App,
    pub sanctions: Sanctions,
}

impl Account {
    pub fn uuid(&self) -> Uuid {
        self.user.uuid
    }
}

pub fn app_from(text: &str) -> App {
    if text == "mod" { App::Mod } else { App::Launcher }
}

/// Checks an access token and that its session still exists.
pub async fn authenticate(state: &Shared, token: &str) -> Result<Account> {
    let claims = state.jwt.check(token)?;
    let sql = format!(
        "SELECT s.device_id, s.app, {} FROM sessions s JOIN users u ON u.uuid = s.user_uuid \
         WHERE s.id = $1 AND s.user_uuid = $2 AND s.expires_at > $3",
        db::USER_COLUMNS
    );
    let row = sqlx::query(&sql)
        .bind(claims.sid)
        .bind(claims.sub)
        .bind(util::now_ms())
        .fetch_optional(&state.db)
        .await?
        .ok_or_else(|| Error::new(ErrorCode::SessionRevoked))?;
    let user = UserRow::read(&row)?;
    let sanctions = db::sanctions(&state.db, user.uuid).await?;
    Ok(Account {
        session: claims.sid,
        device: row.try_get("device_id")?,
        app: app_from(row.try_get("app")?),
        sanctions,
        user,
    })
}

fn bearer(headers: &HeaderMap) -> Result<&str> {
    headers
        .get(header::AUTHORIZATION)
        .and_then(|v| v.to_str().ok())
        .and_then(|v| v.strip_prefix("Bearer "))
        .ok_or_else(|| Error::new(ErrorCode::Unauthorized))
}

async fn signed_in(parts: &mut Parts, state: &Shared) -> Result<Account> {
    let account = authenticate(state, bearer(&parts.headers)?).await?;
    state.limiter.check(rules::REST_USER, account.uuid())?;
    Ok(account)
}

/// A signed-in player who is not banned.
pub struct Authed(pub Account);

impl FromRequestParts<Shared> for Authed {
    type Rejection = Error;

    async fn from_request_parts(parts: &mut Parts, state: &Shared) -> Result<Self> {
        let account = signed_in(parts, state).await?;
        if account.sanctions.banned {
            return Err(Error::new(ErrorCode::Banned));
        }
        Ok(Authed(account))
    }
}

/// A signed-in player, banned or not: a ban never takes away export and delete.
pub struct AuthedAny(pub Account);

impl FromRequestParts<Shared> for AuthedAny {
    type Rejection = Error;

    async fn from_request_parts(parts: &mut Parts, state: &Shared) -> Result<Self> {
        Ok(AuthedAny(signed_in(parts, state).await?))
    }
}

/// The caller's address: the last `X-Forwarded-For` entry when a proxy is trusted.
pub fn client_ip(headers: &HeaderMap, peer: IpAddr, trust_proxy: bool) -> IpAddr {
    let forwarded = trust_proxy
        .then(|| {
            headers
                .get_all("x-forwarded-for")
                .iter()
                .next_back()
                .and_then(|v| v.to_str().ok())
                .and_then(|v| v.rsplit(',').next())
                .and_then(|v| v.trim().parse().ok())
        })
        .flatten();
    forwarded.unwrap_or(peer)
}

pub struct ClientIp(pub IpAddr);

impl FromRequestParts<Shared> for ClientIp {
    type Rejection = Error;

    async fn from_request_parts(parts: &mut Parts, state: &Shared) -> Result<Self> {
        let peer = parts
            .extensions
            .get::<ConnectInfo<SocketAddr>>()
            .map(|c| c.0.ip())
            .ok_or_else(|| Error::internal("no peer address"))?;
        Ok(ClientIp(client_ip(&parts.headers, peer, state.config.trust_proxy)))
    }
}
