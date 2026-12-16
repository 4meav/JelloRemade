//! Everything comes from environment variables (see `network/README.md`).

use std::env;
use std::net::SocketAddr;
use std::path::PathBuf;

use crate::features::Feature;
use crate::util;

const MOJANG_SESSION_URL: &str = "https://sessionserver.mojang.com";

#[derive(Clone)]
pub enum StorageConfig {
    Local {
        dir: PathBuf,
    },
    S3 {
        endpoint: String,
        bucket: String,
        region: String,
        access_key: String,
        secret_key: String,
        path_style: bool,
    },
}

#[derive(Clone)]
pub struct Config {
    pub bind: SocketAddr,
    /// The origin clients reach the service at; local signed URLs start with it.
    pub public_url: String,
    pub database_url: String,
    pub jwt_secret: Vec<u8>,
    /// Admin pages are off without it.
    pub admin_token: Option<String>,
    pub storage: StorageConfig,
    pub mojang_url: String,
    /// Behind one reverse proxy: take the client address from `X-Forwarded-For`.
    pub trust_proxy: bool,
    pub disabled: Vec<Feature>,
}

fn var(name: &str) -> Option<String> {
    env::var(name).ok().map(|v| v.trim().to_string()).filter(|v| !v.is_empty())
}

fn need(name: &str) -> Result<String, String> {
    var(name).ok_or_else(|| format!("{name} is not set"))
}

fn flag(name: &str) -> bool {
    matches!(var(name).as_deref(), Some("1" | "true" | "yes"))
}

impl Config {
    pub fn from_env() -> Result<Config, String> {
        let bind: SocketAddr = var("JELLO_BIND")
            .unwrap_or_else(|| "127.0.0.1:8787".into())
            .parse()
            .map_err(|e| format!("JELLO_BIND: {e}"))?;
        let public_url = var("JELLO_PUBLIC_URL")
            .unwrap_or_else(|| format!("http://{bind}"))
            .trim_end_matches('/')
            .to_string();
        let database_url = var("JELLO_DATABASE_URL")
            .or_else(|| var("DATABASE_URL"))
            .ok_or("JELLO_DATABASE_URL is not set")?;

        let jwt_secret = match var("JELLO_JWT_SECRET") {
            Some(s) if s.len() >= 32 => s.into_bytes(),
            Some(_) => return Err("JELLO_JWT_SECRET must be at least 32 characters".into()),
            None => {
                tracing::warn!("JELLO_JWT_SECRET is not set: using a random one, so access tokens end at restart");
                util::random_bytes::<32>().to_vec()
            }
        };

        let admin_token = var("JELLO_ADMIN_TOKEN");
        if admin_token.as_ref().is_some_and(|t| t.len() < 16) {
            return Err("JELLO_ADMIN_TOKEN must be at least 16 characters".into());
        }

        let storage = match var("JELLO_STORAGE").as_deref().unwrap_or("local") {
            "local" => StorageConfig::Local {
                dir: var("JELLO_STORAGE_DIR").unwrap_or_else(|| "data/blobs".into()).into(),
            },
            "s3" => StorageConfig::S3 {
                endpoint: need("JELLO_S3_ENDPOINT")?.trim_end_matches('/').to_string(),
                bucket: need("JELLO_S3_BUCKET")?,
                region: var("JELLO_S3_REGION").unwrap_or_else(|| "us-east-1".into()),
                access_key: need("JELLO_S3_ACCESS_KEY")?,
                secret_key: need("JELLO_S3_SECRET_KEY")?,
                path_style: flag("JELLO_S3_PATH_STYLE"),
            },
            other => return Err(format!("JELLO_STORAGE must be local or s3, not {other}")),
        };

        let mojang_url = var("JELLO_MOJANG_SESSION_URL")
            .unwrap_or_else(|| MOJANG_SESSION_URL.into())
            .trim_end_matches('/')
            .to_string();
        if mojang_url != MOJANG_SESSION_URL {
            tracing::warn!("sign-ins are checked against {mojang_url}, not Mojang: for testing only");
        }

        let mut disabled = Vec::new();
        for name in var("JELLO_DISABLED_FEATURES").unwrap_or_default().split(',') {
            let name = name.trim();
            if !name.is_empty() {
                disabled.push(Feature::parse(name).ok_or_else(|| format!("unknown feature {name}"))?);
            }
        }

        Ok(Config {
            bind,
            public_url,
            database_url,
            jwt_secret,
            admin_token,
            storage,
            mojang_url,
            trust_proxy: flag("JELLO_TRUST_PROXY"),
            disabled,
        })
    }
}
