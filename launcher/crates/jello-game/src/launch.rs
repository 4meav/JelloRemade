//! Build the command line from the version JSON, spawn the game, stream its output.
use std::collections::{HashMap, VecDeque};
use std::path::PathBuf;
use std::process::Stdio;
use std::sync::{Arc, Mutex};
use std::time::SystemTime;

use tokio::io::{AsyncBufReadExt, AsyncRead, BufReader};
use tokio::process::{Child, Command};
use tokio::sync::mpsc;
use tokio::task::JoinHandle;

use crate::crash;
use crate::download::sha1_bytes;
use crate::error::{Error, Result};
use crate::install::Prepared;
use crate::log::{LogLine, LogParser};
use crate::rules::{Features, expand_args};

/// Plain auth values; R2's `Session` is mapped onto this by the integrator.
#[derive(Debug, Clone)]
pub struct Auth {
    pub name: String,
    /// Dashless or dashed UUID.
    pub uuid: String,
    pub access_token: String,
    /// Empty = the session has no Xbox user id; `--xuid` is then left out.
    pub xuid: String,
    /// `msa` for a Microsoft account, `legacy` for offline.
    pub user_type: String,
    pub client_id: String,
}

impl Auth {
    /// Offline/dev mode: deterministic UUID from the name, dummy token.
    pub fn offline(name: &str) -> Self {
        let digest = sha1_bytes(format!("OfflinePlayer:{name}").as_bytes());
        let mut b: Vec<u8> = (0..16).map(|i| u8::from_str_radix(&digest[i * 2..i * 2 + 2], 16).unwrap_or(0)).collect();
        b[6] = (b[6] & 0x0f) | 0x30;
        b[8] = (b[8] & 0x3f) | 0x80;
        Self {
            name: name.to_string(),
            uuid: b.iter().map(|x| format!("{x:02x}")).collect(),
            access_token: "0".into(),
            xuid: "0".into(),
            user_type: "legacy".into(),
            client_id: "0".into(),
        }
    }
}

#[derive(Debug, Clone)]
pub struct LaunchSpec {
    pub prepared: Prepared,
    pub auth: Auth,
    /// Maximum heap (`-Xmx`); the initial heap is min(this, 2 GB).
    pub memory_mb: u32,
    pub extra_jvm_args: Vec<String>,
    pub extra_game_args: Vec<String>,
    pub window: Option<(u32, u32)>,
    /// Join this server on start (`--quickPlayMultiplayer`).
    pub quick_play_server: Option<String>,
    pub demo: bool,
    pub launcher_name: String,
    pub launcher_version: String,
}

impl LaunchSpec {
    pub fn new(prepared: Prepared, auth: Auth, memory_mb: u32) -> Self {
        Self {
            prepared,
            auth,
            memory_mb,
            extra_jvm_args: vec![],
            extra_game_args: vec![],
            window: None,
            quick_play_server: None,
            demo: false,
            launcher_name: "Jello".into(),
            launcher_version: env!("CARGO_PKG_VERSION").into(),
        }
    }
}

fn substitute(arg: &str, vars: &HashMap<&str, String>) -> String {
    let mut out = String::with_capacity(arg.len());
    let mut rest = arg;
    while let Some(start) = rest.find("${") {
        out.push_str(&rest[..start]);
        let after = &rest[start + 2..];
        match after.find('}') {
            Some(end) => {
                let key = &after[..end];
                match vars.get(key) {
                    Some(v) => out.push_str(v),
                    None => out.push_str(&rest[start..start + 2 + end + 1]),
                }
                rest = &after[end + 1..];
            }
            None => {
                out.push_str(&rest[start..]);
                rest = "";
            }
        }
    }
    out.push_str(rest);
    out
}

