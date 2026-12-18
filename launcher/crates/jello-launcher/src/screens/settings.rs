//! Settings: six tabs of rows. The controls read and write `jello_core::Settings` and save as you go.
use crate::data;
use crate::launcher::{Launcher, Screen};
use crate::network::Cmd;
use crate::shell::{self, Wall};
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
    Seg(&'static [&'static str], usize),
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
    match &l.net.state.server {
        None => row("n-srv", "Server", "Add one to use Jello Orbit: your own, or a friend’s.", Kind::Value("No server".into(), Some(("n-srv", "Add server")))),
        Some(s) if s.from_env => row("n-srv", "Server", "Set by JELLO_NETWORK_URL", Kind::Value(s.name.clone(), None)),
        Some(s) if s.safety == Safety::Unencrypted => Row {
            warn: true,
            ..row("n-srv", "Server", "Not encrypted on your network · Sign-in is kept for each server.", Kind::Value(s.name.clone(), Some(("n-srv", "Change"))))
        },
        Some(s) => row("n-srv", "Server", "Where Jello Orbit runs. Sign-in is kept for each server.", Kind::Value(s.name.clone(), Some(("n-srv", "Change")))),
    }
}

/// The launcher's version and build (boards P4, P5); a copy that can't replace itself says why instead.
fn launcher_row(l: &Launcher, button: Option<(&'static str, &'static str)>) -> Row {
    use crate::selfbuild::{self, Blocked};
    let build = selfbuild::shown();
    let ver = crate::updater::short(&l.updates.current);
    match selfbuild::shown_blocked() {
        None => row("ver", "Jello Launcher", format!("{} · updates itself after a restart", build.platform_line()), Kind::Value(ver, button)),
        Some(Blocked::Flatpak) => row("ver", "Jello Launcher", build.platform_line(), Kind::Value(ver, None)),
        Some(b) => {
            let (title, mv) = if build.os == "macos" { ("Jello can't update itself here", "Move to Applications") } else { ("Jello can't replace itself here", "Move into the Jello folder") };
            Row { warn: true, ..row("ver", title, selfbuild::blocked_sentence(b, build.os), Kind::Value(ver, Some(("l-move", mv)))) }
        }
    }
}

/// "Last checked today at 09:12 · Launcher 6.0 beta 2 is ready".
fn check_hint(l: &Launcher) -> String {
    use crate::updater::Phase;
    let now = crate::timefmt::now_ms();
    let when = match l.settings.updates.last_checked {
        Some(ms) if crate::timefmt::day_number(now) == crate::timefmt::day_number(ms) => format!("Last checked today at {}", crate::timefmt::clock(ms)),
        Some(ms) => format!("Last checked {}", crate::timefmt::run_label(ms, now).to_lowercase()),
        None => "Not checked yet".into(),
    };
    let launcher = |v: &str| crate::screens::updates::launcher(v);
    let what = match &l.updates.phase {
        Phase::Checking { .. } => "checking now".to_string(),
        Phase::Ready { release, .. } => format!("{} is ready", launcher(&release.version)),
        Phase::Downloading { release, .. } => format!("downloading {}", launcher(&release.version).to_lowercase()),
        Phase::UpToDate => "nothing new".to_string(),
        Phase::Failed(crate::updater::Fail::Check(_)) => "couldn't reach GitHub".to_string(),
        _ => match l.updates.newer() {
            Some(r) => format!("{} is available", launcher(&r.version)),
            None if l.settings.updates.last_checked.is_some() => "nothing new".to_string(),
            None => return when,
        },
    };
    format!("{when} · {what}")
}

fn gb(mb: u32) -> String {
    if mb.is_multiple_of(1024) { format!("{} GB", mb / 1024) } else { format!("{:.1} GB", mb as f32 / 1024.0) }
}

/// "Sodium, Lithium and 7 more".
fn addon_names(l: &Launcher) -> Option<String> {
    let mods = &l.updates.target.as_ref()?.addons.as_ref()?.mods;
    Some(match mods.as_slice() {
        [] => return None,
        [a] => a.title.clone(),
        [a, b] => format!("{} and {}", a.title, b.title),
        [a, b, rest @ ..] => format!("{}, {} and {} more", a.title, b.title, rest.len()),
    })
}

