//! Settings: six tabs of rows. The controls read and write `jello_core::Settings` and save as you go.
use crate::data;
use crate::launcher::{Launcher, Screen};
use crate::network::Cmd;
use crate::shell::{self, Wall};
use jello_core::i18n::fmt;
use jello_core::{Glass, MEMORY_MAX_MB, MEMORY_MIN_MB, MEMORY_STEP_MB, Motion, UpdateChannel, WhilePlaying, WindowMode};
use jello_ui::style;
use jello_ui::widgets::{self, ButtonKind, Tab, TabsLook};
use jello_core::t;
use jello_ui::{Align, BoxStyle, Color, Ease, Id, Rect, TextStyle, Ui, vec2};

pub struct SettingsState {
    pub tab: usize,
    /// "Delete" on the Network tab was pressed once.
    confirm_delete: bool,
    /// The list of add-ons and credits is open (Updates "See list", About "Credits and licences").
    addons_open: bool,
    /// The Orbit server sheet (Orbit > Server > Change).
    pub server: Option<crate::screens::orbit_server::Sheet>,
    /// The Language sheet (General > Language).
    pub language: bool,
}

impl SettingsState {
    pub fn new() -> Self {
        SettingsState { tab: 0, confirm_delete: false, addons_open: false, server: None, language: false }
    }
}

enum Kind {
    Seg(Vec<&'static str>, usize),
    Toggle(bool),
    Text(String),
    /// Value with - and + buttons.
    Stepper(String),
    Button(&'static str),
    /// A signed-in account: Use (unless it is the selected one) and Sign out.
    Account(bool),
    /// Two buttons, each with its own change key.
    Two([(&'static str, &'static str); 2]),
    /// A value, and a button with its own change key left of it when there is something to do.
    Value(String, Option<(&'static str, &'static str)>),
    /// A value with a chevron: the row opens a sheet.
    Open(String),
}

struct Row {
    key: String,
    name: String,
    hint: String,
    kind: Kind,
    /// The hint is a warning (amber).
    warn: bool,
}

fn row(key: &str, name: &str, hint: impl Into<String>, kind: Kind) -> Row {
    Row { key: key.into(), name: name.into(), hint: hint.into(), kind, warn: false }
}

/// Orbit's first row: the server in use, and Change (or Add server).
fn server_row(l: &Launcher) -> Row {
    use crate::network::config::Safety;
    let title = t!("settings.orbit.server.title");
    match &l.net.state.server {
        None => row(
            "n-srv",
            title,
            t!("settings.orbit.server.sub_none"),
            Kind::Value(t!("settings.orbit.server.none").into(), Some(("n-srv", t!("settings.orbit.server.add")))),
        ),
        Some(s) if s.from_env => row("n-srv", title, t!("settings.orbit.server.sub_env", name = "JELLO_NETWORK_URL"), Kind::Value(s.name.clone(), None)),
        Some(s) if s.safety == Safety::Unencrypted => Row {
            warn: true,
            ..row("n-srv", title, t!("settings.orbit.server.sub_unencrypted"), Kind::Value(s.name.clone(), Some(("n-srv", t!("settings.orbit.server.change")))))
        },
        Some(s) => row("n-srv", title, t!("settings.orbit.server.sub"), Kind::Value(s.name.clone(), Some(("n-srv", t!("settings.orbit.server.change"))))),
    }
}

/// The launcher's version and build (boards P4, P5); a copy that can't replace itself says why instead.
fn launcher_row(l: &Launcher, button: Option<(&'static str, &'static str)>) -> Row {
    use crate::selfbuild::{self, Blocked};
    let build = selfbuild::shown();
    let ver = crate::updater::short(&l.updates.current);
    let name = t!("updates.stream.launcher");
    match selfbuild::shown_blocked() {
        None => row("ver", name, t!("settings.updates.launcher.sub", platform = build.platform_line()), Kind::Value(ver, button)),
        Some(Blocked::Flatpak) => row("ver", name, build.platform_line(), Kind::Value(ver, None)),
        Some(b) => {
            let (title, mv) = if build.os == "macos" {
                (t!("settings.updates.launcher.cant_update"), t!("settings.updates.launcher.move_mac"))
            } else {
                (t!("settings.updates.launcher.cant_replace"), t!("settings.updates.launcher.move"))
            };
            Row { warn: true, ..row("ver", title, selfbuild::blocked_sentence(b, build.os), Kind::Value(ver, Some(("l-move", mv)))) }
        }
    }
}

/// "Last checked today at 09:12 · Launcher 6.0 beta 2 is ready": the same "Last checked" sentences as the
/// Updates screen, and what that check found.
fn check_hint(l: &Launcher) -> String {
    use crate::timefmt;
    use crate::updater::{Phase, short};
    let now = timefmt::now_ms();
    let when = match l.settings.updates.last_checked {
        Some(ms) if timefmt::day_number(now) == timefmt::day_number(ms) => t!("updates.last_checked.today", time = timefmt::clock(ms)),
        Some(ms) if timefmt::day_number(now) - timefmt::day_number(ms) == 1 => t!("updates.last_checked.yesterday", time = timefmt::clock(ms)),
        Some(ms) => t!("updates.last_checked.on", when = timefmt::run_label(ms, now)),
        None => t!("updates.last_checked.never").into(),
    };
    let what = match &l.updates.phase {
        Phase::Checking { .. } => t!("settings.updates.check.checking").to_string(),
        Phase::Ready { release, .. } => t!("settings.updates.check.ready", version = short(&release.version)),
        Phase::Downloading { release, .. } => t!("settings.updates.check.downloading", version = short(&release.version)),
        // the launcher, the client and the Jello data were all looked at (board L1)
        Phase::UpToDate if l.data.last.is_some_and(|(_, ok)| ok) => return t!("settings.updates.check.all", when = when),
        Phase::UpToDate => t!("settings.updates.check.nothing_new").to_string(),
        Phase::Failed(crate::updater::Fail::Check(_)) => t!("settings.updates.check.failed").to_string(),
        _ => match l.updates.newer() {
            Some(r) => t!("settings.updates.check.available", version = short(&r.version)),
            None if l.settings.updates.last_checked.is_some() => t!("settings.updates.check.nothing_new").to_string(),
            None => return when,
        },
    };
    format!("{when} · {what}")
}

/// "Updated today: ViaFabricPlus and ViaFabric are out for 26.4.1." when the Jello data's add-on list is the one in
/// use for Minecraft `mc` (board L1): which add-ons it has that the client release's own list doesn't.
fn addons_changed(l: &Launcher, mc: &str) -> Option<String> {
    if !l.updates.data_addons_used(mc) {
        return None;
    }
    let (part, list) = l.data.data.addons.get(mc)?;
    let when = crate::timefmt::updated_label(&part.changed, crate::timefmt::now_ms()).unwrap_or_else(|| t!("data.updated.recently").into());
    let own: Vec<&str> = l.updates.release_addons_for(mc).map(|a| a.mods.iter().map(|m| m.id.as_str()).collect()).unwrap_or_default();
    // by name: the add-ons with a switch of their own in Mods (ViaFabric, not the ViaVersion it brings), else all
    let added: Vec<&crate::updater::Addon> = list.mods.iter().filter(|m| !own.contains(&m.id.as_str())).collect();
    let switched: Vec<&str> = added.iter().filter(|m| m.switch.as_deref() == Some(m.id.as_str())).map(|m| m.title.as_str()).collect();
    let new: Vec<&str> = if switched.is_empty() { added.iter().map(|m| m.title.as_str()).collect() } else { switched };
    let gone = own.iter().filter(|id| !list.mods.iter().any(|m| m.id == **id)).count();
    Some(match new.as_slice() {
        [] if gone > 0 => t!("settings.updates.addons.updated_gone", when = when, count = gone, minecraft = mc),
        [] => t!("settings.updates.addons.updated", when = when),
        [one] => t!("settings.updates.addons.updated_new", when = when, names = *one, count = 1, minecraft = mc),
        [rest @ .., last] => t!("settings.updates.addons.updated_new", when = when, names = t!("list.and", first = rest.join(t!("list.sep")), last = *last), count = new.len(), minecraft = mc),
    })
}

/// "Sodium, Lithium and 7 more".
fn addon_names(l: &Launcher) -> Option<String> {
    let mc = &l.updates.target.as_ref()?.manifest.minecraft;
    let mods = &l.updates.addons_for(mc)?.mods;
    Some(match mods.as_slice() {
        [] => return None,
        [a] => a.title.clone(),
        [a, b] => t!("list.and", first = a.title.as_str(), last = b.title.as_str()),
        [a, b, rest @ ..] => t!("settings.updates.addons.more", names = [a.title.as_str(), b.title.as_str()].join(t!("list.sep")), count = rest.len()),
    })
}

/// About's launcher line, for the system it runs on (or the `--platform` it shows).
fn about_launcher() -> &'static str {
    match crate::selfbuild::shown().os {
        "macos" => t!("settings.about.launcher.sub.mac"),
        "linux" => t!("settings.about.launcher.sub.linux"),
        _ => t!("settings.about.launcher.sub"),
    }
}

/// "Starts hidden in the tray"; a Mac has the menu bar.
fn autostart_sub() -> &'static str {
    if crate::selfbuild::shown().os == "macos" { t!("settings.general.autostart.sub.mac") } else { t!("settings.general.autostart.sub") }
}

