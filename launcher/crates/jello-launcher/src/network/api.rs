//! The REST half of the Jello Network client: the sign-in handshake and authenticated calls.
//!
//! Sign-in: the server hands out a nonce, this PC calls Mojang's `join` with the Minecraft token it
//! already has and `SHA-1("jello-network:" + nonce)` as the server id, and the server checks Mojang's
//! answer. **No Microsoft or Minecraft token is ever sent to Jello Network.** The server's refresh token
//! lives in the OS keyring, one per server and account.
use super::config::{dashed, undashed};
use super::types::{Challenge, DeviceInfo, Session, SessionReply, SignedUrl, WirePrivacy};
use jello_auth::{Account, AuthConfig, AuthError, Authenticator, SecretStore};
use reqwest::{Method, Url};
use serde::Deserialize;
use serde::de::DeserializeOwned;
use serde_json::{Value, json};
use sha1::{Digest, Sha1};
use std::sync::Arc;
use std::time::{Duration, Instant};

const MOJANG_JOIN: &str = "https://sessionserver.mojang.com/session/minecraft/join";
const BLOB_TIMEOUT: Duration = Duration::from_secs(120);
/// No blob, export or otherwise, is read past this.
const MAX_DOWNLOAD: u64 = 64 * 1024 * 1024;

#[derive(Clone, Debug)]
pub enum ApiError {
    /// The server could not be reached.
    Offline,
    /// The server answered with an error.
    Server { status: u16, code: String, message: String },
    /// The server signed this PC out (device removed, account deleted, session expired).
    Revoked,
    /// Signing in needs the player: a message for them.
    SignIn(String),
}

impl ApiError {
    pub fn message(&self) -> String {
        match self {
            ApiError::Offline => "Jello Network is offline. Play works as usual.".into(),
            ApiError::Server { message, .. } if !message.is_empty() => message.clone(),
            ApiError::Server { status, .. } => format!("Jello Network answered with error {status}."),
            ApiError::Revoked => "Jello Network signed this PC out. Press Join to sign in again.".into(),
            ApiError::SignIn(m) => m.clone(),
        }
    }

    pub fn code(&self) -> &str {
        match self {
            ApiError::Server { code, .. } => code,
            _ => "",
        }
    }

    fn keyring(e: AuthError) -> ApiError {
        ApiError::SignIn(e.user_message())
    }
}

/// `https` anywhere, plain `http` only on this PC (a local development server).
pub fn is_safe_url(url: &str) -> bool {
    let Ok(u) = Url::parse(url) else { return false };
    if !u.username().is_empty() || u.password().is_some() {
        return false;
    }
    match u.scheme() {
        "https" => u.host_str().is_some(),
        "http" => matches!(u.host_str(), Some("localhost" | "127.0.0.1" | "[::1]")),
        _ => false,
    }
}

/// `SHA-1("jello-network:" + nonce)` in lowercase hex. Computed here, never taken from the server, so
/// the handshake cannot be replayed against a real Minecraft server.
pub fn server_id(nonce: &str) -> String {
    Sha1::digest(format!("jello-network:{nonce}").as_bytes()).iter().map(|b| format!("{b:02x}")).collect()
}

#[derive(Default, Deserialize)]
#[serde(default)]
struct ErrorBody {
    error: ErrorDetail,
}

#[derive(Default, Deserialize)]
#[serde(default)]
struct ErrorDetail {
    code: String,
    message: String,
}

#[derive(Default, Deserialize)]
#[serde(default)]
struct Verified {
    session: Session,
    created: bool,
}

async fn server_error(r: reqwest::Response) -> ApiError {
    let status = r.status().as_u16();
    let body: ErrorBody = r.json().await.unwrap_or_default();
    ApiError::Server { status, code: body.error.code, message: body.error.message }
}

pub struct Api {
    origin: String,
    http: reqwest::Client,
    secrets: Arc<dyn SecretStore>,
    account: Account,
    device: DeviceInfo,
    /// The access token and when to stop using it.
    access: tokio::sync::Mutex<Option<(String, Instant)>>,
}

