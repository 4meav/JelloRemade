//! `/admin`: the report queue and the kill switches, behind HTTP Basic with `JELLO_ADMIN_TOKEN`.
//! Everything shown that a player typed is escaped, and every form carries a token against cross-site posts.

use std::fmt::Write;
use std::net::SocketAddr;

use axum::extract::{ConnectInfo, Form, FromRequestParts, State};
use axum::http::request::Parts;
use axum::http::{HeaderMap, StatusCode, header};
use axum::response::{Html, IntoResponse, Redirect, Response};
use axum::routing::{get, post};
use axum::Router;
use base64::Engine;
use base64::engine::general_purpose::STANDARD;
use jello_network_proto::ws::{ServerMessage, close};
use serde::Deserialize;
use sqlx::Row;
use subtle::ConstantTimeEq;
use uuid::Uuid;

use crate::auth::client_ip;
use crate::error::{Error, Result};
use crate::features::Feature;
use crate::ratelimit::rules;
use crate::state::Shared;
use crate::{party, util, wardrobe};

const MUTE_MS: i64 = 7 * 24 * 3600 * 1000;

pub fn router() -> Router<Shared> {
    Router::new()
        .route("/admin", get(page))
        .route("/admin/reports/{id}", post(resolve))
        .route("/admin/sanctions/{id}/lift", post(lift))
        .route("/admin/features", post(toggle))
}

/// A signed-in admin; `csrf` goes into every form.
struct Admin {
    csrf: String,
}

impl FromRequestParts<Shared> for Admin {
    type Rejection = Response;

    async fn from_request_parts(parts: &mut Parts, state: &Shared) -> std::result::Result<Self, Response> {
        let Some(token) = state.config.admin_token.as_deref() else {
            return Err(Error::not_found().into_response());
        };
        let peer = parts
            .extensions
            .get::<ConnectInfo<SocketAddr>>()
            .map(|c| c.0.ip())
            .ok_or_else(|| Error::not_found().into_response())?;
        let key = state.ip_key(client_ip(&parts.headers, peer, state.config.trust_proxy));
        if state.limiter.exhausted(rules::ADMIN_FAIL, &key) {
            return Err(Error::limited(60_000).into_response());
        }
        let password = parts
            .headers
            .get(header::AUTHORIZATION)
            .and_then(|v| v.to_str().ok())
            .and_then(|v| v.strip_prefix("Basic "))
            .and_then(|v| STANDARD.decode(v).ok())
            .and_then(|v| String::from_utf8(v).ok())
            .and_then(|v| v.split_once(':').map(|(_, p)| p.to_string()));
        match password {
            Some(p) if bool::from(p.as_bytes().ct_eq(token.as_bytes())) => Ok(Admin {
                csrf: util::hex(&util::hmac_sha256(token.as_bytes(), b"csrf")),
            }),
            attempt => {
                // A browser's first request has no password: only wrong ones count.
                if attempt.is_some() {
                    let _ = state.limiter.check(rules::ADMIN_FAIL, &key);
                }
                Err((
                    StatusCode::UNAUTHORIZED,
                    [(header::WWW_AUTHENTICATE, "Basic realm=\"Jello Network admin\"")],
                    "Sign in with the admin token as the password.",
                )
                    .into_response())
            }
        }
    }
}

impl Admin {
    fn check_post(&self, headers: &HeaderMap, csrf: &str) -> Result<()> {
        let cross_site = headers
            .get("sec-fetch-site")
            .is_some_and(|v| v != "same-origin" && v != "none");
        if cross_site || !bool::from(csrf.as_bytes().ct_eq(self.csrf.as_bytes())) {
            return Err(Error::new(jello_network_proto::error::ErrorCode::Forbidden));
        }
        Ok(())
    }
}

fn escape(text: &str) -> String {
    let mut out = String::with_capacity(text.len());
    for c in text.chars() {
        match c {
            '&' => out.push_str("&amp;"),
            '<' => out.push_str("&lt;"),
            '>' => out.push_str("&gt;"),
            '"' => out.push_str("&quot;"),
            '\'' => out.push_str("&#39;"),
            _ => out.push(c),
        }
    }
    out
}

const STYLE: &str = "body{font:15px system-ui,sans-serif;max-width:860px;margin:24px auto;padding:0 16px;color:#1d1d1f}\
h1{font-weight:300}article{border:1px solid #e3e3e8;border-radius:12px;padding:14px 16px;margin:12px 0}\
.thread{background:#f5f5f7;border-radius:8px;padding:8px 12px;margin:8px 0;white-space:pre-wrap;word-break:break-word}\
.them{color:#b3261e}button{border:1px solid #c7c7cc;border-radius:999px;background:#fff;padding:6px 14px;cursor:pointer}\
form{display:inline}small{color:#6e6e73}";

