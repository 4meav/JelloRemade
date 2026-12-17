//! The play flow off the UI thread: refresh the account, install what is missing, launch, stream
//! the game's output into the run log, and report back through events.
//!
//! The UI owns a [`PlayHandle`]; it drains [`Ev`]s each frame (and whenever the task calls the
//! window [`Waker`]) and sends [`Cmd`]s to cancel or force quit.
use jello_auth::{Account, AuthConfig, AuthError, Authenticator, SecretStore};
use jello_core::{Paths, Profile, RunLine, RunLogStore, RunOutcome, Settings, WindowMode};
use jello_game::{Auth, ExitInfo, InstallSpec, Installer, JavaChoice, LaunchSpec, LogLine, Progress, launch};
use jello_ui::Waker;
use std::path::PathBuf;
use std::sync::Arc;
use std::sync::mpsc;
use tokio::sync::mpsc::{UnboundedReceiver, UnboundedSender};

/// Who plays.
#[derive(Clone)]
pub enum Who {
    /// `JELLO_DEV_OFFLINE=<name>`.
    Offline(String),
    /// The selected Microsoft account; refreshed right before launch.
    Account(jello_auth::Account),
    None,
}

pub struct PlayJob {
    pub paths: Paths,
    pub settings: Settings,
    pub profile: Profile,
    pub who: Who,
    pub secrets: Arc<dyn SecretStore>,
    /// `JELLO_DEV_JAR`: the Jello mod jar to copy into the mods folder.
    pub jello_jar: Option<PathBuf>,
    /// Join this server on start (a party's, or a friend's).
    pub server: Option<String>,
    /// Extra Java arguments of the launcher's own (where the mod finds Jello Network's settings).
    pub jvm_args: Vec<String>,
    /// Extra game arguments of the launcher's own (`--jello-show-whats-new`).
    pub game_args: Vec<String>,
    /// Signalled when cloud sync has pulled this PC's newer files.
    pub synced: Option<tokio::sync::oneshot::Receiver<()>>,
}

/// What the game process did, in the shape the UI keeps.
#[derive(Clone, Debug)]
pub struct Finished {
    pub crashed: bool,
    pub crash_report: Option<PathBuf>,
    pub likely_cause: Option<String>,
}

pub enum Ev {
    /// Install progress, one of the four Launching steps.
    Progress(Progress),
    /// The game process is running; its run log has begun.
    Started { run_id: String, started_ms: i64 },
    Line(RunLine),
    Exited(Finished),
    /// Nothing was started: a message for Home.
    Failed(String),
    /// Nothing was started because there is no usable sign-in: a message for Home with a "Sign in" button.
    SignIn(String),
    Cancelled,
}

pub enum Cmd {
    /// Stop installing (before the game starts).
    Cancel,
    /// End the game process.
    Kill,
}

pub struct PlayHandle {
    pub events: mpsc::Receiver<Ev>,
    cmds: UnboundedSender<Cmd>,
}

impl PlayHandle {
    pub fn send(&self, c: Cmd) {
        let _ = self.cmds.send(c);
    }
}

pub struct Backend {
    rt: tokio::runtime::Runtime,
    waker: Option<Waker>,
}

impl Backend {
    pub fn new() -> Backend {
        let rt = tokio::runtime::Builder::new_multi_thread().worker_threads(2).enable_all().build().expect("tokio runtime");
        Backend { rt, waker: None }
    }

    pub fn set_waker(&mut self, w: Waker) {
        self.waker = Some(w);
    }

    /// Where Jello Network's task runs.
    pub fn runtime(&self) -> tokio::runtime::Handle {
        self.rt.handle().clone()
    }

    pub fn sign_in(&self, job: SignInJob) -> SignInHandle {
        let (tx, rx) = mpsc::channel();
        let task = self.rt.spawn(sign_in(job, tx, self.waker.clone()));
        SignInHandle { events: rx, task }
    }

    /// Run the native "pick a mod jar" dialog on its own thread (it blocks until the user answers).
    /// The answer comes back on the channel; the window loop is woken so it gets read.
    pub fn pick_mod_file(&self) -> mpsc::Receiver<Option<std::path::PathBuf>> {
        let (tx, rx) = mpsc::channel();
        let waker = self.waker.clone();
        std::thread::spawn(move || {
            let picked = rfd::FileDialog::new().set_title("Add a mod file").add_filter("Mod (.jar)", &["jar"]).pick_file();
            let _ = tx.send(picked);
            if let Some(w) = waker {
                w.wake();
            }
        });
        rx
    }

