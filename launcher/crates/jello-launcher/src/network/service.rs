//! The background half of Jello Network: one task that owns the session, the WebSocket and cloud sync.
//! The UI sends [`Cmd`]s and gets whole [`NetState`] snapshots back. Nothing is sent to the server until
//! the selected account has pressed Join, and nothing here ever blocks Play.
use super::api::{Api, ApiError};
use super::config::{NetFile, dashed, write_atomic};
use super::sync::{self, Files};
use super::types::*;
use super::ws::Ws;
use super::{Choice, Conflict, KindRow, Link, NetState, UiEv};
use jello_auth::{Account, SecretStore};
use jello_core::Paths;
use jello_ui::Waker;
use reqwest::Method;
use ring::rand::{SecureRandom, SystemRandom};
use serde::{Deserialize, Serialize};
use serde_json::json;
use std::collections::BTreeMap;
use std::path::PathBuf;
use std::sync::Arc;
use std::sync::mpsc;
use std::time::Duration;
use tokio::sync::mpsc::UnboundedReceiver;
use tokio::sync::oneshot;
use tokio::time::Instant;

/// How long a launch waits for cloud sync; nothing is written to the game folder after this.
pub const BEFORE_PLAY: Duration = Duration::from_secs(9);
const HEARTBEAT: Duration = Duration::from_secs(25);

pub enum Cmd {
    Waker(Waker),
    Account(Option<Account>),
    /// The folders changed (Settings > Game folder).
    Join,
    Leave { delete: bool },
    SetPrivacy(Privacy),
    SetSync(SyncPrefs),
    Refresh,
    AddFriend(String),
    Accept(String),
    Decline(String),
    RemoveFriend(String),
    Block(String),
    Report { uuid: String, reason: &'static str },
    /// Load a friend's profile card.
    Profile(String),
    /// Invite a friend, starting a party first when there is none.
    Invite { uuid: String, profile: LaunchProfile },
    SetupParty { profile: LaunchProfile, server: Option<ServerRef> },
    JoinParty(String),
    DeclineInvite(String),
    LeaveParty,
    SetReady(bool),
    LaunchTogether,
    SyncNow,
    /// A launch is about to start: sync, then answer.
    BeforePlay(oneshot::Sender<()>),
    /// The game is (or is no longer) running: its files are left alone meanwhile.
    Playing(bool),
    Resolve(Kind, Choice),
    RemoveDevice(String),
    Export(PathBuf),
    DeleteCloudData,
    /// network.json names another server (or none): sign in there instead.
    ServerChanged,
    /// Ask an address for `/v1/status`; the answer comes back as [`UiEv::Checked`].
    Check(String),
    /// A server was removed: forget this account's sign-in there.
    Forget(String),
}

/// What this PC last had in step with the cloud, per account and kind.
#[derive(Clone, Default, Serialize, Deserialize)]
#[serde(default)]
struct Mark {
    version: u64,
    hash: String,
    synced_at: i64,
}

type Marks = BTreeMap<String, BTreeMap<String, Mark>>;

pub fn now_ms() -> i64 {
    std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_or(0, |d| d.as_millis() as i64)
}

/// This PC's id and name. The name is generic on purpose: the computer's own name can hold the owner's.
fn device(paths: &Paths) -> DeviceInfo {
    let file = paths.root().join("network").join("device-id");
    let id = std::fs::read_to_string(&file)
        .ok()
        .map(|s| s.trim().to_string())
        .filter(|s| s.len() == 36 && s.bytes().all(|b| b.is_ascii_hexdigit() || b == b'-'))
        .unwrap_or_else(|| {
            let mut b = [0u8; 16];
            let _ = SystemRandom::new().fill(&mut b);
            b[6] = (b[6] & 0x0f) | 0x40;
            b[8] = (b[8] & 0x3f) | 0x80;
            let id = dashed(&b.iter().map(|b| format!("{b:02x}")).collect::<String>());
            let _ = write_atomic(&file, id.as_bytes());
            id
        });
    let (os, kind) = if cfg!(windows) { ("Windows", "Windows PC") } else if cfg!(target_os = "macos") { ("macOS", "Mac") } else { ("Linux", "Linux PC") };
    let name = format!("{kind} ({})", id.get(..4).unwrap_or("new"));
    DeviceInfo { id, name, os: os.into(), app: "launcher".into() }
}

/// The id the launcher and the game on this PC share with the server.
pub fn device_id(paths: &Paths) -> String {
    device(paths).id
}

/// What the launcher adds to the game's Java arguments so the mod finds the player's choices.
pub fn game_args(paths: &Paths) -> Vec<String> {
    vec![
        format!("-Djello.network.file={}", NetFile::new(paths.root()).path().display()),
        format!("-Djello.network.device={}", device_id(paths)),
    ]
}

/// A server-given id or uuid, safe to put in a path.
fn segment(s: &str) -> Result<&str, ApiError> {
    if !s.is_empty() && s.len() <= 80 && s.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_') {
        Ok(s)
    } else {
        Err(ApiError::Server { status: 400, code: "bad_request".into(), message: "That did not look right. Refresh and try again.".into() })
    }
}