#[derive(Deserialize)]
struct ThreadLine {
    sender: Uuid,
    body: String,
    created_at: i64,
}

async fn page(State(state): State<Shared>, admin: Admin) -> Result<Html<String>> {
    let csrf = &admin.csrf;
    let users: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM users")
        .fetch_one(&state.db)
        .await?;
    let (online, parties) = state.hub.counts();
    let mut html = format!(
        "<!doctype html><html lang=en><meta charset=utf-8><title>Jello Network admin</title><style>{STYLE}</style>\
         <h1>Jello Network</h1><p>{users} accounts · {online} online · {parties} parties</p><h2>Kill switches</h2><p>"
    );
    for feature in Feature::ALL {
        let on = state.flags.enabled(feature);
        let name = feature.as_str();
        let _ = write!(
            html,
            "<form method=post action=/admin/features><input type=hidden name=csrf value={csrf}>\
             <input type=hidden name=name value={name}><input type=hidden name=enabled value={}>\
             <button>{name}: {}</button></form> ",
            !on,
            if on { "on" } else { "<b class=them>PAUSED</b>" },
        );
    }

    let reports = sqlx::query(
        "SELECT r.id, r.reporter, r.target, r.target_name, r.reason, r.note, r.thread, r.created_at, \
         (SELECT COUNT(*) FROM sanctions s WHERE s.user_uuid = r.target) AS strikes \
         FROM reports r WHERE r.status = 'open' ORDER BY r.created_at LIMIT 50",
    )
    .fetch_all(&state.db)
    .await?;
    let _ = write!(html, "</p><h2>Open reports ({})</h2>", reports.len());
    for r in &reports {
        let id: Uuid = r.try_get("id")?;
        let reporter: Option<Uuid> = r.try_get("reporter")?;
        let target: Uuid = r.try_get("target")?;
        let note: Option<String> = r.try_get("note")?;
        let _ = write!(
            html,
            "<article><b>{}</b> <small>{target}</small><br>{} · {} · earlier strikes: {}",
            escape(r.try_get("target_name")?),
            escape(r.try_get("reason")?),
            util::fmt_time(r.try_get("created_at")?),
            r.try_get::<i64, _>("strikes")?,
        );
        if let Some(note) = note {
            let _ = write!(html, "<p>{}</p>", escape(&note));
        }
        let thread: Vec<ThreadLine> =
            serde_json::from_str(r.try_get("thread")?).map_err(Error::internal)?;
        if !thread.is_empty() {
            html.push_str("<div class=thread>");
            for line in &thread {
                let who = if Some(line.sender) == reporter {
                    "reporter"
                } else {
                    "<span class=them>reported</span>"
                };
                let _ = write!(
                    html,
                    "<small>{}</small> {who}: {}\n",
                    util::fmt_time(line.created_at),
                    escape(&line.body)
                );
            }
            html.push_str("</div>");
        }
        let _ = write!(
            html,
            "<form method=post action=/admin/reports/{id}><input type=hidden name=csrf value={csrf}>\
             <button name=action value=dismiss>Dismiss</button> <button name=action value=warn>Warn</button> \
             <button name=action value=mute>Mute 7 days</button> <button name=action value=ban>Ban</button></form></article>"
        );
    }

    let sanctions = sqlx::query(
        "SELECT s.id, s.user_uuid, u.name, s.kind, s.until, s.reason, s.created_at FROM sanctions s \
         LEFT JOIN users u ON u.uuid = s.user_uuid \
         WHERE s.kind = 'ban' OR (s.kind = 'mute' AND s.until > $1) ORDER BY s.created_at DESC LIMIT 100",
    )
    .bind(util::now_ms())
    .fetch_all(&state.db)
    .await?;
    let _ = write!(html, "<h2>Bans and mutes ({})</h2>", sanctions.len());
    for r in &sanctions {
        let id: i64 = r.try_get("id")?;
        let user: Uuid = r.try_get("user_uuid")?;
        let name: Option<String> = r.try_get("name")?;
        let until: Option<i64> = r.try_get("until")?;
        let _ = write!(
            html,
            "<article><b>{}</b> <small>{user}</small><br>{} · {} · since {}{} \
             <form method=post action=/admin/sanctions/{id}/lift><input type=hidden name=csrf value={csrf}>\
             <button>Lift</button></form></article>",
            escape(name.as_deref().unwrap_or("(deleted account)")),
            escape(r.try_get("kind")?),
            escape(r.try_get("reason")?),
            util::fmt_time(r.try_get("created_at")?),
            until.map(|t| format!(" until {}", util::fmt_time(t))).unwrap_or_default(),
        );
    }
    Ok(Html(html))
}

