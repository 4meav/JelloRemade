//! The sign-in chain: Microsoft (device code) -> Xbox Live -> XSTS -> Minecraft services.
//!
//! Nothing here logs or prints. Tokens only ever travel in request bodies/headers and
//! in the returned [`Session`]; errors carry status codes and short error names only.

use std::sync::Arc;
use std::time::{Duration, Instant, SystemTime};

use serde::Deserialize;
use serde_json::json;

use crate::b64;
use crate::config::{AuthConfig, MSA_SCOPE};
use crate::error::{AuthError, Result};
use crate::secrets::SecretStore;
use crate::types::{Account, DeviceCode, Session};

const DEVICE_GRANT: &str = "urn:ietf:params:oauth:grant-type:device_code";
const XSTS_RELYING_PARTY: &str = "rp://api.minecraftservices.com/";
const SLOW_DOWN_STEP: Duration = Duration::from_secs(5);

/// Runs the sign-in and refresh flows. Cheap to clone-share behind an `Arc`.
pub struct Authenticator {
    http: reqwest::Client,
    config: AuthConfig,
    secrets: Arc<dyn SecretStore>,
}

#[derive(Deserialize)]
struct DeviceCodeReply {
    device_code: String,
    user_code: String,
    verification_uri: String,
    expires_in: u64,
    #[serde(default = "default_interval")]
    interval: u64,
}

fn default_interval() -> u64 {
    5
}

#[derive(Deserialize)]
struct TokenReply {
    access_token: String,
    #[serde(default)]
    refresh_token: Option<String>,
}

#[derive(Deserialize)]
struct OAuthErrorReply {
    error: String,
}

#[derive(Deserialize)]
struct XboxReply {
    #[serde(rename = "Token")]
    token: String,
    #[serde(rename = "DisplayClaims")]
    display_claims: DisplayClaims,
}

#[derive(Deserialize)]
struct DisplayClaims {
    xui: Vec<Xui>,
}

#[derive(Deserialize)]
struct Xui {
    uhs: String,
    #[serde(default)]
    xid: Option<String>,
}

#[derive(Deserialize)]
struct XstsErrorReply {
    #[serde(rename = "XErr")]
    xerr: u64,
}

#[derive(Deserialize)]
struct McLoginReply {
    access_token: String,
    expires_in: u64,
}

#[derive(Deserialize)]
struct EntitlementsReply {
    #[serde(default)]
    items: Vec<Entitlement>,
}

#[derive(Deserialize)]
struct Entitlement {
    name: String,
}

#[derive(Deserialize)]
struct ProfileReply {
    id: String,
    name: String,
}

impl Authenticator {
    pub fn new(config: AuthConfig, secrets: Arc<dyn SecretStore>) -> Self {
        let http = reqwest::Client::builder()
            .user_agent(concat!("JelloLauncher/", env!("CARGO_PKG_VERSION")))
            .connect_timeout(Duration::from_secs(10))
            .timeout(Duration::from_secs(30))
            .build()
            .unwrap_or_else(|_| reqwest::Client::new());
        Authenticator { http, config, secrets }
    }

    pub fn config(&self) -> &AuthConfig {
        &self.config
    }

    /// Step 1: ask Microsoft for a code. Show `user_code` and `verification_uri` to the user,
    /// then call [`poll_device_code`](Self::poll_device_code).
    pub async fn start_device_code(&self) -> Result<DeviceCode> {
        if self.config.client_id_is_placeholder() {
            return Err(AuthError::ClientIdNotConfigured);
        }
        let (status, body) = self
            .send(self.http.post(&self.config.endpoints.device_code).form(&[
                ("client_id", self.config.client_id.as_str()),
                ("scope", MSA_SCOPE),
            ]))
            .await?;
        if status != 200 {
            return Err(oauth_failure("Microsoft sign-in", status, &body));
        }
        let reply: DeviceCodeReply = parse("Microsoft sign-in", &body)?;
        Ok(DeviceCode {
            user_code: reply.user_code,
            verification_uri: reply.verification_uri,
            expires_in: reply.expires_in,
            interval: reply.interval,
            device_code: reply.device_code,
            deadline: Instant::now() + Duration::from_secs(reply.expires_in),
        })
    }