impl Api {
    pub fn new(origin: String, secrets: Arc<dyn SecretStore>, account: Account, device: DeviceInfo) -> Result<Api, ApiError> {
        if !is_safe_url(&origin) {
            return Err(ApiError::SignIn("The Jello Network address must start with https://.".into()));
        }
        let http = reqwest::Client::builder()
            .user_agent(concat!("JelloLauncher/", env!("CARGO_PKG_VERSION")))
            .connect_timeout(Duration::from_secs(5))
            .timeout(Duration::from_secs(15))
            .redirect(reqwest::redirect::Policy::none())
            .build()
            .map_err(|_| ApiError::Offline)?;
        Ok(Api { origin, http, secrets, account, device, access: Default::default() })
    }

    pub fn origin(&self) -> &str {
        &self.origin
    }

    /// One keyring entry per server and account, so another server never sees this one's token.
    fn key(&self) -> String {
        format!("network:{}:{}", self.origin, undashed(&self.account.uuid))
    }

    /// Drop the stored session (leaving, or after a sign-out).
    pub async fn forget(&self) {
        *self.access.lock().await = None;
        let _ = self.secrets.delete(&self.key());
    }

    async fn post_open<T: DeserializeOwned>(&self, path: &str, body: &Value) -> Result<T, ApiError> {
        let r = self.http.post(format!("{}/v1{path}", self.origin)).json(body).send().await.map_err(|_| ApiError::Offline)?;
        if !r.status().is_success() {
            return Err(server_error(r).await);
        }
        r.json().await.map_err(|_| ApiError::Offline)
    }

    /// Prove to Jello Network who this is, through Mojang.
    async fn handshake(&self, privacy: Option<WirePrivacy>) -> Result<Verified, ApiError> {
        let auth = Authenticator::new(AuthConfig::from_env(), self.secrets.clone());
        let minecraft = auth.refresh(&self.account).await.map_err(|e| match e {
            AuthError::SignInRequired => ApiError::SignIn("Sign in with Microsoft again to use Jello Network.".into()),
            AuthError::ClientIdNotConfigured => ApiError::SignIn("Microsoft sign-in is not set up in this build yet, so Jello Network cannot check your account.".into()),
            e => ApiError::SignIn(e.user_message()),
        })?;
        let uuid = dashed(&minecraft.uuid);
        let challenge: Challenge = self.post_open("/auth/challenge", &json!({ "uuid": uuid })).await?;
        let joined = self
            .http
            .post(MOJANG_JOIN)
            .json(&json!({
                "accessToken": minecraft.access_token,
                "selectedProfile": undashed(&minecraft.uuid),
                "serverId": server_id(&challenge.nonce),
            }))
            .send()
            .await
            .map_err(|_| ApiError::SignIn("Mojang's session server did not answer. Try again in a minute.".into()))?;
        if !joined.status().is_success() {
            return Err(ApiError::SignIn("Mojang did not confirm your account. Sign in again and retry.".into()));
        }
        let mut body = json!({ "uuid": uuid, "name": minecraft.name, "nonce": challenge.nonce, "device": self.device });
        if let Some(p) = privacy {
            body["privacy"] = json!(p);
        }
        self.post_open("/auth/verify", &body).await
    }

    /// Keep a new session: the refresh token rotates, so it is stored before the access token is used.
    fn keep(&self, slot: &mut Option<(String, Instant)>, s: Session) -> Result<String, ApiError> {
        self.secrets.set(&self.key(), &s.refresh_token).map_err(ApiError::keyring)?;
        let life = Duration::from_secs(s.expires_in.saturating_sub(30).max(30));
        *slot = Some((s.access_token.clone(), Instant::now() + life));
        Ok(s.access_token)
    }

    /// The player pressed Join: handshake and create the account with their choices.
    pub async fn join(&self, privacy: WirePrivacy) -> Result<(), ApiError> {
        let mut slot = self.access.lock().await;
        let v = self.handshake(Some(privacy)).await?;
        self.keep(&mut slot, v.session)?;
        Ok(())
    }

    /// A usable access token, refreshing or signing in again as needed.
    pub async fn token(&self) -> Result<String, ApiError> {
        let mut slot = self.access.lock().await;
        if let Some((t, until)) = &*slot
            && Instant::now() < *until
        {
            return Ok(t.clone());
        }
        match self.secrets.get(&self.key()).map_err(ApiError::keyring)? {
            Some(refresh) => match self.post_open::<SessionReply>("/auth/refresh", &json!({ "refresh_token": refresh })).await {
                Ok(r) => self.keep(&mut slot, r.session),
                Err(ApiError::Server { status: 401 | 403, .. }) => {
                    let _ = self.secrets.delete(&self.key());
                    Err(ApiError::Revoked)
                }
                Err(e) => Err(e),
            },
            // Joined (for instance from the game) but no launcher session yet.
            None => {
                let v = self.handshake(None).await?;
                if v.created {
                    // The account had been deleted elsewhere; signing in must not bring it back.
                    let _ = self
                        .http
                        .delete(format!("{}/v1/me", self.origin))
                        .bearer_auth(&v.session.access_token)
                        .send()
                        .await;
                    return Err(ApiError::Revoked);
                }
                self.keep(&mut slot, v.session)
            }
        }
    }

