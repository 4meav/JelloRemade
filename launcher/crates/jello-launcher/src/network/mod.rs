//! Jello Network in the launcher: friends, parties, cloud sync and presence.
//!
//! [`Network`] is what the screens see: a [`NetState`] to draw and [`Cmd`]s to send. Behind it is
//! either the real [`service`] task or, with `JELLO_NETWORK_MOCK=1`, the [`mock`] that fills every
//! screen with made-up people for screenshots. Everything is opt-in: until the selected account presses
//! Join, nothing is sent anywhere.
pub mod api;
pub mod config;
pub mod mock;
pub mod service;
pub mod sync;
pub mod types;
pub mod ws;

pub use service::{Cmd, now_ms};

use config::AccountCfg;
pub use service::game_args;
use jello_auth::SecretStore;
use jello_core::Paths;
use jello_ui::Waker;
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::Arc;
use std::sync::mpsc;
use sync::Diff;
use tokio::sync::mpsc::UnboundedSender;
use types::{Device, FriendProfile, Friends, Kind, Party, PartyInvite, PresenceState, SyncActivity};

/// A server address another player sent, safe to hand to the game as one argument.
pub fn safe_address(a: &str) -> bool {
    (1..=255).contains(&a.len()) && !a.starts_with('-') && a.chars().all(|c| c.is_ascii_alphanumeric() || ".-_:[]".contains(c))
}

/// A game version another player or PC sent: it ends up in file paths and download addresses.
pub fn safe_version(v: &str) -> bool {
    (1..=32).contains(&v.len()) && !v.starts_with(['-', '.']) && !v.contains("..") && v.chars().all(|c| c.is_ascii_alphanumeric() || ".-_".contains(c))
}

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub enum Link {
    /// Not joined, or no account.
    #[default]
    Off,
    Connecting,
    Online {
        ping_ms: Option<u32>,
    },
    Offline,
}

/// Which copy wins a sync conflict.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Choice {
    ThisPc,
    Cloud,
    Merge,
}

#[derive(Clone, Copy, Debug, Default)]
pub struct KindRow {
    /// Size of this PC's files.
    pub bytes: u64,
    pub synced_at: Option<i64>,
    pub needs_choice: bool,
}

/// Both PCs changed the same kind: what the conflict card shows.
#[derive(Clone, Debug)]
pub struct Conflict {
    pub kind: Kind,
    pub here_device: String,
    pub here_changes: usize,
    pub here_at: Option<i64>,
    pub cloud_device: String,
    pub cloud_changes: usize,
    pub cloud_at: Option<i64>,
    pub rows: Vec<Diff>,
}

#[derive(Clone, Debug, Default)]
pub struct SyncView {
    /// In [`Kind::ALL`] order.
    pub rows: [KindRow; 6],
    pub quota: u64,
    pub used: u64,
    pub devices: Vec<Device>,
    pub activity: Vec<SyncActivity>,
    pub conflict: Option<Conflict>,
    pub busy: bool,
    pub last_sync: Option<i64>,
    pub error: Option<String>,
}

/// The Orbit server in use, as the screens name it.
#[derive(Clone, Debug)]
pub struct ServerInfo {
    pub url: String,
    pub name: String,
    pub safety: config::Safety,
    /// `JELLO_NETWORK_URL` chose it, so the screens can't change it.
    pub from_env: bool,
}

/// What `GET /v1/status` said about an address.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Checked {
    /// A Jello Orbit server: how fast it answered, whether it takes new players, and what it has switched off.
    Orbit { ms: u32, signups: bool, off: Vec<String> },
    /// Something answered, not as Orbit.
    NotOrbit,
    /// Nothing usable answered; why, in a sentence.
    Nothing(String),
}

