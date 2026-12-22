//! App state, screen switching, and the glue between the UI and the three library crates.
use crate::assets::{self, Assets, Jobs};
use crate::backend::{self, Backend, Cmd, Ev, PlayHandle, PlayJob, Who};
use crate::icons::Icons;
use crate::network::types::{LaunchProfile, Party};
use crate::network::{self, Network, UiEv};
use crate::screens::{accounts, faces, friends, home, join, launching, logs, media, mods, party, profiles, settings, signin, skins, sync, trust, update_overlay, updates, wardrobe};
use crate::selfupdate;
use crate::updater;
use crate::shell::{self, SidebarClick, SidebarData, SidebarProfile, ToolbarClick};
use jello_auth::{AccountStore, MemorySecretStore, SecretStore};
use jello_core::plugins::{self, WriteError};
use jello_core::{Client, Hold, Paths, PendingChanges, Profile, ProfileStore, RunLine, RunLogStore, Settings, WhilePlaying, t};
use jello_game::Step;
use jello_ui::{App, Ease, Gfx, Id, Rect, Ui, Waker, WindowCmd};
use std::path::PathBuf;
use std::sync::Arc;

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Screen {
    Home,
    Launching,
    Settings,
    Logs,
    SignIn,
    Profiles,
    Mods,
    Wardrobe,
    Skins,
    Shots,
    Updates,
    /// The Jello Network opt-in sheet.
    Join,
    Friends,
    Party,
    Sync,
    /// "How updates stay safe".
    Trust,
}

impl Screen {
    pub fn parse(s: &str) -> Option<Screen> {
        match s {
            "home" => Some(Screen::Home),
            "launching" => Some(Screen::Launching),
            "settings" => Some(Screen::Settings),
            "logs" => Some(Screen::Logs),
            "signin" => Some(Screen::SignIn),
            "profiles" => Some(Screen::Profiles),
            "mods" => Some(Screen::Mods),
            "wardrobe" => Some(Screen::Wardrobe),
            "skins" => Some(Screen::Skins),
            "shots" | "screenshots" | "media" => Some(Screen::Shots),
            "updates" => Some(Screen::Updates),
            "join" => Some(Screen::Join),
            "friends" => Some(Screen::Friends),
            "party" => Some(Screen::Party),
            "sync" => Some(Screen::Sync),
            "trust" => Some(Screen::Trust),
            _ => None,
        }
    }
}

/// A message under the Play button.
pub struct Notice {
    pub text: String,
    pub error: bool,
    /// Show a "Sign in" button that opens the Sign-in screen.
    pub sign_in: bool,
}

#[derive(Clone, Debug)]
pub enum Phase {
    /// Refreshing the account and installing; the Launching screen.
    Preparing,
    /// The game process is running.
    Running,
    Finished,
}

/// The four rows of the Launching screen, in the order `jello-game` reports them.
pub const STEPS: [Step; 4] = [Step::CheckingFiles, Step::Java, Step::GameFiles, Step::Starting];

/// One press of Play, from install to the game's exit.
pub struct Play {
    pub phase: Phase,
    /// Index into [`STEPS`] of the step in progress.
    pub cur: usize,
    /// (done, total) per step as last reported.
    pub steps: [(u64, u64); 4],
    pub run_id: Option<String>,
    pub started_ms: Option<i64>,
    pub lines: Vec<RunLine>,
    handle: Option<PlayHandle>,
    /// The profile being played and the mods folder its game loaded: what must not be written until it closes.
    pub profile_id: Option<String>,
    pub mods_dir: Option<PathBuf>,
    /// Started with "Start in safe mode": plugins stay off this run.
    pub safe_mode: bool,
}

impl Play {
    fn new(handle: Option<PlayHandle>) -> Play {
        Play {
            phase: Phase::Preparing,
            cur: 0,
            steps: [(0, 0); 4],
            run_id: None,
            started_ms: None,
            lines: Vec::new(),
            handle,
            profile_id: None,
            mods_dir: None,
            safe_mode: false,
        }
    }
    /// Mid-install with made-up numbers, for `--snapshot launching`.
    pub fn demo() -> Play {
        let mut p = Play::new(None);
        p.cur = 2;
        p.steps = [(5642, 5642), (0, 0), (412 << 20, 592 << 20), (0, 0)];
        p
    }
    pub fn preparing(&self) -> bool {
        matches!(self.phase, Phase::Preparing)
    }
    pub fn running(&self) -> bool {
        matches!(self.phase, Phase::Running)
    }
}

const MAX_LIVE_LINES: usize = 100_000;

pub struct Launcher {
    pub screen: Screen,
    shown: Option<Screen>,
    jobs: Option<Jobs>,
    pub assets: Option<Assets>,
    pub icons: Icons,
    /// Show the extra "Logs" nav row (not in the mocks); snapshots turn it off.
    pub dev_nav: bool,
    pub paths: Paths,
    pub settings: Settings,
    pub profiles: ProfileStore,
    pub accounts: Option<AccountStore>,
    pub(crate) secrets: Arc<dyn SecretStore>,
    pub runlogs: RunLogStore,
    /// `JELLO_DEV_OFFLINE=<name>`: play offline as this name.
    pub dev_offline: Option<String>,
    /// `JELLO_DEV_JAR`: Jello mod jar to copy into the mods folder.
    dev_jar: Option<PathBuf>,
    pub(crate) backend: Backend,
    pub play: Option<Play>,
    pub notice: Option<Notice>,
    pub settings_ui: settings::SettingsState,
    pub logs: logs::LogsState,
    // --- S1: sign-in and accounts
    pub signin: signin::SignInState,
    /// The accounts popup above the sidebar's account card is open.
    pub accounts_open: bool,
    /// The profile the sidebar last scrolled into view.
    sidebar_shown: Option<String>,
    /// The toolbar's version menu is open.
    pub versions_open: bool,
    /// A profile moving to another Minecraft version (a copy or a backup), off the UI thread.
    pub version_switch: Option<crate::version_switch::SwitchJob>,
    /// The move sheet (boards V2 and V3): open while it asks, then while the switch runs.
    pub move_sheet: Option<crate::screens::move_sheet::MoveSheet>,
    /// `--snapshot`: no browser, no clipboard, and frames wait for the background sign-in task.
    pub snapshot: bool,
    /// `JELLO_DEV_MOCK_AUTH` (needs `--features mock`): scenario for the local mock server.
    pub mock_auth: Option<String>,
    pub profiles_ui: profiles::ProfilesState,
    pub mods_ui: mods::ModsState,
    pub skins: skins::SkinsState,
    pub wardrobe: wardrobe::WardrobeState,
    pub media: media::MediaState,
    pub updates: crate::updater::UpdateState,
    pub updates_ui: updates::UpdatesUi,
    // --- Jello Network
    pub net: Network,
    pub faces: faces::Faces,
    pub friends_ui: friends::FriendsState,
    pub party_ui: party::PartyUi,
    pub sync_ui: sync::SyncUi,
    /// A short message at the bottom of the window.
    toast: Option<(String, std::time::Instant)>,
    hidden_by_us: bool,
    motion_applied: bool,
    /// `--autoplay`: press Play once on the first frame.
    pub autoplay: bool,
    /// `--autokill <secs>`: Force quit the game that long after it started.
    pub autokill: Option<f32>,
    /// `--autoupdate`: check for an update, download it and install it, without clicking (development).
    pub autoupdate: bool,
    running_since: Option<std::time::Instant>,
    // --- Jello 6 auto-update
    /// The "Jello 6 is here" card.
    pub whats_new_open: bool,
    /// The first frame has been drawn (a launcher on trial reports then).
    first_frame_done: bool,
    /// The helper has been started: close the window at this moment.
    install_close_at: Option<std::time::Instant>,
    /// Play was pressed and the client files are being updated first: profile, server, show what's new, safe mode.
    pending_play: Option<(Profile, Option<String>, bool, bool)>,
    /// Plugin and mod switches that wait to be written (the game is running, or Jello has not run yet).
    pub plugin_changes: PendingChanges,
    /// The menu on the Play button (Start in safe mode).
    pub play_menu_open: bool,
    /// Where the data root came from (Settings → Storage, the one-folder prompt).
    pub located: jello_core::install::Located,
    /// Settings → Storage: sizes, Move and Remove.
    pub storage: crate::screens::storage::StorageState,
    /// The UI language's font (Polish, Russian, Chinese, Japanese), fetched the first time it is used.
    pub fonts: crate::fonts::Fonts,
    /// The Jello data (boards L1–L4): add-on lists, news, notices, pulled versions and language packs.
    pub data: crate::jellodata::DataState,
    /// The Minecraft versions last handed to the version menu (`jello_core::versions::set_found`).
    found_versions: Vec<String>,
    /// A language picked whose pack is being downloaded: saved and used once it is in.
    pub pending_lang: Option<String>,
}