    /// One Mojang skin lookup (see `mojang.rs`). The caller decides whether to ask; nothing here starts one by itself.
    pub fn lookup_skin(&self, name: String) -> mpsc::Receiver<Result<crate::mojang::Fetched, String>> {
        let (tx, rx) = mpsc::channel();
        let waker = self.waker.clone();
        self.rt.spawn(async move {
            let _ = tx.send(crate::mojang::fetch_skin(&name).await);
            if let Some(w) = waker {
                w.wake();
            }
        });
        rx
    }

    /// Run `f` on the background runtime; the window wakes when its answer is in the receiver.
    pub fn fetch<T: Send + 'static>(&self, f: impl std::future::Future<Output = T> + Send + 'static) -> mpsc::Receiver<T> {
        let (tx, rx) = mpsc::channel();
        let waker = self.waker.clone();
        self.rt.spawn(async move {
            let _ = tx.send(f.await);
            if let Some(w) = waker {
                w.wake();
            }
        });
        rx
    }

    pub fn play(&self, job: PlayJob) -> PlayHandle {
        let (tx, rx) = mpsc::channel();
        let (ctx, crx) = tokio::sync::mpsc::unbounded_channel();
        let out = Out { tx, waker: self.waker.clone() };
        self.rt.spawn(async move {
            match run(job, &out, crx).await {
                Ok(()) => {}
                Err(Stop::Cancelled) => out.send(Ev::Cancelled),
                Err(Stop::Failed(m)) => out.send(Ev::Failed(m)),
                Err(Stop::SignIn(m)) => out.send(Ev::SignIn(m)),
            }
        });
        PlayHandle { events: rx, cmds: ctx }
    }
}

// ---- sign in ---------------------------------------------------------------------------------

/// What the Sign-in screen needs to know. Tokens never leave the task: the refresh token goes straight
/// into the secret store, and only the [`Account`] (name and uuid) comes back.
pub enum SignEv {
    Code { user_code: String, uri: String, expires_in: u64 },
    Done(Account),
    /// An `AuthError::user_message()`, safe to show as it is.
    Failed(String),
}

pub struct SignInJob {
    pub secrets: Arc<dyn SecretStore>,
    /// `JELLO_DEV_MOCK_AUTH` (only with the `mock` feature): the scenario for the local mock server.
    #[cfg_attr(not(feature = "mock"), allow(dead_code))]
    pub mock: Option<String>,
}

/// A running sign-in. Dropping it aborts the task, which is what Cancel does.
pub struct SignInHandle {
    pub events: mpsc::Receiver<SignEv>,
    task: tokio::task::JoinHandle<()>,
}

impl Drop for SignInHandle {
    fn drop(&mut self) {
        self.task.abort();
    }
}

type Guard = Option<Box<dyn std::any::Any + Send>>;

async fn auth_config(job: &SignInJob) -> (AuthConfig, Guard) {
    #[cfg(feature = "mock")]
    if let Some(name) = &job.mock {
        return crate::devmock::config(name).await;
    }
    let _ = job;
    (AuthConfig::from_env(), None)
}

async fn sign_in(job: SignInJob, tx: mpsc::Sender<SignEv>, waker: Option<Waker>) {
    let send = |e: SignEv| {
        let _ = tx.send(e);
        if let Some(w) = &waker {
            w.wake();
        }
    };
    let (config, _server) = auth_config(&job).await;
    let auth = Authenticator::new(config, job.secrets);
    let code = match auth.start_device_code().await {
        Ok(c) => c,
        Err(e) => return send(SignEv::Failed(e.user_message())),
    };
    send(SignEv::Code { user_code: code.user_code.clone(), uri: code.verification_uri.clone(), expires_in: code.expires_in });
    match auth.poll_device_code(&code).await {
        Ok(session) => send(SignEv::Done(Account::from_session(&session))),
        Err(e) => send(SignEv::Failed(e.user_message())),
    }
}

#[derive(Clone)]
struct Out {
    tx: mpsc::Sender<Ev>,
    waker: Option<Waker>,
}

impl Out {
    fn send(&self, e: Ev) {
        let _ = self.tx.send(e);
        if let Some(w) = &self.waker {
            w.wake();
        }
    }
}

enum Stop {
    Cancelled,
    Failed(String),
    SignIn(String),
}