#[derive(Clone, Debug, Default)]
pub struct NetState {
    /// The server in use; None until the player adds one.
    pub server: Option<ServerInfo>,
    /// The selected account's uuid (with dashes).
    pub account: Option<String>,
    pub name: String,
    pub cfg: AccountCfg,
    pub link: Link,
    pub joining: bool,
    /// The leader started the party's game and this player has not yet.
    pub launching: bool,
    pub error: Option<String>,
    pub friends: Friends,
    /// Profile cards loaded on demand, by uuid.
    pub profiles: HashMap<String, FriendProfile>,
    pub party: Option<Party>,
    pub invites: Vec<PartyInvite>,
    pub sync: SyncView,
}

impl NetState {
    pub fn online_friends(&self) -> usize {
        self.friends.friends.iter().filter(|f| f.presence.state != PresenceState::Offline).count()
    }

    pub fn playing_friends(&self) -> usize {
        self.friends.friends.iter().filter(|f| f.presence.state == PresenceState::InGame).count()
    }

    pub fn is_leader(&self) -> bool {
        match (&self.party, &self.account) {
            (Some(p), Some(me)) => config::dashed(&p.leader) == *me,
            _ => false,
        }
    }
}

/// Things the service tells the UI.
pub enum UiEv {
    State(Box<NetState>),
    Toast(String),
    /// Start the party's game (the leader pressed Launch together).
    Launch(Party),
    /// Cloud sync changed `profiles.json`: read it again.
    ProfilesChanged,
    Exported(PathBuf),
    /// The answer to [`Cmd::Check`] for this address.
    Checked(String, Checked),
}

enum Driver {
    /// No service (screenshots without the mock): commands go nowhere.
    Idle,
    Mock,
    Live(UnboundedSender<Cmd>),
}

pub struct Network {
    pub state: NetState,
    driver: Driver,
    tx: mpsc::Sender<UiEv>,
    rx: mpsc::Receiver<UiEv>,
}

/// `JELLO_NETWORK_MOCK`: unset, "1" (joined, with data) or "join" (not joined yet).
fn mock_mode() -> Option<bool> {
    match std::env::var("JELLO_NETWORK_MOCK").ok().as_deref() {
        Some("") | Some("0") | None => None,
        Some("join") => Some(false),
        Some(_) => Some(true),
    }
}

impl Network {
    /// `runtime` is `None` when nothing may talk to the network (screenshots).
    pub fn new(paths: &Paths, secrets: Arc<dyn SecretStore>, runtime: Option<tokio::runtime::Handle>) -> Network {
        let (tx, rx) = mpsc::channel();
        let mut state = NetState::default();
        let driver = if let Some(joined) = mock_mode() {
            state = mock::state(joined);
            Driver::Mock
        } else if let Some(rt) = runtime {
            let (cmd_tx, cmd_rx) = tokio::sync::mpsc::unbounded_channel();
            rt.spawn(service::Service::new(paths.clone(), secrets, tx.clone()).run(cmd_rx));
            Driver::Live(cmd_tx)
        } else {
            Driver::Idle
        };
        Network { state, driver, tx, rx }
    }

    pub fn is_mock(&self) -> bool {
        matches!(self.driver, Driver::Mock)
    }

    pub fn joined(&self) -> bool {
        self.state.account.is_some() && self.state.cfg.joined
    }

    pub fn send(&mut self, c: Cmd) {
        // switches answer at once; the service confirms (or puts back) with its next state
        match &c {
            Cmd::SetPrivacy(p) => self.state.cfg.privacy = *p,
            Cmd::SetSync(s) => self.state.cfg.sync = *s,
            _ => {}
        }
        match &self.driver {
            Driver::Live(tx) => {
                let _ = tx.send(c);
            }
            Driver::Mock => mock::apply(&mut self.state, c, &self.tx),
            Driver::Idle => {}
        }
    }

    pub fn set_waker(&mut self, w: Waker) {
        self.send(Cmd::Waker(w));
    }

    /// Apply what arrived; returns what the launcher has to act on.
    pub fn poll(&mut self) -> Vec<UiEv> {
        let mut out = Vec::new();
        while let Ok(e) = self.rx.try_recv() {
            match e {
                UiEv::State(s) => self.state = *s,
                other => out.push(other),
            }
        }
        out
    }
}
