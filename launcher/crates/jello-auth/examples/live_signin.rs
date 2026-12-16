//! Signs in once against the real Microsoft, Xbox and Minecraft services with Jello's
//! client ID, and prints who signed in. Nothing is saved: the refresh token goes to an
//! in-memory store that is dropped on exit, and no token is ever printed.
//!
//!     cargo run -p jello-auth --example live_signin
//!
//! Set `JELLO_MSA_CLIENT_ID` to try another Azure app.

use std::io::Write;
use std::sync::Arc;

use jello_auth::{AuthConfig, Authenticator, MemorySecretStore};

#[tokio::main]
async fn main() {
    let config = AuthConfig::from_env();
    println!("client ID: {}", config.client_id);
    let auth = Authenticator::new(config, Arc::new(MemorySecretStore::new()));

    let code = match auth.start_device_code().await {
        Ok(code) => code,
        Err(e) => return fail("device code", e),
    };
    println!("open:      {}", code.verification_uri);
    println!("code:      {}", code.user_code);
    println!("expires:   {} min", code.expires_in / 60);
    let _ = std::io::stdout().flush();

    match auth.poll_device_code(&code).await {
        Ok(session) => {
            println!("SIGNED IN: {}", session.name);
            println!("uuid:      {}", session.uuid);
            println!("xuid:      {}", if session.xuid.is_some() { "present" } else { "missing" });
            println!("token:     {} chars", session.access_token.len());
        }
        Err(e) => fail("sign-in", e),
    }
}

fn fail(step: &str, e: jello_auth::AuthError) {
    println!("FAILED at {step}: {e:?}");
    println!("message:   {}", e.user_message());
}