/// See [`Launcher::party_profile`].
fn party_pick(list: &[Profile], selected: &Profile, q: &LaunchProfile) -> Option<Profile> {
    let client = Client::from_key(&q.client);
    let version = |p: &&Profile| p.version == q.version;
    let same = |p: &&Profile| version(p) && p.client == client;
    list.iter()
        .find(|p| same(p) && p.name == q.name)
        .or_else(|| Some(selected).filter(same))
        .or_else(|| list.iter().find(same))
        .or_else(|| Some(selected).filter(version))
        .or_else(|| list.iter().find(version))
        .cloned()
        .map(|mut p| {
            p.client = client;
            p
        })
}

/// The mode the game starts in (`-Djello.mode`): the profile's client. The game's mode screen picks it unless the
/// player chose to remember another.
fn mode_arg(client: Client) -> String {
    format!("-Djello.mode={}", client.mode())
}

/// `-Djello.graphics` only when the profile sets a backend. Without it the game goes by Jello Settings, then by
/// Minecraft's default.
fn graphics_arg(p: &Profile) -> Option<String> {
    p.graphics.map(|g| format!("-Djello.graphics={}", g.arg()))
}

fn env_nonempty(k: &str) -> Option<String> {
    std::env::var(k).ok().map(|v| v.trim().to_string()).filter(|v| !v.is_empty())
}

/// The Credential Manager / Keychain / Secret Service name. `JELLO_SECRETS_SERVICE` gives tests their own.
#[cfg(any(windows, target_os = "macos", target_os = "linux"))]
pub fn keyring() -> jello_auth::KeyringSecretStore {
    jello_auth::KeyringSecretStore::with_service(env_nonempty("JELLO_SECRETS_SERVICE").unwrap_or_else(|| "Jello Launcher".into()))
}

/// Sign-ins outside the one folder. Windows: Credential Manager, as before the folder existed.
#[cfg(windows)]
fn real_secrets(_: &Paths) -> Arc<dyn SecretStore> {
    Arc::new(keyring())
}
/// Mac and Linux: the encrypted secrets.dat in the data folder, as inside the one folder (its key is in the Keychain
/// or the Secret Service). Linux used to keep sign-ins in memory only.
#[cfg(not(windows))]
fn real_secrets(paths: &Paths) -> Arc<dyn SecretStore> {
    Arc::new(jello_auth::FileSecretStore::in_folder(paths.root()))
}

/// Sign-ins still in Credential Manager (Windows) or kept one Keychain item per account by an older Mac launcher
/// move into the folder's secrets.dat (each start: a few lookups). Linux never kept them anywhere but memory.
#[cfg(any(windows, target_os = "macos"))]
fn move_sign_ins(paths: &Paths, accounts: Option<&AccountStore>, to: &dyn SecretStore) {
    let Some(accounts) = accounts else { return };
    let file = network::config::NetFile::new(paths.root());
    let mut servers: Vec<String> = file.servers().into_iter().map(|s| s.url).collect();
    servers.extend(file.server());
    servers.push(network::config::THIS_PC.into());
    servers.dedup();
    let keys: Vec<String> = accounts
        .list()
        .iter()
        .flat_map(|a| {
            let u = network::config::undashed(&a.uuid);
            std::iter::once(a.id.clone()).chain(servers.iter().map(move |s| format!("network:{s}:{u}")))
        })
        .collect();
    match jello_auth::migrate_secrets(&keyring(), to, &keys) {
        Ok(0) => {}
        Ok(n) => eprintln!("moved {n} sign-ins into the Jello folder"),
        Err(e) => eprintln!("sign-ins stay in Credential Manager for now: {e}"),
    }
}
#[cfg(not(any(windows, target_os = "macos")))]
fn move_sign_ins(_: &Paths, _: Option<&AccountStore>, _: &dyn SecretStore) {}

impl Launcher {
    /// `snapshot`: never touch the Credential Manager, and use a temp data folder if `JELLO_HOME` is unset.
    pub fn new(screen: Screen, dev_nav: bool, snapshot: bool) -> Launcher {
        use jello_core::install::{Located, Probe};
        let located = Probe::from_env().locate();
        let base = match &located {
            Located::Env(p) => Paths::new(p),
            _ if snapshot => Paths::new(std::env::temp_dir().join("jello-launcher-snapshot")),
            Located::Folder { root, .. } | Located::Legacy(root) | Located::Fresh(root) => Paths::new(root),
        };
        let one_folder = matches!(located, Located::Folder { .. }) && !snapshot;
        let mut settings = Settings::load(&base);
        // the language pack in the cache is used from the first frame; English until there is one
        let data = crate::jellodata::DataState::new(snapshot);
        if let Some(i) = jello_core::i18n::wanted(&settings.general.language) {
            data.install_cached(i);
        }
        jello_core::i18n::set_language(&settings.general.language);
        // a beta build starts on Beta until the user picks a channel
        settings.updates.follow_build(crate::updater::VERSION);
        // in the one folder, profiles always live in <folder>\profiles (a move brought the others in)
        let game_folder_gone = one_folder && settings.general.game_folder.take().is_some();
        let paths = settings.apply_to(&base);
        let _ = paths.ensure_layout();
        let profiles = ProfileStore::open(&paths).unwrap_or_else(|e| {
            eprintln!("could not open profiles.json: {e}");
            let tmp = Paths::new(std::env::temp_dir().join("jello-launcher-fallback"));
            ProfileStore::open(&tmp).expect("profile store in the temp folder")
        });
        let mock_auth = if cfg!(feature = "mock") { env_nonempty("JELLO_DEV_MOCK_AUTH") } else { None };
        // snapshots and the mock never touch Credential Manager, the Keychain or the Secret Service
        // in the one folder (and always on Mac and Linux), sign-ins are in its secrets.dat
        let secrets: Arc<dyn SecretStore> = if snapshot || mock_auth.is_some() {
            Arc::new(MemorySecretStore::new())
        } else if one_folder {
            Arc::new(jello_auth::FileSecretStore::in_folder(paths.root()))
        } else {
            real_secrets(&paths)
        };
        let accounts = AccountStore::open(paths.accounts_file(), secrets.clone()).map_err(|e| eprintln!("accounts: {e}")).ok();
        if (one_folder || cfg!(target_os = "macos")) && !snapshot && mock_auth.is_none() {
            move_sign_ins(&paths, accounts.as_ref(), secrets.as_ref());
        }
        let media = media::MediaState::new(&paths, snapshot);
        let backend = Backend::new();
        // screenshots never talk to the network (the mock does not either)
        let net = Network::new(&paths, secrets.clone(), (!snapshot).then(|| backend.runtime()));
        let updates_dir = paths.root().join("updates");
        let plugin_changes = PendingChanges::open(&paths);
        let mut l = Launcher {
            screen,
            shown: None,
            jobs: Some(assets::spawn_decoders()),
            assets: None,
            icons: Icons::new(),
            dev_nav,
            runlogs: RunLogStore::new(&paths),
            paths,
            settings,
            profiles,
            accounts,
            secrets,
            dev_offline: env_nonempty("JELLO_DEV_OFFLINE"),
            dev_jar: env_nonempty("JELLO_DEV_JAR").map(PathBuf::from),
            backend,
            play: None,
            notice: None,
            settings_ui: settings::SettingsState::new(),
            logs: logs::LogsState::new(),
            signin: signin::SignInState::new(),
            accounts_open: false,
            sidebar_shown: None,
            versions_open: false,
            version_switch: None,
            move_sheet: None,
            snapshot,
            mock_auth,
            profiles_ui: profiles::ProfilesState::new(),
            mods_ui: mods::ModsState::new(),
            skins: skins::SkinsState::new(),
            wardrobe: wardrobe::WardrobeState::new(),
            media,
            updates: updater::UpdateState::new(updates_dir, snapshot),
            updates_ui: updates::UpdatesUi::new(),
            net,
            faces: faces::Faces::default(),
            friends_ui: friends::FriendsState::default(),
            party_ui: party::PartyUi::default(),
            sync_ui: sync::SyncUi::default(),
            toast: None,
            hidden_by_us: false,
            motion_applied: false,
            autoplay: false,
            autokill: None,
            autoupdate: false,
            running_since: None,
            whats_new_open: false,
            first_frame_done: false,
            install_close_at: None,
            pending_play: None,
            plugin_changes,
            play_menu_open: false,
            located,
            storage: crate::screens::storage::StorageState::default(),
            fonts: crate::fonts::Fonts::default(),
            data,
            found_versions: Vec::new(),
            pending_lang: None,
        };
        if game_folder_gone {
            l.save_settings();
        }
        l.logs.dirty = true;
        l.network_account();
        if !snapshot {
            // switches flipped while a game ran, before the launcher was closed
            l.apply_plugin_changes();
            selfupdate::tidy(&l.updates.dir);
            let skipped = l.settings.updates.skipped_version.clone();
            if let Some(v) = l.updates.restore(skipped.as_deref()) {
                // the helper put the old launcher back: say so, and don't offer that version again by itself
                l.settings.updates.skipped_version = Some(v);
                l.save_settings();
                l.screen = Screen::Updates;
            }
            l.whats_new_open = l.whats_new_due();
            // an install from before the one folder: ask once
            if matches!(l.located, Located::Legacy(_)) && !l.settings.general.one_folder_asked {
                crate::screens::storage::open_first_prompt(&mut l);
            }
        }
        if screen == Screen::Launching && snapshot {
            l.play = Some(Play::demo());
        }
        l.sync_data();
        l
    }