fn fail<E: std::fmt::Display>(prefix: &str) -> impl Fn(E) -> Stop + '_ {
    move |e| Stop::Failed(format!("{prefix}{e}"))
}

/// The message Home shows when an account cannot be used.
fn auth_message(e: &AuthError) -> String {
    match e {
        AuthError::SignInRequired => "Your Microsoft sign-in has expired. Sign in again to play.".into(),
        AuthError::ClientIdNotConfigured => "Microsoft sign-in is not set up in this build yet, so a saved account cannot be used. For development, start with JELLO_DEV_OFFLINE=<name> to play offline.".into(),
        other => other.user_message(),
    }
}

async fn session_auth(job: &PlayJob) -> Result<Auth, Stop> {
    match &job.who {
        Who::Offline(name) => Ok(Auth::offline(name)),
        Who::None => Err(Stop::SignIn("Sign in with a Microsoft account to play.".into())),
        Who::Account(a) => {
            let auth = Authenticator::new(AuthConfig::from_env(), job.secrets.clone());
            let s = auth.refresh(a).await.map_err(|e| match e {
                AuthError::SignInRequired => Stop::SignIn(auth_message(&e)),
                e => Stop::Failed(auth_message(&e)),
            })?;
            Ok(Auth {
                name: s.name.clone(),
                uuid: s.uuid.clone(),
                access_token: s.access_token.clone(),
                // an empty value drops `--xuid` from the command line
                xuid: s.xuid.clone().unwrap_or_default(),
                user_type: "msa".into(),
                client_id: "0".into(),
            })
        }
    }
}

fn level(l: jello_game::Level) -> jello_core::Level {
    use jello_game::Level as G;
    match l {
        G::Trace | G::Debug => jello_core::Level::Debug,
        G::Info => jello_core::Level::Info,
        G::Warn => jello_core::Level::Warn,
        G::Error | G::Fatal => jello_core::Level::Error,
    }
}

/// Game line -> run log line. The source column shows the logger when there is one (Fabric's
/// `(FabricLoader)`), else the thread (`Render thread`).
pub fn run_line(l: &LogLine) -> RunLine {
    RunLine {
        time: l.time.clone().unwrap_or_default(),
        level: level(l.level),
        source: l.logger.clone().or_else(|| l.source.clone()).unwrap_or_default(),
        message: l.message.clone(),
        continuation: l.continuation,
    }
}

fn outcome(x: &ExitInfo) -> RunOutcome {
    RunOutcome { exit_code: x.code, crashed: x.crashed, crash_report: x.crash_report.clone(), likely_cause: x.likely_cause.clone() }
}

/// How long a launch waits for cloud sync. The network being slow or down never stops Play.
const SYNC_WAIT: std::time::Duration = std::time::Duration::from_secs(12);

