//! A local stand-in for every service in the chain, used by the tests and by
//! `examples/mock_signin.rs`. It checks what the client sends (so a wrong body
//! or a token passed to the wrong stage is caught) and can be scripted to fail
//! at any stage. All tokens in here are fake.
#![allow(dead_code)]

use std::sync::{Arc, Mutex};

use jello_auth::{AuthConfig, Authenticator, Endpoints, MemorySecretStore};
use serde_json::{Value, json};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpListener;

pub const CLIENT_ID: &str = "mock-client-id";
pub const MSA_ACCESS: &str = "mock-msa-access";
pub const DEVICE_CODE: &str = "mock-device-code";
pub const XBL_TOKEN: &str = "mock-xbl-token";
pub const XSTS_TOKEN: &str = "mock-xsts-token";
pub const UHS: &str = "mock-uhs";
pub const MC_UUID: &str = "069a79f444e94726a5befca90e38aaf5";
pub const MC_NAME: &str = "MockPlayer";
pub const XUID: &str = "2535400000000001";

/// What the mock should do. `Script::default()` is a clean success.
#[derive(Clone)]
pub struct Script {
    /// Token polls answered `authorization_pending` before the user "finishes".
    pub pending_polls: u32,
    /// Answer the first poll with `slow_down`.
    pub slow_down_first: bool,
    /// Error code at the token endpoint once pending is over (e.g. `expired_token`).
    pub token_error: Option<&'static str>,
    pub device_expires_in: u64,
    pub device_interval: u64,
    /// HTTP status for the Xbox Live user token (non-200 fails the stage).
    pub xbl_status: u16,
    /// XSTS `XErr` code to fail with (HTTP 401).
    pub xsts_xerr: Option<u64>,
    /// HTTP status for `login_with_xbox`.
    pub login_status: u16,
    pub owns_minecraft: bool,
    pub has_profile: bool,
    /// Error code for refresh-token requests.
    pub refresh_error: Option<&'static str>,
}

impl Default for Script {
    fn default() -> Self {
        Script {
            pending_polls: 1,
            slow_down_first: false,
            token_error: None,
            device_expires_in: 900,
            device_interval: 0,
            xbl_status: 200,
            xsts_xerr: None,
            login_status: 200,
            owns_minecraft: true,
            has_profile: true,
            refresh_error: None,
        }
    }
}

#[derive(Default)]
struct State {
    script: Option<Script>,
    token_polls: u32,
    refresh_generation: u32,
    /// "METHOD /path" for every request, in order.
    log: Vec<String>,
    /// Things the client sent that the real services would reject.
    problems: Vec<String>,
}

pub struct MockServer {
    pub base: String,
    state: Arc<Mutex<State>>,
}

impl MockServer {
    pub async fn start(script: Script) -> MockServer {
        let listener = TcpListener::bind("127.0.0.1:0").await.expect("bind mock");
        let base = format!("http://{}", listener.local_addr().unwrap());
        let state = Arc::new(Mutex::new(State { script: Some(script), ..State::default() }));
        let shared = state.clone();
        tokio::spawn(async move {
            loop {
                let Ok((mut stream, _)) = listener.accept().await else { return };
                let state = shared.clone();
                tokio::spawn(async move {
                    let Some(req) = read_request(&mut stream).await else { return };
                    let (status, body) = route(&state, &req);
                    let text = body.to_string();
                    let head = format!(
                        "HTTP/1.1 {status} X\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                        text.len()
                    );
                    let _ = stream.write_all(head.as_bytes()).await;
                    let _ = stream.write_all(text.as_bytes()).await;
                    let _ = stream.shutdown().await;
                });
            }
        });
        MockServer { base, state }
    }

    pub fn endpoints(&self) -> Endpoints {
        Endpoints::under(&self.base)
    }

    pub fn config(&self) -> AuthConfig {
        AuthConfig::from_env().with_client_id(CLIENT_ID).with_endpoints(self.endpoints())
    }

    pub fn log(&self) -> Vec<String> {
        self.state.lock().unwrap().log.clone()
    }

    pub fn problems(&self) -> Vec<String> {
        self.state.lock().unwrap().problems.clone()
    }
}

/// An `Authenticator` wired to a mock and an in-memory secret store.
pub async fn setup(script: Script) -> (MockServer, Authenticator, Arc<MemorySecretStore>) {
    let server = MockServer::start(script).await;
    let secrets = Arc::new(MemorySecretStore::new());
    let auth = Authenticator::new(server.config(), secrets.clone());
    (server, auth, secrets)
}

/// A config whose endpoints point at a port nothing listens on.
pub async fn dead_config() -> AuthConfig {
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let base = format!("http://{}", listener.local_addr().unwrap());
    drop(listener);
    AuthConfig::from_env().with_client_id(CLIENT_ID).with_endpoints(Endpoints::under(&base))
}