async fn audit(state: &Shared, action: &str, target: &str, detail: &str) -> Result<()> {
    sqlx::query("INSERT INTO audit_log (at, action, target, detail) VALUES ($1, $2, $3, $4)")
        .bind(util::now_ms())
        .bind(action)
        .bind(target)
        .bind(detail)
        .execute(&state.db)
        .await?;
    Ok(())
}

#[derive(Deserialize)]
struct Resolve {
    csrf: String,
    action: String,
}

async fn resolve(
    State(state): State<Shared>,
    admin: Admin,
    axum::extract::Path(id): axum::extract::Path<Uuid>,
    headers: HeaderMap,
    Form(form): Form<Resolve>,
) -> Result<Redirect> {
    admin.check_post(&headers, &form.csrf)?;
    let (kind, until) = match form.action.as_str() {
        "dismiss" => (None, None),
        "warn" => (Some("warning"), None),
        "mute" => (Some("mute"), Some(util::now_ms() + MUTE_MS)),
        "ban" => (Some("ban"), None),
        _ => return Err(Error::bad("Unknown action")),
    };
    let status = if kind.is_some() { "actioned" } else { "dismissed" };
    let row = sqlx::query(
        "UPDATE reports SET status = $2, resolved_at = $3 WHERE id = $1 AND status = 'open' RETURNING target, reason",
    )
    .bind(id)
    .bind(status)
    .bind(util::now_ms())
    .fetch_optional(&state.db)
    .await?
    .ok_or_else(Error::not_found)?;
    let target: Uuid = row.try_get("target")?;
    let reason: String = row.try_get("reason")?;
    if let Some(kind) = kind {
        sqlx::query("INSERT INTO sanctions (user_uuid, kind, until, reason, created_at) VALUES ($1, $2, $3, $4, $5)")
            .bind(target)
            .bind(kind)
            .bind(until)
            .bind(&reason)
            .bind(util::now_ms())
            .execute(&state.db)
            .await?;
    }
    audit(&state, &form.action, &target.to_string(), &format!("report {id}: {reason}")).await?;
    if kind == Some("ban") {
        party::leave(&state, target).await?;
        state.hub.close_user(target, close::REVOKED);
        wardrobe::refresh(&state, target).await?;
    }
    Ok(Redirect::to("/admin"))
}

#[derive(Deserialize)]
struct Lift {
    csrf: String,
}

async fn lift(
    State(state): State<Shared>,
    admin: Admin,
    axum::extract::Path(id): axum::extract::Path<i64>,
    headers: HeaderMap,
    Form(form): Form<Lift>,
) -> Result<Redirect> {
    admin.check_post(&headers, &form.csrf)?;
    let row = sqlx::query("DELETE FROM sanctions WHERE id = $1 RETURNING user_uuid, kind")
        .bind(id)
        .fetch_optional(&state.db)
        .await?
        .ok_or_else(Error::not_found)?;
    let target: Uuid = row.try_get("user_uuid")?;
    let kind: String = row.try_get("kind")?;
    audit(&state, "lift", &target.to_string(), &kind).await?;
    wardrobe::refresh(&state, target).await?;
    Ok(Redirect::to("/admin"))
}

#[derive(Deserialize)]
struct Toggle {
    csrf: String,
    name: String,
    enabled: bool,
}

async fn toggle(
    State(state): State<Shared>,
    admin: Admin,
    headers: HeaderMap,
    Form(form): Form<Toggle>,
) -> Result<Redirect> {
    admin.check_post(&headers, &form.csrf)?;
    let feature = Feature::parse(&form.name).ok_or_else(Error::not_found)?;
    let sql = if form.enabled {
        "DELETE FROM disabled_features WHERE name = $1"
    } else {
        "INSERT INTO disabled_features (name) VALUES ($1) ON CONFLICT DO NOTHING"
    };
    sqlx::query(sql).bind(feature.as_str()).execute(&state.db).await?;
    state.flags.set(feature, form.enabled);
    if feature == Feature::Positions && !form.enabled {
        state.hub.clear_positions();
    }
    if matches!(feature, Feature::Positions | Feature::Pings) && !form.enabled {
        state.hub.clear_pings();
    }
    state.hub.broadcast(&ServerMessage::Features {
        features: state.flags.snapshot(),
    });
    audit(&state, "feature", feature.as_str(), if form.enabled { "on" } else { "off" }).await?;
    Ok(Redirect::to("/admin"))
}