async fn run(mut job: PlayJob, out: &Out, mut cmds: UnboundedReceiver<Cmd>) -> Result<(), Stop> {
    let synced = job.synced.take();
    let paths = &job.paths;
    let profile = &job.profile;
    let auth = session_auth(&job).await?;

    // ---- install -----------------------------------------------------------------------------
    let mut spec = InstallSpec::new(paths.root(), profile.version.clone(), paths.profile_dir(&profile.id));
    spec.mods_dir = Some(paths.mods_dir_for(profile));
    spec.jello_jar = job.jello_jar.clone();
    if let Some(p) = &job.settings.java.custom_path {
        spec.java = JavaChoice::Custom(p.clone());
    }
    let tx = out.clone();
    let prepare = Installer::prepare(&spec, move |p| tx.send(Ev::Progress(p)));
    tokio::pin!(prepare);
    let prepared = loop {
        tokio::select! {
            r = &mut prepare => break r.map_err(fail("Could not get the game files: "))?,
            c = cmds.recv() => match c {
                Some(Cmd::Cancel) | None => return Err(Stop::Cancelled),
                Some(Cmd::Kill) => {}
            },
        }
    };

    // ---- cloud sync --------------------------------------------------------------------------
    if let Some(synced) = synced {
        let wait = tokio::time::timeout(SYNC_WAIT, synced);
        tokio::pin!(wait);
        loop {
            tokio::select! {
                _ = &mut wait => break,
                c = cmds.recv() => match c {
                    Some(Cmd::Cancel) | None => return Err(Stop::Cancelled),
                    Some(Cmd::Kill) => {}
                },
            }
        }
    }

    // ---- launch ------------------------------------------------------------------------------
    let mut ls = LaunchSpec::new(prepared, auth, profile.effective_memory_mb(&job.settings));
    ls.launcher_name = "Jello".into();
    let args = profile.java_args.as_deref().unwrap_or(&job.settings.java.args);
    // the game's temp files stay in the Jello folder, and what the last run left is cleared first
    let temp = job.paths.temp_dir();
    let _ = std::fs::remove_dir_all(&temp);
    let _ = std::fs::create_dir_all(&temp);
    ls.extra_jvm_args = vec![format!("-Djava.io.tmpdir={}", temp.display())];
    ls.extra_jvm_args.extend(args.split_whitespace().map(String::from));
    ls.extra_jvm_args.extend(job.jvm_args.iter().cloned());
    ls.quick_play_server = job.server.clone();
    ls.extra_game_args.extend(job.game_args.iter().cloned());
    match job.settings.game.window_mode {
        WindowMode::FullScreen => ls.extra_game_args.push("--fullscreen".into()),
        WindowMode::Window => {
            let [w, h] = profile.window_size.unwrap_or([job.settings.game.window_width, job.settings.game.window_height]);
            ls.window = Some((w, h));
        }
    }
    let mut game = launch(&ls).map_err(fail("Could not start the game: "))?;
    let mut writer = RunLogStore::new(paths).begin(&profile.id).map_err(fail("Could not open the run log: "))?;
    let rec = writer.record().clone();
    out.send(Ev::Started { run_id: rec.id.clone(), started_ms: rec.started_ms });

    let mut lines = game.take_lines().expect("lines taken once");
    let mut cmds_open = true;
    loop {
        tokio::select! {
            l = lines.recv() => match l {
                Some(l) => {
                    let line = run_line(&l);
                    let _ = writer.append(&line);
                    out.send(Ev::Line(line));
                }
                None => break,
            },
            c = cmds.recv(), if cmds_open => match c {
                Some(Cmd::Kill) => { let _ = game.kill(); }
                Some(Cmd::Cancel) => {}
                None => cmds_open = false,
            },
        }
    }
    let exit = game.wait().await.map_err(fail("Lost track of the game: "))?;
    let _ = writer.finish(outcome(&exit));
    out.send(Ev::Exited(Finished { crashed: exit.crashed, crash_report: exit.crash_report, likely_cause: exit.likely_cause }));
    Ok(())
}

/// Open an `https://` link in the default browser. Anything else is ignored.
pub fn open_url(url: &str) {
    if !url.starts_with("https://") || url.chars().any(|c| c.is_whitespace() || c == '"') {
        return;
    }
    #[cfg(windows)]
    {
        let _ = std::process::Command::new("rundll32").args(["url.dll,FileProtocolHandler", url]).spawn();
    }
    #[cfg(target_os = "macos")]
    {
        let _ = std::process::Command::new("open").arg(url).spawn();
    }
    #[cfg(not(any(windows, target_os = "macos")))]
    {
        let _ = std::process::Command::new("xdg-open").arg(url).spawn();
    }
}

/// Play a video in the system's player. Only video files: nothing that could run.
pub fn open_video(path: &std::path::Path) {
    let video = path.extension().and_then(|e| e.to_str()).is_some_and(|e| ["mp4", "mov", "webm", "mkv"].iter().any(|v| e.eq_ignore_ascii_case(v)));
    if !video || !path.is_file() {
        return;
    }
    #[cfg(windows)]
    let opener = "explorer";
    #[cfg(target_os = "macos")]
    let opener = "open";
    #[cfg(not(any(windows, target_os = "macos")))]
    let opener = "xdg-open";
    let _ = std::process::Command::new(opener).arg(path).spawn();
}

/// Open the platform file manager with `path` selected (a file) or shown (a folder).
pub fn show_in_folder(path: &std::path::Path) {
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        let mut c = std::process::Command::new("explorer");
        if path.is_file() {
            // explorer wants `/select,<path>` as one argument, and exits with 1 even on success
            c.raw_arg(format!("/select,\"{}\"", path.display()));
        } else {
            c.arg(path);
        }
        let _ = c.spawn();
    }
    #[cfg(target_os = "macos")]
    {
        let _ = std::process::Command::new("open").args(if path.is_file() { vec!["-R"] } else { vec![] }).arg(path).spawn();
    }
    #[cfg(not(any(windows, target_os = "macos")))]
    {
        let dir = if path.is_file() { path.parent().unwrap_or(path) } else { path };
        let _ = std::process::Command::new("xdg-open").arg(dir).spawn();
    }
}