fn rows(l: &Launcher, tab: usize, installed: Option<&str>) -> Vec<Row> {
    let s = &l.settings;
    let short = crate::updater::short;
    let mc = l.updates.target.as_ref().map_or_else(|| l.selected_profile().version.clone(), |r| r.manifest.minecraft.clone());
    let client_value = installed.map_or(t!("updates.versions.not_installed").to_string(), short);
    match tab {
        0 => vec![
            row(
                "while",
                t!("settings.general.while.title"),
                t!("settings.general.while.sub"),
                Kind::Seg(vec![t!("settings.general.while.hide"), t!("settings.general.while.close"), t!("settings.general.while.stay_open")], s.general.while_playing as usize),
            ),
            row(
                "glass",
                t!("settings.general.glass.title"),
                t!("settings.general.glass.sub"),
                Kind::Seg(vec![t!("settings.general.glass.clear"), t!("settings.general.glass.tinted")], s.general.glass as usize),
            ),
            row(
                "motion",
                t!("settings.general.motion.title"),
                t!("settings.general.motion.sub"),
                Kind::Seg(vec![t!("settings.general.motion.full"), t!("settings.general.motion.reduced")], s.general.motion as usize),
            ),
            row("autostart", t!("settings.general.autostart.title"), autostart_sub(), Kind::Toggle(s.general.start_with_computer)),
            row(
                "lang",
                t!("settings.general.language.title"),
                if s.general.language.is_empty() { t!("settings.general.language.sub.system") } else { t!("settings.general.language.sub.set") },
                Kind::Open(jello_core::i18n::language().native.into()),
            ),
        ],
        1 => vec![
            row("memory", t!("settings.game.memory.title"), t!("settings.game.memory.sub"), Kind::Stepper(fmt::gb(s.game.memory_mb as f64 / 1024.0))),
            row(
                "window",
                t!("settings.game.window.title"),
                t!("settings.game.window.sub"),
                Kind::Seg(vec![t!("settings.game.window.window"), t!("settings.game.window.full_screen")], s.game.window_mode as usize),
            ),
            row("size", t!("settings.game.size.title"), t!("settings.game.size.sub"), Kind::Text(format!("{} × {}", s.game.window_width, s.game.window_height))),
            row("logs", t!("settings.game.logs.title"), t!("settings.game.logs.sub"), Kind::Toggle(s.game.open_logs_on_start)),
        ],
        2 => vec![
            row("java", "Java", t!("settings.java.java.sub"), Kind::Text(t!("settings.java.java.value", version = 25))),
            row(
                "jargs",
                t!("settings.java.args.title"),
                t!("settings.java.args.sub"),
                Kind::Text(if s.java.args.is_empty() { t!("settings.java.args.default").into() } else { s.java.args.clone() }),
            ),
            row(
                "jown",
                t!("settings.java.own.title"),
                t!("settings.java.own.sub"),
                Kind::Text(s.java.custom_path.as_ref().map_or(t!("settings.java.own.choose").into(), |p| p.display().to_string())),
            ),
        ],
        3 => {
            let mut v = Vec::new();
            if let Some(n) = &l.dev_offline {
                // development only (JELLO_DEV_OFFLINE): stays in English
                v.push(row("dev", n, "Offline development account (JELLO_DEV_OFFLINE)", Kind::Text("In use".into())));
            }
            if let Some(a) = &l.accounts {
                for acc in a.list() {
                    let selected = l.dev_offline.is_none() && a.selected().is_some_and(|x| x.id == acc.id);
                    let hint = if selected { t!("settings.accounts.sub_playing") } else { t!("settings.accounts.sub") };
                    v.push(row(&format!("acc:{}", acc.id), &acc.name, hint, Kind::Account(selected)));
                }
            }
            if v.iter().all(|r| r.key == "dev") {
                v.push(row("add", t!("settings.accounts.none.title"), t!("settings.accounts.sub"), Kind::Button(t!("settings.accounts.sign_in"))));
            } else {
                v.push(row("add", t!("settings.accounts.add.title"), t!("settings.accounts.add.sub"), Kind::Button(t!("settings.accounts.add.button"))));
            }
            v
        }
        4 => {
            use crate::updater::Phase;
            let lbtn = match &l.updates.phase {
                Phase::Ready { .. } => Some(("l-restart", t!("updates.button.restart"))),
                Phase::Available(_) | Phase::Failed(crate::updater::Fail::Download { .. }) => Some(("l-download", t!("updates.button.download"))),
                _ => None,
            };
            let client_hint = if let Some((v, need)) = &l.updates.client_needs {
                t!("settings.updates.client.needs", minecraft = mc.as_str(), version = short(v), launcher = short(need))
            } else if let Some(r) = l.updates.client_waiting(installed) {
                t!("settings.updates.client.next_play", minecraft = mc.as_str(), version = short(&r.version))
            } else {
                t!("settings.updates.client.at_play", minecraft = mc.as_str())
            };
            let addons = match (addons_changed(l, &mc), addon_names(l)) {
                (Some(c), _) => c,
                (None, Some(n)) => t!("settings.updates.addons.sub_named", names = n),
                (None, None) => t!("settings.updates.addons.sub").into(),
            };
            vec![
                row("auto", t!("settings.updates.auto.title"), t!("settings.updates.auto.sub"), Kind::Toggle(s.updates.auto_update)),
                row(
                    "channel",
                    t!("updates.versions.channel"),
                    t!("settings.updates.channel.sub"),
                    Kind::Seg(vec![t!("updates.channel.stable"), t!("updates.channel.beta")], s.updates.channel as usize),
                ),
                row("checknow", t!("updates.check_now"), check_hint(l), Kind::Button(t!("updates.check_now"))),
                launcher_row(l, lbtn),
                row("cver", t!("updates.versions.client"), client_hint, Kind::Value(client_value, None)),
                row("addons", t!("settings.updates.addons.title"), addons, Kind::Button(t!("settings.updates.addons.button"))),
                row("whatsnew", t!("updates.whats_new"), t!("settings.updates.whats_new.sub"), Kind::Button(t!("settings.updates.whats_new.button"))),
                row("trust", t!("settings.updates.trust.title"), t!("settings.updates.trust.sub"), Kind::Button(t!("settings.updates.trust.button"))),
            ]
        }
        5 if l.net.state.server.is_none() && !l.net.is_mock() => vec![
            server_row(l),
            row("netjoin", "Jello Orbit", t!("settings.orbit.join.sub"), Kind::Text(t!("settings.orbit.join.add_server_first").into())),
        ],
        5 if !l.net.joined() => vec![server_row(l), row("netjoin", "Jello Orbit", t!("settings.orbit.join.sub"), Kind::Button(t!("settings.orbit.join.button")))],
        5 => {
            let p = l.net.state.cfg.privacy;
            let delete = if l.settings_ui.confirm_delete { t!("settings.orbit.data.delete_confirm") } else { t!("settings.orbit.data.delete") };
            vec![
                server_row(l),
                row("n-offline", t!("settings.orbit.offline.title"), t!("settings.orbit.offline.sub"), Kind::Toggle(p.appear_offline)),
                row("n-server", t!("settings.orbit.show_server.title"), t!("settings.orbit.show_server.sub"), Kind::Toggle(p.show_server)),
                row("n-position", t!("settings.orbit.position.title"), t!("settings.orbit.position.sub"), Kind::Toggle(p.share_position)),
                row("n-cosmetics", t!("settings.orbit.cosmetics.title"), t!("settings.orbit.cosmetics.sub"), Kind::Toggle(p.show_cosmetics)),
                row("n-sync", t!("settings.orbit.sync.title"), t!("settings.orbit.sync.sub"), Kind::Toggle(l.net.state.cfg.sync.enabled)),
                row("n-data", t!("settings.orbit.data.title"), t!("settings.orbit.data.sub"), Kind::Two([("n-export", t!("settings.orbit.data.download")), ("n-delete", delete)])),
                row("n-leave", t!("settings.orbit.leave.title"), t!("settings.orbit.leave.sub"), Kind::Button(t!("settings.orbit.leave.button"))),
            ]
        }
        _ => vec![
            row("ver2", t!("updates.stream.launcher"), about_launcher(), Kind::Text(short(crate::updater::VERSION))),
            row("cver2", t!("updates.versions.client"), t!("settings.about.client.sub", minecraft = mc.as_str()), Kind::Text(client_value)),
            row("credits", t!("settings.about.credits.title"), t!("settings.about.credits.sub"), Kind::Button(t!("settings.about.credits.button"))),
        ],
    }
}

