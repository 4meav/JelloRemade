//! The play flow off the UI thread: refresh the account, install what is missing, launch, stream
//! the game's output into the run log, and report back through events.
//!
//! The UI owns a [`PlayHandle`]; it drains [`Ev`]s each frame (and whenever the task calls the
//! window [`Waker`]) and sends [`Cmd`]s to cancel or force quit.
use jello_auth::{AuthConfig, AuthError, Authenticator, SecretStore};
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

    pub fn play(&self, job: PlayJob) -> PlayHandle {
        let (tx, rx) = mpsc::channel();
        let (ctx, crx) = tokio::sync::mpsc::unbounded_channel();
        let out = Out { tx, waker: self.waker.clone() };
        self.rt.spawn(async move {
            match run(job, &out, crx).await {
                Ok(()) => {}
                Err(Stop::Cancelled) => out.send(Ev::Cancelled),
                Err(Stop::Failed(m)) => out.send(Ev::Failed(m)),
            }
        });
        PlayHandle { events: rx, cmds: ctx }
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
        Who::None => Err(Stop::Failed("Sign in with a Microsoft account to play. (Sign-in is not built yet; for development start with JELLO_DEV_OFFLINE=<name>.)".into())),
        Who::Account(a) => {
            let auth = Authenticator::new(AuthConfig::from_env(), job.secrets.clone());
            let s = auth.refresh(a).await.map_err(|e| Stop::Failed(auth_message(&e)))?;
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

async fn run(job: PlayJob, out: &Out, mut cmds: UnboundedReceiver<Cmd>) -> Result<(), Stop> {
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

    // ---- launch ------------------------------------------------------------------------------
    let mut ls = LaunchSpec::new(prepared, auth, profile.effective_memory_mb(&job.settings));
    ls.launcher_name = "Jello".into();
    let args = profile.java_args.as_deref().unwrap_or(&job.settings.java.args);
    ls.extra_jvm_args = args.split_whitespace().map(String::from).collect();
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
