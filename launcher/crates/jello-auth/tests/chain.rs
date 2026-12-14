mod common;

use std::sync::Arc;

use common::*;
use jello_auth::{
    Account, AccountStore, AuthError, Authenticator, MemorySecretStore, PLACEHOLDER_CLIENT_ID,
    SecretStore,
};

async fn sign_in(auth: &Authenticator) -> Result<jello_auth::Session, AuthError> {
    let code = auth.start_device_code().await?;
    auth.poll_device_code(&code).await
}

fn assert_clean(server: &MockServer) {
    assert!(server.problems().is_empty(), "client sent bad requests: {:?}", server.problems());
}

#[tokio::test]
async fn full_chain_succeeds_and_stores_refresh_token() {
    let (server, auth, secrets) = setup(Script::default()).await;
    let code = auth.start_device_code().await.unwrap();
    assert_eq!(code.user_code, "MOCK-4F7K");
    assert_eq!(code.verification_uri, "https://www.microsoft.com/link");
    assert_eq!(code.expires_in, 900);

    let s = auth.poll_device_code(&code).await.unwrap();
    assert_eq!(s.name, MC_NAME);
    assert_eq!(s.uuid, MC_UUID);
    assert_eq!(s.xuid.as_deref(), Some(XUID), "xuid is read from the Minecraft token");
    assert!(!s.access_token.is_empty());
    assert!(s.expires_at > std::time::SystemTime::now());
    assert_eq!(secrets.get(MC_UUID).unwrap().as_deref(), Some("mock-refresh-1"));
    assert_clean(&server);

    let log = server.log();
    let order: Vec<&str> = log.iter().map(String::as_str).filter(|l| !l.ends_with("/msa/token")).collect();
    assert_eq!(
        order,
        [
            "POST /msa/devicecode",
            "POST /xbl/user/authenticate",
            "POST /xsts/xsts/authorize",
            "POST /mc/authentication/login_with_xbox",
            "GET /mc/entitlements/mcstore",
            "GET /mc/minecraft/profile",
        ]
    );
    assert_eq!(log.iter().filter(|l| l.ends_with("/msa/token")).count(), 2, "one pending, one success");
}

#[tokio::test]
async fn debug_output_hides_tokens() {
    let (_server, auth, _secrets) = setup(Script::default()).await;
    let code = auth.start_device_code().await.unwrap();
    assert!(!format!("{code:?}").contains(DEVICE_CODE));
    let s = auth.poll_device_code(&code).await.unwrap();
    assert!(!format!("{s:?}").contains(&s.access_token));
}

#[tokio::test]
async fn silent_refresh_rotates_the_saved_token() {
    let (server, auth, secrets) = setup(Script::default()).await;
    let first = sign_in(&auth).await.unwrap();
    let account = Account::from_session(&first);

    let again = auth.refresh(&account).await.unwrap();
    assert_eq!(again.uuid, MC_UUID);
    assert_eq!(secrets.get(&account.id).unwrap().as_deref(), Some("mock-refresh-2"));
    // The rotated token is the one the mock now accepts.
    auth.refresh(&account).await.unwrap();
    assert_eq!(secrets.get(&account.id).unwrap().as_deref(), Some("mock-refresh-3"));
    assert_clean(&server);
}

#[tokio::test]
async fn refresh_without_saved_token_or_with_rejected_token_needs_sign_in() {
    let (_s, auth, secrets) = setup(Script::default()).await;
    let ghost = Account { id: "nobody".into(), name: "n".into(), uuid: "nobody".into(), kind: Default::default() };
    assert!(matches!(auth.refresh(&ghost).await, Err(AuthError::SignInRequired)));

    secrets.set("nobody", "stale-token").unwrap();
    assert!(matches!(auth.refresh(&ghost).await, Err(AuthError::SignInRequired)));

    let (_s, auth, secrets) = setup(Script { refresh_error: Some("invalid_grant"), ..Script::default() }).await;
    secrets.set("nobody", "mock-refresh-0").unwrap();
    assert!(matches!(auth.refresh(&ghost).await, Err(AuthError::SignInRequired)));
}

#[tokio::test]
async fn slow_down_makes_polling_back_off() {
    let (_s, auth, _) = setup(Script { slow_down_first: true, pending_polls: 0, ..Script::default() }).await;
    let t = std::time::Instant::now();
    sign_in(&auth).await.unwrap();
    assert!(t.elapsed() >= std::time::Duration::from_secs(5), "slow_down adds 5 s");
}