pub struct Service {
    paths: Paths,
    file: NetFile,
    secrets: Arc<dyn SecretStore>,
    events: mpsc::Sender<UiEv>,
    waker: Option<Waker>,
    api: Option<Arc<Api>>,
    /// The account and server the session is for.
    account: Option<Account>,
    server: Option<String>,
    state: NetState,
    ws: Option<Ws>,
    connect_at: Option<Instant>,
    backoff: Duration,
    beat_sent: Option<Instant>,
    playing: bool,
}

impl Service {
    pub fn new(paths: Paths, secrets: Arc<dyn SecretStore>, events: mpsc::Sender<UiEv>) -> Service {
        Service {
            file: NetFile::new(paths.root()),
            paths,
            secrets,
            events,
            waker: None,
            api: None,
            account: None,
            server: None,
            state: NetState::default(),
            ws: None,
            connect_at: None,
            backoff: Duration::from_secs(2),
            beat_sent: None,
            playing: false,
        }
    }

    pub async fn run(mut self, mut commands: UnboundedReceiver<Cmd>) {
        let mut beat = tokio::time::interval(HEARTBEAT);
        beat.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Delay);
        loop {
            let connect_at = self.connect_at;
            tokio::select! {
                c = commands.recv() => match c {
                    Some(c) => self.command(c).await,
                    None => break,
                },
                m = async { match &mut self.ws { Some(w) => w.next().await, None => std::future::pending().await } } => match m {
                    Some(text) => self.message(&text).await,
                    None => self.dropped(),
                },
                _ = beat.tick() => {
                    if let Some(w) = &self.ws {
                        self.beat_sent = Some(Instant::now());
                        w.text(json!(ClientMsg::Heartbeat).to_string());
                    }
                }
                _ = async { match connect_at { Some(at) => tokio::time::sleep_until(at).await, None => std::future::pending().await } } => {
                    self.connect().await;
                }
            }
        }
    }

    // ---- plumbing ----------------------------------------------------------------------------

    fn emit(&self, e: UiEv) {
        let _ = self.events.send(e);
        if let Some(w) = &self.waker {
            w.wake();
        }
    }

    fn publish(&self) {
        self.emit(UiEv::State(Box::new(self.state.clone())));
    }

    fn toast(&self, m: impl Into<String>) {
        self.emit(UiEv::Toast(m.into()));
    }

    fn uuid(&self) -> Option<String> {
        self.state.account.clone()
    }

    /// The API, only for an account that has joined.
    fn joined_api(&self) -> Option<Arc<Api>> {
        if self.state.cfg.joined { self.api.clone() } else { None }
    }

    /// The game writes some privacy switches back to the shared file, so read it again rather than overwrite them.
    fn reload_cfg(&mut self) {
        if let Some(uuid) = self.uuid() {
            self.state.cfg = self.file.account_on(&uuid, self.server.as_deref());
        }
    }

    fn save_cfg(&mut self) {
        if let Some(uuid) = self.uuid() {
            self.state.cfg.name = self.state.name.clone();
            if let Err(e) = self.file.set_account_on(&uuid, &self.state.cfg, self.server.as_deref()) {
                self.toast(format!("Could not save your Jello Orbit choices: {e}"));
            }
        }
    }

    /// Forget everything about the joined session, keeping the choices on disk.
    fn signed_out(&mut self) {
        self.state.cfg.joined = false;
        self.save_cfg();
        self.ws = None;
        self.connect_at = None;
        self.state.link = Link::Off;
        self.state.friends = Friends::default();
        self.state.profiles.clear();
        self.state.party = None;
        self.state.invites.clear();
        self.state.sync = Default::default();
    }

    fn failed(&mut self, e: ApiError) {
        match e {
            ApiError::Revoked => {
                self.signed_out();
                self.state.error = Some(e.message());
                self.toast(e.message());
            }
            ApiError::Offline => {
                if self.ws.is_none() {
                    self.state.link = Link::Offline;
                }
                self.toast(e.message());
            }
            e if e.code() == "sync_off" => {
                self.state.cfg.sync.enabled = false;
                self.save_cfg();
                self.toast("Cloud sync was turned off for your account.");
            }
            e => self.toast(e.message()),
        }
    }

    fn check<T>(&mut self, r: Result<T, ApiError>) -> Option<T> {
        match r {
            Ok(v) => Some(v),
            Err(e) => {
                self.failed(e);
                None
            }
        }
    }

    // ---- connection --------------------------------------------------------------------------

    fn dropped(&mut self) {
        self.ws = None;
        if self.state.cfg.joined {
            self.state.link = Link::Offline;
            self.connect_at = Some(Instant::now() + self.backoff);
            self.backoff = (self.backoff * 2).min(Duration::from_secs(60));
        }
        self.publish();
    }

    async fn connect(&mut self) {
        self.connect_at = None;
        let Some(api) = self.joined_api() else { return };
        self.state.link = Link::Connecting;
        self.publish();
        let token = match api.token().await {
            Ok(t) => t,
            Err(ApiError::Offline) => return self.dropped(),
            Err(e) => {
                self.state.link = Link::Offline;
                self.state.error = Some(e.message());
                if matches!(e, ApiError::Revoked) {
                    self.signed_out();
                    self.toast(e.message());
                } else {
                    // needs the player (for instance a Microsoft sign-in): try again much later
                    self.connect_at = Some(Instant::now() + Duration::from_secs(600));
                }
                return self.publish();
            }
        };
        match Ws::connect(api.origin()).await {
            Ok(ws) => {
                ws.text(json!(ClientMsg::Auth { token: &token, app: "launcher" }).to_string());
                ws.text(json!(ClientMsg::PresenceSet { state: PresenceState::Online, activity: Activity::Launcher }).to_string());
                self.ws = Some(ws);
                self.beat_sent = Some(Instant::now());
                if let Some(w) = &self.ws {
                    w.text(json!(ClientMsg::Heartbeat).to_string());
                }
                self.backoff = Duration::from_secs(2);
                self.state.link = Link::Online { ping_ms: None };
                self.state.error = None;
                self.refresh().await;
            }
            Err(_) => self.dropped(),
        }
    }

    async fn message(&mut self, text: &str) {
        let Ok(msg) = serde_json::from_str::<ServerMsg>(text) else { return };
        match msg {
            ServerMsg::Ready { presence, party, invites } => {
                for p in presence {
                    self.presence(&p.uuid, p.presence);
                }
                self.state.party = party;
                self.state.invites = invites;
            }
            ServerMsg::HeartbeatAck => {
                let ping_ms = self.beat_sent.take().map(|t| t.elapsed().as_millis() as u32);
                if ping_ms.is_none() {
                    return;
                }
                self.state.link = Link::Online { ping_ms };
            }
            ServerMsg::PresenceUpdate { uuid, presence } => self.presence(&uuid, presence),
            ServerMsg::FriendEvent {} => self.fetch_friends().await,
            ServerMsg::PartyEvent { event, party } => self.party_event(&event, party).await,
            ServerMsg::SyncUpdated {} => self.fetch_sync().await,
            ServerMsg::MeUpdated { user } => {
                let p = user.privacy;
                self.state.cfg.privacy = Privacy { appear_offline: p.appear_offline, show_server: p.show_server, share_position: p.share_position, show_cosmetics: p.show_cosmetics };
                self.state.cfg.sync.enabled &= p.cloud_sync;
                self.save_cfg();
            }
            ServerMsg::Error { message } => self.toast(message),
            ServerMsg::Other => return,
        }
        self.publish();
    }

    fn presence(&mut self, uuid: &str, p: Presence) {
        let uuid = dashed(uuid);
        if let Some(f) = self.state.friends.friends.iter_mut().find(|f| dashed(&f.uuid) == uuid) {
            f.presence = p;
        }
    }

    async fn party_event(&mut self, event: &str, party: Option<Party>) {
        match event {
            "removed" => self.state.party = None,
            "invite" | "invite_cancelled" => self.fetch_party().await,
            "launch" => {
                self.state.party = party;
                let me = self.uuid().unwrap_or_default();
                if let Some(p) = &self.state.party
                    && dashed(&p.leader) != me
                {
                    // "Ready" is the player's consent to have the game started for them.
                    let ready = p.members.iter().any(|m| dashed(&m.uuid) == me && m.ready);
                    if ready && !self.playing {
                        self.emit(UiEv::Launch(p.clone()));
                    } else if !self.playing {
                        self.state.launching = true;
                        self.toast("Your party is starting. Press Launch to join them.");
                    }
                }
            }
            _ => match party {
                Some(p) => self.state.party = Some(p),
                None => self.fetch_party().await,
            },
        }
    }

    // ---- reading -----------------------------------------------------------------------------

    async fn fetch_friends(&mut self) {
        let Some(api) = self.joined_api() else { return };
        let r = api.get::<Friends>("/friends").await;
        if let Some(f) = self.check(r) {
            self.state.friends = f;
        }
    }

    async fn fetch_party(&mut self) {
        let Some(api) = self.joined_api() else { return };
        let r = api.get::<PartyState>("/parties/me").await;
        if let Some(p) = self.check(r) {
            self.state.party = p.party;
            self.state.invites = p.invites;
            if self.state.party.is_none() {
                self.state.launching = false;
            }
        }
    }

    /// Sizes and times for the Cloud sync table, then the server's list of devices and activity.
    async fn fetch_sync(&mut self) {
        let Some(api) = self.joined_api() else { return };
        let marks = self.marks();
        let uuid = self.uuid().unwrap_or_default();
        for k in Kind::ALL {
            let row = KindRow {
                bytes: sync::bytes(&sync::collect(&self.paths, k)),
                synced_at: marks.get(&uuid).and_then(|m| m.get(k.wire())).map(|m| m.synced_at),
                needs_choice: self.state.sync.conflict.as_ref().is_some_and(|c| c.kind == k),
            };
            self.state.sync.rows[k.index()] = row;
        }
        self.state.sync.last_sync = self.state.sync.rows.iter().filter_map(|r| r.synced_at).max();
        match api.get::<SyncList>("/sync").await {
            Ok(list) => {
                self.state.sync.quota = list.quota_bytes;
                self.state.sync.used = list.used_bytes;
                self.state.sync.devices = list.devices;
                self.state.sync.activity = list.activity;
                self.state.sync.error = None;
            }
            Err(e) => {
                self.state.sync.error = Some(e.message());
                if matches!(e, ApiError::Revoked) {
                    self.failed(e);
                }
            }
        }
    }

    async fn refresh(&mut self) {
        self.fetch_friends().await;
        self.fetch_party().await;
        self.fetch_sync().await;
    }

    // ---- cloud sync --------------------------------------------------------------------------

    /// What this PC last had in step with the cloud of the server in use (beta 1's file is This PC's).
    fn marks_file(&self) -> PathBuf {
        let name = match self.server.as_deref() {
            None | Some(super::config::THIS_PC) => "sync-state.json".to_string(),
            Some(s) => {
                let d = ring::digest::digest(&ring::digest::SHA256, s.as_bytes());
                format!("sync-state-{}.json", d.as_ref()[..6].iter().map(|b| format!("{b:02x}")).collect::<String>())
            }
        };
        self.paths.root().join("network").join(name)
    }

    fn marks(&self) -> Marks {
        std::fs::read(self.marks_file()).ok().and_then(|d| serde_json::from_slice(&d).ok()).unwrap_or_default()
    }

    fn base_file(&self, kind: Kind) -> PathBuf {
        let uuid = self.uuid().unwrap_or_default();
        self.paths.root().join("network").join("base").join(uuid).join(format!("{}.zip", kind.wire()))
    }

    /// Remember that this PC and the cloud agree (`blob` is kept as the base of a later merge).
    fn record(&mut self, kind: Kind, version: u64, hash: String, blob: &[u8]) {
        let Some(uuid) = self.uuid() else { return };
        let mut marks = self.marks();
        marks.entry(uuid).or_default().insert(kind.wire().into(), Mark { version, hash, synced_at: now_ms() });
        let _ = write_atomic(&self.marks_file(), &serde_json::to_vec_pretty(&marks).unwrap_or_default());
        let _ = write_atomic(&self.base_file(kind), blob);
    }

    fn base(&self, kind: Kind) -> Files {
        std::fs::read(self.base_file(kind)).ok().and_then(|d| sync::unbundle(kind, &d).ok()).unwrap_or_default()
    }

    async fn push(&mut self, api: &Api, kind: Kind, if_match: u64) -> Result<(), ApiError> {
        let files = sync::collect(&self.paths, kind);
        let blob = sync::bundle(&files).map_err(|_| ApiError::Server { status: 0, code: "local".into(), message: "Could not read this PC's files.".into() })?;
        let hash = sync::sha256_hex(&blob);
        let path = format!("/sync/{}", kind.wire());
        let up: SyncUpload = api.put_versioned(&path, json!({ "size": blob.len(), "sha256": hash }), if_match).await?;
        api.upload(&up.upload, blob.clone()).await?;
        let item: SyncItem = api.post(&format!("{path}/commit"), json!({ "upload_id": up.upload_id })).await?;
        self.record(kind, item.version, hash, &blob);
        Ok(())
    }

    /// The cloud copy of `kind`, checked against its hash and opened.
    async fn fetch_copy(&self, api: &Api, kind: Kind) -> Result<(SyncItem, Files, Vec<u8>), ApiError> {
        let d: SyncDownload = api.get(&format!("/sync/{}", kind.wire())).await?;
        let blob = api.download(&d.download).await?;
        let damaged = || ApiError::Server { status: 0, code: "damaged".into(), message: format!("The cloud copy of {} is damaged.", kind.title()) };
        if sync::sha256_hex(&blob) != d.item.sha256.to_ascii_lowercase() {
            return Err(damaged());
        }
        let files = sync::unbundle(kind, &blob).map_err(|_| damaged())?;
        Ok((d.item, files, blob))
    }

    /// Write `files` onto this PC, unless a game has started in the meantime.
    fn apply(&mut self, kind: Kind, files: &Files, deadline: Option<Instant>) -> Result<bool, ApiError> {
        if self.playing || deadline.is_some_and(|d| Instant::now() >= d) {
            return Ok(false);
        }
        let backup = self.paths.trash_dir().join("sync").join(now_ms().to_string());
        sync::apply(&self.paths, kind, files, &backup)
            .map_err(|e| ApiError::Server { status: 0, code: "local".into(), message: format!("Could not update {} on this PC: {e}", kind.title()) })?;
        if kind == Kind::Profiles {
            self.emit(UiEv::ProfilesChanged);
        }
        Ok(true)
    }

    fn local_hash(&self, kind: Kind) -> (Files, String) {
        let files = sync::collect(&self.paths, kind);
        let hash = sync::bundle(&files).map(|b| sync::sha256_hex(&b)).unwrap_or_default();
        (files, hash)
    }

    /// Bring one kind in step: push, pull, or ask.
    async fn sync_kind(&mut self, api: &Api, kind: Kind, item: Option<&SyncItem>, deadline: Option<Instant>) -> Result<(), ApiError> {
        let (local, hash) = self.local_hash(kind);
        let mark = self.marks().get(&self.uuid().unwrap_or_default()).and_then(|m| m.get(kind.wire()).cloned());
        let Some(item) = item else {
            return if local.is_empty() { Ok(()) } else { self.push(api, kind, 0).await };
        };
        if item.sha256.eq_ignore_ascii_case(&hash) {
            let blob = sync::bundle(&local).unwrap_or_default();
            self.record(kind, item.version, hash, &blob);
            return Ok(());
        }
        match mark {
            Some(m) if m.version == item.version => {
                if m.hash != hash {
                    self.push(api, kind, item.version).await?;
                }
                Ok(())
            }
            ref m if m.as_ref().is_some_and(|m| m.hash == hash) || (m.is_none() && local.is_empty()) => {
                let (item, files, blob) = self.fetch_copy(api, kind).await?;
                if self.apply(kind, &files, deadline)? {
                    let (_, after) = self.local_hash(kind);
                    let same = after == item.sha256.to_ascii_lowercase();
                    self.record(kind, item.version, after, &blob);
                    // this PC has things the cloud copy did not: add them
                    if !same {
                        self.push(api, kind, item.version).await?;
                    }
                }
                Ok(())
            }
            _ => self.ask(api, kind, &local).await,
        }
    }

    /// Both sides changed: describe the difference for the conflict card.
    async fn ask(&mut self, api: &Api, kind: Kind, local: &Files) -> Result<(), ApiError> {
        let (item, remote, blob) = self.fetch_copy(api, kind).await?;
        let rows = sync::differences(kind, local, &remote);
        if rows.is_empty() {
            let (_, hash) = self.local_hash(kind);
            self.record(kind, item.version, hash, &blob);
            return Ok(());
        }
        let base = self.base(kind);
        if self.state.sync.conflict.as_ref().is_none_or(|c| c.kind == kind) {
            self.state.sync.conflict = Some(Conflict {
                kind,
                here_device: device(&self.paths).name,
                here_changes: sync::changes(kind, &base, local),
                here_at: None,
                cloud_device: item.device_name.unwrap_or_else(|| "Another PC".into()),
                cloud_changes: sync::changes(kind, &base, &remote),
                cloud_at: Some(item.updated_at),
                rows,
            });
        }
        Ok(())
    }

    async fn sync_all(&mut self, deadline: Option<Instant>) {
        let Some(api) = self.joined_api() else { return };
        if !self.state.cfg.sync.enabled || self.playing {
            return;
        }
        self.state.sync.busy = true;
        self.publish();
        match api.get::<SyncList>("/sync").await {
            Ok(list) => {
                self.state.sync.conflict = None;
                for kind in Kind::ALL {
                    if !self.state.cfg.sync.get(kind) || deadline.is_some_and(|d| Instant::now() >= d) {
                        continue;
                    }
                    let item = list.items.iter().find(|i| i.kind == kind && i.version > 0);
                    match self.sync_kind(&api, kind, item, deadline).await {
                        Ok(()) => {}
                        // someone else uploaded in between: the next sync sorts it out
                        Err(e) if e.code() == "version_conflict" => {}
                        Err(e) => {
                            let stop = matches!(e, ApiError::Offline | ApiError::Revoked) || e.code() == "sync_off";
                            self.failed(e);
                            if stop {
                                break;
                            }
                        }
                    }
                }
                self.fetch_sync().await;
            }
            Err(e) => {
                self.state.sync.error = Some(e.message());
                if matches!(e, ApiError::Revoked) {
                    self.failed(e);
                }
            }
        }
        self.state.sync.busy = false;
        self.publish();
    }

    async fn resolve(&mut self, kind: Kind, choice: Choice) {
        let Some(api) = self.joined_api() else { return };
        if self.playing {
            return self.toast("Close the game first, then choose.");
        }
        self.state.sync.busy = true;
        self.publish();
        let r = self.resolve_inner(&api, kind, choice).await;
        self.state.sync.busy = false;
        if self.check(r).is_some() {
            self.state.sync.conflict = None;
            self.state.sync.rows[kind.index()].needs_choice = false;
        }
        self.sync_all(None).await;
        self.publish();
    }

    async fn resolve_inner(&mut self, api: &Api, kind: Kind, choice: Choice) -> Result<(), ApiError> {
        let (item, remote, blob) = self.fetch_copy(api, kind).await?;
        match choice {
            Choice::ThisPc => self.push(api, kind, item.version).await,
            Choice::Cloud => {
                self.apply(kind, &remote, None)?;
                let (_, hash) = self.local_hash(kind);
                self.record(kind, item.version, hash, &blob);
                Ok(())
            }
            Choice::Merge => {
                let (local, _) = self.local_hash(kind);
                let merged = sync::merge(kind, &self.base(kind), &local, &remote);
                self.apply(kind, &merged, None)?;
                self.push(api, kind, item.version).await
            }
        }
    }

    // ---- commands ----------------------------------------------------------------------------

    async fn set_account(&mut self, account: Option<Account>) {
        let uuid = account.as_ref().map(|a| dashed(&a.uuid));
        let server = self.file.server();
        if uuid == self.state.account && server == self.server && (self.api.is_some() || server.is_none()) && self.account.is_some() == uuid.is_some() {
            return;
        }
        self.ws = None;
        self.connect_at = None;
        self.api = None;
        self.server = server.clone();
        self.account = account.clone();
        self.state = NetState::default();
        self.state.server = server.as_ref().map(|s| super::ServerInfo {
            url: s.clone(),
            name: self.file.name_of(s),
            safety: super::config::safety(s),
            from_env: super::config::env_server().is_some(),
        });
        if let Some(a) = account {
            let uuid = dashed(&a.uuid);
            self.state.cfg = self.file.account_on(&uuid, server.as_deref());
            self.state.name = a.name.clone();
            self.state.account = Some(uuid);
            if let Some(s) = server {
                match Api::new(s, self.secrets.clone(), a, device(&self.paths)) {
                    Ok(api) => self.api = Some(Arc::new(api)),
                    Err(e) => self.state.error = Some(e.message()),
                }
            }
            if self.state.cfg.joined && self.api.is_some() {
                self.connect_at = Some(Instant::now());
            }
        }
    }

    /// `GET <url>/v1/status` with a short timeout, off the command loop; the answer goes straight to the UI.
    fn check_address(&self, url: String) {
        let events = self.events.clone();
        let waker = self.waker.clone();
        tokio::spawn(async move {
            let answer = status(&url).await;
            let _ = events.send(UiEv::Checked(url, answer));
            if let Some(w) = waker {
                w.wake();
            }
        });
    }

    async fn join(&mut self) {
        let Some(api) = self.api.clone() else {
            self.state.error = Some(match (&self.server, &self.state.error) {
                (None, _) => "Add an Orbit server first, in Settings → Orbit.".into(),
                (Some(_), Some(e)) => e.clone(),
                _ => "Sign in with a Microsoft account first.".into(),
            });
            return;
        };
        self.state.joining = true;
        self.state.error = None;
        self.publish();
        let privacy = WirePrivacy::new(self.state.cfg.privacy, self.state.cfg.sync.enabled);
        match api.join(privacy).await {
            Ok(()) => {
                self.state.cfg.joined = true;
                self.state.cfg.joined_at = now_ms();
                self.save_cfg();
                // an account that already existed keeps its old settings: send the ones just chosen
                let _ = api.send(Method::PATCH, "/me/privacy", Some(json!(privacy))).await;
                self.connect_at = Some(Instant::now());
            }
            Err(ApiError::Offline) => self.state.error = Some("Jello Orbit did not answer. Nothing changed; try again later.".into()),
            Err(e) => self.state.error = Some(e.message()),
        }
        self.state.joining = false;
    }

    async fn leave(&mut self, delete: bool) {
        let Some(api) = self.api.clone() else { return };
        if delete {
            // only say the data is gone once the server says so
            if let Err(e) = api.send(Method::DELETE, "/me", None).await {
                return self.toast(format!("Your data was not deleted: {}", e.message()));
            }
            let _ = std::fs::remove_file(self.marks_file());
            self.state.cfg.sync.enabled = false;
            api.forget().await;
        } else {
            api.logout().await;
        }
        self.signed_out();
        self.toast(if delete { "You left Jello Orbit and your data is being deleted." } else { "You left Jello Orbit. Your data stays until you delete it." });
    }

    async fn call(&mut self, method: Method, path: Result<String, ApiError>, body: Option<serde_json::Value>) -> bool {
        let Some(api) = self.joined_api() else { return false };
        let r = match path {
            Ok(p) => api.send(method, &p, body).await,
            Err(e) => Err(e),
        };
        self.check(r).is_some()
    }

    /// A party call that answers with the party.
    async fn party_call(&mut self, path: Result<String, ApiError>, body: serde_json::Value) -> Option<Party> {
        let api = self.joined_api()?;
        let r = match path {
            Ok(p) => api.post::<Party>(&p, body).await,
            Err(e) => Err(e),
        };
        let p = self.check(r)?;
        self.state.party = Some(p.clone());
        self.state.launching = false;
        Some(p)
    }

    fn party_path(&self, tail: &str) -> Result<String, ApiError> {
        let id = self.state.party.as_ref().map(|p| p.id.clone()).unwrap_or_default();
        Ok(format!("/parties/{}{tail}", segment(&id)?))
    }

    async fn command(&mut self, c: Cmd) {
        match c {
            Cmd::Waker(w) => self.waker = Some(w),
            Cmd::Account(a) => self.set_account(a).await,
            Cmd::ServerChanged => {
                let a = self.account.clone();
                self.account = None;
                self.state.account = None;
                self.set_account(a).await;
            }
            Cmd::Check(url) => self.check_address(url),
            Cmd::Forget(url) => {
                if let Some(a) = &self.account {
                    let _ = self.secrets.delete(&format!("network:{}:{}", super::config::origin(&url), super::config::undashed(&a.uuid)));
                }
            }
            Cmd::Join => self.join().await,
            Cmd::Leave { delete } => self.leave(delete).await,
            Cmd::SetPrivacy(p) => {
                self.state.cfg.privacy = p;
                self.save_cfg();
                let body = json!(WirePrivacy::new(p, self.state.cfg.sync.enabled));
                self.call(Method::PATCH, Ok("/me/privacy".into()), Some(body)).await;
            }
            Cmd::SetSync(s) => {
                let was = self.state.cfg.sync;
                self.state.cfg.sync = s;
                self.save_cfg();
                self.publish();
                // before Join this is only a choice on this PC
                if self.joined_api().is_some() {
                    if was.enabled != s.enabled && !self.call(Method::PATCH, Ok("/me/privacy".into()), Some(json!({ "cloud_sync": s.enabled }))).await {
                        self.state.cfg.sync = was;
                        self.save_cfg();
                    } else if s.enabled {
                        self.sync_all(None).await;
                    }
                }
            }
            Cmd::Refresh => {
                self.reload_cfg();
                if self.ws.is_none() && self.joined_api().is_some() {
                    self.connect_at = Some(Instant::now());
                } else {
                    self.refresh().await;
                }
            }
            Cmd::AddFriend(name) => {
                let name = name.trim().to_string();
                if let Some(api) = self.joined_api() {
                    match api.send(Method::POST, "/friends/requests", Some(json!({ "name": name }))).await {
                        Ok(()) => self.toast(format!("Friend request sent to {name}.")),
                        Err(e) if e.code() == "not_found" => self.toast(format!("{name} is not on Jello Orbit.")),
                        Err(e) => self.failed(e),
                    }
                    self.fetch_friends().await;
                }
            }
            Cmd::Accept(id) => {
                self.call(Method::POST, segment(&id).map(|i| format!("/friends/requests/{i}/accept")), None).await;
                self.fetch_friends().await;
            }
            Cmd::Decline(id) => {
                self.call(Method::DELETE, segment(&id).map(|i| format!("/friends/requests/{i}")), None).await;
                self.fetch_friends().await;
            }
            Cmd::RemoveFriend(uuid) => {
                self.call(Method::DELETE, segment(&uuid).map(|i| format!("/friends/{i}")), None).await;
                self.fetch_friends().await;
            }
            Cmd::Block(uuid) => {
                if self.call(Method::POST, segment(&uuid).map(|i| format!("/blocks/{i}")), None).await {
                    self.toast("Blocked. They can't see you, invite you or message you.");
                }
                self.fetch_friends().await;
            }
            Cmd::Report { uuid, reason } => {
                if self.call(Method::POST, Ok("/reports".into()), Some(json!({ "uuid": uuid, "reason": reason }))).await {
                    self.toast("Report sent. They are not told who sent it.");
                }
            }
            Cmd::Profile(uuid) => {
                if let Some(api) = self.joined_api()
                    && let Ok(i) = segment(&uuid)
                    && let Ok(p) = api.get::<FriendProfile>(&format!("/friends/{i}")).await
                {
                    self.state.profiles.insert(dashed(&uuid), p);
                }
            }
            Cmd::Invite { uuid, profile } => {
                if self.state.party.is_none() {
                    self.party_call(Ok("/parties".into()), json!({ "profile": profile, "invite": [uuid] })).await;
                } else {
                    let path = self.party_path("/invites");
                    if self.call(Method::POST, path, Some(json!({ "uuid": uuid }))).await {
                        self.toast("Invite sent.");
                    }
                    self.fetch_party().await;
                }
            }
            Cmd::SetupParty { profile, server } => {
                let mut body = json!({ "profile": profile });
                if let Some(s) = &server {
                    body["server"] = json!(s);
                }
                if self.state.party.is_none() {
                    self.party_call(Ok("/parties".into()), body).await;
                } else {
                    let path = self.party_path("");
                    self.call(Method::PATCH, path, Some(body)).await;
                    self.fetch_party().await;
                }
            }
            Cmd::JoinParty(id) => {
                self.party_call(segment(&id).map(|i| format!("/parties/{i}/join")), json!({})).await;
                self.fetch_party().await;
            }
            Cmd::DeclineInvite(id) => {
                self.call(Method::DELETE, segment(&id).map(|i| format!("/parties/{i}/invites/me")), None).await;
                self.fetch_party().await;
            }
            Cmd::LeaveParty => {
                let path = self.party_path("/members/me");
                if self.call(Method::DELETE, path, None).await {
                    self.state.party = None;
                    self.state.launching = false;
                }
            }
            Cmd::SetReady(ready) => {
                let path = self.party_path("/ready");
                self.party_call(path, json!({ "ready": ready })).await;
            }
            Cmd::LaunchTogether => {
                let path = self.party_path("/launch");
                if let Some(p) = self.party_call(path, json!({})).await {
                    self.emit(UiEv::Launch(p));
                }
            }
            Cmd::SyncNow => {
                if self.playing {
                    self.toast("Cloud sync waits until the game is closed.");
                } else {
                    self.sync_all(None).await;
                }
            }
            Cmd::BeforePlay(done) => {
                self.sync_all(Some(Instant::now() + BEFORE_PLAY)).await;
                self.playing = true;
                self.state.launching = false;
                let _ = done.send(());
            }
            Cmd::Playing(on) => {
                let ended = self.playing && !on;
                self.playing = on;
                if ended {
                    self.reload_cfg();
                    self.sync_all(None).await;
                }
            }
            Cmd::Resolve(kind, choice) => self.resolve(kind, choice).await,
            Cmd::RemoveDevice(id) => {
                self.call(Method::DELETE, segment(&id).map(|i| format!("/devices/{i}")), None).await;
                self.fetch_sync().await;
            }
            Cmd::Export(to) => {
                if let Some(api) = self.joined_api() {
                    let r = api.export().await;
                    if let Some(data) = self.check(r) {
                        match std::fs::write(&to, data) {
                            Ok(()) => self.emit(UiEv::Exported(to)),
                            Err(e) => self.toast(format!("Could not save the download: {e}")),
                        }
                    }
                }
            }
            Cmd::DeleteCloudData => {
                if self.call(Method::DELETE, Ok("/sync".into()), None).await {
                    self.call(Method::PATCH, Ok("/me/privacy".into()), Some(json!({ "cloud_sync": false }))).await;
                    self.state.cfg.sync.enabled = false;
                    self.save_cfg();
                    let _ = std::fs::remove_file(self.marks_file());
                    self.state.sync.conflict = None;
                    self.fetch_sync().await;
                    self.toast("Your cloud data is deleted and sync is off.");
                }
            }
        }
        self.publish();
    }
}