    /// Step 2: wait for the user to finish on the Microsoft page, then run the whole chain.
    /// Polls at the server's pace. Drop the future to cancel.
    ///
    /// On success the refresh token is saved in the secret store under the account id
    /// (see [`Account::from_session`]); add that account to the
    /// [`AccountStore`](crate::AccountStore) to list it.
    pub async fn poll_device_code(&self, code: &DeviceCode) -> Result<Session> {
        let mut interval = Duration::from_secs(code.interval);
        loop {
            if Instant::now() >= code.deadline {
                return Err(AuthError::CodeExpired);
            }
            tokio::time::sleep(interval).await;

            let (status, body) = self
                .send(self.http.post(&self.config.endpoints.token).form(&[
                    ("grant_type", DEVICE_GRANT),
                    ("client_id", self.config.client_id.as_str()),
                    ("device_code", code.device_code.as_str()),
                ]))
                .await?;

            if status == 200 {
                let tokens: TokenReply = parse("Microsoft sign-in", &body)?;
                let refresh_token = tokens
                    .refresh_token
                    .ok_or(AuthError::Protocol("Microsoft sign-in (no refresh token)"))?;
                let session = self.minecraft_session(&tokens.access_token).await?;
                self.secrets.set(&session.uuid, &refresh_token)?;
                return Ok(session);
            }

            match oauth_error_name(&body).as_deref() {
                Some("authorization_pending") => {}
                Some("slow_down") => interval += SLOW_DOWN_STEP,
                Some("authorization_declined") | Some("access_denied") => {
                    return Err(AuthError::Declined);
                }
                Some("expired_token") | Some("code_expired") => return Err(AuthError::CodeExpired),
                _ => return Err(oauth_failure("Microsoft sign-in", status, &body)),
            }
        }
    }

    /// Silent sign-in for a returning user: trade the saved refresh token for a new session.
    /// Fails with [`AuthError::SignInRequired`] if there is no saved token or Microsoft
    /// no longer accepts it.
    pub async fn refresh(&self, account: &Account) -> Result<Session> {
        if self.config.client_id_is_placeholder() {
            return Err(AuthError::ClientIdNotConfigured);
        }
        let saved = self.secrets.get(&account.id)?.ok_or(AuthError::SignInRequired)?;
        let (status, body) = self
            .send(self.http.post(&self.config.endpoints.token).form(&[
                ("grant_type", "refresh_token"),
                ("client_id", self.config.client_id.as_str()),
                ("refresh_token", saved.as_str()),
                ("scope", MSA_SCOPE),
            ]))
            .await?;
        if status != 200 {
            return Err(match oauth_error_name(&body).as_deref() {
                Some("invalid_grant") | Some("interaction_required") | Some("consent_required") => {
                    AuthError::SignInRequired
                }
                _ => oauth_failure("Microsoft sign-in", status, &body),
            });
        }
        let tokens: TokenReply = parse("Microsoft sign-in", &body)?;
        // Microsoft rotates refresh tokens: keep the new one before doing anything else.
        if let Some(new) = &tokens.refresh_token {
            self.secrets.set(&account.id, new)?;
        }
        self.minecraft_session(&tokens.access_token).await
    }