async fn expect_err(script: Script) -> AuthError {
    let (server, auth, secrets) = setup(script).await;
    let err = sign_in(&auth).await.expect_err("should fail");
    assert_clean(&server);
    assert!(secrets.get(MC_UUID).unwrap().is_none(), "nothing saved on failure");
    // Every message must be usable and token-free.
    for text in [err.to_string(), format!("{err:?}"), err.user_message()] {
        assert!(!text.is_empty());
        assert!(!text.contains("mock-"), "leaked: {text}");
    }
    err
}

#[tokio::test]
async fn code_expired_on_server() {
    let e = expect_err(Script { token_error: Some("expired_token"), ..Script::default() }).await;
    assert!(matches!(e, AuthError::CodeExpired), "{e:?}");
}

#[tokio::test]
async fn code_expired_locally() {
    let e = expect_err(Script { pending_polls: u32::MAX - 1, device_expires_in: 2, device_interval: 1, ..Script::default() }).await;
    assert!(matches!(e, AuthError::CodeExpired), "{e:?}");
}

#[tokio::test]
async fn user_declined() {
    let e = expect_err(Script { token_error: Some("authorization_declined"), ..Script::default() }).await;
    assert!(matches!(e, AuthError::Declined), "{e:?}");
}

#[tokio::test]
async fn xsts_errors_map_to_typed_errors() {
    type Check = fn(&AuthError) -> bool;
    let cases: [(u64, Check); 6] = [
        (2148916233, |e| matches!(e, AuthError::NoXboxProfile)),
        (2148916238, |e| matches!(e, AuthError::ChildAccountNeedsConsent)),
        (2148916235, |e| matches!(e, AuthError::XboxUnavailableInRegion)),
        (2148916236, |e| matches!(e, AuthError::AdultVerificationRequired)),
        (2148916237, |e| matches!(e, AuthError::AdultVerificationRequired)),
        (2148916999, |e| matches!(e, AuthError::Xsts(2148916999))),
    ];
    for (xerr, check) in cases {
        let e = expect_err(Script { xsts_xerr: Some(xerr), ..Script::default() }).await;
        assert!(check(&e), "XErr {xerr} gave {e:?}");
    }
}

#[tokio::test]
async fn forbidden_login_means_app_not_approved() {
    let e = expect_err(Script { login_status: 403, ..Script::default() }).await;
    assert!(matches!(e, AuthError::AppNotApproved), "{e:?}");
}

#[tokio::test]
async fn no_entitlement_means_does_not_own_minecraft() {
    let e = expect_err(Script { owns_minecraft: false, ..Script::default() }).await;
    assert!(matches!(e, AuthError::DoesNotOwnMinecraft), "{e:?}");
}

#[tokio::test]
async fn owner_without_java_profile() {
    let e = expect_err(Script { has_profile: false, ..Script::default() }).await;
    assert!(matches!(e, AuthError::NoMinecraftProfile), "{e:?}");
}

#[tokio::test]
async fn xbox_outage_is_a_service_error() {
    let e = expect_err(Script { xbl_status: 503, ..Script::default() }).await;
    assert!(matches!(e, AuthError::Service { stage: "Xbox Live", status: 503 }), "{e:?}");
}

#[tokio::test]
async fn unreachable_server_is_a_network_error() {
    let auth = Authenticator::new(dead_config().await, Arc::new(MemorySecretStore::new()));
    let e = auth.start_device_code().await.unwrap_err();
    assert!(matches!(e, AuthError::Network(_)), "{e:?}");
    assert!(e.user_message().contains("internet connection"));
}

#[tokio::test]
async fn placeholder_client_id_is_refused_before_any_request() {
    let (server, _a, secrets) = setup(Script::default()).await;
    let cfg = server.config().with_client_id(PLACEHOLDER_CLIENT_ID);
    let auth = Authenticator::new(cfg, secrets);
    assert!(matches!(auth.start_device_code().await, Err(AuthError::ClientIdNotConfigured)));
    assert!(server.log().is_empty());
}

#[tokio::test]
async fn account_store_end_to_end() {
    let (_server, auth, secrets) = setup(Script::default()).await;
    let session = sign_in(&auth).await.unwrap();
    let dir = std::env::temp_dir().join(format!("jello-auth-e2e-{}", std::process::id()));
    let _ = std::fs::remove_dir_all(&dir);
    let mut store = AccountStore::open(dir.join("accounts.json"), secrets.clone()).unwrap();
    store.add(Account::from_session(&session)).unwrap();
    assert_eq!(store.selected().unwrap().name, MC_NAME);
    let json = std::fs::read_to_string(store.path()).unwrap();
    assert!(!json.contains("mock-"), "no tokens in accounts.json");
    store.remove(MC_UUID).unwrap();
    assert!(secrets.get(MC_UUID).unwrap().is_none());
    let _ = std::fs::remove_dir_all(&dir);
}
