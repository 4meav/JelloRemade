//! Small end-to-end run against `JELLO_HOME`:
//! creates a profile, logs a fake run, imports a skin and lists screenshots.
//!
//!     $env:JELLO_HOME = "D:\Projects\SigmaRemade-progress\launcher\home-r4"
//!     cargo run -p jello-core --example smoke

use jello_core::*;

fn png(w: u32, h: u32) -> Vec<u8> {
    let mut out = Vec::new();
    let mut enc = png::Encoder::new(&mut out, w, h);
    enc.set_color(png::ColorType::Rgba);
    enc.set_depth(png::BitDepth::Eight);
    let mut writer = enc.write_header().unwrap();
    writer.write_image_data(&vec![180u8; (w * h * 4) as usize]).unwrap();
    drop(writer);
    out
}

fn main() -> std::result::Result<(), Box<dyn std::error::Error>> {
    let paths = Paths::from_env()?;
    println!("root: {}", paths.root().display());

    let settings = Settings::load(&paths);
    settings.save(&paths)?;
    println!("settings: memory {} MB, while playing {:?}, channel {:?}", settings.game.memory_mb, settings.general.while_playing, settings.updates.channel);

    // Profiles
    let mut profiles = ProfileStore::open(&paths)?;
    let name = format!("Smoke {}", profiles.list().len());
    let id = profiles.create(&name)?.id.clone();
    profiles.update(&id, |p| {
        p.client = Client::JelloLegit;
        p.mods = Sharing::Own;
        p.memory_mb = Some(4096);
    })?;
    profiles.set_builtin_mod(&id, "entity_texture_features", true)?;
    println!("profiles:");
    for p in profiles.list() {
        println!("  {} [{}] {} colour {} mods {:?} memory {} MB", p.id, p.name, p.client.label(), p.colour, p.mods, p.effective_memory_mb(&settings));
    }
    println!("mods folder for {id}: {}", paths.mods_dir_for(profiles.get(&id).unwrap()).display());

    // Run log
    let logs = RunLogStore::new(&paths);
    let mut run = logs.begin(&id)?;
    let lines = [
        ("21:14:02", Level::Info, "main", "Loading Minecraft 26.3 with Fabric Loader 0.18.1"),
        ("21:14:04", Level::Warn, "mixin", "Optional mixin skipped: Iris is not installed"),
        ("21:14:08", Level::Error, "Render thread", "Exception in render loop: java.lang.NullPointerException"),
    ];
    for (time, level, source, message) in lines {
        run.append(&RunLine { time: time.into(), level, source: source.into(), message: message.into(), continuation: false })?;
    }
    let record = run.finish(RunOutcome { exit_code: Some(1), crashed: true, crash_report: Some("crash-reports/crash-smoke.txt".into()), likely_cause: None })?;
    let read = logs.read(&id, &record.id)?;
    let c = LevelCounts::of(&read);
    println!("run {}: {} lines (all {}, warnings {}, errors {}), exit {:?}, crashed {}, {} runs kept for {id}", record.id, read.len(), c.all, c.warnings, c.errors, record.exit_code, record.crashed, logs.list(&id).len());

    // Skin
    let mut skins = SkinLibrary::open(&paths)?;
    let skin = skins.import_bytes(&png(64, 64), "Summer", SkinModel::Slim)?.clone();
    skins.select(&skin.id)?;
    println!("skins: {:?}, worn: {:?}", skins.list().iter().map(|s| format!("{} ({:?})", s.name, s.model)).collect::<Vec<_>>(), skins.selected().map(|s| &s.name));
    match skins.import_bytes(&png(100, 100), "Too big", SkinModel::Classic) {
        Err(e) => println!("100x100 rejected: {e}"),
        Ok(_) => println!("100x100 accepted?!"),
    }

    // Screenshots
    let shots_dir = paths.profile_screenshots_dir(&id);
    std::fs::write(shots_dir.join("2026-12-13_21.42.10.png"), png(1920, 1080))?;
    std::fs::write(shots_dir.join("2026-12-13_21.15.10.png"), png(854, 480))?;
    println!("screenshots (newest first):");
    for s in ScreenshotIndex::scan(&paths, profiles.list()) {
        println!("  {} · {}x{} · {} bytes · {} · mtime {}", s.file_name, s.width.unwrap_or(0), s.height.unwrap_or(0), s.size_bytes, s.profile_name, s.modified_secs);
    }

    // Mod list
    let list = ModList::load(&paths, profiles.get(&id).unwrap())?;
    println!("built-in mods: {}", list.builtin.iter().map(|m| format!("{}={}", m.info.name, if m.enabled { "on" } else { "off" })).collect::<Vec<_>>().join(", "));
    println!("user mods: {}", list.user.len());
    Ok(())
}