// ---------------------------------------------------------------- routing

struct Request {
    method: String,
    path: String,
    headers: Vec<(String, String)>,
    body: Vec<u8>,
}

impl Request {
    fn header(&self, name: &str) -> Option<&str> {
        self.headers.iter().find(|(k, _)| k == name).map(|(_, v)| v.as_str())
    }
    fn json(&self) -> Value {
        serde_json::from_slice(&self.body).unwrap_or(Value::Null)
    }
    fn form(&self, key: &str) -> Option<String> {
        let text = String::from_utf8_lossy(&self.body);
        text.split('&').find_map(|pair| {
            let (k, v) = pair.split_once('=')?;
            (k == key).then(|| percent_decode(v))
        })
    }
}

fn percent_decode(s: &str) -> String {
    let b = s.as_bytes();
    let mut out = Vec::new();
    let mut i = 0;
    while i < b.len() {
        match b[i] {
            b'+' => out.push(b' '),
            b'%' if i + 2 < b.len() => {
                let hex = std::str::from_utf8(&b[i + 1..i + 3]).unwrap_or("00");
                out.push(u8::from_str_radix(hex, 16).unwrap_or(b'?'));
                i += 2;
            }
            c => out.push(c),
        }
        i += 1;
    }
    String::from_utf8_lossy(&out).into_owned()
}

async fn read_request(stream: &mut tokio::net::TcpStream) -> Option<Request> {
    let mut buf = Vec::new();
    let mut chunk = [0u8; 4096];
    let header_end = loop {
        let n = stream.read(&mut chunk).await.ok()?;
        if n == 0 {
            return None;
        }
        buf.extend_from_slice(&chunk[..n]);
        if let Some(pos) = buf.windows(4).position(|w| w == b"\r\n\r\n") {
            break pos + 4;
        }
    };
    let head = String::from_utf8_lossy(&buf[..header_end]).into_owned();
    let mut lines = head.split("\r\n");
    let mut first = lines.next()?.split(' ');
    let method = first.next()?.to_owned();
    let path = first.next()?.to_owned();
    let headers: Vec<(String, String)> = lines
        .filter_map(|l| l.split_once(':'))
        .map(|(k, v)| (k.trim().to_ascii_lowercase(), v.trim().to_owned()))
        .collect();
    let len: usize = headers
        .iter()
        .find(|(k, _)| k == "content-length")
        .and_then(|(_, v)| v.parse().ok())
        .unwrap_or(0);
    let mut body = buf[header_end..].to_vec();
    while body.len() < len {
        let n = stream.read(&mut chunk).await.ok()?;
        if n == 0 {
            break;
        }
        body.extend_from_slice(&chunk[..n]);
    }
    Some(Request { method, path, headers, body })
}

fn mc_token() -> String {
    let payload = json!({ "xuid": XUID, "auth": "XBOX", "platform": "PC_LAUNCHER" }).to_string();
    format!("eyJhbGciOiJIUzI1NiJ9.{}.mock-signature", b64url(payload.as_bytes()))
}

fn b64url(data: &[u8]) -> String {
    const T: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    let mut out = String::new();
    for c in data.chunks(3) {
        let n = (u32::from(c[0]) << 16)
            | (u32::from(*c.get(1).unwrap_or(&0)) << 8)
            | u32::from(*c.get(2).unwrap_or(&0));
        for i in 0..=c.len() {
            out.push(T[((n >> (18 - 6 * i)) & 63) as usize] as char);
        }
    }
    out
}

