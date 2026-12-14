//! End-to-end against a local mock of Mojang + Fabric (no internet, nothing real downloaded):
//! install, no-op re-install, then launch a tiny fake "Minecraft" with a real JDK to exercise
//! argument building, log streaming, crash detection, cause mapping and kill.
//!
//!   cargo run -p jello-game --example mock_install --features mock
//!
//! JELLO_TEST_JDK = a JDK home with javac (default: the repo's Temurin 25).
use std::io::Write;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};

use anyhow::{Context, Result, bail};
use jello_game::mock::{MockServer, build_world};
use jello_game::{Auth, Installer, InstallSpec, JavaChoice, LaunchSpec, Level, Progress, Step, launch};

const FAKE_GAME: &str = r#"
import java.io.*;
import java.nio.file.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class FakeGame {
    static String t() { return LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")); }
    public static void main(String[] a) throws Exception {
        List<String> args = Arrays.asList(a);
        String user = args.get(args.indexOf("--username") + 1);
        String dir = args.get(args.indexOf("--gameDir") + 1);
        System.out.println("[" + t() + "] [main/INFO] (FabricLoader) Loading Minecraft 26.3 with Fabric Loader 0.20.1");
        System.out.println("[" + t() + "] [Render thread/INFO]: Setting user: " + user);
        System.out.println("[" + t() + "] [Render thread/INFO]: ARGS " + String.join(" ", a));
        System.out.println("[" + t() + "] [Render thread/INFO]: heap max MB = " + Runtime.getRuntime().maxMemory() / 1024 / 1024);
        System.out.println("[" + t() + "] [Render thread/INFO]: cwd = " + Path.of("").toAbsolutePath());
        System.err.println("WARNING: A restricted method in java.lang.System has been called");
        System.out.println("[" + t() + "] [Render thread/WARN]: Something is a bit off");
        if (args.contains("--hang")) { System.out.println("[" + t() + "] [Render thread/INFO]: Reached the title screen"); Thread.sleep(600_000); }
        if (args.contains("--crash")) {
            System.out.println("[" + t() + "] [Render thread/ERROR]: Exception in render loop");
            Path cr = Path.of(dir, "crash-reports");
            Files.createDirectories(cr);
            String trace = "java.lang.NullPointerException: Cannot invoke \"Object.toString()\"\n"
                + "\tat net.minecraft.client.gui.Gui.render(Gui.java:5)\n"
                + "\tat com.example.coolmod.hud.Hud.draw(Hud.java:44)\n"
                + "\tat net.fabricmc.loader.Knot.main(Knot.java:1)\n";
            Files.writeString(cr.resolve("crash-2026-12-14_00.00.00-client.txt"),
                "---- Minecraft Crash Report ----\n// Whoops\n\nTime: now\nDescription: Rendering screen\n\n" + trace
                + "\nA detailed walkthrough of the error, its code path and all known details is as follows:\n");
            System.err.print("Exception in thread \"Render thread\" " + trace);
            System.exit(1);
        }
        System.out.println("[" + t() + "] [Render thread/INFO]: Stopping!");
    }
}
"#;

fn jdk() -> PathBuf {
    std::env::var_os("JELLO_TEST_JDK")
        .or_else(|| std::env::var_os("JAVA_HOME"))
        .map(PathBuf::from)
        .expect("set JELLO_TEST_JDK or JAVA_HOME to a JDK")
}

fn exe(dir: &Path, name: &str) -> PathBuf {
    dir.join("bin").join(if cfg!(windows) { format!("{name}.exe") } else { name.to_string() })
}

fn zip_of(files: &[(&str, Vec<u8>)]) -> Result<Vec<u8>> {
    let mut buf = std::io::Cursor::new(Vec::new());
    let mut w = zip::ZipWriter::new(&mut buf);
    for (n, d) in files {
        w.start_file(*n, zip::write::SimpleFileOptions::default())?;
        w.write_all(d)?;
    }
    w.finish()?;
    Ok(buf.into_inner())
}

fn compile_fake_game(work: &Path) -> Result<Vec<u8>> {
    std::fs::create_dir_all(work)?;
    std::fs::write(work.join("FakeGame.java"), FAKE_GAME)?;
    let st = std::process::Command::new(exe(&jdk(), "javac"))
        .args(["-d", "."])
        .arg("FakeGame.java")
        .current_dir(work)
        .status()
        .context("running javac")?;
    if !st.success() {
        bail!("javac failed");
    }
    zip_of(&[("FakeGame.class", std::fs::read(work.join("FakeGame.class"))?)])
}

fn print_progress(p: Progress) {
    let unit = if p.step == Step::CheckingFiles { "files" } else { "bytes" };
    println!("  [progress] {:<13} {:>9}/{:<9} {unit} ({:>3.0}%)", format!("{:?}", p.step), p.done, p.total, p.fraction() * 100.0);
}

#[tokio::main]
async fn main() -> Result<()> {
    let root = std::env::var_os("JELLO_HOME")
        .map(PathBuf::from)
        .unwrap_or_else(|| std::env::temp_dir().join(format!("jello-mock-{}", std::process::id())));
    let _ = std::fs::remove_dir_all(&root);
    println!("root: {}", root.display());

    let srv = MockServer::start().await;
    let work = root.join("_work");
    let world = build_world(&srv, "26.3", compile_fake_game(&work)?, "FakeGame");
    println!("mock world: {} libs, {} assets, {} runtime files, {} game bytes, {} java bytes",
        world.library_count, world.asset_count, world.runtime_file_count, world.total_game_bytes, world.total_java_bytes);

    let jello = work.join("sigma-0.1.0.jar");
    std::fs::write(&jello, b"pretend jello mod")?;
    let profile = root.join("profiles/p1");
    let mut spec = InstallSpec::new(&root, "26.3", &profile);
    spec.endpoints = srv.endpoints();
    spec.jello_jar = Some(jello);

    println!("\n1) first install (managed Java from the mock)");
    let last = Arc::new(Mutex::new(None::<Step>));
    let l2 = last.clone();
    Installer::prepare(&spec, move |p| {
        let mut l = l2.lock().unwrap();
        if p.done == p.total || *l != Some(p.step) {
            print_progress(p);
        }
        *l = Some(p.step);
    })
    .await?;
    let reqs_after_install = srv.total_hits();

    println!("\n2) install again: only metadata should be requested");
    srv.reset_hits();
    Installer::prepare(&spec, |_| {}).await?;
    println!("  requests: {} (first install: {reqs_after_install})", srv.total_hits());
    if srv.hits("/client.jar") != 0 || srv.hits("/rt/manifest.json") != 0 {
        bail!("re-downloaded something");
    }

    // The mock's java.exe is junk; run the fake game with a real JDK.
    spec.java = JavaChoice::Custom(jdk());
    let prepared = Installer::prepare(&spec, |_| {}).await?;
    println!("\n3) launch ({})", prepared.java_exe.display());
    // A mod jar so the crash cause can be mapped to a mod id.
    std::fs::write(
        profile.join("mods/coolmod.jar"),
        zip_of(&[("fabric.mod.json", br#"{"id":"coolmod","entrypoints":{"client":["com.example.coolmod.CoolMod"]}}"#.to_vec())])?,
    )?;

    // a) clean exit
    let mut ls = LaunchSpec::new(prepared.clone(), Auth::offline("Dev"), 1536);
    ls.window = Some((1280, 720));
    let mut game = launch(&ls)?;
    let mut n = 0;
    while let Some(l) = game.lines().recv().await {
        n += 1;
        println!("  {} {:<5} {:<14} {}{}", l.time.as_deref().unwrap_or("        "), l.level.as_str(), l.source.as_deref().unwrap_or("-"), if l.continuation { "  | " } else { "" }, l.message);
    }
    let exit = game.wait().await?;
    println!("  -> {exit:?} ({n} lines)");
    assert_eq!(exit.code, Some(0));
    assert!(!exit.crashed);

    // b) crash with a crash report
    let mut ls2 = ls.clone();
    ls2.extra_game_args = vec!["--crash".into()];
    let mut game = launch(&ls2)?;
    let mut errors = 0;
    let mut saw_continuation = false;
    while let Some(l) = game.lines().recv().await {
        if l.level == Level::Error {
            errors += 1;
        }
        saw_continuation |= l.continuation && l.level == Level::Error;
    }
    let exit = game.wait().await?;
    println!("\n4) crash run -> {exit:?} ({errors} error-level lines)");
    assert!(exit.crashed && exit.code == Some(1));
    assert!(exit.crash_report.as_ref().is_some_and(|p| p.exists()));
    assert_eq!(exit.likely_cause.as_deref(), Some("coolmod"));
    assert!(saw_continuation, "stack frames should be continuation lines at Error level");

    // c) kill a hung game
    let mut ls3 = ls.clone();
    ls3.extra_game_args = vec!["--hang".into()];
    let mut game = launch(&ls3)?;
    let mut rx = game.take_lines().unwrap();
    while let Some(l) = rx.recv().await {
        if l.message.contains("title screen") {
            break;
        }
    }
    game.kill()?;
    let exit = game.wait().await?;
    println!("\n5) kill -> {exit:?}");
    assert!(exit.killed && !exit.crashed);

    let _ = std::fs::remove_dir_all(&root);
    println!("\nOK");
    Ok(())
}
