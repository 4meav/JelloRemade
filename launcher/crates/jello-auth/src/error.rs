//! Typed sign-in errors. Each one has a message the UI can show as-is.
//!
//! No variant ever carries a token. Messages built from server replies only
//! keep the HTTP status and short error codes.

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
    /// Plain-language text for the sign-in screen. Safe to show to the user.
    pub fn user_message(&self) -> String {
        match self {
            AuthError::ClientIdNotConfigured => {
                "Microsoft sign-in isn't set up in this build yet: there is no Microsoft app ID. \
                 Set JELLO_MSA_CLIENT_ID to the ID of an approved app."
                    .into()
            }
            AuthError::CodeExpired => {
                "That code expired before sign-in finished. Start again to get a new one.".into()
            }
            AuthError::Declined => {
                "Sign-in was cancelled on the Microsoft page. Start again whenever you're ready."
                    .into()
            }
            AuthError::NoXboxProfile => {
                "This Microsoft account doesn't have an Xbox profile yet. Sign in once at \
                 xbox.com to create one, then try again."
                    .into()
            }
            AuthError::ChildAccountNeedsConsent => {
                "This is a child account. An adult has to add it to a Microsoft family group \
                 (account.microsoft.com/family) and allow online play, then you can sign in."
                    .into()
            }
            AuthError::XboxUnavailableInRegion => {
                "Xbox Live isn't available in this account's country or region, so Minecraft \
                 sign-in can't continue."
                    .into()
            }
            AuthError::AdultVerificationRequired => {
                "Xbox needs adult verification on this account. Finish it at xbox.com, then \
                 try again."
                    .into()
            }
            AuthError::Xsts(code) => {
                format!("Xbox refused the sign-in (error {code}). Try again later.")
            }
            AuthError::DoesNotOwnMinecraft => {
                "This Microsoft account doesn't own Minecraft: Java Edition. Sign in with the \
                 account that does, or buy the game first."
                    .into()
            }
            AuthError::NoMinecraftProfile => {
                "This account owns Minecraft but has no Java profile yet. Start the official \
                 Minecraft Launcher once and pick a player name, then try again."
                    .into()
            }
            AuthError::AppNotApproved => {
                "Minecraft's servers rejected Jello (HTTP 403). The Microsoft app Jello signs in \
                 with hasn't been approved for the Minecraft API yet."
                    .into()
            }
            AuthError::SignInRequired => "Your sign-in has expired. Please sign in again.".into(),
            AuthError::Network(_) => {
                "Couldn't reach Microsoft or Minecraft. Check your internet connection and try \
                 again."
                    .into()
            }
            AuthError::OAuth(_) | AuthError::Service { .. } | AuthError::Protocol(_) => {
                "Microsoft sign-in failed unexpectedly. Try again in a moment.".into()
            }
            AuthError::Secrets(_) => {
                "Jello couldn't use the Windows Credential Manager to keep your sign-in safe."
                    .into()
            }
            AuthError::Store(_) => "Jello couldn't read or save its account list.".into(),
        }
    }

    pub(crate) fn from_reqwest(e: reqwest::Error) -> Self {
        // `without_url` keeps the message free of anything but the cause.
        AuthError::Network(e.without_url().to_string())
    }
}

pub type Result<T> = std::result::Result<T, AuthError>;