fn rows(l: &Launcher, tab: usize, installed: Option<&str>) -> Vec<Row> {
    let s = &l.settings;
    let short = crate::updater::short;
    let mc = l.updates.target.as_ref().map_or_else(|| l.selected_profile().version.clone(), |r| r.manifest.minecraft.clone());
    let client_value = installed.map_or("Not installed yet".to_string(), short);
    match tab {
        0 => vec![
            row("while", "While you play", "What the launcher does once the game starts", Kind::Seg(&["Hide", "Close", "Stay open"], s.general.while_playing as usize)),
            row("glass", "Glass", "How see-through panels are", Kind::Seg(&["Clear", "Tinted"], s.general.glass as usize)),
            row("motion", "Motion", "Animations in the launcher", Kind::Seg(&["Full", "Reduced"], s.general.motion as usize)),
            row("autostart", "Open Jello when your computer starts", "Starts hidden in the tray", Kind::Toggle(s.general.start_with_computer)),
            row(
                "lang",
                t!("settings.general.language.title"),
                if s.general.language.is_empty() { t!("settings.general.language.sub.system") } else { t!("settings.general.language.sub.set") },
                Kind::Open(jello_core::i18n::language().native.into()),
            ),
        ],
        1 => vec![
            row("memory", "Memory", "Used by profiles that do not set their own", Kind::Stepper(gb(s.game.memory_mb))),
            row("window", "Window", "How the game opens", Kind::Seg(&["Window", "Full screen"], s.game.window_mode as usize)),
            row("size", "Window size", "When not full screen", Kind::Text(format!("{} × {}", s.game.window_width, s.game.window_height))),
            row("logs", "Open Logs when the game starts", "Shows what the game prints while it runs", Kind::Toggle(s.game.open_logs_on_start)),
        ],
        2 => vec![
            row("java", "Java", "Jello includes the right Java for each version", Kind::Text("Included (25)".into())),
            row("jargs", "Java arguments", "For experts only", Kind::Text(if s.java.args.is_empty() { "Default".into() } else { s.java.args.clone() })),
            row("jown", "Use my own Java", "Pick an installed Java instead", Kind::Text(s.java.custom_path.as_ref().map_or("Choose…".into(), |p| p.display().to_string()))),
        ],
        3 => {
            let mut v = Vec::new();
            if let Some(n) = &l.dev_offline {
                v.push(row("dev", n, "Offline development account (JELLO_DEV_OFFLINE)", Kind::Text("In use".into())));
            }
            if let Some(a) = &l.accounts {
                for acc in a.list() {
                    let selected = l.dev_offline.is_none() && a.selected().is_some_and(|x| x.id == acc.id);
                    let hint = if selected { "Microsoft account · playing" } else { "Microsoft account" };
                    v.push(row(&format!("acc:{}", acc.id), &acc.name, hint, Kind::Account(selected)));
                }
            }
            if v.iter().all(|r| r.key == "dev") {
                v.push(row("add", "Not signed in", "Microsoft account", Kind::Button("Sign in")));
            } else {
                v.push(row("add", "Add another account", "Switch between them from the sidebar", Kind::Button("Add account")));
            }
            v
        }
        4 => {
            use crate::updater::Phase;
            let lbtn = match &l.updates.phase {
                Phase::Ready { .. } => Some(("l-restart", "Restart")),
                Phase::Available(_) | Phase::Failed(crate::updater::Fail::Download { .. }) => Some(("l-download", "Download")),
                _ => None,
            };
            let client_hint = if let Some((v, need)) = &l.updates.client_needs {
                format!("For Minecraft {mc} · {} needs launcher {}", short(v), short(need))
            } else if let Some(r) = l.updates.client_waiting(installed) {
                format!("For Minecraft {mc} · {} goes in at the next Play", short(&r.version))
            } else {
                format!("For Minecraft {mc} · updates when you press Play")
            };
            let addons = match addon_names(l) {
                Some(n) => format!("{n}, from their authors' pages. Switch them in Mods."),
                None => "Mods Jello works with, from their authors' pages. Switch them in Mods.".into(),
            };
            vec![
                row("auto", "Update automatically", "Checks once a day and downloads quietly, for the launcher and the client. Installing waits for you.", Kind::Toggle(s.updates.auto_update)),
                row("channel", "Channel", "Beta gets new versions earlier, for both the launcher and the client.", Kind::Seg(&["Stable", "Beta"], s.updates.channel as usize)),
                row("checknow", "Check now", check_hint(l), Kind::Button("Check now")),
                launcher_row(l, lbtn),
                row("cver", "Jello client", client_hint, Kind::Value(client_value, None)),
                row("addons", "Compatible add-ons", addons, Kind::Button("See list")),
                row("whatsnew", "What's new", "Opens the notes of the newest client and launcher.", Kind::Button("Show what's new")),
                row("trust", "How updates stay safe", "Where files come from, how they are checked and what is never touched.", Kind::Button("Read")),
            ]
        }
        5 if l.net.state.server.is_none() && !l.net.is_mock() => vec![
            server_row(l),
            row("netjoin", "Jello Orbit", "Friends, parties, one-click join and cloud sync. Optional.", Kind::Text("Add a server first".into())),
        ],
        5 if !l.net.joined() => vec![server_row(l), row("netjoin", "Jello Orbit", "Friends, parties, one-click join and cloud sync. Optional.", Kind::Button("Join"))],
        5 => {
            let p = l.net.state.cfg.privacy;
            let delete = if l.settings_ui.confirm_delete { "Click again to delete" } else { "Delete" };
            vec![
                server_row(l),
                row("n-offline", "Appear offline", "Friends see you as offline. You still see them.", Kind::Toggle(p.appear_offline)),
                row("n-server", "Show my server to friends", "Friends see server and dimension, never coordinates.", Kind::Toggle(p.show_server)),
                row("n-position", "Share my position with my party only", "Stops when you leave the party.", Kind::Toggle(p.share_position)),
                row("n-cosmetics", "Show my cosmetics to Jello users", "Everyone else sees your normal skin.", Kind::Toggle(p.show_cosmetics)),
                row("n-sync", "Cloud sync", "Settings, keybinds, HUD layouts and waypoints between PCs.", Kind::Toggle(l.net.state.cfg.sync.enabled)),
                row("n-data", "Your data", "A copy of everything, or delete your account and all of it.", Kind::Two([("n-export", "Download"), ("n-delete", delete)])),
                row("n-leave", "Leave Jello Orbit", "Signs this PC out of this server. Your friends list stays for next time.", Kind::Button("Leave")),
            ]
        }
        _ => vec![
            row("ver2", "Jello Launcher", "Native app for Windows, no browser engine inside", Kind::Text(short(crate::updater::VERSION))),
            row("cver2", "Jello client", format!("A Fabric mod for Minecraft {mc}"), Kind::Text(client_value)),
            row("credits", "Credits and licences", "Jello, and the add-ons it works with", Kind::Button("Open")),
        ],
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
                Err(e) => l.show_toast(format!("Jello could not move ({e}).")),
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
    shell::page_title(ui, "Settings", "For the launcher and every profile. Changes save as you make them.");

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
    let h = 2.0 + 16.0 + n as f32 * 61.0 - 1.0;
    let card = Rect::new(262.0, 152.0, 740.0, h);
    let mut changes: Vec<(String, Change)> = Vec::new();
    let chevron = l.icons.chevron_right.clone();
    let xf = ui.rise(12.0, 0.0, 0.5, Ease::SPRING);
    ui.with_xf(xf, |ui| {
        ui.rect(card, &style::glass(24.0));
        let inner = card.pad(25.0, 9.0, 25.0, 9.0);
        for (i, row) in rows.iter().enumerate() {
            let r = Rect::new(inner.x, inner.y + i as f32 * 61.0, inner.w, 60.0);
            let last = i == n - 1;
            ui.text(Rect::new(r.x, r.y + 11.0, r.w * 0.6, 20.0), &row.name, &TextStyle::new(15.0, Color::WHITE).ellipsis());
            // a toggle leaves the hint more room than a button or a choice
            let hint_w = if matches!(row.kind, Kind::Toggle(_)) { r.w - 64.0 } else { r.w * 0.66 };
            let hint_c = if row.warn { Color::hex(0xffd28a) } else { Color::white(0.7) };
            ui.text(Rect::new(r.x, r.y + 33.0, hint_w, 16.0), &row.hint, &TextStyle::new(12.0, hint_c).ellipsis());
            if !last {
                ui.rect(Rect::new(r.x, r.y + 60.0, r.w, 1.0), &BoxStyle::solid(Color::white(0.12)));
            }
            let (right, cy) = (r.right(), r.y + 30.0);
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
                    let w = widgets::button_width(ui, "Sign out", 18.0);
                    let out = Rect::new(right - w, cy - 17.0, w, 34.0);
                    if widgets::button(ui, id.with("out"), out, "Sign out", ButtonKind::Soft).clicked {
                        changes.push((format!("signout:{id_part}"), Change::Click));
                    }
                    if !selected {
                        let uw = widgets::button_width(ui, "Use", 18.0);
                        if widgets::button(ui, id.with("use"), Rect::new(out.x - 8.0 - uw, cy - 17.0, uw, 34.0), "Use", ButtonKind::Glass).clicked {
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

/// The add-ons Jello works with, and their credits: each with its version, licence and page. They are not part
/// of Jello; the launcher downloads them from their authors (`compatible-mods.json` of the client release).
fn addons_card(l: &mut Launcher, ui: &mut Ui) {
    use crate::screens::update_overlay::{dim, modal_card};
    ui.layer();
    dim(ui, 0.4);
    let sz = ui.size();
    let mods = l.updates.target.as_ref().and_then(|r| r.addons.as_ref()).map(|a| a.mods.clone()).unwrap_or_default();
    let w = 560.0;
    let row_h = 46.0;
    let list_h = if mods.is_empty() { 60.0 } else { mods.len() as f32 * row_h };
    let h = (28.0 + 30.0 + 8.0 + 40.0 + 14.0 + list_h + 18.0 + 38.0 + 24.0).min(sz.y - 40.0);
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
        ui.text(Rect::new(x, y, iw, 30.0), "Credits and add-ons", &TextStyle::new(21.0, Color::WHITE).weight(600));
        y += 38.0;
        let intro = "These add-ons are made by their own authors and are not part of Jello. The launcher downloads each one, unmodified, from its own page and checks it; Jello runs without them.";
        let st = TextStyle::new(13.0, Color::white(0.86)).wrap().top().line(19.0);
        let ih = ui.text_height(intro, &st, iw).1;
        ui.text(Rect::new(x, y, iw, ih), intro, &st);
        y += ih + 14.0;
        if mods.is_empty() {
            ui.text(Rect::new(x, y, iw, 40.0), "The list comes with the Jello client release. Check for updates to read it.", &TextStyle::new(13.5, Color::white(0.8)).wrap().top().line(20.0));
        }
        for (i, m) in mods.iter().enumerate() {
            let rr = Rect::new(x, y + i as f32 * row_h, iw, row_h);
            if i > 0 {
                ui.rect(Rect::new(rr.x, rr.y, rr.w, 1.0), &BoxStyle::solid(Color::white(0.14)));
            }
            ui.text(Rect::new(rr.x, rr.y + 5.0, iw * 0.6, 20.0), &format!("{} {}", m.title, m.version), &TextStyle::new(14.5, Color::WHITE).weight(600).ellipsis());
            let lic = m.license.clone().unwrap_or_default().replace("LicenseRef-", "");
            ui.text(Rect::new(rr.x + iw * 0.6, rr.y + 5.0, iw * 0.4, 20.0), &lic, &TextStyle::new(12.5, Color::white(0.8)).align(Align::Right).ellipsis());
            if let Some(p) = &m.page {
                let lr = Rect::new(rr.x, rr.y + 25.0, iw, 17.0);
                let resp = ui.interact(Id::new("addons.page").with(i), lr);
                ui.text(lr, p, &TextStyle::new(12.5, Color::hex(if resp.hovered { 0xd4e8ff } else { 0xa9d2ff })).ellipsis());
                if resp.clicked {
                    open = Some(p.clone());
                }
            }
        }
        let cw = widgets::button_width(ui, "Close", 18.0);
        if widgets::button(ui, Id::new("addons.close"), Rect::new(r.right() - 28.0 - cw, r.bottom() - 24.0 - 36.0, cw, 36.0), "Close", ButtonKind::Soft).clicked {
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
