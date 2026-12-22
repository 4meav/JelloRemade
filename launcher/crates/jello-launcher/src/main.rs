#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]
//! Jello Launcher: native app. `jello-launcher --snapshot <home|launching|settings|logs|signin|profiles|mods|wardrobe|skins|media|updates|join|friends|party|sync> <out.png> [--size 1280x800]`
//! renders a screen off-screen to a PNG.
mod account_skin;
mod assets;
mod backend;
mod cape_tex;
mod cosmetics;
mod data;
mod jellodata;
#[cfg(feature = "mock")]
mod devmock;
mod firststart;
mod fonts;
mod icons;
mod launcher;
mod mojang;
mod network;
mod relocate;
mod screens;
mod selfbuild;
mod selfupdate;
mod shell;
mod skin_view;
mod shotload;
mod system_bin;
mod timefmt;
mod updater;
mod version_switch;
mod version_words;

use anyhow::{Context, Result, bail};
use jello_ui::{Config, Key, Platform, SnapEvent};
use launcher::{Launcher, Screen};

const HELP: &str = "jello-launcher [--screen home|launching|settings|logs|signin|profiles|mods|wardrobe|skins|media|updates|join|friends|party|sync|trust] [--timing] [--platform windows|mac|linux] [--autoplay] [--autokill secs] [--demo name] [--autoupdate]
jello-launcher --snapshot <home|launching|settings|logs|signin|profiles|mods|wardrobe|skins|media|updates|join|friends|party|sync|trust> <out.png> [--size 1280x800] [--scale 1.0] [--platform windows|mac|linux] [--dev-nav] [--tab n] (Settings tab n, from 0)
  extra snapshot steps, applied in order: --click x,y  --move x,y  --wheel dy  --type text  --key backspace|enter|left|right|esc|escape  --wait secs  --drop file.png  --drag x0,y0,x1,y1
  JELLO_NETWORK_MOCK=1 fills the Jello Orbit screens and Media with sample data (=join: not joined yet).
  --snapshot install <out.png>: the first-start \"Where should Jello live?\" window.
  --lang <tag>: show the launcher in that language (en, de, es, fr, pt-BR, pl, ru, ja, zh-Hans) without saving it. JELLO_SYSTEM_LANG=<tag> stands in for the computer's language.
  --demo storage-move|storage-remove|one-folder: the Move, Remove and \"one folder\" dialogs with sample folders.
  --demo font-downloading|font-failed (with --lang pl|ru|ja|zh-Hans): the Language sheet's line for that language's font. JELLO_FONT_CACHE=<folder> moves the font cache; JELLO_FONT_BASE_URL=http://127.0.0.1:<port> fetches the fonts from a local server (<dir>/<file>).
  JELLO_DEFAULT_HOME, JELLO_LEGACY_HOME, JELLO_START_MENU, JELLO_DESKTOP, JELLO_DOCUMENTS, JELLO_SECRETS_SERVICE: move every place outside the Jello folder (tests). JELLO_DEV_PICK=<folder> answers the folder picker. JELLO_DEV_POSTED_INPUT=1 keeps posted mouse messages inside the window.
  --demo update-checking|update-available|update-downloading|update-ready|update-installing|update-current|update-offline|update-bad|update-rolledback|first-start|play-update|play-waiting|play-running|play-safe (sample update and game states); blocked: with --platform mac|linux, a launcher that can't replace itself
  Jello data (add-on lists, news, notices, language packs): JELLO_DATA_URL=<index url> or file:<folder> moves the index; JELLO_DATA_CACHE=<folder> moves the cache (snapshots read it only when named). --demo addons-updated|lang-downloading|lang-offline: board L1/L2 and the Language sheet's download states.
  JELLO_FAKE_UPDATE=available|current|offline|baddownload: sample update source. JELLO_UPDATE_API=http://127.0.0.1:<port>: a local fake release.
  JELLO_DEV_AUTOQUIT=secs closes the window after that long; JELLO_UPDATE_FAIL_START=1 makes a new launcher on trial never report (rollback test).
  Internal: --finish <plan.json> (the Move / Remove helper), --delete-download <pid> <exe>, --apply-update <pid> <new> <target> <updates dir> <version> [--no-start] (the update helper), --update-probe";