    // ---- the Jello data ----------------------------------------------------------------------------

    /// Read the Jello data's index again in the background (at start, Check now, Mods Refresh), with the pack of
    /// the language wanted (the system's on first start).
    pub fn refresh_data(&mut self, manual: bool) {
        let want = self.pending_lang.clone().unwrap_or_else(|| self.settings.general.language.clone());
        let langs = jello_core::i18n::wanted(&want).map(|i| vec![jello_core::i18n::LANGUAGES[i].tag.to_string()]).unwrap_or_default();
        self.data.refresh(&self.backend, manual, langs);
    }

    /// Hand the add-on lists and pulled versions to the updater.
    fn sync_data(&mut self) {
        let d = &self.data.data;
        self.updates.set_data(d.addon_lists(), d.pulled("client"), d.pulled("launcher"));
    }

    /// Pick a language in the Language sheet (`""` = match this computer): used now when its pack is in, else
    /// downloaded first (board L4) and used once it arrives. False when it can't be downloaded now.
    pub fn pick_language(&mut self, tag: &str) -> bool {
        let ready = jello_core::i18n::wanted(tag).is_none_or(|i| jello_core::i18n::installed(i) || self.data.install_cached(i));
        if ready {
            self.pending_lang = None;
            self.data.lang_failed = None;
            jello_core::i18n::set_language(tag);
            self.settings.general.language = tag.to_string();
            self.save_settings();
            return true;
        }
        let i = jello_core::i18n::wanted(tag).unwrap_or(0);
        if self.snapshot || !self.data.fetch_lang(&self.backend, i) {
            self.data.lang_failed = Some(i);
            self.pending_lang = None;
            return false;
        }
        self.pending_lang = Some(tag.to_string());
        true
    }

    fn pump_data(&mut self) {
        let p = self.data.poll(crate::timefmt::now_ms());
        if p.changed {
            self.sync_data();
        }
        if p.lang_failed.is_some() {
            self.pending_lang = None;
        }
        if let Some(i) = p.lang_ready {
            if let Some(tag) = self.pending_lang.take()
                && jello_core::i18n::wanted(&tag) == Some(i)
            {
                self.settings.general.language = tag;
                if !self.snapshot {
                    self.save_settings();
                }
            }
            jello_core::i18n::set_language(&self.settings.general.language);
        }
        // the version menu: the built-in versions and those a client release was found for
        let found = self.updates.found_versions();
        if found != self.found_versions {
            jello_core::versions::set_found(found.clone());
            self.found_versions = found;
        }
    }

    pub fn selected_profile(&self) -> &Profile {
        self.profiles.selected()
    }

    pub fn save_settings(&mut self) {
        if let Err(e) = self.settings.save(&self.paths) {
            self.notice = Some(Notice { text: format!("Could not save settings: {e}"), error: true, sign_in: false });
        }
    }

    fn who(&self) -> Who {
        if let Some(n) = &self.dev_offline {
            return Who::Offline(n.clone());
        }
        match self.accounts.as_ref().and_then(|a| a.selected()) {
            Some(a) => Who::Account(a.clone()),
            None => Who::None,
        }
    }

    /// Name and subtitle for the sidebar's account card.
    pub fn account_card(&self) -> (String, String) {
        match self.who() {
            Who::Offline(n) => (n, t!("accounts.offline_dev").into()),
            Who::Account(a) => (a.name, self.network_line().unwrap_or_else(|| t!("accounts.microsoft").into())),
            Who::None if self.net.is_mock() => (self.net.state.name.clone(), self.network_line().unwrap_or_else(|| t!("accounts.microsoft").into())),
            Who::None => (t!("accounts.none.title").into(), t!("accounts.none.sub").into()),
        }
    }

    /// "Orbit · Home server", once this account has joined the server in use.
    fn network_line(&self) -> Option<String> {
        if !self.net.joined() {
            return None;
        }
        let s = &self.net.state;
        Some(match s.link {
            network::Link::Online { .. } if s.cfg.privacy.appear_offline => t!("accounts.orbit.hidden").into(),
            network::Link::Online { .. } => match &s.server {
                Some(v) => t!("accounts.orbit.server", server = v.name.as_str()),
                None => t!("accounts.orbit.online").into(),
            },
            network::Link::Connecting => t!("accounts.orbit.connecting").into(),
            _ => t!("accounts.orbit.offline").into(),
        })
    }

    /// Tell Jello Network which account is selected (call after the selection changes).
    pub fn network_account(&mut self) {
        let account = self.accounts.as_ref().and_then(|a| a.selected()).cloned();
        self.net.send(network::Cmd::Account(account));
    }

    pub fn show_toast(&mut self, text: impl Into<String>) {
        self.toast = Some((text.into(), std::time::Instant::now()));
    }

    pub fn game_running(&self) -> bool {
        self.play.as_ref().is_some_and(|p| !matches!(p.phase, Phase::Finished))
    }

    /// What of this profile the game we started has open: its config.json, its mods folder.
    pub fn hold_for(&self, p: &Profile) -> Hold {
        match self.play.as_ref().filter(|x| !matches!(x.phase, Phase::Finished)) {
            Some(play) => Hold {
                config: play.profile_id.as_deref() == Some(p.id.as_str()),
                files: play.mods_dir.as_deref() == Some(self.paths.mods_dir_for(p).as_path()),
            },
            None => Hold::default(),
        }
    }

    /// Write the switches that waited, for every profile whose files are free now. Returns why the selected
    /// profile's plugin switches still wait, if they do (a missing config.json is not news).
    pub fn apply_plugin_changes(&mut self) -> Option<WriteError> {
        let mut why = None;
        for id in self.plugin_changes.profile_ids() {
            let Some(p) = self.profiles.get(&id).cloned() else { continue };
            let hold = self.hold_for(&p);
            let e = self.plugin_changes.apply(&self.paths, &p, hold);
            if id == self.profiles.selected().id {
                why = e.filter(|e| !matches!(e, WriteError::Missing));
            }
        }
        why
    }

    /// A profile as a party sees it.
    pub fn launch_profile_of(p: &Profile) -> LaunchProfile {
        LaunchProfile { name: p.name.clone(), version: p.version.clone(), client: p.client.key().into() }
    }

    pub fn launch_profile(&self) -> LaunchProfile {
        Self::launch_profile_of(self.profiles.selected())
    }

    /// This player's profile for the party's, always one of the party's Minecraft version: a profile's version
    /// only changes when its player changes it (its worlds may not open in another). Same name, client and version,
    /// else the selected profile or any of the same client and version, else the selected or any profile of that
    /// version, started as the party's client this once. `None`: no profile of that version.
    pub fn party_profile(&self, q: &LaunchProfile) -> Option<Profile> {
        party_pick(self.profiles.list(), self.profiles.selected(), q)
    }