/// Arguments after the java executable: JVM flags, main class, game arguments.
pub fn build_args(spec: &LaunchSpec) -> Vec<String> {
    let p = &spec.prepared;
    let features = Features::default()
        .set("is_demo_user", spec.demo)
        .set("has_custom_resolution", spec.window.is_some())
        .set("is_quick_play_multiplayer", spec.quick_play_server.is_some());
    let (w, h) = spec.window.unwrap_or((854, 480));
    let natives = p.paths.natives(&p.version_id);
    let sep = p.os.classpath_sep();
    let classpath = p.classpath.iter().map(|c| c.to_string_lossy().to_string()).collect::<Vec<_>>().join(sep);

    let mut vars: HashMap<&str, String> = HashMap::new();
    vars.insert("auth_player_name", spec.auth.name.clone());
    vars.insert("auth_uuid", spec.auth.uuid.replace('-', ""));
    vars.insert("auth_access_token", spec.auth.access_token.clone());
    vars.insert("auth_xuid", spec.auth.xuid.clone());
    vars.insert("auth_session", spec.auth.access_token.clone());
    vars.insert("user_type", spec.auth.user_type.clone());
    vars.insert("clientid", spec.auth.client_id.clone());
    vars.insert("version_name", p.version_id.clone());
    vars.insert("version_type", p.version.kind.clone().unwrap_or_else(|| "release".into()));
    vars.insert("game_directory", p.profile_dir.to_string_lossy().to_string());
    vars.insert("assets_root", p.paths.assets().to_string_lossy().to_string());
    vars.insert("game_assets", p.paths.assets().to_string_lossy().to_string());
    vars.insert("assets_index_name", p.asset_index_id.clone());
    vars.insert("natives_directory", natives.to_string_lossy().to_string());
    vars.insert("library_directory", p.paths.libraries().to_string_lossy().to_string());
    vars.insert("classpath_separator", sep.to_string());
    vars.insert("classpath", classpath);
    vars.insert("launcher_name", spec.launcher_name.clone());
    vars.insert("launcher_version", spec.launcher_version.clone());
    vars.insert("resolution_width", w.to_string());
    vars.insert("resolution_height", h.to_string());
    if let Some(s) = &spec.quick_play_server {
        vars.insert("quickPlayMultiplayer", s.clone());
    }

    let xms = spec.memory_mb.min(2048);
    let mut jvm = vec![format!("-Xms{xms}M"), format!("-Xmx{}M", spec.memory_mb)];
    jvm.push("-Dstdout.encoding=UTF-8".into());
    jvm.push("-Dstderr.encoding=UTF-8".into());
    // Mojang's suggested flags, with our heap size instead of theirs.
    jvm.extend(
        expand_args(&p.version.arguments.default_user_jvm, &p.os, &features)
            .into_iter()
            .filter(|a| !a.starts_with("-Xms") && !a.starts_with("-Xmx")),
    );
    jvm.extend(expand_args(&p.version.arguments.jvm, &p.os, &features));
    // Fabric Loader 0.20 reads this system property in FabricLoaderImpl.getModsDirectory0().
    jvm.push(format!("-Dfabric.modsFolder={}", p.mods_dir.display()));
    jvm.extend(spec.extra_jvm_args.iter().cloned());

    let mut args: Vec<String> = jvm.iter().map(|a| substitute(a, &vars)).collect();
    args.push(p.version.main_class.clone());
    args.extend(expand_args(&p.version.arguments.game, &p.os, &features).iter().map(|a| substitute(a, &vars)));
    args.extend(spec.extra_game_args.iter().cloned());
    // A Microsoft session without an Xbox user id (`Auth::xuid` empty) passes no `--xuid` at all.
    let mut i = 0;
    while i + 1 < args.len() {
        if args[i] == "--xuid" && args[i + 1].is_empty() {
            args.drain(i..i + 2);
        } else {
            i += 1;
        }
    }
    args
}

#[derive(Debug, Clone)]
pub struct ExitInfo {
    /// `None` if the process was ended by a signal.
    pub code: Option<i32>,
    /// Non-zero exit (or a fresh crash report) that we did not cause ourselves with `kill`.
    pub crashed: bool,
    /// We stopped it with [`GameProcess::kill`].
    pub killed: bool,
    pub crash_report: Option<PathBuf>,
    /// Mod id (or package) of the first non-Minecraft, non-Fabric frame near the top of the stack.
    pub likely_cause: Option<String>,
}

pub struct GameProcess {
    child: Child,
    lines: Option<mpsc::UnboundedReceiver<LogLine>>,
    readers: Vec<JoinHandle<()>>,
    tail: Arc<Mutex<VecDeque<String>>>,
    started: SystemTime,
    profile_dir: PathBuf,
    mods_dir: PathBuf,
    killed: bool,
}

const TAIL_LINES: usize = 400;

