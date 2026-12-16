//! Settings: six tabs of rows. The controls read and write `jello_core::Settings` and save as you go.
use crate::data;
use crate::launcher::{Launcher, Screen};
use crate::network::Cmd;
use crate::shell::{self, Wall};
use jello_core::{Glass, MEMORY_MAX_MB, MEMORY_MIN_MB, MEMORY_STEP_MB, Motion, UpdateChannel, WhilePlaying, WindowMode};
use jello_ui::style;
use jello_ui::widgets::{self, ButtonKind, Tab, TabsLook};
use jello_ui::{Align, BoxStyle, Color, Ease, Id, Rect, TextStyle, Ui, vec2};

pub struct SettingsState {
    pub tab: usize,
    /// "Delete" on the Network tab was pressed once.
    confirm_delete: bool,
    /// Size of `game/`, measured when the About tab is opened (walking it every frame is too slow).
    downloaded: Option<u64>,
}

impl SettingsState {
    pub fn new() -> Self {
        SettingsState { tab: 0, confirm_delete: false, downloaded: None }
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
}

struct Row {
    key: String,
    name: String,
    hint: String,
    kind: Kind,
}

fn row(key: &str, name: &str, hint: impl Into<String>, kind: Kind) -> Row {
    Row { key: key.into(), name: name.into(), hint: hint.into(), kind }
}

/// "Last checked today at 09:12 · nothing new".
fn check_hint(l: &Launcher) -> String {
    use crate::updater::Phase;
    let now = crate::timefmt::now_ms();
    let when = match l.settings.updates.last_checked {
        Some(ms) if crate::timefmt::day_number(now) == crate::timefmt::day_number(ms) => format!("Last checked today at {}", crate::timefmt::clock(ms)),
        Some(ms) => format!("Last checked {}", crate::timefmt::run_label(ms, now).to_lowercase()),
        None => "Not checked yet".into(),
    };
    let what = match &l.updates.phase {
        Phase::Checking { .. } => "checking now".to_string(),
        Phase::UpToDate => "nothing new".to_string(),
        Phase::Failed(crate::updater::Fail::Check(_)) => "couldn't reach GitHub".to_string(),
        _ => match l.updates.newer() {
            Some(r) => format!("{} is available", crate::screens::updates::jello(&r.version)),
            None if l.settings.updates.last_checked.is_some() => "nothing new".to_string(),
            None => return when,
        },
    };
    format!("{when} · {what}")
}

fn gb(mb: u32) -> String {
    if mb.is_multiple_of(1024) { format!("{} GB", mb / 1024) } else { format!("{:.1} GB", mb as f32 / 1024.0) }
}

fn mb_text(bytes: u64) -> String {
    if bytes >= 1 << 30 { format!("{:.1} GB", bytes as f64 / (1u64 << 30) as f64) } else { format!("{} MB", bytes >> 20) }
}

fn rows(l: &Launcher, tab: usize, downloaded: Option<u64>) -> Vec<Row> {
    let s = &l.settings;
    match tab {
        0 => vec![
            row("while", "While you play", "What the launcher does once the game starts", Kind::Seg(&["Hide", "Close", "Stay open"], s.general.while_playing as usize)),
            row("glass", "Glass", "How see-through panels are", Kind::Seg(&["Clear", "Tinted"], s.general.glass as usize)),
            row("motion", "Motion", "Animations in the launcher", Kind::Seg(&["Full", "Reduced"], s.general.motion as usize)),
            row("autostart", "Open Jello when your computer starts", "Starts hidden in the tray", Kind::Toggle(s.general.start_with_computer)),
            row("lang", "Language", "Follows your system", Kind::Text(if s.general.language.is_empty() { "English".into() } else { s.general.language.clone() })),
            row("folder", "Game folder", "Worlds, packs and screenshots", Kind::Text(s.general.game_folder.as_ref().map_or("Default".into(), |p| p.display().to_string()))),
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
            let v = crate::updater::short(&l.updates.current);
            vec![
                row("auto", "Update automatically", "Checks once a day when the launcher starts and downloads quietly. Installing waits for you.", Kind::Toggle(s.updates.auto_update)),
                row("channel", "Channel", "Beta gets new versions earlier and can be less steady. You can switch back any time.", Kind::Seg(&["Stable", "Beta"], s.updates.channel as usize)),
                row("checknow", "Check now", check_hint(l), Kind::Button("Check now")),
                row("ver", "Current version", format!("Jello {v} · launcher and client together · Minecraft {}", l.profiles.selected().version), Kind::Text(v.clone())),
                row("whatsnew", "What's new in Jello 6", "Opens the launcher card again, then the full list in the game.", Kind::Button("Show what's new again")),
                row("trust", "How updates stay safe", "Where files come from, how they are checked and what is never touched.", Kind::Button("Read")),
            ]
        }
        5 if !l.net.joined() => vec![row("netjoin", "Jello Network", "Friends, parties, one-click join and cloud sync. Optional.", Kind::Button("Join"))],
        5 => {
            let p = l.net.state.cfg.privacy;
            let delete = if l.settings_ui.confirm_delete { "Click again to delete" } else { "Delete" };
            vec![
                row("n-offline", "Appear offline", "Friends see you as offline. You still see them.", Kind::Toggle(p.appear_offline)),
                row("n-server", "Show my server to friends", "Friends see server and dimension, never coordinates.", Kind::Toggle(p.show_server)),
                row("n-position", "Share my position with my party only", "Stops when you leave the party.", Kind::Toggle(p.share_position)),
                row("n-cosmetics", "Show my cosmetics to Jello users", "Everyone else sees your normal skin.", Kind::Toggle(p.show_cosmetics)),
                row("n-sync", "Cloud sync", "Settings, keybinds, HUD layouts and waypoints between PCs.", Kind::Toggle(l.net.state.cfg.sync.enabled)),
                row("n-data", "Your data", "A copy of everything, or delete your account and all of it.", Kind::Two([("n-export", "Download"), ("n-delete", delete)])),
                row("n-leave", "Leave Jello Network", "Signs this PC out. Your friends list stays for next time.", Kind::Button("Leave")),
            ]
        }
        _ => vec![
            row("ver2", "Jello Launcher", "Native app, no browser engine inside", Kind::Text(crate::updater::short(crate::updater::VERSION))),
            row("credits", "Credits and licences", "Jello and the mods built into it", Kind::Text("Open".into())),
            row("clear", "Downloaded files", "Frees space; files download again when needed", Kind::Text(downloaded.map_or("…".into(), mb_text))),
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
            let to = l.paths.root().join("exports").join(format!("jello-network-{}.zip", crate::timefmt::day_number(crate::timefmt::now_ms())));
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
        ("channel", Change::Seg(i)) => s.updates.channel = [UpdateChannel::Stable, UpdateChannel::Beta][i],
        ("auto", Change::Toggle(on)) => s.updates.auto_update = on,
        ("checknow", Change::Click) => {
            l.check_updates_now();
            return;
        }
        ("whatsnew", Change::Click) => {
            l.whats_new_open = true;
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

    let tabs: Vec<Tab> = data::SETTINGS_TABS.iter().map(|n| Tab::new(n)).collect();
    if let Some(i) = widgets::pill_tabs(ui, Id::new("stabs"), vec2(262.0, 96.0), &tabs, l.settings_ui.tab, TabsLook::SETTINGS) {
        l.settings_ui.tab = i;
        l.settings_ui.downloaded = None;
    }
    let page = l.settings_ui.tab;
    if page == 6 && l.settings_ui.downloaded.is_none() {
        l.settings_ui.downloaded = Some(l.paths.downloaded_size());
    }
    let rows = rows(l, page, l.settings_ui.downloaded);
    let n = rows.len();
    let h = 2.0 + 16.0 + n as f32 * 61.0 - 1.0;
    let card = Rect::new(262.0, 152.0, 740.0, h);
    let mut changes: Vec<(String, Change)> = Vec::new();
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
            ui.text(Rect::new(r.x, r.y + 33.0, hint_w, 16.0), &row.hint, &TextStyle::new(12.0, Color::white(0.7)).ellipsis());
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
            }
        }
    });
    for (k, c) in changes {
        if k == "trust" {
            go = Some(Screen::Trust);
        } else if k.starts_with("n-") || k == "netjoin" {
            go = apply_network(l, &k, c).or(go);
        } else {
            apply(l, ui, &k, c);
        }
    }
    shell::window_chrome(ui, tb);
    go
}