    pub fn party_profile_name(&self, q: &LaunchProfile) -> Option<String> {
        self.party_profile(q).map(|p| p.name)
    }

    /// "Make a 26.4.1 profile for this party" (board V7): a fresh profile on the party's version with its client,
    /// selected. The player's other profiles don't change. False when it couldn't be made (a toast says why).
    pub fn make_party_profile(&mut self, q: &LaunchProfile) -> bool {
        let client = Client::from_key(&q.client);
        match self.profiles.create_for_version(&q.name, &q.version, client).map(|p| p.id.clone()) {
            Ok(id) => {
                self.select_profile(&id);
                true
            }
            Err(e) => {
                self.show_toast(jello_core::t!("party.version.create_failed", error = e.to_string()));
                false
            }
        }
    }

    /// Start the party's game: our closest profile, joining the party's server.
    pub fn launch_party(&mut self, p: &Party) {
        if self.game_running() {
            return self.show_toast(t!("launcher.close_game.party"));
        }
        let profile = match &p.profile {
            Some(q) => match self.party_profile(q) {
                Some(p) => p,
                None => return self.show_toast(crate::version_words::party_needs_profile(&q.version)),
            },
            None => self.profiles.selected().clone(),
        };
        let server = p.server.as_ref().map(|s| s.address.clone()).filter(|a| network::safe_address(a));
        self.start_play_with(profile, server, false, false);
    }

    /// "Open in Studio": leave Studio a note (`jello/studio/open.json`) and start that profile.
    pub fn open_in_studio(&mut self, profile_id: &str, id: &str) -> Option<Screen> {
        if self.media.is_mock() {
            self.show_toast(t!("launcher.sample.open"));
            return None;
        }
        if self.game_running() {
            self.show_toast(t!("launcher.close_game.studio"));
            return None;
        }
        let profile = self.profiles.get(profile_id)?.clone();
        let dir = self.paths.profile_dir(&profile.id).join("jello").join("studio");
        let note = serde_json::json!({ "schema": "jello-studio-open/1", "id": id }).to_string();
        let tmp = dir.join("open.json.tmp");
        let written = std::fs::create_dir_all(&dir).and_then(|_| std::fs::write(&tmp, note)).and_then(|_| std::fs::rename(&tmp, dir.join("open.json")));
        if let Err(e) = written {
            self.show_toast(format!("Could not open it: {e}"));
            return None;
        }
        self.start_play_with(profile, None, false, false);
        Some(self.screen)
    }

    /// One-click join: the selected profile, straight onto a friend's server.
    pub fn join_server(&mut self, address: &str) {
        if self.game_running() {
            return self.show_toast(t!("launcher.close_game.join"));
        }
        if !network::safe_address(address) {
            return self.show_toast(t!("launcher.bad_address"));
        }
        self.start_play_with(self.profiles.selected().clone(), Some(address.to_string()), false, false);
    }

    /// The native "pick a mod .jar" dialog, off the UI thread (see `Backend::pick_mod_file`).
    pub fn pick_mod_file(&self) -> std::sync::mpsc::Receiver<Option<PathBuf>> {
        self.backend.pick_mod_file()
    }

    /// Press Play: start the flow and show the Launching screen.
    pub fn start_play(&mut self) {
        let profile = self.profiles.selected().clone();
        self.start_play_with(profile, None, false, false);
    }

    /// "Start in safe mode" (or Shift+Play): this run only, every plugin stays off. Nothing is saved.
    pub fn start_play_safe(&mut self) {
        let profile = self.profiles.selected().clone();
        self.start_play_with(profile, None, false, true);
    }

    /// Start the game. When the release has newer Jello client files for this profile they are put in place
    /// first, on Home (the Play button shows it); `whats_new` asks the game to open its changelog.
    fn start_play_with(&mut self, profile: Profile, server: Option<String>, whats_new: bool, safe: bool) {
        if self.game_running() || self.updates.client.is_some() {
            return;
        }
        // the copy reads the worlds the game would write
        if self.version_switch.is_some() {
            return self.show_toast(jello_core::t!("version.busy"));
        }
        self.play_menu_open = false;
        // anything that waited goes in before the game reads it
        self.apply_plugin_changes();
        // a development jar wins, and sample data never writes into a real mods folder
        if self.dev_jar.is_none() && !self.updates.source.is_demo() {
            let mods = self.paths.mods_dir_for(&profile);
            let mut enabled: Vec<String> = jello_core::BUILTIN_MODS.iter().filter(|b| profile.builtin_enabled(b.key)).map(|b| b.key.to_string()).collect();
            enabled.extend(profile.plugins.iter().filter(|(_, on)| **on).map(|(id, _)| crate::updater::plugin_key(id)));
            let libs = jello_game::GamePaths::new(self.paths.root()).libraries();
            if self.updates.start_client(&profile.version, mods, libs, enabled, self.settings.updates.channel) {
                self.pending_play = Some((profile, server, whats_new, safe));
                self.notice = None;
                return;
            }
        }
        self.launch_now(profile, server, whats_new, safe);
    }

    fn launch_now(&mut self, profile: Profile, server: Option<String>, whats_new: bool, safe: bool) {
        // cloud sync pulls while the game is being checked; the launch waits for it, briefly
        let (synced_tx, synced) = tokio::sync::oneshot::channel();
        self.net.send(network::Cmd::BeforePlay(synced_tx));
        let job = PlayJob {
            paths: self.paths.clone(),
            settings: self.settings.clone(),
            profile: profile.clone(),
            who: self.who(),
            secrets: self.secrets.clone(),
            jello_jar: self.dev_jar.clone(),
            server,
            jvm_args: {
                let mut a = vec![mode_arg(profile.client)];
                a.extend(graphics_arg(&profile));
                a.extend(network::game_args(&self.paths));
                a.extend(plugins::launch_args(&self.paths, &profile, &self.plugin_changes, safe));
                a
            },
            game_args: if whats_new { vec!["--jello-show-whats-new".into()] } else { Vec::new() },
            synced: Some(synced),
        };
        let handle = self.backend.play(job);
        let mut play = Play::new(Some(handle));
        play.mods_dir = Some(self.paths.mods_dir_for(&profile));
        play.profile_id = Some(profile.id);
        play.safe_mode = safe;
        self.play = Some(play);
        self.notice = None;
        self.screen = Screen::Launching;
    }

    /// Stop installing. Dropping the handle ends the task too; nothing more is reported.
    pub fn cancel_play(&mut self) {
        if self.play.as_ref().is_some_and(|p| p.preparing()) {
            if let Some(h) = self.play.as_ref().and_then(|p| p.handle.as_ref()) {
                h.send(Cmd::Cancel);
            }
            self.play = None;
            self.net.send(network::Cmd::Playing(false));
        }
    }

    pub fn force_quit(&mut self) {
        if let Some(h) = self.play.as_ref().filter(|p| p.running()).and_then(|p| p.handle.as_ref()) {
            h.send(Cmd::Kill);
        }
    }

    /// Move profile `id` to Minecraft `to`. Without worlds the version simply changes: every version has its own
    /// mods folder, so nothing of the other version is touched. With worlds, opening one in `to` would update it for
    /// good, so they are kept safe by `how` (off the UI thread), and the player's own jars that say they work on
    /// `to` come along when `bring` is on.
    /// A version picked in the toolbar's version menu or the profile editor. A profile with worlds gets the move
    /// sheet first (a copy or a switch with a backup, board V2); one without just changes, its own mods coming along.
    pub fn pick_version(&mut self, id: &str, to: &str) {
        if self.version_switch.is_some() {
            return self.show_toast(jello_core::t!("version.busy"));
        }
        let Some(p) = self.profiles.get(id).cloned() else { return };
        if p.version == to {
            return;
        }
        let plan = self.move_plan(&p, to);
        if !plan.has_worlds() {
            return self.switch_version(id, to, crate::version_switch::How::Backup, true);
        }
        let copy_name = self.profiles.version_copy(id, to).map(|c| c.name).unwrap_or_default();
        let date = crate::timefmt::iso_date(crate::timefmt::now_ms());
        let not_out = crate::version_switch::not_out_yet(&p, self.updates.addons_for(&p.version), self.updates.addons_for(to));
        self.move_sheet = Some(crate::screens::move_sheet::MoveSheet::new(&p, &plan, copy_name, &date, not_out));
    }