fn route(state: &Mutex<State>, req: &Request) -> (u16, Value) {
    let mut st = state.lock().unwrap();
    st.log.push(format!("{} {}", req.method, req.path));
    let script = st.script.clone().expect("script");
    let mut problems: Vec<String> = Vec::new();
    let mut expect = |ok: bool, what: &str| {
        if !ok {
            problems.push(format!("{} {}: {what}", req.method, req.path));
        }
    };
    let is_json = req.header("content-type").is_some_and(|c| c.starts_with("application/json"));

    let reply = match (req.method.as_str(), req.path.as_str()) {
        ("POST", "/msa/devicecode") => {
            expect(req.form("client_id").as_deref() == Some(CLIENT_ID), "client_id");
            expect(req.form("scope").is_some_and(|s| s.contains("XboxLive.signin") && s.contains("offline_access")), "scope");
            (200, json!({
                "device_code": DEVICE_CODE,
                "user_code": "MOCK-4F7K",
                "verification_uri": "https://www.microsoft.com/link",
                "expires_in": script.device_expires_in,
                "interval": script.device_interval,
                "message": "mock"
            }))
        }
        ("POST", "/msa/token") => {
            expect(req.form("client_id").as_deref() == Some(CLIENT_ID), "client_id");
            match req.form("grant_type").as_deref() {
                Some("urn:ietf:params:oauth:grant-type:device_code") => {
                    expect(req.form("device_code").as_deref() == Some(DEVICE_CODE), "device_code");
                    st.token_polls += 1;
                    let n = st.token_polls;
                    let slow = script.slow_down_first;
                    if slow && n == 1 {
                        (400, json!({"error": "slow_down"}))
                    } else if n <= script.pending_polls + u32::from(slow) {
                        (400, json!({"error": "authorization_pending"}))
                    } else if let Some(e) = script.token_error {
                        (400, json!({"error": e}))
                    } else {
                        st.refresh_generation = 1;
                        (200, json!({
                            "token_type": "Bearer",
                            "scope": "XboxLive.signin",
                            "expires_in": 3600,
                            "access_token": MSA_ACCESS,
                            "refresh_token": "mock-refresh-1"
                        }))
                    }
                }
                Some("refresh_token") => {
                    expect(req.form("scope").is_some_and(|s| s.contains("XboxLive.signin")), "scope");
                    let current = format!("mock-refresh-{}", st.refresh_generation);
                    if let Some(e) = script.refresh_error {
                        (400, json!({"error": e}))
                    } else if req.form("refresh_token").as_deref() != Some(current.as_str()) {
                        (400, json!({"error": "invalid_grant"}))
                    } else {
                        st.refresh_generation += 1;
                        (200, json!({
                            "expires_in": 3600,
                            "access_token": MSA_ACCESS,
                            "refresh_token": format!("mock-refresh-{}", st.refresh_generation)
                        }))
                    }
                }
                _ => (400, json!({"error": "unsupported_grant_type"})),
            }
        }
        ("POST", "/xbl/user/authenticate") => {
            let b = req.json();
            expect(is_json, "content-type json");
            expect(b["Properties"]["RpsTicket"] == format!("d={MSA_ACCESS}"), "RpsTicket d=<msa token>");
            expect(b["Properties"]["AuthMethod"] == "RPS", "AuthMethod");
            expect(b["RelyingParty"] == "http://auth.xboxlive.com", "RelyingParty");
            if script.xbl_status != 200 {
                (script.xbl_status, json!({}))
            } else {
                (200, json!({"Token": XBL_TOKEN, "DisplayClaims": {"xui": [{"uhs": UHS}]}}))
            }
        }
        ("POST", "/xsts/xsts/authorize") => {
            let b = req.json();
            expect(is_json, "content-type json");
            expect(b["Properties"]["UserTokens"][0] == XBL_TOKEN, "UserTokens[0] is the Xbox Live token");
            expect(b["Properties"]["SandboxId"] == "RETAIL", "SandboxId");
            expect(b["RelyingParty"] == "rp://api.minecraftservices.com/", "RelyingParty");
            match script.xsts_xerr {
                Some(x) => (401, json!({"Identity": "0", "XErr": x, "Message": "", "Redirect": "https://start.ui.xboxlive.com/"})),
                None => (200, json!({"Token": XSTS_TOKEN, "DisplayClaims": {"xui": [{"uhs": UHS}]}})),
            }
        }
        ("POST", "/mc/authentication/login_with_xbox") => {
            let b = req.json();
            expect(is_json, "content-type json");
            expect(b["identityToken"] == format!("XBL3.0 x={UHS};{XSTS_TOKEN}"), "identityToken");
            if script.login_status == 403 {
                (403, json!({"path": "/authentication/login_with_xbox", "errorType": "FORBIDDEN", "error": "FORBIDDEN", "errorMessage": "Invalid app registration"}))
            } else if script.login_status != 200 {
                (script.login_status, json!({}))
            } else {
                (200, json!({"username": "mock", "roles": [], "access_token": mc_token(), "token_type": "Bearer", "expires_in": 86400}))
            }
        }
        ("GET", "/mc/entitlements/mcstore") => {
            if req.header("authorization") != Some(format!("Bearer {}", mc_token()).as_str()) {
                expect(false, "bearer = Minecraft token");
                (401, json!({}))
            } else if script.owns_minecraft {
                (200, json!({"items": [{"name": "product_minecraft"}, {"name": "game_minecraft"}], "signature": "x", "keyId": "1"}))
            } else {
                (200, json!({"items": [], "signature": "x", "keyId": "1"}))
            }
        }
        ("GET", "/mc/minecraft/profile") => {
            if req.header("authorization") != Some(format!("Bearer {}", mc_token()).as_str()) {
                expect(false, "bearer = Minecraft token");
                (401, json!({}))
            } else if script.has_profile {
                (200, json!({"id": MC_UUID, "name": MC_NAME, "skins": [], "capes": []}))
            } else {
                (404, json!({"path": "/minecraft/profile", "errorType": "NOT_FOUND", "error": "NOT_FOUND"}))
            }
        }
        _ => {
            expect(false, "unknown route");
            (404, json!({}))
        }
    };
    st.problems.extend(problems);
    reply
}