/// Ask an address what it is: `GET /v1/status`, no sign-in, 5 seconds at most.
async fn status(url: &str) -> super::Checked {
    use super::Checked;
    let host = super::config::host_of(url);
    let Ok(http) = reqwest::Client::builder()
        .user_agent(concat!("JelloLauncher/", env!("CARGO_PKG_VERSION")))
        .connect_timeout(Duration::from_secs(5))
        .timeout(Duration::from_secs(5))
        .redirect(reqwest::redirect::Policy::none())
        .build()
    else {
        return Checked::Nothing("This PC could not make the request.".into());
    };
    let start = std::time::Instant::now();
    let r = match http.get(format!("{}/v1/status", super::config::origin(url))).send().await {
        Ok(r) => r,
        Err(e) if e.is_timeout() => return Checked::Nothing(format!("{host} didn’t answer within 5 seconds. Check the address, and that the server is running and reachable from this PC.")),
        Err(e) if format!("{e:?}").to_ascii_lowercase().contains("certificate") => {
            return Checked::Nothing(format!("{host} answered, but this PC doesn’t trust its certificate."));
        }
        Err(_) => return Checked::Nothing(format!("Nothing answered at {host}. Check the address, and that the server is running and reachable from this PC.")),
    };
    let ms = start.elapsed().as_millis().min(u32::MAX as u128) as u32;
    let Ok(v) = r.json::<serde_json::Value>().await else { return Checked::NotOrbit };
    let (Some(true), Some(features)) = (v.get("ok").and_then(serde_json::Value::as_bool), v.get("features").and_then(serde_json::Value::as_object)) else {
        return Checked::NotOrbit;
    };
    let off = features.iter().filter(|(_, on)| on.as_bool() == Some(false)).map(|(k, _)| k.clone()).collect();
    Checked::Orbit { ms, signups: features.get("signups").and_then(serde_json::Value::as_bool).unwrap_or(true), off }
}