    /// What moving `p` to Minecraft `to` involves: its worlds and sizes, and which of its own jars can come along.
    fn move_plan(&self, p: &Profile, to: &str) -> jello_core::MovePlan {
        let installed = crate::updater::client_files(&self.paths.mods_dir_for(p));
        jello_core::version_move::plan(&self.paths, p, to, &|m| crate::screens::mods::managed(m, &installed))
    }

    pub fn switch_version(&mut self, id: &str, to: &str, how: crate::version_switch::How, bring: bool) {
        use crate::version_switch::{How, SwitchJob};
        if self.version_switch.is_some() {
            return self.show_toast(jello_core::t!("version.busy"));
        }
        let Some(p) = self.profiles.get(id).cloned() else { return };
        if p.version == to {
            return;
        }
        if self.hold_for(&p).config {
            return self.show_toast(jello_core::t!("version.close_game"));
        }
        let plan = self.move_plan(&p, to);
        let bring = if bring { plan.mods_along.clone() } else { Vec::new() };
        if !plan.has_worlds() && bring.is_empty() {
            if let Err(e) = self.profiles.update(id, |p| p.version = to.to_string()) {
                self.show_toast(crate::version_words::switch_failed(&e.to_string()));
            }
            return;
        }
        let copy = match how {
            How::Copy => match self.profiles.version_copy(id, to) {
                Ok(c) => Some(c),
                Err(e) => return self.show_toast(crate::version_words::switch_failed(&e.to_string())),
            },
            How::Backup => None,
        };
        let date = crate::timefmt::iso_date(crate::timefmt::now_ms());
        self.version_switch = Some(SwitchJob::start(self.paths.clone(), &plan, p, how, copy, bring, date));
    }

    /// Take what a finished version switch did: add and select the copy, or change the version. The move sheet
    /// closes; Stop changed nothing, so it says nothing.
    fn pump_version_switch(&mut self) {
        use crate::version_switch::Moved;
        let Some(r) = self.version_switch.as_ref().and_then(|j| j.poll()) else { return };
        let Some(job) = self.version_switch.take() else { return };
        self.move_sheet = None;
        let words = match r {
            Ok(Moved::Copied { profile, mods }) => {
                eprintln!("version: made a {} copy of profile {} as {} ({mods} of its jars along)", job.to, job.from.id, profile.id);
                let new_name = profile.name.clone();
                match self.profiles.insert_after(&job.from.id, profile).map(|p| p.id.clone()).and_then(|nid| self.profiles.select(&nid)) {
                    Ok(()) => crate::version_words::copied(&job.from.name, &job.from.version, &new_name),
                    Err(e) => crate::version_words::switch_failed(&e.to_string()),
                }
            }
            Ok(Moved::Switched { backup, mods }) => match self.profiles.update(&job.from.id, |p| p.version = job.to.clone()) {
                Ok(_) => {
                    eprintln!("version: profile {} plays {} now ({mods} of its jars along)", job.from.id, job.to);
                    crate::version_words::switched(&job.from.name, &job.to, backup.is_some())
                }
                Err(e) => crate::version_words::switch_failed(&e.to_string()),
            },
            Err(jello_core::Error::Stopped) => return,
            Err(e) => crate::version_words::switch_failed(&e.to_string()),
        };
        // a copy or a backup takes space, and a backup is listed in Storage: measure again there
        self.storage.usage = None;
        self.show_toast(words);
    }

    /// Apply whatever the play task reported. Returns window commands (hide, restore, close).
    pub fn pump(&mut self) -> Vec<WindowCmd> {
        let mut cmds = Vec::new();
        self.pump_version_switch();
        self.pump_sign_in();
        self.pump_network();
        self.pump_data();
        self.pump_updates();
        let evs: Vec<Ev> = match self.play.as_ref().and_then(|p| p.handle.as_ref()) {
            Some(h) => h.events.try_iter().collect(),
            None => return cmds,
        };
        for ev in evs {
            let Some(p) = self.play.as_mut() else { break };
            let sign_in_needed = matches!(ev, Ev::SignIn(_));
            match ev {
                Ev::Progress(pr) => {
                    let i = STEPS.iter().position(|s| *s == pr.step).unwrap_or(0);
                    p.cur = p.cur.max(i);
                    p.steps[i] = (pr.done, pr.total);
                }
                Ev::Started { run_id, started_ms } => {
                    p.phase = Phase::Running;
                    self.running_since = Some(std::time::Instant::now());
                    p.cur = 3;
                    p.run_id = Some(run_id.clone());
                    p.started_ms = Some(started_ms);
                    p.lines.clear();
                    self.logs.select_live(run_id);
                    // Jello's report on this run ("Running") is read again
                    self.mods_ui.dirty = true;
                    let open_logs = self.settings.game.open_logs_on_start;
                    if open_logs {
                        self.screen = Screen::Logs;
                    } else if self.screen == Screen::Launching {
                        self.screen = Screen::Home;
                    }
                    match self.settings.general.while_playing {
                        WhilePlaying::Hide => {
                            self.hidden_by_us = true;
                            cmds.push(WindowCmd::Minimize);
                        }
                        WhilePlaying::Close => cmds.push(WindowCmd::Close),
                        WhilePlaying::StayOpen => {}
                    }
                }
                Ev::Line(l) => {
                    if p.lines.len() < MAX_LIVE_LINES {
                        p.lines.push(l);
                    }
                }
                Ev::Exited(f) => {
                    if f.crashed {
                        let t = match (&f.likely_cause, f.crash_report.is_some()) {
                            (Some(c), true) => t!("launcher.crash.cause_report", cause = c.as_str()),
                            (Some(c), false) => t!("launcher.crash.cause", cause = c.as_str()),
                            (None, true) => t!("launcher.crash.report").to_string(),
                            (None, false) => t!("launcher.crash").to_string(),
                        };
                        self.notice = Some(Notice { text: t, error: true, sign_in: false });
                        // Show the crash card; stay put when the user is already reading the live log.
                        if self.screen != Screen::Logs {
                            self.screen = Screen::Updates;
                        }
                    }
                    p.phase = Phase::Finished;
                    self.logs.dirty = true;
                    self.mods_ui.dirty = true;
                    self.net.send(network::Cmd::Playing(false));
                    self.apply_plugin_changes();
                    if std::mem::take(&mut self.hidden_by_us) {
                        cmds.push(WindowCmd::Restore);
                    }
                }
                Ev::Failed(m) | Ev::SignIn(m) => {
                    self.notice = Some(Notice { text: m, error: true, sign_in: sign_in_needed });
                    self.play = None;
                    self.apply_plugin_changes();
                    self.net.send(network::Cmd::Playing(false));
                    if self.screen == Screen::Launching {
                        self.screen = Screen::Home;
                    }
                }
                Ev::Cancelled => {
                    self.play = None;
                    self.apply_plugin_changes();
                    self.net.send(network::Cmd::Playing(false));
                    if self.screen == Screen::Launching {
                        self.screen = Screen::Home;
                    }
                }
            }
        }
        cmds
    }

    fn pump_network(&mut self) {
        for ev in self.net.poll() {
            match ev {
                UiEv::State(_) => {}
                UiEv::Toast(m) => self.show_toast(m),
                UiEv::Launch(p) => self.launch_party(&p),
                UiEv::ProfilesChanged => match ProfileStore::open(&self.paths) {
                    Ok(p) => self.profiles = p,
                    Err(e) => eprintln!("could not read the synced profiles.json: {e}"),
                },
                UiEv::Exported(path) => {
                    self.show_toast(t!("launcher.cloud_saved"));
                    backend::show_in_folder(&path);
                }
                UiEv::Checked(url, c) => {
                    if let Some(s) = self.settings_ui.server.as_mut() {
                        s.checked(&url, c);
                    }
                }
            }
        }
        // real heads for the people Jello Network showed us
        if !self.net.is_mock() && !self.snapshot {
            let s = &self.net.state;
            if let Some(a) = &s.account {
                self.faces.want(a, &s.name);
            }
            for f in &s.friends.friends {
                self.faces.want(&f.uuid, &f.name);
            }
            for r in &s.friends.incoming {
                self.faces.want(&r.from.uuid, &r.from.name);
            }
            for m in s.party.iter().flat_map(|p| &p.members) {
                self.faces.want(&m.uuid, &m.name);
            }
        }
        self.faces.pump(&self.backend);
    }