fn xy(v: &str) -> Result<(f32, f32)> {
    let (x, y) = v.split_once(',').context("expected x,y")?;
    Ok((x.parse()?, y.parse()?))
}

fn main() -> Result<()> {
    jello_ui::platform::attach_parent_console();
    let all: Vec<String> = std::env::args().skip(1).collect();
    // the update helper and the probe run without a window
    if all.first().map(String::as_str) == Some("--apply-update") {
        std::process::exit(selfupdate::run_helper(&all[1..]));
    }
    if all.first().map(String::as_str) == Some("--update-probe") {
        selfupdate::report_started();
        return Ok(());
    }
    // the Move / Remove helper (relocate.rs)
    if all.first().map(String::as_str) == Some("--finish") {
        std::process::exit(relocate::run_finish(&all[1..]));
    }
    let mut all = all;
    // started from the Jello folder by the downloaded launcher: delete that one once it has closed
    if all.first().map(String::as_str) == Some("--delete-download") && all.len() >= 3 {
        if let Ok(pid) = all[1].parse() {
            relocate::delete_download_later(pid, std::path::PathBuf::from(&all[2]));
        }
        all.drain(..3);
    }
    let mut args = all.into_iter();
    let mut snapshot: Option<(String, String)> = None;
    let (mut size, mut scale) = ((1280u32, 800u32), 1.0f32);
    let mut platform = jello_ui::app::default_platform();
    let (mut timing, mut dev_nav) = (false, None);
    let mut events = Vec::new();
    let mut start = Screen::Home;
    let mut screen_given = false;
    let mut autoplay = false;
    let mut autokill: Option<f32> = None;
    let mut lookup: Option<String> = None;
    let mut demo: Option<String> = None;
    let mut autoupdate = false;
    let mut lang: Option<String> = None;
    let mut tab: Option<usize> = None;
    while let Some(a) = args.next() {
        let mut val = || args.next().context("missing value");
        match a.as_str() {
            "--snapshot" => snapshot = Some((val()?, val()?)),
            "--size" => {
                let v = val()?;
                let (w, h) = v.split_once('x').context("--size WxH")?;
                size = (w.parse()?, h.parse()?);
            }
            "--scale" => scale = val()?.parse()?,
            "--platform" => {
                platform = match val()?.as_str() {
                    "mac" => Platform::Mac,
                    "linux" => Platform::Linux,
                    "windows" => Platform::Windows,
                    p => bail!("unknown platform {p}"),
                };
                selfbuild::show_as(match platform {
                    Platform::Mac => "macos",
                    Platform::Linux => "linux",
                    Platform::Windows => "windows",
                });
            }
            "--timing" => timing = true,
            "--lang" => lang = Some(val()?),
            "--tab" => tab = Some(val()?.parse()?),
            "--dev-nav" => dev_nav = Some(true),
            // development: press Play by itself on the first frame (for end-to-end checks without a mouse)
            "--autoplay" => autoplay = true,
            // development: Force quit the game this many seconds after it started
            "--autokill" => autokill = Some(val()?.parse()?),
            "--screen" => {
                start = Screen::parse(&val()?).context("--screen home|launching|settings|logs|signin|profiles|mods|wardrobe|skins|media|updates|join|friends|party|sync")?;
                screen_given = true;
            }
            // development: one Mojang skin lookup, printed, then exit (this is the only way a lookup runs outside the dialog)
            "--dev-lookup" => lookup = Some(val()?),
            "--drop" => events.push(SnapEvent::Drop(val()?.into())),
            "--drag" => {
                let v = val()?;
                let n: Vec<f32> = v.split(',').map(|p| p.parse()).collect::<Result<_, _>>().context("--drag x0,y0,x1,y1")?;
                let [x0, y0, x1, y1] = n[..] else { bail!("--drag x0,y0,x1,y1") };
                events.push(SnapEvent::Drag(x0, y0, x1, y1));
            }
            // development: start the Updates screen in a given state (update-available, update-error, ...)
            "--demo" => demo = Some(val()?),
            // development: check for an update, then download it, by itself (demo update source)
            "--autoupdate" => autoupdate = true,
            "--click" => {
                let (x, y) = xy(&val()?)?;
                events.push(SnapEvent::Click(x, y));
            }
            "--move" => {
                let (x, y) = xy(&val()?)?;
                events.push(SnapEvent::Move(x, y));
            }
            "--wheel" => events.push(SnapEvent::Wheel(val()?.parse()?)),
            "--type" => events.push(SnapEvent::Type(val()?)),
            "--wait" => events.push(SnapEvent::Wait(val()?.parse()?)),
            "--key" => events.push(SnapEvent::Key(match val()?.as_str() {
                "backspace" => Key::Backspace,
                "esc" => Key::Escape,
                "enter" => Key::Enter,
                "left" => Key::Left,
                "right" => Key::Right,
                "escape" => Key::Escape,
                k => bail!("unknown key {k}"),
            })),
            "--help" | "-h" => {
                println!("{HELP}");
                return Ok(());
            }
            other => bail!("unknown argument {other}\n{HELP}"),
        }
    }
    // the first-start window follows the computer (or --lang); the launcher reads its settings
    jello_core::i18n::set_language(lang.as_deref().unwrap_or(""));
    if let Some(name) = lookup {
        let rt = tokio::runtime::Builder::new_current_thread().enable_all().build()?;
        match rt.block_on(mojang::fetch_skin(&name)) {
            Ok(f) => println!("ok: {} slim={} png={} bytes", f.name, f.slim, f.png.len()),
            Err(e) => println!("error: {e}"),
        }
        return Ok(());
    }
    let cfg = Config { title: "Jello Launcher".into(), size: (1280.0, 800.0), min_size: (960.0, 600.0), platform, report_timing: timing, icon_resource: Some(assets::ICON_RESOURCE) };
    if let Some((screen, out)) = snapshot {
        if screen == "install" {
            let mut f = firststart::FirstStart::new(std::path::PathBuf::from("C:\\Users\\Nova\\AppData\\Local\\Jello"), true);
            jello_ui::snapshot(&cfg, &mut f, size, scale, &events, 2.0, std::path::Path::new(&out))?;
            println!("wrote {out}");
            return Ok(());
        }
        let s = Screen::parse(&screen).with_context(|| format!("unknown screen {screen}"))?;
        let mut l = Launcher::new(s, dev_nav.unwrap_or(false), true);
        if let Some(t) = tab {
            l.settings_ui.tab = t;
        }
        if let Some(t) = &lang {
            // its pack from the Jello data's cache (snapshots: only from a JELLO_DATA_CACHE named)
            if let Some(i) = jello_core::i18n::wanted(t) {
                l.data.install_cached(i);
            }
            jello_core::i18n::set_language(t);
        }
        if let Some(d) = &demo
            && !l.demo_update(d)
        {
            bail!("unknown --demo {d}");
        }
        jello_ui::snapshot(&cfg, &mut l, size, scale, &events, 2.0, std::path::Path::new(&out))?;
        println!("wrote {out}");
        return Ok(());
    }
    // no Jello folder yet: "Where should Jello live?" first
    if !screen_given && demo.is_none()
        && let jello_core::install::Located::Fresh(default) = jello_core::install::Probe::from_env().locate()
    {
        return jello_ui::run(cfg, firststart::FirstStart::new(default, false));
    }
    let mut l = Launcher::new(start, dev_nav.unwrap_or(true), false);
    if let Some(t) = &lang {
        // its pack from the Jello data's cache (snapshots: only from a JELLO_DATA_CACHE named)
        if let Some(i) = jello_core::i18n::wanted(t) {
            l.data.install_cached(i);
        }
        jello_core::i18n::set_language(t);
    }
    if !screen_given && l.needs_sign_in() {
        // first run: no account and no development account
        l.enter_sign_in(Screen::Home);
    }
    if let Some(d) = &demo
        && !l.demo_update(d)
    {
        bail!("unknown --demo {d}");
    }
    l.autoplay = autoplay;
    l.autoupdate = autoupdate;
    l.autokill = autokill;
    let on_quit = l.updates.on_quit.clone();
    let updates_dir = l.updates.dir.clone();
    let r = jello_ui::run(cfg, l);
    // quitting with an update ready installs it (without starting the launcher again)
    if let Some((file, version)) = on_quit.lock().ok().and_then(|mut q| q.take())
        && let Err(e) = selfupdate::start(&updates_dir, &file, &version, false)
    {
        eprintln!("update: could not start the helper on quit: {e}");
    }
    r
}