#[cfg(test)]
mod tests {
    use super::status;
    use crate::network::Checked;
    use std::io::{Read, Write};

    /// One plain-http answer on a free local port; returns the address.
    fn answer_once(body: &'static str) -> String {
        let l = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = format!("http://{}", l.local_addr().unwrap());
        std::thread::spawn(move || {
            if let Ok((mut s, _)) = l.accept() {
                let mut buf = [0u8; 2048];
                let _ = s.read(&mut buf);
                let _ = write!(s, "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}", body.len());
            }
        });
        addr
    }

    #[tokio::test]
    async fn status_tells_orbit_from_the_rest() {
        let orbit = answer_once(r#"{"ok":true,"server_time":1,"features":{"signups":false,"messages":true,"sync":false}}"#);
        match status(&orbit).await {
            Checked::Orbit { signups, off, .. } => {
                assert!(!signups);
                assert_eq!(off, vec!["signups".to_string(), "sync".to_string()]);
            }
            other => panic!("{other:?}"),
        }
        assert_eq!(status(&answer_once(r#"{"hello":"not orbit"}"#)).await, Checked::NotOrbit);
        // a port nothing listens on
        let free = std::net::TcpListener::bind("127.0.0.1:0").unwrap().local_addr().unwrap();
        assert!(matches!(status(&format!("http://{free}")).await, Checked::Nothing(_)));
    }
}