    /// The toast, on top of whatever screen is showing.
    fn draw_toast(&mut self, ui: &mut Ui) {
        const SHOW: f32 = 4.5;
        let Some((text, at)) = &self.toast else { return };
        // a screenshot has no clock to speak of
        let left = SHOW - if self.snapshot { 0.0 } else { at.elapsed().as_secs_f32() };
        if left <= 0.0 {
            self.toast = None;
            return;
        }
        let text = text.clone();
        ui.layer();
        let sz = ui.size();
        let ts = jello_ui::TextStyle::new(14.0, jello_ui::Color::WHITE);
        let w = (ui.measure(&text, &ts).ceil() + 40.0).min(sz.x - 40.0);
        let r = Rect::new(((sz.x - w) * 0.5).round(), sz.y - 68.0, w, 40.0);
        ui.rect(r, &jello_ui::style::BoxStyle::solid(jello_ui::Color::rgba(12, 24, 38, 0.94)).radius(20.0).shadow(8.0, 24.0, jello_ui::Color::black(0.35)));
        ui.text(Rect::new(r.x + 20.0, r.y, w - 40.0, r.h), &text, &ts.ellipsis());
        ui.request_frame_in(left.min(1.0));
    }

    /// "Copy a player's skin": the lookup runs only because the user pressed the button in the dialog.
    pub fn lookup_skin(&self, name: String) -> std::sync::mpsc::Receiver<Result<crate::mojang::Fetched, String>> {
        self.backend.lookup_skin(name)
    }

    pub fn select_profile(&mut self, id: &str) {
        if self.profiles.select(id).is_ok() {
            self.logs.reset_for_profile();
            self.profiles_ui.open_edit();
        }
    }

    /// Where a sidebar nav click goes. Play, Mods, and Logs when the dev row is shown.
    pub fn nav_target(&self, i: usize) -> Option<Screen> {
        match i {
            0 => Some(if self.play.as_ref().is_some_and(|p| p.preparing()) { Screen::Launching } else { Screen::Home }),
            1 => Some(Screen::Wardrobe),
            2 => Some(Screen::Skins),
            3 => Some(Screen::Shots),
            4 => Some(Screen::Mods),
            5 => Some(Screen::Logs),
            friends::NAV => Some(Screen::Friends),
            party::NAV => Some(Screen::Party),
            sync::NAV => Some(Screen::Sync),
            _ => None,
        }
    }

    fn sidebar_data(&self) -> SidebarData {
        let sel = &self.profiles.selected().id;
        // the profile list names versions once they differ (board V8)
        let list = self.profiles.list();
        let mixed = list.iter().any(|p| p.version != list[0].version);
        let (account, account_sub) = self.account_card();
        SidebarData {
            profiles: self
                .profiles
                .list()
                .iter()
                .map(|p| SidebarProfile {
                    name: p.name.clone(),
                    mode: crate::version_words::sidebar_label(p.client, &p.version, mixed),
                    dot: u32::from_str_radix(p.colour.trim_start_matches('#'), 16).unwrap_or(0x5aa9ff),
                    selected: &p.id == sel,
                })
                .collect(),
            account,
            account_sub,
            friends_badge: match self.net.state.playing_friends() {
                _ if !self.net.joined() => 0,
                0 => self.net.state.friends.incoming.len(),
                n => n,
            },
        }
    }

    /// The shared sidebar. Handles profile selection; returns the screen a nav click asks for.
    pub fn sidebar(&mut self, ui: &mut Ui, active: Option<usize>, animate: bool, new_profile: bool) -> Option<Screen> {
        let data = self.sidebar_data();
        let mark = self.assets.as_ref().map(|a| a.mark(ui.scale()));
        // a newly selected profile (at start, or a new copy at the end of the list) scrolls into view
        let selected = &self.profiles.selected().id;
        let reveal = self.sidebar_shown.as_ref() != Some(selected);
        if reveal {
            self.sidebar_shown = Some(selected.clone());
        }
        let opts = shell::SidebarOpts { active, animate, new_profile, dev_nav: self.dev_nav, data: &data, mark, reveal };
        // the account card's head is the real one once it is known
        let head = self.net.state.account.clone().map(|a| (a, self.net.state.name.clone()));
        let faces = &mut self.faces;
        let SidebarClick { nav, profile, edit, new_profile: new_clicked, account } = shell::sidebar(ui, &self.icons, &opts, |ui, r| {
            head.as_ref().is_some_and(|(uuid, name)| {
                faces.draw(ui, r, 8.0, uuid, name);
                true
            })
        });
        if account {
            self.accounts_open = !self.accounts_open;
        }
        if let Some(i) = profile.or(edit) {
            let id = self.profiles.list()[i].id.clone();
            self.select_profile(&id);
        }
        if new_clicked {
            self.profiles_ui.open_new(self.profiles.list().len());
            return Some(Screen::Profiles);
        }
        if edit.is_some() {
            return Some(Screen::Profiles);
        }
        nav.and_then(|i| self.nav_target(i))
    }

    /// The version pill and bell / gear. Returns its rect and the screen a click asks for.
    pub fn toolbar(&mut self, ui: &mut Ui, animate: bool) -> (Rect, Option<Screen>) {
        let label = format!("Jello {}", self.profiles.selected().version);
        // a blue dot on the bell while a new version waits for the user
        let dot = !self.updates.dismissed && matches!(self.updates.phase, updater::Phase::Available(_) | updater::Phase::Ready { .. });
        let (r, click) = shell::toolbar(ui, &self.icons, animate, &label, dot);
        let mut go = match click {
            ToolbarClick::Settings => Some(Screen::Settings),
            ToolbarClick::News => Some(Screen::Updates),
            ToolbarClick::Version => {
                self.versions_open = !self.versions_open;
                None
            }
            ToolbarClick::None => None,
        };
        if update_overlay::pill(self, ui, r.x, r.y) {
            go = update_overlay::pill_clicked(self).or(go);
        }
        (r, go)
    }

    // ---- Jello 6 auto-update -----------------------------------------------------------------------

    /// `--demo <state>`: sample update states for screenshots (see `UpdateState::demo`).
    pub fn demo_update(&mut self, name: &str) -> bool {
        if crate::screens::storage::demo(self, name) || self.fonts.demo(name) || self.data.demo(name) {
            return true;
        }
        if name == "addons-updated" {
            self.demo_addons_updated();
            return true;
        }
        if let Some(rest) = name.strip_prefix("version-") {
            return self.demo_versions(rest);
        }
        // the launcher can't replace itself (boards P4, P5; with --platform mac|linux)
        if name == "blocked" {
            crate::selfbuild::show_blocked();
            return self.demo_update("update-available");
        }
        // the game running for the selected profile, as a normal run or in safe mode
        if name == "play-running" || name == "play-safe" {
            let profile = self.profiles.selected().clone();
            let mut p = Play::new(None);
            p.phase = Phase::Running;
            p.mods_dir = Some(self.paths.mods_dir_for(&profile));
            p.profile_id = Some(profile.id);
            p.safe_mode = name == "play-safe";
            self.play = Some(p);
            return true;
        }
        if !self.updates.demo(name) {
            return false;
        }
        self.settings.updates.last_checked = Some(crate::timefmt::days_ago_at(crate::timefmt::now_ms(), 0, 9, 12));
        if name == "first-start" {
            self.whats_new_open = true;
        }
        true
    }