/// How much of a row `w` wide the control on its right takes, as `draw` lays it out.
fn control_w(ui: &mut Ui, kind: &Kind, w: f32) -> f32 {
    let value = |ui: &mut Ui, v: &str, st: &TextStyle, max: f32| ui.measure(v, st).min(max);
    match kind {
        // as `widgets::segmented` measures it
        Kind::Seg(opts, _) => opts.iter().map(|o| ui.measure(o, &TextStyle::new(13.0, Color::WHITE)).ceil() + 24.0).sum::<f32>() + 6.0,
        Kind::Toggle(_) => 40.0,
        Kind::Text(v) => value(ui, v, &TextStyle::new(14.0, Color::WHITE), (w * 0.38).max(120.0)),
        Kind::Stepper(_) => 140.0,
        Kind::Account(selected) => {
            let out = widgets::button_width(ui, t!("settings.accounts.sign_out"), 18.0);
            if *selected { out } else { out + 8.0 + widgets::button_width(ui, t!("settings.accounts.use"), 18.0) }
        }
        Kind::Two(buttons) => buttons.iter().map(|(_, label)| widgets::button_width(ui, label, 18.0)).sum::<f32>() + 8.0,
        Kind::Button(label) => widgets::button_width(ui, label, 18.0),
        Kind::Value(v, button) => {
            let b = button.map_or(0.0, |(_, label)| crate::screens::updates::btn_w(ui, label, false) + 16.0);
            b + value(ui, v, &TextStyle::new(15.0, Color::WHITE).weight(700), (w * 0.3).max(120.0))
        }
        Kind::Open(v) => 18.0 + value(ui, v, &TextStyle::new(14.0, Color::WHITE), (w * 0.38).max(120.0)),
    }
}

