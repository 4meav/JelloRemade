use std::net::IpAddr;
use std::sync::Arc;

use sqlx::PgPool;

use crate::auth::{Challenges, Jwt, Mojang};
use crate::config::Config;
use crate::features::Flags;
use crate::hub::Hub;
use crate::ratelimit::Limiter;
use crate::storage::{LocalStorage, Storage};
use crate::util;

pub struct AppState {
    pub db: PgPool,
    pub config: Config,
    pub limiter: Limiter,
    pub flags: Flags,
    /// Who is connected. In memory: one instance of the service only.
    pub hub: Hub,
    pub storage: Arc<dyn Storage>,
    /// Set when blobs are files served by this process.
    pub local: Option<Arc<LocalStorage>>,
    pub challenges: Challenges,
    pub mojang: Mojang,
    pub jwt: Jwt,
    /// Addresses are hashed with this before they are used as rate-limit keys.
    pub ip_salt: [u8; 32],
}

pub type Shared = Arc<AppState>;

impl AppState {
    pub fn ip_key(&self, ip: IpAddr) -> String {
        util::hex(&util::hmac_sha256(&self.ip_salt, ip.to_string().as_bytes())[..12])
    }
}