    /// `--demo addons-updated` (boards L1, L2): the sample add-on lists, and a Jello data list for 26.4.1 that brings
    /// ViaFabricPlus and ViaFabric, out since Mods was last opened; the data checked a minute ago.
    fn demo_addons_updated(&mut self) {
        let mc = "26.4.1";
        let mut lists = crate::version_switch::sample_lists();
        let Some(all) = lists.iter().find(|r| r.manifest.minecraft == "26.3").and_then(|r| r.addons.clone()) else { return };
        let via = |a: &crate::updater::Addon| matches!(a.id.as_str(), "viafabricplus" | "viafabric" | "viaversion" | "viabackwards");
        // the client release's own list for 26.4.1 has no Via add-ons; the Jello data's list brings them
        let Some(r) = lists.iter_mut().find(|r| r.manifest.minecraft == mc) else { return };
        let Some(own) = r.addons.as_mut() else { return };
        own.mods.retain(|a| !via(a));
        let before: Vec<String> = jello_core::BUILTIN_MODS.iter().filter(|b| !crate::version_switch::switch_not_out(b.key, Some(own))).map(|b| b.key.to_string()).collect();
        let mut list = own.clone();
        list.mods.extend(all.mods.iter().filter(|a| via(a)).cloned());
        for c in lists {
            self.updates.set_target(c);
        }
        let today = crate::timefmt::iso_date(crate::timefmt::now_ms());
        let part = crate::jellodata::Part { kind: "addons".into(), minecraft: mc.into(), client_min: "6.0.0-beta.5".into(), changed: today, ..Default::default() };
        self.data.data.addons.insert(mc.into(), (part, list));
        self.data.demo_checked();
        self.settings.updates.seen_addons.insert(mc.into(), before);
        self.sync_data();
    }

    /// `--demo version-…` (boards V2, V3, V6, V7), with sample add-on lists for every version (26.4.1 without
    /// Baritone, Continuity and ViaFabric): "addons" only the lists; "move" the move sheet for the selected profile;
    /// "copying" its progress, stopped at 1.2 of 2.9 GB; "party" the mock party led by someone else on 26.4.1.
    fn demo_versions(&mut self, which: &str) -> bool {
        for c in crate::version_switch::sample_lists() {
            self.updates.set_target(c);
        }
        let p = self.profiles.selected().clone();
        let Some(to) = jello_core::MINECRAFT_VERSIONS.iter().find(|v| **v != p.version).map(|v| v.to_string()) else { return false };
        match which {
            "addons" => {}
            "move" => {
                self.pick_version(&p.id, &to);
                if let Some(s) = self.move_sheet.as_mut() {
                    s.saves_bytes = 3_113_851_289;
                }
            }
            "copying" => {
                self.version_switch = Some(crate::version_switch::SwitchJob::sample(p.clone(), &to, crate::version_switch::How::Copy, 1_288_490_189, 3_113_851_289));
                let plan = self.move_plan(&p, &to);
                self.move_sheet = Some(crate::screens::move_sheet::MoveSheet::new(&p, &plan, String::new(), "", Vec::new()));
            }
            "party" => {
                let Some(party) = self.net.state.party.as_mut() else { return false };
                if let Some(m) = party.members.iter().find(|m| m.uuid != party.leader) {
                    party.leader = m.uuid.clone();
                }
                if let Some(q) = party.profile.as_mut() {
                    q.version = to;
                }
            }
            _ => return false,
        }
        true
    }

    /// The "Jello 6 is here" card is due: this generation (6.0) has not been seen yet.
    fn whats_new_due(&self) -> bool {
        match &self.settings.updates.seen_version {
            None => true,
            Some(seen) => updater::major_minor(seen) != updater::major_minor(updater::VERSION) && updater::is_newer(updater::VERSION, seen),
        }
    }

    pub fn close_whats_new(&mut self) {
        self.whats_new_open = false;
        if self.settings.updates.seen_version.as_deref() != Some(updater::VERSION) {
            self.settings.updates.seen_version = Some(updater::VERSION.to_string());
            if !self.snapshot {
                self.save_settings();
            }
        }
    }

    /// "See what's new": the game opens its full changelog (`--jello-show-whats-new`).
    pub fn see_whats_new(&mut self) {
        if self.game_running() {
            return self.show_toast(t!("launcher.changelog_in_game"));
        }
        let profile = self.profiles.selected().clone();
        self.start_play_with(profile, None, true, false);
    }

    /// The Jello client version in the selected profile's mods folder, as Play recorded it.
    pub fn installed_client(&mut self) -> Option<String> {
        let mods = self.paths.mods_dir_for(self.profiles.selected());
        self.updates.installed_client(&mods)
    }

    /// Check now (Updates, Settings): also offers a version that was rolled back.
    pub fn check_updates_now(&mut self) {
        self.updates.check(self.settings.updates.channel, true);
        self.refresh_data(true);
    }

    fn pump_updates(&mut self) {
        // the client release shown (and downloaded ahead) is the selected profile's Minecraft version's
        self.updates.view(&self.profiles.selected().version);
        let s = &self.settings.updates;
        let out = self.updates.pump(crate::timefmt::now_ms(), s.skipped_version.as_deref(), s.auto_update);
        if let Some(at) = out.checked_at {
            self.settings.updates.last_checked = Some(at);
            if out.clear_skip {
                self.settings.updates.skipped_version = None;
            }
            if !self.snapshot {
                self.save_settings();
            }
        }
        if let Some(r) = out.client_done
            && let Some((profile, server, whats_new, safe)) = self.pending_play.take()
        {
            let notice = match r {
                // the old files stay and the game still starts
                Err(m) => Some(Notice { text: format!("Couldn't update Jello: {m} The game starts with the files you have."), error: true, sign_in: false }),
                // an add-on that couldn't be fetched: one quiet line, and the game starts without it
                Ok(done) => done.skipped_line().map(|line| Notice { text: line, error: false, sign_in: false }),
            };
            self.launch_now(profile, server, whats_new, safe);
            // after launch_now, which clears the last notice
            if notice.is_some() {
                self.notice = notice;
            }
        }
        if out.install_ready {
            self.install_update();
        }
        // with automatic updates on, the client Play installs next is downloaded quietly too
        if self.settings.updates.auto_update && self.updates.target.is_some() && !self.snapshot {
            let installed = self.installed_client();
            self.updates.prefetch_client(installed.as_deref());
        }
    }

    /// The new launcher was checked once more: hand over to the helper and close.
    fn install_update(&mut self) {
        let updater::Phase::Installing { release, .. } = self.updates.phase.clone() else { return };
        if self.updates.source.is_demo() || self.snapshot {
            self.updates.phase = updater::Phase::Installing { release, step: 2 };
            self.install_close_at = Some(std::time::Instant::now() + std::time::Duration::from_millis(1600));
            return;
        }
        let file = self.updates.dir.join(&release.version).join(&release.launcher.name);
        match selfupdate::start(&self.updates.dir, &file, &release.version, true) {
            Ok(()) => {
                if let Ok(mut q) = self.updates.on_quit.lock() {
                    *q = None;
                }
                self.updates.phase = updater::Phase::Installing { release, step: 2 };
                self.install_close_at = Some(std::time::Instant::now() + std::time::Duration::from_millis(1200));
            }
            Err(e) => {
                eprintln!("update: could not start the helper: {e}");
                self.updates.phase = updater::Phase::Failed(updater::Fail::Download { error: updater::UpdateError::BadData(format!("Jello could not start the installer ({e}).")), release });
            }
        }
    }
}

impl App for Launcher {
    fn init(&mut self, gfx: &mut Gfx) {
        self.assets = Some(self.jobs.take().expect("init once").upload(gfx));
    }

    fn set_waker(&mut self, w: Waker) {
        self.net.set_waker(w.clone());
        self.media.set_waker(w.clone());
        self.updates.set_waker(w.clone());
        self.backend.set_waker(w);
    }

    fn background(&mut self) -> Vec<WindowCmd> {
        self.pump()
    }

    fn file_dropped(&mut self, path: PathBuf) {
        if self.screen == Screen::Skins {
            self.skins.ensure(&self.paths);
            self.skins.import_path(&path);
        }
    }