enum Change {
    Seg(usize),
    Toggle(bool),
    Step(i32),
    Click,
}

/// The Network tab: the choices live with Jello Network, not in the launcher's settings file.
fn apply_network(l: &mut Launcher, key: &str, c: Change) -> Option<Screen> {
    let mut p = l.net.state.cfg.privacy;
    if key != "n-delete" {
        l.settings_ui.confirm_delete = false;
    }
    match (key, c) {
        ("netjoin", Change::Click) => return Some(Screen::Join),
        ("n-srv", Change::Click) => {
            crate::screens::orbit_server::open(l);
            return None;
        }
        ("n-offline", Change::Toggle(on)) => p.appear_offline = on,
        ("n-server", Change::Toggle(on)) => p.show_server = on,
        ("n-position", Change::Toggle(on)) => p.share_position = on,
        ("n-cosmetics", Change::Toggle(on)) => p.show_cosmetics = on,
        ("n-sync", Change::Toggle(on)) => {
            let mut s = l.net.state.cfg.sync;
            s.enabled = on;
            l.net.send(Cmd::SetSync(s));
            return None;
        }
        ("n-export", Change::Click) => {
            let to = l.paths.root().join("exports").join(format!("jello-orbit-{}.zip", crate::timefmt::day_number(crate::timefmt::now_ms())));
            l.net.send(Cmd::Export(to));
            return None;
        }
        ("n-delete", Change::Click) => {
            if std::mem::replace(&mut l.settings_ui.confirm_delete, true) {
                l.settings_ui.confirm_delete = false;
                l.net.send(Cmd::Leave { delete: true });
            }
            return None;
        }
        ("n-leave", Change::Click) => {
            l.net.send(Cmd::Leave { delete: false });
            return None;
        }
        _ => return None,
    }
    l.net.send(Cmd::SetPrivacy(p));
    None
}

