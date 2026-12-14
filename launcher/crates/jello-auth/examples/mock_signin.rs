//! Runs the whole sign-in chain against a local mock of every service, then each failure
//! case, and prints what the sign-in screen would show. No network, no real account.
//!
//!     set JELLO_HOME=D:\Projects\SigmaRemade-progress\launcher\home-r2
//!     cargo run -p jello-auth --example mock_signin
//!
//! Tokens are never printed; only their length.

#[path = "../tests/common/mod.rs"]
mod common;

use std::sync::Arc;
use std::time::Instant;

use common::{MockServer, Script, dead_config};
use jello_auth::{
    Account, AccountStore, AuthError, Authenticator, MemorySecretStore, SecretStore,
};

#[tokio::main]
async fn main() -> anyhow::Result<()> {
    println!("== Success path ==");
    let secrets: Arc<MemorySecretStore> = Arc::new(MemorySecretStore::new());
    let server = MockServer::start(Script::default()).await;
    let auth = Authenticator::new(server.config(), secrets.clone());

    let code = auth.start_device_code().await?;
    println!("1. Device code: open {} and type {}  (expires in {}s)", code.verification_uri, code.user_code, code.expires_in);
    let session = auth.poll_device_code(&code).await?;
    println!("2. Signed in: {} ({}), xuid {:?}", session.name, session.uuid, session.xuid);
    println!("   Minecraft token: {} chars (hidden)", session.access_token.len());
    println!("   Refresh token saved in secret store: {}", secrets.get(&session.uuid)?.is_some());

    let mut accounts = AccountStore::open_default(secrets.clone())?;
    accounts.add(Account::from_session(&session))?;
    println!("3. accounts.json: {}", accounts.path().display());
    println!("   selected: {:?}, {} account(s)", accounts.selected().map(|a| &a.name), accounts.list().len());

    let account = accounts.selected().cloned().expect("selected");
    let again = auth.refresh(&account).await?;
    println!("4. Silent refresh for {}: ok, token {} chars, refresh token rotated", again.name, again.access_token.len());

    println!("\n   requests the mock saw, in order:");
    for line in server.log() {
        println!("     {line}");
    }
    println!("   bad requests the mock rejected: {:?}", server.problems());

    accounts.remove(&account.id)?;
    println!("5. Removed account; refresh token gone from store: {}", secrets.get(&account.id)?.is_none());

    println!("\n== Failure paths: what the UI would show ==");
    let cases: Vec<(&str, Script)> = vec![
        ("code expired (Microsoft says so)", Script { token_error: Some("expired_token"), ..Script::default() }),
        ("code expired (our own clock)", Script { pending_polls: u32::MAX - 1, device_expires_in: 2, device_interval: 1, ..Script::default() }),
        ("user declined", Script { token_error: Some("authorization_declined"), ..Script::default() }),
        ("no Xbox profile (XErr 2148916233)", Script { xsts_xerr: Some(2148916233), ..Script::default() }),
        ("child account (XErr 2148916238)", Script { xsts_xerr: Some(2148916238), ..Script::default() }),
        ("Xbox not offered in region (XErr 2148916235)", Script { xsts_xerr: Some(2148916235), ..Script::default() }),
        ("adult verification (XErr 2148916236)", Script { xsts_xerr: Some(2148916236), ..Script::default() }),
        ("other XSTS error", Script { xsts_xerr: Some(2148916999), ..Script::default() }),
        ("Xbox Live down (HTTP 503)", Script { xbl_status: 503, ..Script::default() }),
        ("app not approved for Minecraft API (403)", Script { login_status: 403, ..Script::default() }),
        ("does not own Minecraft", Script { owns_minecraft: false, ..Script::default() }),
        ("owns Minecraft, no Java profile", Script { has_profile: false, ..Script::default() }),
    ];
    for (label, script) in cases {
        let secrets = Arc::new(MemorySecretStore::new());
        let server = MockServer::start(script).await;
        let auth = Authenticator::new(server.config(), secrets.clone());
        let started = Instant::now();
        let result = async {
            let code = auth.start_device_code().await?;
            auth.poll_device_code(&code).await
        }
        .await;
        report(label, result, started);
    }

    // Network failure: endpoints point at a closed port.
    let auth = Authenticator::new(dead_config().await, Arc::new(MemorySecretStore::new()));
    let started = Instant::now();
    report("network failure (nothing listening)", auth.start_device_code().await.map(|_| unreachable_session()), started);

    // Placeholder client ID.
    let auth = Authenticator::new(
        jello_auth::AuthConfig::from_env().with_client_id(jello_auth::PLACEHOLDER_CLIENT_ID),
        Arc::new(MemorySecretStore::new()),
    );
    report("client ID not configured", auth.start_device_code().await.map(|_| unreachable_session()), Instant::now());

    // Refresh failures.
    let server = MockServer::start(Script { refresh_error: Some("invalid_grant"), ..Script::default() }).await;
    let secrets = Arc::new(MemorySecretStore::new());
    secrets.set("ghost", "stale")?;
    let auth = Authenticator::new(server.config(), secrets);
    let ghost = Account { id: "ghost".into(), name: "Ghost".into(), uuid: "ghost".into(), kind: Default::default() };
    report("refresh token rejected", auth.refresh(&ghost).await, Instant::now());

    println!("\n== Slow-down check ==");
    let server = MockServer::start(Script { slow_down_first: true, pending_polls: 0, ..Script::default() }).await;
    let auth = Authenticator::new(server.config(), Arc::new(MemorySecretStore::new()));
    let started = Instant::now();
    let code = auth.start_device_code().await?;
    auth.poll_device_code(&code).await?;
    println!("   slow_down honoured: sign-in took {:.1}s (>= 5s expected)", started.elapsed().as_secs_f32());
    Ok(())
}

fn unreachable_session() -> jello_auth::Session {
    unreachable!("start_device_code was expected to fail")
}

fn report(label: &str, result: Result<jello_auth::Session, AuthError>, started: Instant) {
    match result {
        Ok(s) => println!("- {label}: UNEXPECTED SUCCESS for {}", s.name),
        Err(e) => {
            println!("- {label}  [{:.1}s]", started.elapsed().as_secs_f32());
            println!("    error:   {e:?}");
            println!("    message: {}", e.user_message());
        }
    }
}
