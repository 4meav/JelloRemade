//! Jello Network: one binary with the REST API, the WebSocket gateway and a small admin page.
//! Configuration and local setup: `network/README.md`. Contract: `network/PROTOCOL.md`.

mod admin;
mod auth;
mod config;
mod db;
mod error;
mod features;
mod hub;
mod jobs;
mod party;
mod ratelimit;
mod routes;
mod state;
mod storage;
mod util;
mod validate;
mod wardrobe;
mod ws;

use std::net::SocketAddr;
use std::process::ExitCode;
use std::sync::Arc;
use std::time::Duration;

use jello_network_proto::ws::close;
use sqlx::postgres::PgPoolOptions;
use tracing_subscriber::EnvFilter;

use crate::auth::{Challenges, Jwt, Mojang};
use crate::config::{Config, StorageConfig};
use crate::features::{Feature, Flags};
use crate::hub::Hub;
use crate::ratelimit::Limiter;
use crate::state::{AppState, Shared};
use crate::storage::{LocalStorage, S3Storage, Storage};

async fn start() -> Result<(), String> {
    let config = Config::from_env()?;
    let text = |e: &dyn std::fmt::Display| e.to_string();

    let db = PgPoolOptions::new()
        .max_connections(20)
        // A request never waits long for a database that is down.
        .acquire_timeout(Duration::from_secs(3))
        .connect(&config.database_url)
        .await
        .map_err(|e| format!("database: {e}"))?;
    sqlx::migrate!("./migrations")
        .run(&db)
        .await
        .map_err(|e| format!("migrations: {e}"))?;

    let mut local = None;
    let storage: Arc<dyn Storage> = match &config.storage {
        StorageConfig::Local { dir } => {
            let store = Arc::new(
                LocalStorage::new(dir.clone(), &config.public_url, &config.jwt_secret)
                    .map_err(|e| format!("blob folder: {e}"))?,
            );
            local = Some(store.clone());
            store
        }
        StorageConfig::S3 {
            endpoint,
            bucket,
            region,
            access_key,
            secret_key,
            path_style,
        } => Arc::new(S3Storage::new(
            endpoint, bucket, region, access_key, secret_key, *path_style,
        )?),
    };

    let flags = Flags::default();
    for feature in &config.disabled {
        flags.set(*feature, false);
    }
    let paused: Vec<String> = sqlx::query_scalar("SELECT name FROM disabled_features")
        .fetch_all(&db)
        .await
        .map_err(|e| text(&e))?;
    for feature in paused.iter().filter_map(|n| Feature::parse(n)) {
        flags.set(feature, false);
    }

    let state: Shared = Arc::new(AppState {
        mojang: Mojang::new(&config.mojang_url).map_err(|e| text(&e))?,
        jwt: Jwt::new(&config.jwt_secret),
        limiter: Limiter::default(),
        hub: Hub::default(),
        challenges: Challenges::default(),
        ip_salt: util::random_bytes(),
        flags,
        storage,
        local,
        db,
        config,
    });
    party::load_all(&state).await.map_err(|e| e.text())?;
    jobs::spawn(state.clone());

    let listener = tokio::net::TcpListener::bind(state.config.bind)
        .await
        .map_err(|e| format!("listening on {}: {e}", state.config.bind))?;
    tracing::info!("Jello Network listening on {}", state.config.bind);
    let app = routes::router(state.clone()).into_make_service_with_connect_info::<SocketAddr>();
    axum::serve(listener, app)
        .with_graceful_shutdown(stop(state))
        .await
        .map_err(|e| text(&e))?;
    // Lets the WebSocket close frames leave.
    tokio::time::sleep(Duration::from_millis(500)).await;
    Ok(())
}

async fn stop(state: Shared) {
    #[cfg(unix)]
    {
        use tokio::signal::unix::{SignalKind, signal};
        let mut term = signal(SignalKind::terminate()).expect("signal handler");
        tokio::select! {
            _ = tokio::signal::ctrl_c() => {}
            _ = term.recv() => {}
        }
    }
    #[cfg(not(unix))]
    {
        let _ = tokio::signal::ctrl_c().await;
    }
    tracing::info!("shutting down");
    state.hub.close_all(close::GOING_AWAY);
}

#[tokio::main]
async fn main() -> ExitCode {
    tracing_subscriber::fmt()
        .with_env_filter(EnvFilter::try_from_default_env().unwrap_or_else(|_| EnvFilter::new("info")))
        .init();
    match start().await {
        Ok(()) => ExitCode::SUCCESS,
        Err(e) => {
            tracing::error!("{e}");
            ExitCode::FAILURE
        }
    }
}