fn apply(l: &mut Launcher, ui: &mut Ui, key: &str, c: Change) {
    let s = &mut l.settings;
    match (key, c) {
        ("while", Change::Seg(i)) => s.general.while_playing = [WhilePlaying::Hide, WhilePlaying::Close, WhilePlaying::StayOpen][i],
        ("glass", Change::Seg(i)) => s.general.glass = [Glass::Clear, Glass::Tinted][i],
        ("motion", Change::Seg(i)) => {
            s.general.motion = [Motion::Full, Motion::Reduced][i];
            ui.set_reduced_motion(i == 1);
        }
        ("autostart", Change::Toggle(on)) => s.general.start_with_computer = on,
        ("memory", Change::Step(d)) => {
            s.game.memory_mb = (s.game.memory_mb as i64 + d as i64 * MEMORY_STEP_MB as i64).clamp(MEMORY_MIN_MB as i64, MEMORY_MAX_MB as i64) as u32
        }
        ("window", Change::Seg(i)) => s.game.window_mode = [WindowMode::Window, WindowMode::FullScreen][i],
        ("logs", Change::Toggle(on)) => s.game.open_logs_on_start = on,
        ("channel", Change::Seg(i)) => s.updates.choose([UpdateChannel::Stable, UpdateChannel::Beta][i]),
        ("auto", Change::Toggle(on)) => s.updates.auto_update = on,
        ("checknow", Change::Click) => {
            l.check_updates_now();
            return;
        }
        ("l-restart", Change::Click) => {
            l.updates.begin_install();
            return;
        }
        ("l-download", Change::Click) => {
            if let Some(r) = l.updates.newer().cloned() {
                l.updates.download(r);
            }
            return;
        }
        ("l-move", Change::Click) => {
            if l.snapshot {
                return;
            }
            let r = crate::relocate::move_home(l.paths.root(), &crate::relocate::ShortcutDirs::from_env()).and_then(|next| crate::relocate::start_launcher(&next, None));
            match r {
                Ok(()) => l.storage.close_for_handover(),
                Err(e) => l.show_toast(t!("settings.updates.launcher.move_failed", error = e.to_string())),
            }
            return;
        }
        ("addons" | "credits", Change::Click) => {
            l.settings_ui.addons_open = true;
            return;
        }
        (k, Change::Click) if k.starts_with("signout:") => {
            l.remove_account(&k["signout:".len()..]);
            return;
        }
        (k, Change::Click) if k.starts_with("use:") => {
            l.select_account(&k["use:".len()..]);
            return;
        }
        ("add", Change::Click) => {
            l.enter_sign_in(Screen::Settings);
            return;
        }
        ("lang", Change::Click) => {
            l.settings_ui.language = true;
            return;
        }
        _ => return,
    }
    l.save_settings();
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Flat);
    let mut go = l.sidebar(ui, None, false, true);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);
    shell::page_title(ui, t!("settings.title"), t!("settings.subtitle"));

    let tabs: Vec<Tab> = data::settings_tabs().into_iter().map(Tab::new).collect();
    if let Some(i) = widgets::pill_tabs(ui, Id::new("stabs"), vec2(262.0, 96.0), &tabs, l.settings_ui.tab, TabsLook::SETTINGS) {
        l.settings_ui.tab = i;
        if i == data::STORAGE_TAB {
            // measure again each time the tab is opened
            l.storage.usage = None;
        }
    }
    let page = l.settings_ui.tab;
    if page == data::STORAGE_TAB {
        crate::screens::storage::page(l, ui, 262.0, 152.0);
        shell::window_chrome(ui, tb);
        return go;
    }
    let installed = l.installed_client();
    let rows = rows(l, page, installed.as_deref());
    let n = rows.len();
    let card_w = 740.0;
    let inner_w = card_w - 50.0;
    // each row: the width left of its control (24 px apart), and its hint's wrapped height when it is too long
    // for one line; such a row grows
    let fit: Vec<(f32, Option<(f32, f32)>)> = rows
        .iter()
        .map(|row| {
            let text_w = inner_w - control_w(ui, &row.kind, inner_w) - 24.0;
            let st = TextStyle::new(12.0, Color::WHITE);
            let wrap = st.wrap().top();
            let wrapped = (ui.measure(&row.hint, &st) > text_w).then(|| (ui.text_height(&row.hint, &wrap, 10_000.0).1, ui.text_height(&row.hint, &wrap, text_w).1));
            (text_w, wrapped)
        })
        .collect();
    let row_h: Vec<f32> = fit.iter().map(|(_, w)| 60.0 + w.map_or(0.0, |(one, all)| (all - one).ceil())).collect();
    let h = 2.0 + 16.0 + row_h.iter().sum::<f32>() + n as f32 - 1.0;
    let card = Rect::new(262.0, 152.0, card_w, h);
    let mut changes: Vec<(String, Change)> = Vec::new();
    let chevron = l.icons.chevron_right.clone();
    let xf = ui.rise(12.0, 0.0, 0.5, Ease::SPRING);
    ui.with_xf(xf, |ui| {
        ui.rect(card, &style::glass(24.0));
        let inner = card.pad(25.0, 9.0, 25.0, 9.0);
        let mut y = inner.y;
        for (i, row) in rows.iter().enumerate() {
            let r = Rect::new(inner.x, y, inner.w, row_h[i]);
            y += r.h + 1.0;
            let last = i == n - 1;
            let (text_w, wrapped) = fit[i];
            ui.text(Rect::new(r.x, r.y + 11.0, text_w, 20.0), &row.name, &TextStyle::new(15.0, Color::WHITE).ellipsis());
            let hint_c = if row.warn { Color::hex(0xffd28a) } else { Color::white(0.7) };
            match wrapped {
                None => {
                    ui.text(Rect::new(r.x, r.y + 33.0, text_w, 16.0), &row.hint, &TextStyle::new(12.0, hint_c).ellipsis());
                }
                // the first line where a one-line hint sits, the rest below it
                Some((one, all)) => {
                    ui.text(Rect::new(r.x, r.y + 33.0 + (16.0 - one) * 0.5, text_w, all), &row.hint, &TextStyle::new(12.0, hint_c).wrap().top());
                }
            }
            if !last {
                ui.rect(Rect::new(r.x, r.y + r.h, r.w, 1.0), &BoxStyle::solid(Color::white(0.12)));
            }
            let (right, cy) = (r.right(), r.y + (r.h * 0.5).round());
            let id = Id::new("srow").with((page, i));
            match &row.kind {
                Kind::Seg(opts, sel) => {
                    let mut s = *sel;
                    if widgets::segmented(ui, id, right, cy, opts, &mut s) {
                        changes.push((row.key.clone(), Change::Seg(s)));
                    }
                }
                Kind::Toggle(on) => {
                    let mut v = *on;
                    if widgets::toggle(ui, id, Rect::new(right - 40.0, cy - 11.0, 40.0, 22.0), &mut v) {
                        changes.push((row.key.clone(), Change::Toggle(v)));
                    }
                }
                Kind::Text(v) => {
                    let w = (r.w * 0.38).max(120.0);
                    ui.text(Rect::new(right - w, r.y, w, r.h), v, &TextStyle::new(14.0, Color::white(0.85)).align(Align::Right).ellipsis());
                }
                Kind::Stepper(v) => {
                    let plus = Rect::new(right - 30.0, cy - 15.0, 30.0, 30.0);
                    let minus = Rect::new(plus.x - 8.0 - 30.0 - 64.0 - 8.0, cy - 15.0, 30.0, 30.0);
                    if widgets::button(ui, id.with("minus"), minus, "−", ButtonKind::Soft).clicked {
                        changes.push((row.key.clone(), Change::Step(-1)));
                    }
                    ui.text(Rect::new(minus.right(), r.y, 80.0, r.h), v, &TextStyle::new(14.0, Color::white(0.9)).align(Align::Center));
                    if widgets::button(ui, id.with("plus"), plus, "+", ButtonKind::Soft).clicked {
                        changes.push((row.key.clone(), Change::Step(1)));
                    }
                }
                Kind::Account(selected) => {
                    let id_part = row.key.trim_start_matches("acc:");
                    let (sign_out, use_it) = (t!("settings.accounts.sign_out"), t!("settings.accounts.use"));
                    let w = widgets::button_width(ui, sign_out, 18.0);
                    let out = Rect::new(right - w, cy - 17.0, w, 34.0);
                    if widgets::button(ui, id.with("out"), out, sign_out, ButtonKind::Soft).clicked {
                        changes.push((format!("signout:{id_part}"), Change::Click));
                    }
                    if !selected {
                        let uw = widgets::button_width(ui, use_it, 18.0);
                        if widgets::button(ui, id.with("use"), Rect::new(out.x - 8.0 - uw, cy - 17.0, uw, 34.0), use_it, ButtonKind::Glass).clicked {
                            changes.push((format!("use:{id_part}"), Change::Click));
                        }
                    }
                }
                Kind::Two(buttons) => {
                    let mut right = right;
                    for (k, (key, label)) in buttons.iter().enumerate().rev() {
                        let w = widgets::button_width(ui, label, 18.0);
                        right -= w;
                        if widgets::button(ui, id.with(k), Rect::new(right, cy - 17.0, w, 34.0), label, ButtonKind::Soft).clicked {
                            changes.push((key.to_string(), Change::Click));
                        }
                        right -= 8.0;
                    }
                }
                Kind::Button(label) => {
                    let w = widgets::button_width(ui, label, 18.0);
                    if widgets::button(ui, id, Rect::new(right - w, cy - 17.0, w, 34.0), label, ButtonKind::Soft).clicked {
                        changes.push((row.key.clone(), Change::Click));
                    }
                }
                Kind::Value(v, button) => {
                    let mut x = right;
                    if let Some((key, label)) = button {
                        let w = crate::screens::updates::btn_w(ui, label, false);
                        x -= w;
                        if crate::screens::updates::btn(ui, id.with("b"), Rect::new(x, cy - 18.0, w, 36.0), None, label, true) {
                            changes.push((key.to_string(), Change::Click));
                        }
                        x -= 16.0;
                    }
                    let w = (r.w * 0.3).max(120.0);
                    ui.text(Rect::new(x - w, r.y, w, r.h), v, &TextStyle::new(15.0, Color::WHITE).weight(700).align(Align::Right).ellipsis());
                }
                Kind::Open(v) => {
                    let resp = ui.interact(id, r);
                    let hv = ui.hover_t(id, resp.hovered);
                    let w = (r.w * 0.38).max(120.0);
                    ui.text(Rect::new(right - 18.0 - w, r.y, w, r.h), v, &TextStyle::new(14.0, Color::white(0.85 + 0.15 * hv)).align(Align::Right).ellipsis());
                    ui.icon(&chevron, Rect::new(right - 12.0, r.y, 12.0, r.h), 11.0, Color::white(0.7 + 0.3 * hv));
                    if resp.clicked {
                        changes.push((row.key.clone(), Change::Click));
                    }
                }
            }
        }
    });
    if page == UPDATES_TAB {
        data_card(l, ui, card);
    }
    for (k, c) in changes {
        if k == "trust" {
            go = Some(Screen::Trust);
        } else if k == "whatsnew" {
            crate::screens::updates::enter(l);
            go = Some(Screen::Updates);
        } else if k.starts_with("n-") || k == "netjoin" {
            go = apply_network(l, &k, c).or(go);
        } else {
            apply(l, ui, &k, c);
        }
    }
    if l.settings_ui.addons_open {
        addons_card(l, ui);
    }
    if l.settings_ui.server.is_some() {
        crate::screens::orbit_server::draw(l, ui);
    }
    if l.settings_ui.language {
        crate::screens::language::sheet(l, ui);
    }
    shell::window_chrome(ui, tb);
    go
}

