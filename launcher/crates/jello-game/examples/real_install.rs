//! Real install and offline launch against Mojang's and Fabric's servers. Downloads GBs: only run on purpose.
//!
//!   JELLO_HOME=<dir> cargo run -p jello-game --example real_install -- install
//!   JELLO_HOME=<dir> cargo run -p jello-game --example real_install -- launch [seconds-to-keep-it-open]
//!
//! Optional: JELLO_JAVA (use this Java instead of Mojang's runtime), JELLO_JAR (the Jello mod jar),
//! JELLO_FABRIC_API (exact build, else the newest for the version), JELLO_MC (default 26.3), JELLO_MEM (MB, default 4096).
use std::path::PathBuf;
use std::time::Duration;

use anyhow::{Result, bail};
use jello_game::{Auth, FabricApi, InstallSpec, Installer, JavaChoice, LaunchSpec, Progress, Step, launch};

fn main_spec() -> Result<InstallSpec> {
    let Some(root) = std::env::var_os("JELLO_HOME").map(PathBuf::from) else {
        bail!("set JELLO_HOME (never write to the real %APPDATA%)");
    };
    let mc = std::env::var("JELLO_MC").unwrap_or_else(|_| "26.3".into());
    let mut spec = InstallSpec::new(&root, mc, root.join("profiles").join("r3"));
    if let Some(j) = std::env::var_os("JELLO_JAVA") {
        spec.java = JavaChoice::Custom(PathBuf::from(j));
    }
    spec.jello_jar = std::env::var_os("JELLO_JAR").map(PathBuf::from);
    if let Ok(v) = std::env::var("JELLO_FABRIC_API") {
        spec.fabric_api = FabricApi::Version(v);
    }
    Ok(spec)
}

fn mb(b: u64) -> String {
    format!("{:.1} MB", b as f64 / 1_048_576.0)
}

#[tokio::main]
async fn main() -> Result<()> {
    let mode = std::env::args().nth(1).unwrap_or_default();
    let spec = main_spec()?;
    let t0 = std::time::Instant::now();
    let last = std::sync::Mutex::new((None::<Step>, std::time::Instant::now()));
    let progress = move |p: Progress| {
        let mut l = last.lock().unwrap();
        let changed = l.0 != Some(p.step);
        if changed || p.done == p.total || l.1.elapsed() > Duration::from_secs(2) {
            let (d, t) = if p.step == Step::CheckingFiles { (p.done.to_string(), p.total.to_string()) } else { (mb(p.done), mb(p.total)) };
            println!("[{:>6.1}s] {:?}: {d} / {t}", t0.elapsed().as_secs_f32(), p.step);
            *l = (Some(p.step), std::time::Instant::now());
        }
    };
    match mode.as_str() {
        "install" => {
            Installer::prepare(&spec, progress).await?;
            println!("installed in {:.1}s", t0.elapsed().as_secs_f32());
        }
        "launch" => {
            let secs: u64 = std::env::args().nth(2).and_then(|s| s.parse().ok()).unwrap_or(90);
            let prepared = Installer::prepare(&spec, progress).await?;
            let mem: u32 = std::env::var("JELLO_MEM").ok().and_then(|s| s.parse().ok()).unwrap_or(4096);
            let mut game = launch(&LaunchSpec::new(prepared, Auth::offline("JelloDev"), mem))?;
            println!("started pid {:?}", game.pid());
            let mut rx = game.take_lines().unwrap();
            let deadline = tokio::time::sleep(Duration::from_secs(secs));
            tokio::pin!(deadline);
            loop {
                tokio::select! {
                    l = rx.recv() => match l {
                        Some(l) => println!("{} {:<5} {:<14} {}{}", l.time.as_deref().unwrap_or("        "), l.level.as_str(), l.source.as_deref().unwrap_or("-"), if l.continuation { "  | " } else { "" }, l.message),
                        None => break,
                    },
                    _ = &mut deadline => {
                        println!("--- {secs}s up, closing the game");
                        game.kill()?;
                        break;
                    }
                }
            }
            println!("{:?}", game.wait().await?);
        }
        _ => bail!("usage: real_install install | launch [seconds]"),
    }
    Ok(())
}
