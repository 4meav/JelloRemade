//! Development only (`--features mock`): `JELLO_DEV_MOCK_AUTH=<scenario>` points sign-in at the local
//! mock of Microsoft, Xbox and Minecraft from `jello-auth`, so the whole flow, success and every error,
//! can be driven without a real account. Secrets stay in memory; nothing leaves this machine.
use jello_auth::AuthConfig;
use jello_auth::mock::{MockServer, Script, dead_config};

// Scenarios: ok wait expired declined noxbox child region adult xsts notapproved nomc noprofile xbl503 network

fn base() -> Script {
    // one second between polls so the code is on screen for a moment; two pending answers first
    Script { pending_polls: 2, device_interval: 1, ..Script::default() }
}

fn script(name: &str) -> Option<Script> {
    let b = base();
    Some(match name {
        "ok" => b,
        // never finishes: stays on the code screen
        "wait" => Script { pending_polls: u32::MAX - 1, ..b },
        "expired" => Script { token_error: Some("expired_token"), ..b },
        "declined" => Script { token_error: Some("authorization_declined"), ..b },
        "noxbox" => Script { xsts_xerr: Some(2148916233), ..b },
        "child" => Script { xsts_xerr: Some(2148916238), ..b },
        "region" => Script { xsts_xerr: Some(2148916235), ..b },
        "adult" => Script { xsts_xerr: Some(2148916236), ..b },
        "xsts" => Script { xsts_xerr: Some(2148916227), ..b },
        "notapproved" => Script { login_status: 403, ..b },
        "nomc" => Script { owns_minecraft: false, ..b },
        "noprofile" => Script { has_profile: false, ..b },
        "xbl503" => Script { xbl_status: 503, ..b },
        _ => return None,
    })
}

/// The config for `scenario`, plus whatever must stay alive while it is used (the mock server).
pub async fn config(scenario: &str) -> (AuthConfig, Option<Box<dyn std::any::Any + Send>>) {
    if scenario == "network" {
        return (dead_config().await, None);
    }
    let server = MockServer::start(script(scenario).unwrap_or_else(base)).await;
    (server.config(), Some(Box::new(server)))
}
