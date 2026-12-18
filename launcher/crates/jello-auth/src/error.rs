//! Typed sign-in errors. Each one has a message the UI can show as-is.
//!
//! No variant ever carries a token. Messages built from server replies only
//! keep the HTTP status and short error codes.

use jello_core::t;
use thiserror::Error;

/// Everything that can go wrong while signing in or refreshing.
#[derive(Debug, Error)]
pub enum AuthError {
    /// `JELLO_MSA_CLIENT_ID` is unset and the placeholder ID is still in use.
    #[error("no Microsoft app (client) ID is configured")]
    ClientIdNotConfigured,
    /// The device code ran out before the user finished signing in.
    #[error("the device code expired")]
    CodeExpired,
    /// The user pressed cancel / declined on the Microsoft page.
    #[error("the user declined the sign-in")]
    Declined,
    /// XSTS 2148916233: the Microsoft account has no Xbox profile.
    #[error("the Microsoft account has no Xbox profile")]
    NoXboxProfile,
    /// XSTS 2148916238: a child account that an adult has not added to a family.
    #[error("the account belongs to a child and needs adult consent")]
    ChildAccountNeedsConsent,
    /// XSTS 2148916235: Xbox Live is not offered in the account's country.
    #[error("Xbox Live is not available in the account's country or region")]
    XboxUnavailableInRegion,
    /// XSTS 2148916236 / 2148916237: adult verification is required.
    #[error("Xbox requires adult verification for this account")]
    AdultVerificationRequired,
    /// Any other XSTS rejection.
    #[error("Xbox rejected the sign-in (XErr {0})")]
    Xsts(u64),
    /// The entitlement check came back empty.
    #[error("the account does not own Minecraft: Java Edition")]
    DoesNotOwnMinecraft,
    /// The account owns the game but has not created a Java profile (name).
    #[error("the account owns Minecraft but has no Java profile")]
    NoMinecraftProfile,
    /// `login_with_xbox` answered 403: the Azure app is not approved for the Minecraft API.
    #[error("the app is not allowed to use the Minecraft API (HTTP 403)")]
    AppNotApproved,
    /// The saved sign-in no longer works; the user must go through the code flow again.
    #[error("the saved sign-in is no longer valid")]
    SignInRequired,
    /// Could not reach the server at all (DNS, TLS, connection reset, timeout).
    #[error("network error: {0}")]
    Network(String),
    /// OAuth endpoint answered with an error code we have no special case for.
    #[error("Microsoft sign-in failed ({0})")]
    OAuth(String),
    /// A service answered with an unexpected HTTP status.
    #[error("{stage} answered HTTP {status}")]
    Service { stage: &'static str, status: u16 },
    /// A service answered with something we could not understand.
    #[error("unexpected reply from {0}")]
    Protocol(&'static str),
    /// The secret store (Credential Manager) failed.
    #[error("secret store: {0}")]
    Secrets(String),
    /// `accounts.json` could not be read or written.
    #[error("account list: {0}")]
    Store(String),
}

impl AuthError {
    /// Plain-language text for the sign-in screen, in the launcher's language. Safe to show to the user.
    pub fn user_message(&self) -> String {
        match self {
            AuthError::ClientIdNotConfigured => t!("auth.error.client_id").into(),
            AuthError::CodeExpired => t!("auth.error.code_expired").into(),
            AuthError::Declined => t!("auth.error.declined").into(),
            AuthError::NoXboxProfile => t!("auth.error.no_xbox_profile").into(),
            AuthError::ChildAccountNeedsConsent => t!("auth.error.child_account").into(),
            AuthError::XboxUnavailableInRegion => t!("auth.error.region").into(),
            AuthError::AdultVerificationRequired => t!("auth.error.adult_verification").into(),
            AuthError::Xsts(code) => t!("auth.error.xsts", code = *code),
            AuthError::DoesNotOwnMinecraft => t!("auth.error.no_minecraft").into(),
            AuthError::NoMinecraftProfile => t!("auth.error.no_java_profile").into(),
            AuthError::AppNotApproved => t!("auth.error.app_not_approved").into(),
            AuthError::SignInRequired => t!("auth.error.expired").into(),
            AuthError::Network(_) => t!("auth.error.network").into(),
            AuthError::OAuth(_) | AuthError::Service { .. } | AuthError::Protocol(_) => t!("auth.error.unexpected").into(),
            AuthError::Secrets(_) => t!("auth.error.secrets").into(),
            AuthError::Store(_) => t!("auth.error.store").into(),
        }
    }

    pub(crate) fn from_reqwest(e: reqwest::Error) -> Self {
        // `without_url` keeps the message free of anything but the cause.
        AuthError::Network(e.without_url().to_string())
    }
}

pub type Result<T> = std::result::Result<T, AuthError>;