/// Spawn the game. Call from inside a tokio runtime.
pub fn launch(spec: &LaunchSpec) -> Result<GameProcess> {
    let p = &spec.prepared;
    std::fs::create_dir_all(&p.profile_dir)?;
    std::fs::create_dir_all(p.paths.natives(&p.version_id))?;
    let args = build_args(spec);
    let mut cmd = Command::new(&p.java_exe);
    cmd.args(&args)
        .current_dir(&p.profile_dir)
        .stdin(Stdio::null())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped());
    #[cfg(windows)]
    cmd.creation_flags(0x0800_0000); // CREATE_NO_WINDOW
    // Mac and Linux: the game gets its own process group, so Ctrl+C or a closed terminal that ends the launcher
    // does not end the game with it
    #[cfg(unix)]
    cmd.process_group(0);
    let started = SystemTime::now();
    let mut child = cmd.spawn().map_err(|e| Error::Java(format!("starting {}: {e}", p.java_exe.display())))?;

    let (tx, rx) = mpsc::unbounded_channel();
    let tail = Arc::new(Mutex::new(VecDeque::new()));
    let mut readers = Vec::new();
    if let Some(out) = child.stdout.take() {
        readers.push(spawn_reader(out, false, tx.clone(), tail.clone()));
    }
    if let Some(err) = child.stderr.take() {
        readers.push(spawn_reader(err, true, tx, tail.clone()));
    }
    Ok(GameProcess {
        child,
        lines: Some(rx),
        readers,
        tail,
        started,
        profile_dir: p.profile_dir.clone(),
        mods_dir: p.mods_dir.clone(),
        killed: false,
    })
}

fn spawn_reader(
    stream: impl AsyncRead + Unpin + Send + 'static,
    stderr: bool,
    tx: mpsc::UnboundedSender<LogLine>,
    tail: Arc<Mutex<VecDeque<String>>>,
) -> JoinHandle<()> {
    tokio::spawn(async move {
        let mut r = BufReader::new(stream);
        let mut parser = LogParser::new(stderr);
        let mut buf = Vec::new();
        loop {
            buf.clear();
            match r.read_until(b'\n', &mut buf).await {
                Ok(0) | Err(_) => break,
                Ok(_) => {}
            }
            let text = String::from_utf8_lossy(&buf).trim_end_matches(['\r', '\n']).to_string();
            {
                let mut t = tail.lock().unwrap();
                if t.len() >= TAIL_LINES {
                    t.pop_front();
                }
                t.push_back(text.clone());
            }
            let _ = tx.send(parser.push(&text));
        }
    })
}

impl GameProcess {
    pub fn pid(&self) -> Option<u32> {
        self.child.id()
    }

    /// Stream of parsed console lines (stdout and stderr merged). Ends when the game's output closes.
    pub fn lines(&mut self) -> &mut mpsc::UnboundedReceiver<LogLine> {
        self.lines.as_mut().expect("lines() receiver was taken")
    }

    /// Take ownership of the line stream, e.g. to hand it to a UI task while this value waits.
    pub fn take_lines(&mut self) -> Option<mpsc::UnboundedReceiver<LogLine>> {
        self.lines.take()
    }

    /// Ask the OS to end the game; `wait` then reports `killed: true`.
    pub fn kill(&mut self) -> Result<()> {
        self.killed = true;
        self.child.start_kill()?;
        Ok(())
    }

    /// `Some` once the game has exited.
    pub fn try_exited(&mut self) -> Result<Option<i32>> {
        Ok(self.child.try_wait()?.map(|s| s.code().unwrap_or(-1)))
    }

