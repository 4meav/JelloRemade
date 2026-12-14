//! Client ID, scope and service URLs.

use std::path::PathBuf;

/// Environment variable that overrides the Azure app (client) ID.
pub const CLIENT_ID_ENV: &str = "JELLO_MSA_CLIENT_ID";

/// Stand-in until Jello has its own Azure app that Microsoft has approved for the
/// Minecraft API. It is deliberately not a real ID: signing in with it is refused
/// with [`AuthError::ClientIdNotConfigured`](crate::AuthError::ClientIdNotConfigured).
/// Never put another launcher's client ID here.
pub const PLACEHOLDER_CLIENT_ID: &str = "00000000-0000-0000-0000-000000000000";

/// Scope asked of the Microsoft identity platform. `offline_access` gives the refresh token.
pub const MSA_SCOPE: &str = "XboxLive.signin offline_access";

/// Where every request goes. The defaults are the real services; tests point them at a mock.
#[derive(Debug, Clone)]
pub struct Endpoints {
    pub device_code: String,
    pub token: String,
    pub xbox_user: String,
    pub xsts: String,
    pub minecraft_login: String,
    pub minecraft_entitlements: String,
    pub minecraft_profile: String,
}

impl Default for Endpoints {
    fn default() -> Self {
        let msa = "https://login.microsoftonline.com/consumers/oauth2/v2.0";
        let mc = "https://api.minecraftservices.com";
        Endpoints {
            device_code: format!("{msa}/devicecode"),
            token: format!("{msa}/token"),
            xbox_user: "https://user.auth.xboxlive.com/user/authenticate".into(),
            xsts: "https://xsts.auth.xboxlive.com/xsts/authorize".into(),
            minecraft_login: format!("{mc}/authentication/login_with_xbox"),
            minecraft_entitlements: format!("{mc}/entitlements/mcstore"),
            minecraft_profile: format!("{mc}/minecraft/profile"),
        }
    }
}

impl Endpoints {
    /// Every endpoint under one base URL, e.g. `http://127.0.0.1:4000`. Used by the mock server.
    pub fn under(base: &str) -> Self {
        let base = base.trim_end_matches('/');
        Endpoints {
            device_code: format!("{base}/msa/devicecode"),
            token: format!("{base}/msa/token"),
            xbox_user: format!("{base}/xbl/user/authenticate"),
            xsts: format!("{base}/xsts/xsts/authorize"),
            minecraft_login: format!("{base}/mc/authentication/login_with_xbox"),
            minecraft_entitlements: format!("{base}/mc/entitlements/mcstore"),
            minecraft_profile: format!("{base}/mc/minecraft/profile"),
        }
    }
}

#[derive(Debug, Clone)]
pub struct AuthConfig {
    pub client_id: String,
    pub endpoints: Endpoints,
}

impl AuthConfig {
    /// Client ID from `JELLO_MSA_CLIENT_ID`, else [`PLACEHOLDER_CLIENT_ID`]; real endpoints.
    pub fn from_env() -> Self {
        let client_id = std::env::var(CLIENT_ID_ENV)
            .ok()
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| PLACEHOLDER_CLIENT_ID.to_owned());
        AuthConfig { client_id, endpoints: Endpoints::default() }
    }

    pub fn with_endpoints(mut self, endpoints: Endpoints) -> Self {
        self.endpoints = endpoints;
        self
    }

    pub fn with_client_id(mut self, client_id: impl Into<String>) -> Self {
        self.client_id = client_id.into();
        self
    }

    pub(crate) fn client_id_is_placeholder(&self) -> bool {
        self.client_id.is_empty() || self.client_id == PLACEHOLDER_CLIENT_ID
    }
}

impl Default for AuthConfig {
    fn default() -> Self {
        Self::from_env()
    }
}

/// The Jello data root: `JELLO_HOME`, else `<data dir>/Jello`.
pub fn jello_home() -> PathBuf {
    match std::env::var_os("JELLO_HOME") {
        Some(p) if !p.is_empty() => PathBuf::from(p),
        _ => dirs::data_dir().unwrap_or_else(|| PathBuf::from(".")).join("Jello"),
    }
}