    /// Sign this PC out on the server (leaving while keeping the data). Best effort.
    pub async fn logout(&self) {
        let _ = self.call(Method::POST, "/auth/logout", None, None).await;
        self.forget().await;
    }

    async fn call(&self, method: Method, path: &str, body: Option<&Value>, if_match: Option<u64>) -> Result<reqwest::Response, ApiError> {
        let mut retried = false;
        loop {
            let token = self.token().await?;
            let mut req = self.http.request(method.clone(), format!("{}/v1{path}", self.origin)).bearer_auth(token);
            if let Some(b) = body {
                req = req.json(b);
            }
            if let Some(v) = if_match {
                req = req.header("If-Match", format!("\"{v}\""));
            }
            let r = req.send().await.map_err(|_| ApiError::Offline)?;
            if r.status().is_success() {
                return Ok(r);
            }
            let unauthorized = r.status().as_u16() == 401;
            let e = server_error(r).await;
            if unauthorized && !retried {
                retried = true;
                *self.access.lock().await = None;
                continue;
            }
            return Err(e);
        }
    }

    pub async fn get<T: DeserializeOwned>(&self, path: &str) -> Result<T, ApiError> {
        self.call(Method::GET, path, None, None).await?.json().await.map_err(|_| ApiError::Offline)
    }

    pub async fn post<T: DeserializeOwned>(&self, path: &str, body: Value) -> Result<T, ApiError> {
        self.call(Method::POST, path, Some(&body), None).await?.json().await.map_err(|_| ApiError::Offline)
    }

    /// A call whose answer does not matter.
    pub async fn send(&self, method: Method, path: &str, body: Option<Value>) -> Result<(), ApiError> {
        self.call(method, path, body.as_ref(), None).await?;
        Ok(())
    }

    pub async fn put_versioned<T: DeserializeOwned>(&self, path: &str, body: Value, if_match: u64) -> Result<T, ApiError> {
        self.call(Method::PUT, path, Some(&body), Some(if_match)).await?.json().await.map_err(|_| ApiError::Offline)
    }

    /// `GET /me/export`: the whole account as a zip.
    pub async fn export(&self) -> Result<Vec<u8>, ApiError> {
        let r = self.call(Method::GET, "/me/export", None, None).await?;
        read_limited(r).await
    }

    /// Upload to a signed URL (no `Authorization` header: the URL carries its own).
    pub async fn upload(&self, to: &SignedUrl, data: Vec<u8>) -> Result<(), ApiError> {
        if !is_safe_url(&to.url) {
            return Err(ApiError::Offline);
        }
        let r = self.http.put(&to.url).timeout(BLOB_TIMEOUT).body(data).send().await.map_err(|_| ApiError::Offline)?;
        if !r.status().is_success() {
            return Err(ApiError::Server { status: r.status().as_u16(), code: "upload".into(), message: "The upload did not go through.".into() });
        }
        Ok(())
    }

    pub async fn download(&self, from: &SignedUrl) -> Result<Vec<u8>, ApiError> {
        if !is_safe_url(&from.url) {
            return Err(ApiError::Offline);
        }
        let r = self.http.get(&from.url).timeout(BLOB_TIMEOUT).send().await.map_err(|_| ApiError::Offline)?;
        if !r.status().is_success() {
            return Err(ApiError::Server { status: r.status().as_u16(), code: "download".into(), message: "The download did not go through.".into() });
        }
        read_limited(r).await
    }
}

async fn read_limited(mut r: reqwest::Response) -> Result<Vec<u8>, ApiError> {
    let mut out = Vec::new();
    while let Some(chunk) = r.chunk().await.map_err(|_| ApiError::Offline)? {
        if (out.len() + chunk.len()) as u64 > MAX_DOWNLOAD {
            return Err(ApiError::Server { status: 413, code: "too_large".into(), message: "The download is larger than expected.".into() });
        }
        out.extend_from_slice(&chunk);
    }
    Ok(out)
}