/// Settings → Updates.
const UPDATES_TAB: usize = 4;

/// The Jello data card under the Updates panel (board L1): each part and when it last changed, and how the last
/// check went. It only shows; nothing to set.
fn data_card(l: &mut Launcher, ui: &mut Ui, above: Rect) {
    use crate::timefmt;
    let sz = ui.size();
    // under the settings card, as tall as the window leaves (its three rows need 112)
    let y = above.bottom() + 12.0;
    let r = Rect::new(above.x, y, above.w, (sz.y - 6.0 - y).min(124.0));
    if r.h < 112.0 {
        return;
    }
    let now = timefmt::now_ms();
    let installed = l.installed_client();
    let d = &l.data.data;
    let day = |iso: &str| timefmt::date_label(iso, now).unwrap_or_else(|| t!("data.card.none").into());
    let none = || t!("data.card.none").to_string();
    let mc = l.selected_profile().version.clone();
    let addons = d.addons.get(&mc).or_else(|| d.addons.values().next()).map_or_else(none, |(p, _)| day(&p.changed));
    let news = d.news.as_ref().map_or_else(none, |(p, _)| day(&p.changed));
    let versions = jello_core::versions::all().join(", ");
    let rules = d.index.as_ref().and_then(|i| i.part("server_rules")).map_or_else(none, |p| t!("data.card.revision", revision = p.revision, date = day(&p.changed)));
    let lang = jello_core::i18n::active();
    let languages = if lang == 0 {
        format!("{} · {}", jello_core::i18n::LANGUAGES[0].native, t!("language.built_in"))
    } else {
        let changed = l.data.lang_part(lang).map_or_else(none, |p| day(&p.changed));
        format!("{} · {changed}", jello_core::i18n::LANGUAGES[lang].native)
    };
    let shown = d.notices_for(installed.as_deref(), &l.settings.updates.hidden_notices).len()
        + installed.as_deref().map_or(0, |v| d.pulled_reason("client", v).is_some() as usize)
        + d.pulled_reason("launcher", crate::updater::VERSION).is_some() as usize;
    let notices = if shown == 0 { t!("data.card.notices.none").to_string() } else { t!("data.card.notices", count = shown) };
    let status = if l.data.checking() {
        t!("data.card.checking").to_string()
    } else if l.data.failed() {
        match d.index.as_ref().and_then(|i| timefmt::date_label(&i.published, now)) {
            Some(when) => t!("data.card.failed_using", date = when),
            None => t!("data.card.failed").into(),
        }
    } else if d.index.is_some() {
        t!("data.card.up_to_date").into()
    } else {
        String::new()
    };
    let cells = [
        (t!("data.card.addons"), addons, t!("data.card.rules"), rules),
        (t!("data.card.news"), news, t!("data.card.languages"), languages),
        (t!("data.card.versions"), versions, t!("data.card.notices.title"), notices),
    ];
    let xf = ui.rise(12.0, 0.08, 0.5, Ease::SPRING);
    ui.with_xf(xf, |ui| {
        ui.rect(r, &style::glass(24.0));
        let (x, w) = (r.x + 25.0, r.w - 50.0);
        let head = TextStyle::new(12.0, Color::white(0.7)).weight(600).spacing(0.5);
        let hw = ui.text(Rect::new(x, r.y + 16.0, w, 15.0), t!("data.card.title"), &head);
        ui.text(Rect::new(x + hw + 16.0, r.y + 16.0, w - hw - 16.0, 15.0), &status, &TextStyle::new(12.0, Color::white(0.75)).align(Align::Right).ellipsis());
        let col = (w - 28.0) / 2.0;
        for (k, (n1, v1, n2, v2)) in cells.iter().enumerate() {
            let y = r.y + 42.0 + k as f32 * 26.0;
            for (j, (name, value)) in [(n1, v1), (n2, v2)].into_iter().enumerate() {
                let cx = x + j as f32 * (col + 28.0);
                let nw = ui.text(Rect::new(cx, y, col * 0.55, 18.0), name, &TextStyle::new(13.5, Color::WHITE).weight(600).ellipsis());
                ui.text(Rect::new(cx + nw + 10.0, y, col - nw - 10.0, 18.0), value, &TextStyle::new(12.0, Color::white(0.75)).align(Align::Right).ellipsis());
            }
        }
    });
}

