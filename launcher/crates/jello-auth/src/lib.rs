//! Microsoft account sign-in for the Jello launcher.
//!
//! ```text
//! let auth = Authenticator::new(AuthConfig::from_env(), secrets.clone());
//! let code = auth.start_device_code().await?;        // show code.user_code + code.verification_uri
//! let session = auth.poll_device_code(&code).await?;  // waits for the user, runs the whole chain
//! accounts.add(Account::from_session(&session))?;     // later: auth.refresh(&account).await?
//! ```
//!
//! Refresh tokens are only ever handed to a [`SecretStore`]; `accounts.json` has none.
//! Nothing in this crate logs or prints tokens, and `Debug` output hides them.

#[cfg(feature = "mock")]
extern crate self as jello_auth;
/// Local mock of every service in the chain; the same file the tests use. Never talks to Microsoft.
#[cfg(feature = "mock")]
#[path = "../tests/common/mod.rs"]
pub mod mock;

mod accounts;
mod auth;
mod b64;
mod config;
mod error;
mod filestore;
mod secrets;
mod types;

pub use accounts::AccountStore;
pub use auth::Authenticator;
pub use config::{
    AuthConfig, CLIENT_ID_ENV, DEFAULT_CLIENT_ID, Endpoints, MSA_SCOPE, PLACEHOLDER_CLIENT_ID,
};
pub use error::{AuthError, Result};
#[cfg(any(windows, target_os = "macos", target_os = "linux"))]
pub use secrets::KeyringSecretStore;
pub use filestore::{FileSecretStore, KEY_FILE, KEY_ITEM, KeyPlace, SECRETS_FILE, migrate_secrets};
pub use secrets::{MemorySecretStore, SecretStore};
pub use types::{Account, AccountKind, DeviceCode, Session};