    fn frame(&mut self, ui: &mut Ui) {
        crate::screens::language::sync(ui);
        self.fonts.frame(ui, &self.backend, self.snapshot);
        // New tags and "Add-on list updated" last one visit to Mods
        if self.screen != Screen::Mods {
            self.mods_ui.visit = None;
        }
        if self.data.lang_busy() {
            ui.request_frame_in(0.1);
        }
        if !self.motion_applied {
            self.motion_applied = true;
            ui.set_reduced_motion(self.settings.general.motion == jello_core::Motion::Reduced);
        }
        if std::mem::take(&mut self.autoplay) {
            self.start_play();
        }
        if !self.first_frame_done {
            self.first_frame_done = true;
            if !self.snapshot {
                // a new launcher on trial tells the helper it started well
                selfupdate::report_started();
                let s = &self.settings.updates;
                self.updates.daily(s.auto_update, s.last_checked, crate::timefmt::now_ms(), s.channel);
                // the Jello data: one small request each start
                self.refresh_data(false);
            }
        }
        if self.autoupdate {
            use crate::updater::Phase;
            match self.updates.phase.clone() {
                Phase::Idle => self.check_updates_now(),
                Phase::Available(r) if self.updates.can_replace_itself() => self.updates.download(r),
                Phase::Ready { .. } => {
                    self.autoupdate = false;
                    self.updates.begin_install();
                }
                Phase::Failed(_) | Phase::UpToDate | Phase::Available(_) => self.autoupdate = false,
                Phase::Checking { .. } | Phase::Downloading { .. } | Phase::Installing { .. } => {}
            }
        }
        if let Some(at) = self.install_close_at {
            let now = std::time::Instant::now();
            if now >= at {
                self.install_close_at = None;
                if self.updates.source.is_demo() || self.snapshot {
                    self.updates.cancel();
                    self.show_toast(t!("launcher.sample.installed"));
                } else {
                    ui.window_cmd(WindowCmd::Close);
                }
            } else {
                ui.request_frame_in((at - now).as_secs_f32());
            }
        }
        if let Some(secs) = std::env::var("JELLO_DEV_AUTOQUIT").ok().and_then(|v| v.parse::<f32>().ok()) {
            // development: close by itself, for scripted update runs
            if ui.time() >= secs {
                ui.window_cmd(WindowCmd::Close);
            } else {
                ui.request_frame_in(0.5);
            }
        }
        for c in self.pump() {
            ui.window_cmd(c);
        }
        if let (Some(secs), Some(t0)) = (self.autokill, self.running_since)
            && t0.elapsed().as_secs_f32() >= secs
        {
            self.autokill = None;
            self.force_quit();
        }
        if self.autokill.is_some() && self.running_since.is_some() {
            ui.request_frame_in(1.0);
        }
        if self.shown != Some(self.screen) {
            self.shown = Some(self.screen);
            ui.restart_entrance();
            self.accounts_open = false;
            self.versions_open = false;
            self.logs.list_t0 = ui.time();
            if self.screen == Screen::Logs {
                self.logs.dirty = true;
            }
            if self.screen == Screen::Mods {
                self.mods_ui.dirty = true;
            }
            if matches!(self.screen, Screen::Skins | Screen::Wardrobe) {
                self.skins.reread();
            }
            if self.screen == Screen::Shots {
                self.media.enter();
            }
            if self.screen == Screen::Updates {
                updates::enter(self);
            }
            if matches!(self.screen, Screen::Home | Screen::Friends | Screen::Party | Screen::Sync | Screen::Settings) {
                self.net.send(network::Cmd::Refresh);
            }
        }
        // the move sheet is modal: what is under it gets no keys, and the pointer only in the top strip (the window
        // buttons)
        let pointer_inside = ui.input.mouse_inside;
        let modal = self.move_sheet.is_some();
        let mut keys = Vec::new();
        if modal {
            ui.input.mouse_inside = pointer_inside && ui.mouse().y < 32.0;
            ui.focus = None;
            keys = std::mem::take(&mut ui.input.keys);
        }
        let go = match self.screen {
            Screen::Home => home::draw(self, ui),
            Screen::Launching => launching::draw(self, ui),
            Screen::Settings => settings::draw(self, ui),
            Screen::Logs => logs::draw(self, ui),
            Screen::SignIn => signin::draw(self, ui),
            Screen::Profiles => profiles::draw(self, ui),
            Screen::Mods => mods::draw(self, ui),
            Screen::Wardrobe => wardrobe::draw(self, ui),
            Screen::Skins => skins::draw(self, ui),
            Screen::Shots => media::draw(self, ui),
            Screen::Updates => updates::draw(self, ui),
            Screen::Join => join::draw(self, ui, friends::NAV),
            Screen::Friends => friends::draw(self, ui),
            Screen::Party => party::draw(self, ui),
            Screen::Sync => sync::draw(self, ui),
            Screen::Trust => trust::draw(self, ui),
        };
        if let Some(s) = go {
            self.screen = s;
        }
        let go = if self.accounts_open { accounts::overlay(self, ui) } else {
            ui.tween(Id::new("accountspop"), 0.0, 0.0, Ease::Linear);
            None
        };
        if let Some(s) = go {
            self.screen = s;
        }
        let tb = shell::toolbar_rect(ui, &format!("Jello {}", self.profiles.selected().version));
        if let Some(s) = update_overlay::draw(self, ui, tb) {
            self.screen = s;
        }
        if self.versions_open {
            crate::screens::version_menu::overlay(self, ui, tb);
        } else {
            ui.tween(Id::new("versionspop"), 0.0, 0.0, Ease::Linear);
        }
        crate::screens::storage::overlay(self, ui);
        ui.input.mouse_inside = pointer_inside;
        if modal {
            ui.input.keys = keys;
        }
        crate::screens::move_sheet::overlay(self, ui);
        if self.updates.client.is_some() || self.updates.busy() {
            ui.request_frame_in(0.25);
        }
        self.draw_toast(ui);
        // snapshots run frames faster than real time; give the sign-in task time to answer
        if self.snapshot && self.signin.busy() {
            std::thread::sleep(std::time::Duration::from_millis(12));
        }
    }
}

pub fn show_in_folder(p: &std::path::Path) {
    backend::show_in_folder(p);
}

#[cfg(test)]
mod tests {
    use super::*;

    fn profile(id: &str, version: &str, client: Client) -> Profile {
        Profile { id: id.into(), name: id.into(), version: version.into(), client, ..Profile::default() }
    }

    #[test]
    fn a_party_never_changes_a_profiles_minecraft_version() {
        let old = profile("old", "26.3", Client::Jello);
        let new_legit = profile("new", "26.4.1", Client::JelloLegit);
        let list = vec![old.clone(), new_legit.clone()];
        let party = |version: &str, client: &str| LaunchProfile { name: "theirs".into(), version: version.into(), client: client.into() };
        // the selected 26.3 profile is never moved to the party's 26.4.1: the 26.4.1 one is used, as the party's client
        let got = party_pick(&list, &old, &party("26.4.1", "jello")).unwrap();
        assert_eq!((got.id.as_str(), got.version.as_str(), got.client), ("new", "26.4.1", Client::Jello));
        // same version and client: as it is
        assert_eq!(party_pick(&list, &old, &party("26.3", "jello")).unwrap().id, "old");
        // no profile of that version: none, so the launcher asks for one instead of retargeting this one
        assert!(party_pick(&list, &old, &party("1.21", "jello")).is_none());
        assert!(party_pick(&[old.clone()], &old, &party("26.4.1", "jello_legit")).is_none());
    }

    #[test]
    fn the_game_is_told_the_profiles_mode() {
        assert_eq!(mode_arg(Client::Jello), "-Djello.mode=jello");
        assert_eq!(mode_arg(Client::JelloLegit), "-Djello.mode=legit");
        assert_eq!(mode_arg(Client::NoAddons), "-Djello.mode=noaddons");
    }

    #[test]
    fn the_graphics_backend_is_passed_only_when_the_profile_sets_one() {
        let mut p = profile("p", "26.4.1", Client::Jello);
        assert_eq!(graphics_arg(&p), None);
        p.graphics = Some(jello_core::Graphics::Vulkan);
        assert_eq!(graphics_arg(&p).as_deref(), Some("-Djello.graphics=vulkan"));
        p.graphics = Some(jello_core::Graphics::OpenGl);
        assert_eq!(graphics_arg(&p).as_deref(), Some("-Djello.graphics=opengl"));
    }

    #[test]
    fn a_party_carries_no_addons_and_an_older_launcher_reads_it_as_jello() {
        let plain = profile("plain", "26.4.1", Client::NoAddons);
        let q = Launcher::launch_profile_of(&plain);
        assert_eq!(q.client, "no_addons");
        let mine = profile("mine", "26.4.1", Client::Jello);
        assert_eq!(party_pick(&[mine.clone()], &mine, &q).unwrap().client, Client::NoAddons);
        let unknown = LaunchProfile { client: "from_the_future".into(), ..q };
        assert_eq!(party_pick(&[mine.clone()], &mine, &unknown).unwrap().client, Client::Jello);
    }
}