/// The add-ons Jello works with, and their credits: each with its version, licence and page. They are not part
/// of Jello; the launcher downloads them from their authors (`compatible-mods.json` of the client release). The
/// fonts the launcher fetches for its own languages follow them.
fn addons_card(l: &mut Launcher, ui: &mut Ui) {
    use crate::screens::update_overlay::{dim, modal_card};
    ui.layer();
    dim(ui, 0.4);
    let sz = ui.size();
    let mc = l.updates.target.as_ref().map(|r| r.manifest.minecraft.clone()).unwrap_or_default();
    let mods = l.updates.addons_for(&mc).map(|a| a.mods.clone()).unwrap_or_default();
    // (name, licence, page and what the row shows for it)
    let mut rows: Vec<(String, String, Option<(String, String)>)> = mods
        .iter()
        .map(|m| (format!("{} {}", m.title, m.version), m.license.clone().unwrap_or_default().replace("LicenseRef-", ""), m.page.clone().map(|p| (p.clone(), p))))
        .collect();
    rows.extend(crate::fonts::PACKS.iter().map(|p| (p.name.to_string(), "OFL-1.1".to_string(), Some((crate::fonts::page(p), crate::fonts::page_label(p))))));
    let w = 560.0;
    let row_h = 46.0;
    let empty = t!("settings.addons.empty");
    let empty_st = TextStyle::new(13.5, Color::white(0.8)).wrap().top().line(20.0);
    // the font rows follow it
    let empty_h = ui.text_height(empty, &empty_st, w - 56.0).1;
    let empty_room = if mods.is_empty() { empty_h + 14.0 } else { 0.0 };
    let list_h = empty_room + rows.len() as f32 * row_h;
    let intro = t!("settings.addons.intro");
    let st = TextStyle::new(13.0, Color::white(0.86)).wrap().top().line(19.0);
    // two lines in English
    let ih = ui.text_height(intro, &st, w - 56.0).1;
    let h = (28.0 + 30.0 + 8.0 + ih.max(40.0) + 14.0 + list_h + 18.0 + 38.0 + 24.0).min(sz.y - 40.0);
    let r = Rect::new(((sz.x - w) * 0.5).round(), ((sz.y - h) * 0.5).round(), w, h);
    let mut close = false;
    let mut open = None;
    let xf = ui.pop(r.center(), 0.0, 0.5);
    ui.with_xf(xf, |ui| {
        modal_card(ui, r);
        ui.interact(Id::new("addons.bg"), Rect::new(0.0, 0.0, sz.x, sz.y));
        let x = r.x + 28.0;
        let iw = w - 56.0;
        let mut y = r.y + 28.0;
        ui.text(Rect::new(x, y, iw, 30.0), t!("settings.addons.title"), &TextStyle::new(21.0, Color::WHITE).weight(600).ellipsis());
        y += 38.0;
        ui.text(Rect::new(x, y, iw, ih), intro, &st);
        y += ih + 14.0;
        // the list scrolls when the window is too short for it
        let close_y = r.bottom() - 24.0 - 36.0;
        let list = Rect::new(x, y, iw, (close_y - 18.0 - y).max(row_h));
        let iw = if list_h > list.h { iw - 16.0 } else { iw };
        widgets::scroll_view(ui, Id::new("addons.list"), list, list_h, |ui, off| {
            let y = list.y - off;
            if mods.is_empty() {
                ui.text(Rect::new(x, y, iw, empty_h), empty, &empty_st);
            }
            for (i, (name, lic, page)) in rows.iter().enumerate() {
                let rr = Rect::new(x, y + empty_room + i as f32 * row_h, iw, row_h);
                if rr.bottom() < list.y || rr.y > list.bottom() {
                    continue;
                }
                if i > 0 {
                    ui.rect(Rect::new(rr.x, rr.y, rr.w, 1.0), &BoxStyle::solid(Color::white(0.14)));
                }
                ui.text(Rect::new(rr.x, rr.y + 5.0, iw * 0.6, 20.0), name, &TextStyle::new(14.5, Color::WHITE).weight(600).ellipsis());
                ui.text(Rect::new(rr.x + iw * 0.6, rr.y + 5.0, iw * 0.4, 20.0), lic, &TextStyle::new(12.5, Color::white(0.8)).align(Align::Right).ellipsis());
                if let Some((p, label)) = page {
                    let lr = Rect::new(rr.x, rr.y + 25.0, iw, 17.0);
                    let resp = ui.interact(Id::new("addons.page").with(i), lr);
                    ui.text(lr, label, &TextStyle::new(12.5, Color::hex(if resp.hovered { 0xd4e8ff } else { 0xa9d2ff })).ellipsis());
                    if resp.clicked {
                        open = Some(p.clone());
                    }
                }
            }
        });
        let close_label = t!("common.close");
        let cw = widgets::button_width(ui, close_label, 18.0);
        if widgets::button(ui, Id::new("addons.close"), Rect::new(r.right() - 28.0 - cw, close_y, cw, 36.0), close_label, ButtonKind::Soft).clicked {
            close = true;
        }
    });
    if let Some(p) = open {
        crate::backend::open_url(&p);
    }
    if close || ui.input.keys.contains(&jello_ui::Key::Escape) {
        l.settings_ui.addons_open = false;
    }
}