    /// Xbox Live -> XSTS -> Minecraft services -> entitlements -> profile.
    async fn minecraft_session(&self, msa_access_token: &str) -> Result<Session> {
        let ep = &self.config.endpoints;

        // Xbox Live user token.
        let (status, body) = self
            .send(self.http.post(&ep.xbox_user).header("Accept", "application/json").json(&json!({
                "Properties": {
                    "AuthMethod": "RPS",
                    "SiteName": "user.auth.xboxlive.com",
                    "RpsTicket": format!("d={msa_access_token}"),
                },
                "RelyingParty": "http://auth.xboxlive.com",
                "TokenType": "JWT",
            })))
            .await?;
        if status != 200 {
            return Err(AuthError::Service { stage: "Xbox Live", status });
        }
        let xbl: XboxReply = parse("Xbox Live", &body)?;

        // XSTS token for the Minecraft services relying party.
        let (status, body) = self
            .send(self.http.post(&ep.xsts).header("Accept", "application/json").json(&json!({
                "Properties": { "SandboxId": "RETAIL", "UserTokens": [xbl.token] },
                "RelyingParty": XSTS_RELYING_PARTY,
                "TokenType": "JWT",
            })))
            .await?;
        if status != 200 {
            return Err(match serde_json::from_slice::<XstsErrorReply>(&body) {
                Ok(e) => xsts_error(e.xerr),
                Err(_) => AuthError::Service { stage: "Xbox XSTS", status },
            });
        }
        let xsts: XboxReply = parse("Xbox XSTS", &body)?;
        let xui = xsts.display_claims.xui.into_iter().next().ok_or(AuthError::Protocol("Xbox XSTS"))?;

        // Minecraft services login.
        let (status, body) = self
            .send(self.http.post(&ep.minecraft_login).json(&json!({
                "identityToken": format!("XBL3.0 x={};{}", xui.uhs, xsts.token),
            })))
            .await?;
        match status {
            200 => {}
            403 => return Err(AuthError::AppNotApproved),
            _ => return Err(AuthError::Service { stage: "Minecraft login", status }),
        }
        let login: McLoginReply = parse("Minecraft login", &body)?;
        let mc_token = login.access_token;

        // Entitlements.
        let (status, body) = self
            .send(self.http.get(&ep.minecraft_entitlements).bearer_auth(&mc_token))
            .await?;
        if status != 200 {
            return Err(AuthError::Service { stage: "Minecraft entitlements", status });
        }
        let entitlements: EntitlementsReply = parse("Minecraft entitlements", &body)?;
        if !owns_java_edition(&entitlements) {
            return Err(AuthError::DoesNotOwnMinecraft);
        }

        // Profile.
        let (status, body) = self
            .send(self.http.get(&ep.minecraft_profile).bearer_auth(&mc_token))
            .await?;
        match status {
            200 => {}
            404 => return Err(AuthError::NoMinecraftProfile),
            _ => return Err(AuthError::Service { stage: "Minecraft profile", status }),
        }
        let profile: ProfileReply = parse("Minecraft profile", &body)?;

        let xuid = xui.xid.or_else(|| xuid_from_jwt(&mc_token));
        Ok(Session {
            name: profile.name,
            uuid: profile.id,
            xuid,
            access_token: mc_token,
            expires_at: SystemTime::now() + Duration::from_secs(login.expires_in),
        })
    }

    async fn send(&self, request: reqwest::RequestBuilder) -> Result<(u16, Vec<u8>)> {
        let response = request.send().await.map_err(AuthError::from_reqwest)?;
        let status = response.status().as_u16();
        let body = response.bytes().await.map_err(AuthError::from_reqwest)?;
        Ok((status, body.to_vec()))
    }
}

fn parse<'a, T: Deserialize<'a>>(stage: &'static str, body: &'a [u8]) -> Result<T> {
    serde_json::from_slice(body).map_err(|_| AuthError::Protocol(stage))
}

fn oauth_error_name(body: &[u8]) -> Option<String> {
    serde_json::from_slice::<OAuthErrorReply>(body).ok().map(|e| e.error)
}

fn oauth_failure(stage: &'static str, status: u16, body: &[u8]) -> AuthError {
    match oauth_error_name(body) {
        Some(name) => AuthError::OAuth(name),
        None => AuthError::Service { stage, status },
    }
}

fn xsts_error(xerr: u64) -> AuthError {
    match xerr {
        2148916233 => AuthError::NoXboxProfile,
        2148916235 => AuthError::XboxUnavailableInRegion,
        2148916236 | 2148916237 => AuthError::AdultVerificationRequired,
        2148916238 => AuthError::ChildAccountNeedsConsent,
        other => AuthError::Xsts(other),
    }
}

fn owns_java_edition(e: &EntitlementsReply) -> bool {
    e.items.iter().any(|i| {
        i.name == "game_minecraft"
            || i.name.starts_with("product_minecraft")
            || i.name.starts_with("product_game_pass")
    })
}

/// The Minecraft access token is a JWT whose payload carries the Xbox user ID as `xuid`.
fn xuid_from_jwt(token: &str) -> Option<String> {
    let payload = token.split('.').nth(1)?;
    let bytes = b64::decode_url(payload)?;
    let value: serde_json::Value = serde_json::from_slice(&bytes).ok()?;
    match value.get("xuid")? {
        serde_json::Value::String(s) if !s.is_empty() => Some(s.clone()),
        serde_json::Value::Number(n) => Some(n.to_string()),
        _ => None,
    }
}