    /// Wait for exit, drain the output, and work out whether and why it crashed.
    pub async fn wait(&mut self) -> Result<ExitInfo> {
        let status = self.child.wait().await?;
        for r in self.readers.drain(..) {
            let _ = r.await;
        }
        let code = status.code();
        let crash_report = crash::find_crash_report(&self.profile_dir, self.started);
        let crashed = !self.killed && (code != Some(0) || crash_report.is_some());
        let likely_cause = if crashed {
            let tail: Vec<String> = self.tail.lock().unwrap().iter().cloned().collect();
            let (report, mods) = (crash_report.clone(), self.mods_dir.clone());
            tokio::task::spawn_blocking(move || crash::likely_cause(report.as_deref(), &tail, &mods))
                .await
                .map_err(|e| Error::Other(e.to_string()))?
        } else {
            None
        };
        Ok(ExitInfo { code, crashed, killed: self.killed, crash_report, likely_cause })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::install::Prepared;
    use crate::model::VersionJson;
    use crate::paths::GamePaths;
    use crate::rules::OsInfo;

    fn prepared() -> Prepared {
        let version: VersionJson = serde_json::from_str(
            r#"{"id":"fabric-loader-0.20.1-26.3","mainClass":"net.fabricmc.loader.impl.launch.knot.KnotClient","type":"release",
            "arguments":{
              "default-user-jvm":[{"value":["-Xms2G","-Xmx4G","-XX:+UseCompactObjectHeaders"]}],
              "jvm":["-Djava.library.path=${natives_directory}/java","-Dminecraft.launcher.brand=${launcher_name}","-cp","${classpath}","-DFabricMcEmu= net.minecraft.client.main.Main "],
              "game":["--username","${auth_player_name}","--uuid","${auth_uuid}","--accessToken","${auth_access_token}","--xuid","${auth_xuid}",
                      "--gameDir","${game_directory}","--assetIndex","${assets_index_name}",
                      {"rules":[{"action":"allow","features":{"has_custom_resolution":true}}],"value":["--width","${resolution_width}","--height","${resolution_height}"]},
                      {"rules":[{"action":"allow","features":{"is_quick_play_multiplayer":true}}],"value":["--quickPlayMultiplayer","${quickPlayMultiplayer}"]}]}}"#,
        )
        .unwrap();
        Prepared {
            paths: GamePaths::new("R"),
            os: OsInfo { name: "windows".into(), arch: "x86_64".into(), version: Some("10.0.26300".into()) },
            mc_version: "26.3".into(),
            version_id: "fabric-loader-0.20.1-26.3".into(),
            version,
            java_exe: "java".into(),
            java_major: Some(25),
            profile_dir: "P".into(),
            mods_dir: "P/mods".into(),
            classpath: vec!["a.jar".into(), "b.jar".into()],
            asset_index_id: "34".into(),
        }
    }

    #[test]
    fn builds_command_line() {
        let mut s = LaunchSpec::new(prepared(), Auth::offline("Steve"), 3072);
        s.window = Some((1280, 720));
        let a = build_args(&s);
        assert_eq!(a[0], "-Xms2048M");
        assert_eq!(a[1], "-Xmx3072M");
        assert!(!a.iter().any(|x| x == "-Xmx4G" || x == "-Xms2G"));
        assert!(a.contains(&"-XX:+UseCompactObjectHeaders".to_string()));
        assert!(a.contains(&"-Dminecraft.launcher.brand=Jello".to_string()));
        let cp = a.iter().position(|x| x == "-cp").unwrap();
        assert_eq!(a[cp + 1], "a.jar;b.jar");
        assert!(a.contains(&"-DFabricMcEmu= net.minecraft.client.main.Main ".to_string()));
        let main = a.iter().position(|x| x == "net.fabricmc.loader.impl.launch.knot.KnotClient").unwrap();
        assert!(main > cp);
        let game = &a[main + 1..];
        assert_eq!(&game[..2], ["--username", "Steve"]);
        assert!(game.windows(2).any(|w| w == ["--width", "1280"]));
        assert!(game.windows(2).any(|w| w == ["--assetIndex", "34"]));
        assert!(!game.contains(&"--quickPlayMultiplayer".to_string()));
        assert!(!a.iter().any(|x| x.contains("${")), "unresolved placeholder: {a:?}");
    }

    #[test]
    fn quick_play_and_extra_args() {
        let mut s = LaunchSpec::new(prepared(), Auth::offline("Steve"), 1024);
        s.quick_play_server = Some("play.example.org".into());
        s.extra_game_args = vec!["--crash".into()];
        let a = build_args(&s);
        assert!(a.windows(2).any(|w| w == ["--quickPlayMultiplayer", "play.example.org"]));
        assert_eq!(a.last().unwrap(), "--crash");
        assert_eq!(a[0], "-Xms1024M");
    }

    #[test]
    fn offline_uuid_is_stable_and_valid() {
        let a = Auth::offline("Steve");
        assert_eq!(a.uuid.len(), 32);
        assert_eq!(a.uuid, Auth::offline("Steve").uuid);
        assert_ne!(a.uuid, Auth::offline("Alex").uuid);
        assert_eq!(&a.uuid[12..13], "3");
    }

    #[test]
    fn unknown_placeholder_is_left_alone() {
        let v = HashMap::new();
        assert_eq!(substitute("a${nope}b${", &v), "a${nope}b${");
    }
}
