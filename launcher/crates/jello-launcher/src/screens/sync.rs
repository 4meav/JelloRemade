//! Cloud sync: what syncs, how big it is, the player's PCs, and the card that asks what to keep when two
//! PCs changed the same thing.
use crate::launcher::{Launcher, Screen};
use crate::network::types::{Device, Kind, SyncActivity};
use crate::network::{Choice, Cmd, Conflict, NetState};
use crate::screens::join;
use crate::screens::paper::{self, Pill};
use crate::shell::{self, Wall};
use crate::timefmt;
use jello_core::i18n::fmt;
use jello_core::t;
use jello_ui::style::BoxStyle;
use jello_ui::widgets;
use jello_ui::{Align, Color, Icon, Id, Rect, TextStyle, Ui};

pub const NAV: usize = 8;

const ROW_H: f32 = 65.3;
const STORAGE_H: f32 = 56.0;

struct SyncIcons {
    kinds: [Icon; 6],
    monitor: Icon,
    laptop: Icon,
    refresh: Icon,
    download: Icon,
    trash: Icon,
}

/// What the page keeps between frames.
pub struct SyncUi {
    icons: SyncIcons,
    /// "Delete cloud data" pressed once.
    confirm_delete: bool,
    /// The device whose Remove was pressed once.
    confirm_remove: Option<String>,
}

impl Default for SyncUi {
    fn default() -> SyncUi {
        let line = |d: &str| Icon::stroke(24.0, 1.8, &[d]);
        SyncUi {
            icons: SyncIcons {
                kinds: [
                    line("M4 7h9M17 7h3M15 5v4M4 12h3M11 12h9M9 10v4M4 17h9M17 17h3M15 15v4"),
                    line("M3 6h18v12H3zM7 10h.01M11 10h.01M15 10h.01M17 14H7"),
                    line("M4 5h16v14H4zM4 10h16M10 10v9"),
                    line("M12 21s-7-6.2-7-11a7 7 0 0 1 14 0c0 4.8-7 11-7 11zM12 12a2 2 0 1 0 0-4 2 2 0 0 0 0 4z"),
                    line("M9 4 3 6v14l6-2 6 2 6-2V4l-6 2-6-2zM9 4v14M15 6v14"),
                    line("M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"),
                ],
                monitor: line("M3 4h18v12H3zM8 20h8M12 16v4"),
                laptop: line("M5 5h14v10H5zM2 19h20"),
                refresh: Icon::stroke(24.0, 2.0, &["M20 11a8 8 0 1 0-2.3 6.3M20 5v6h-6"]),
                download: line("M12 4v11M7 10l5 5 5-5M5 20h14"),
                trash: line("M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13"),
            },
            confirm_delete: false,
            confirm_remove: None,
        }
    }
}

fn size(bytes: u64) -> String {
    match bytes {
        0..1_048_576 => t!("unit.kb", n = bytes.div_ceil(1024)),
        _ => t!("unit.mb", n = fmt::dec(bytes as f64 / 1_048_576.0, 1)),
    }
}

/// The storage bar's "0.2 MB of 50 MB".
fn storage(used: u64, quota: u64) -> String {
    let used = t!("unit.mb", n = fmt::dec(used as f64 / 1_048_576.0, 1));
    t!("sync.storage.used", used = used, quota = t!("unit.mb", n = fmt::int((quota >> 20) as i64)))
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    if !l.net.joined() {
        return join::draw(l, ui, NAV);
    }
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Blurred);
    let mut go = l.sidebar(ui, Some(NAV), false, false);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);

    let s = l.net.state.clone();
    let r = join::sheet_rect(ui);
    let now = timefmt::now_ms();
    let side_w = if r.w >= 940.0 { 372.0 } else { 300.0 };
    let mut cmds = Vec::new();
    let mut export = false;
    let xf = ui.rise(20.0, 0.05, 0.55, jello_ui::Ease::OUT);
    ui.with_xf(xf, |ui| {
        paper::sheet(ui, r);
        let x = r.x + 30.0;
        let w = r.w - 60.0 - 26.0 - side_w;
        if w >= 470.0 {
            table(l, ui, Rect::new(x, r.y + 28.0, w, r.h - 44.0), &s, now, &mut cmds);
            side(l, ui, Rect::new(r.right() - 30.0 - side_w, r.y + 28.0, side_w, r.h - 44.0), &s, now, &mut cmds, &mut export);
            return;
        }
        // small windows: one column that scrolls, the table first
        let area = Rect::new(r.x + 24.0, r.y + 8.0, r.w - 48.0, r.h - 16.0);
        let w = area.w - 14.0;
        let table_h = 74.0 + 37.0 + 6.0 * ROW_H + 14.0 + STORAGE_H;
        let side_h = side_height(ui, &s, w, l.sync_ui.confirm_delete) + activity_height(&s) + 10.0;
        widgets::scroll_view(ui, Id::new("sync.page"), area, 20.0 + table_h + 20.0 + side_h + 12.0, |ui, off| {
            let top = area.y - off + 20.0;
            table(l, ui, Rect::new(area.x, top, w, table_h), &s, now, &mut cmds);
            side(l, ui, Rect::new(area.x, top + table_h + 20.0, w, side_h), &s, now, &mut cmds, &mut export);
        });
    });
    for c in cmds {
        l.net.send(c);
    }
    if export {
        let to = l.paths.root().join("exports").join(format!("jello-orbit-{}.zip", timefmt::day_number(now)));
        l.net.send(Cmd::Export(to));
    }
    shell::window_chrome(ui, tb);
    go
}

/// The left column: the heading, what syncs and the storage bar.
fn table(l: &mut Launcher, ui: &mut Ui, a: Rect, s: &NetState, now: i64, cmds: &mut Vec<Cmd>) {
    let (x, w) = (a.x, a.w);
    let prefs = s.cfg.sync;
    let view = &s.sync;
    ui.text(Rect::new(x, a.y, w, 36.0), t!("sync.title"), &TextStyle::new(30.0, paper::ink()).weight(300));

    // the line under the title
    let (line, color, tick) = if let Some(e) = &view.error {
        (e.clone(), paper::red(), false)
    } else if view.busy {
        (t!("sync.line.busy").into(), paper::muted(), false)
    } else if !prefs.enabled {
        (t!("sync.line.off").into(), paper::muted(), false)
    } else if let Some(t) = view.last_sync {
        (t!("sync.line.synced", ago = long_ago(t, now)), paper::muted(), true)
    } else {
        (t!("sync.line.never").into(), paper::muted(), false)
    };
    let mut lx = x;
    if tick {
        ui.icon(&l.icons.check, Rect::new(lx, a.y + 40.0, 14.0, 20.0), 14.0, paper::green());
        lx += 21.0;
    }

    // the switch and Sync now
    let sync_now = t!("sync.now");
    let bw = paper::pill_width(ui, sync_now, 14.0, 18.0) + 23.0;
    let button = Rect::new(x + w - bw, a.y + 10.0, bw, 40.0);
    let ready = prefs.enabled && !view.busy;
    if paper::pill(ui, Id::new("sync.now"), button, "", 14.0, Pill::Primary, ready) {
        cmds.push(Cmd::SyncNow);
    }
    let fg = Color::WHITE.mul_alpha(if ready { 1.0 } else { 0.6 });
    ui.icon(&l.sync_ui.icons.refresh, Rect::new(button.x + 18.0, button.y, 15.0, 40.0), 15.0, fg);
    ui.text(Rect::new(button.x + 41.0, button.y, button.w - 41.0, 40.0), sync_now, &TextStyle::new(14.0, fg).weight(500));
    let sx = button.x - 12.0 - 46.0;
    if paper::switch(ui, Id::new("sync.on"), sx, a.y + 16.0, prefs.enabled) {
        let mut p = prefs;
        p.enabled = !p.enabled;
        cmds.push(Cmd::SetSync(p));
    }
    let state = if prefs.enabled { t!("sync.state.on") } else { t!("sync.state.off") };
    let sw = ui.measure(state, &TextStyle::new(14.0, paper::muted())).ceil();
    ui.text(Rect::new(sx - 12.0 - sw, a.y + 16.0, sw + 2.0, 28.0), state, &TextStyle::new(14.0, paper::muted()));
    // the line sits below the switch, so it may run under the "Sync is on" label up to the button
    ui.text(Rect::new(lx, a.y + 40.0, (button.x - 12.0 - lx).max(60.0), 20.0), &line, &TextStyle::new(14.0, color).ellipsis());

    // the table; rows close up on short windows and scroll when even that does not fit
    let ty = a.y + 74.0;
    let avail = a.bottom() - ty - STORAGE_H - 14.0;
    let row_h = ((avail - 37.0) / 6.0).clamp(52.0, ROW_H);
    let body = (avail - 37.0).min(row_h * 6.0);
    let table = Rect::new(x, ty, w, 37.0 + body);
    ui.rect(table, &BoxStyle::solid(Color::WHITE).radius(14.0).border(1.0, paper::line()));
    ui.rect(Rect::new(x + 1.0, ty + 1.0, w - 2.0, 36.0), &BoxStyle::solid(paper::soft()).radius(13.0));
    ui.rect(Rect::new(x + 1.0, ty + 24.0, w - 2.0, 13.0), &BoxStyle::solid(paper::soft()));
    ui.rect(Rect::new(x + 1.0, ty + 37.0, w - 2.0, 1.0), &BoxStyle::solid(paper::line()));
    let c1 = x + w * 0.465;
    let c2 = x + w * 0.608;
    let c3 = x + w * 0.766;
    let head = TextStyle::new(12.0, paper::muted()).weight(600).spacing(0.5);
    for (cx, t) in [(x + 14.0, t!("sync.col.what")), (c1, t!("sync.col.sync")), (c2, t!("sync.col.size")), (c3, t!("sync.col.last"))] {
        ui.text(Rect::new(cx, ty, x + w - cx - 8.0, 37.0), t, &head);
    }
    let area = Rect::new(x, ty + 38.0, w, body - 2.0);
    widgets::scroll_view(ui, Id::new("sync.rows"), area, row_h * 6.0 - 2.0, |ui, off| {
        for kind in Kind::ALL {
            let i = kind.index();
            let y = area.y - off + i as f32 * row_h;
            let row = view.rows[i];
            let mid = y + row_h * 0.5;
            if i > 0 {
                ui.rect(Rect::new(x + 1.0, y - 1.0, w - 2.0, 1.0), &BoxStyle::solid(paper::line()));
            }
            let tile = Rect::new(x + 14.0, mid - 17.0, 34.0, 34.0);
            paper::fill(ui, tile, paper::soft(), 10.0);
            ui.icon(&l.sync_ui.icons.kinds[i], tile, 17.0, paper::link_blue());
            let tw = c1 - (tile.right() + 12.0) - 8.0;
            ui.text(Rect::new(tile.right() + 12.0, mid - 18.0, tw, 19.0), kind.title(), &TextStyle::new(15.0, paper::ink()).weight(500).ellipsis());
            ui.text(Rect::new(tile.right() + 12.0, mid + 1.0, tw, 17.0), kind.detail(), &TextStyle::new(12.5, paper::muted()).ellipsis());
            let on = prefs.get(kind);
            if paper::switch(ui, Id::new("sync.kind").with(i), c1, mid - 14.0, on) {
                let mut p = prefs;
                p.set(kind, !on);
                cmds.push(Cmd::SetSync(p));
            }
            ui.text(Rect::new(c2, mid - 10.0, c3 - c2, 20.0), &size(row.bytes), &TextStyle::new(14.0, paper::ink()));
            let when = match (on, row.synced_at) {
                (false, _) | (true, None) => t!("sync.row.never").to_string(),
                (true, Some(t)) => timefmt::recent_label(t, now),
            };
            let cw = x + w - c3 - 8.0;
            if row.needs_choice {
                ui.text(Rect::new(c3, mid - 20.0, cw, 18.0), &when, &TextStyle::new(14.0, paper::ink()).ellipsis());
                paper::tag(ui, c3, mid + 11.0, t!("sync.row.needs_choice"), Color::hex(0xffe9cc), Color::hex(0x7a3e00));
            } else {
                ui.text(Rect::new(c3, mid - 10.0, cw, 20.0), &when, &TextStyle::new(14.0, paper::ink()).ellipsis());
            }
        }
    });

    // storage
    let b = Rect::new(x, table.bottom() + 14.0, w, STORAGE_H - 2.0);
    paper::fill(ui, b, paper::soft(), 14.0);
    ui.text(Rect::new(b.x + 16.0, b.y + 12.0, b.w - 32.0, 18.0), t!("sync.storage.title"), &TextStyle::new(13.0, paper::ink()));
    let quota = if view.quota == 0 { 50 << 20 } else { view.quota };
    ui.text(Rect::new(b.x + 16.0, b.y + 12.0, b.w - 32.0, 18.0), &storage(view.used, quota), &TextStyle::new(13.0, paper::ink()).align(Align::Right));
    let bar = Rect::new(b.x + 16.0, b.y + 36.0, b.w - 32.0, 6.0);
    paper::fill(ui, bar, Color::hex(0xdde3ea), 3.0);
    if view.used > 0 {
        let f = (view.used as f64 / quota as f64).clamp(0.0, 1.0) as f32;
        paper::fill(ui, Rect::new(bar.x, bar.y, (bar.w * f).max(10.0), 6.0), Color::hex(0x3d99f6), 3.0);
    }
}

/// "just now", "2 minutes ago", "3 hours ago", "4 days ago".
fn long_ago(then: i64, now: i64) -> String {
    let s = (now - then).max(0) / 1000;
    match s {
        0..60 => t!("sync.ago.now").into(),
        60..3600 => t!("sync.ago.minutes", count = s / 60),
        3600..86400 => t!("sync.ago.hours", count = s / 3600),
        _ => t!("sync.ago.days", count = s / 86400),
    }
}

/// Height of the recent activity list, nothing without entries.
fn activity_height(s: &NetState) -> f32 {
    match s.sync.activity.len().min(3) {
        0 => 0.0,
        n => 18.0 + n as f32 * 26.0,
    }
}

/// Height of the right column above the activity list.
fn side_height(ui: &mut Ui, s: &NetState, w: f32, confirm: bool) -> f32 {
    let devices = 46.0 + s.sync.devices.len().max(1) as f32 * 58.0;
    let conflict = s.sync.conflict.as_ref().map_or(0.0, |c| conflict_height(ui, c, w) + 14.0);
    devices + 14.0 + conflict + if links_wrap(ui, w, confirm) { 48.0 } else { 24.0 }
}

/// The Download and Delete links share a line when both fit, else Delete goes under Download.
fn links_wrap(ui: &mut Ui, w: f32, confirm: bool) -> bool {
    let st = TextStyle::new(13.0, paper::red()).weight(500);
    let del = if confirm { t!("sync.delete.confirm") } else { t!("sync.delete") };
    23.0 + ui.measure(t!("sync.download"), &st).ceil() + 18.0 + 19.0 + ui.measure(del, &st).ceil() + 2.0 > w
}

/// The right column: devices, the conflict card, the data links and recent activity.
#[allow(clippy::too_many_arguments)]
fn side(l: &mut Launcher, ui: &mut Ui, a: Rect, s: &NetState, now: i64, cmds: &mut Vec<Cmd>, export: &mut bool) {
    let view = &s.sync;
    let (x, w) = (a.x, a.w);
    // the activity list is pinned to the bottom when there is room for it
    let activity_h = activity_height(s);
    let content = side_height(ui, s, w, l.sync_ui.confirm_delete);
    let show_activity = activity_h > 0.0 && (a.h >= 640.0 || a.h >= content + activity_h + 10.0);
    let scroll_h = a.h - if show_activity { activity_h + 10.0 } else { 0.0 };

    let devices_h = 46.0 + view.devices.len().max(1) as f32 * 58.0;
    let conflict_h = view.conflict.as_ref().map_or(0.0, |c| conflict_height(ui, c, w) + 14.0);
    let area = Rect::new(x, a.y, w, scroll_h);
    widgets::scroll_view(ui, Id::new("sync.side"), area, content, |ui, off| {
        let mut y = a.y - off;
        let card = Rect::new(x, y, w, devices_h);
        paper::fill(ui, card, paper::soft(), 14.0);
        paper::heading(ui, Rect::new(x + 16.0, y + 16.0, w - 32.0, 15.0), &format!("{} · {}", t!("sync.devices.heading"), view.devices.len()));
        let mut dy = y + 40.0;
        if view.devices.is_empty() {
            ui.text(Rect::new(x + 16.0, dy + 8.0, w - 32.0, 36.0), t!("sync.devices.empty"), &TextStyle::new(13.0, paper::muted()).line(18.0).wrap().top());
        }
        for (i, d) in view.devices.iter().enumerate() {
            device_row(l, ui, i, d, x + 16.0, dy, w - 32.0, now, cmds);
            dy += 58.0;
        }
        y += devices_h + 14.0;
        if let Some(c) = &view.conflict {
            conflict_card(ui, c, Rect::new(x, y, w, conflict_h - 14.0), view.busy, cmds);
            y += conflict_h;
        }

        // download / delete
        let dl = t!("sync.download");
        let del = if l.sync_ui.confirm_delete { t!("sync.delete.confirm") } else { t!("sync.delete") };
        ui.icon(&l.sync_ui.icons.download, Rect::new(x + 4.0, y, 14.0, 19.0), 14.0, paper::link_blue());
        if paper::link(ui, Id::new("sync.export"), x + 23.0, y, dl, 13.0, paper::link_blue()) {
            *export = true;
        }
        let (dx, y) = if links_wrap(ui, w, l.sync_ui.confirm_delete) {
            (x + 4.0, y + 24.0)
        } else {
            (x + 23.0 + ui.measure(dl, &TextStyle::new(13.0, paper::link_blue()).weight(500)).ceil() + 18.0, y)
        };
        ui.icon(&l.sync_ui.icons.trash, Rect::new(dx, y, 14.0, 19.0), 14.0, paper::red());
        if paper::link(ui, Id::new("sync.delete"), dx + 19.0, y, del, 13.0, paper::red()) {
            if std::mem::replace(&mut l.sync_ui.confirm_delete, true) {
                l.sync_ui.confirm_delete = false;
                cmds.push(Cmd::DeleteCloudData);
            }
        } else if ui.input.released {
            // any other click forgets the first press
            l.sync_ui.confirm_delete = false;
        }
    });

    if show_activity {
        let mut y = a.bottom() - activity_h - 2.0;
        paper::heading(ui, Rect::new(x + 4.0, y, w - 8.0, 15.0), t!("sync.activity.heading"));
        y += 21.0;
        for e in view.activity.iter().take(3) {
            let (what, when) = activity_line(e, now);
            ui.text(Rect::new(x + 4.0, y, w - 100.0, 20.0), &what, &TextStyle::new(13.0, paper::ink2()).ellipsis());
            ui.text(Rect::new(x + w - 104.0, y, 100.0, 20.0), &when, &TextStyle::new(13.0, paper::muted()).align(Align::Right));
            y += 26.0;
        }
    }
}

fn activity_line(e: &SyncActivity, now: i64) -> (String, String) {
    // the kind as it reads inside a sentence ("uploaded keybinds"); a kind this launcher doesn't know shows as sent
    let kind = match Kind::from_wire(&e.kind) {
        Some(Kind::Settings) => t!("sync.activity.kind.settings").to_string(),
        Some(Kind::Keybinds) => t!("sync.activity.kind.keybinds").to_string(),
        Some(Kind::Hud) => t!("sync.activity.kind.hud").to_string(),
        Some(Kind::Waypoints) => t!("sync.activity.kind.waypoints").to_string(),
        Some(Kind::Atlas) => t!("sync.activity.kind.atlas").to_string(),
        Some(Kind::Profiles) => t!("sync.activity.kind.profiles").to_string(),
        None => e.kind.clone(),
    };
    let device = e.device_name.as_str();
    let what = match e.action.as_str() {
        "upload" => t!("sync.activity.uploaded", device = device, kind = kind),
        "delete" if kind.is_empty() => t!("sync.activity.deleted_all", device = device),
        "delete" => t!("sync.activity.deleted", device = device, kind = kind),
        "quiet" => t!("sync.activity.quiet", device = device),
        other => format!("{device}: {other} {kind}"),
    };
    let when = if timefmt::day_number(e.at) == timefmt::day_number(now) { timefmt::clock(e.at) } else { timefmt::ago(e.at, now) };
    (what, when)
}

#[allow(clippy::too_many_arguments)]
fn device_row(l: &mut Launcher, ui: &mut Ui, i: usize, d: &Device, x: f32, y: f32, w: f32, now: i64, cmds: &mut Vec<Cmd>) {
    let tile = Rect::new(x, y + 7.0, 38.0, 38.0);
    paper::fill(ui, tile, Color::WHITE, 10.0);
    let lower = d.name.to_ascii_lowercase();
    let icon = if lower.contains("laptop") || lower.contains("book") { &l.sync_ui.icons.laptop } else { &l.sync_ui.icons.monitor };
    ui.icon(icon, tile, 19.0, paper::link_blue());
    let right = if d.current {
        let this_pc = t!("common.this_pc");
        let tw = ui.measure(this_pc, &TextStyle::new(12.0, paper::link_blue()).weight(500)).ceil() + 20.0;
        let r = Rect::new(x + w - tw, y + 14.0, tw, 24.0);
        paper::fill(ui, r, Color::hex(0xeaf3fe), 12.0);
        ui.text(r, this_pc, &TextStyle::new(12.0, paper::link_blue()).weight(500).align(Align::Center));
        tw
    } else {
        let armed = l.sync_ui.confirm_remove.as_deref() == Some(d.id.as_str());
        let label = if armed { t!("sync.device.sure") } else { t!("sync.device.remove") };
        let bw = paper::pill_width(ui, label, 13.0, 12.0);
        if paper::pill(ui, Id::new("sync.remove").with(i), Rect::new(x + w - bw, y + 11.0, bw, 30.0), label, 13.0, if armed { Pill::Danger } else { Pill::Outline }, true) {
            if armed {
                cmds.push(Cmd::RemoveDevice(d.id.clone()));
                l.sync_ui.confirm_remove = None;
            } else {
                l.sync_ui.confirm_remove = Some(d.id.clone());
            }
        }
        bw
    };
    let tw = w - 50.0 - right - 8.0;
    ui.text(Rect::new(x + 50.0, y + 8.0, tw, 19.0), &d.name, &TextStyle::new(14.5, paper::ink()).weight(500).ellipsis());
    let age = now - d.last_seen_at;
    let seen = if age < 86_400_000 { t!("sync.device.synced", ago = timefmt::ago(d.last_seen_at, now)) } else { timefmt::ago(d.last_seen_at, now) };
    let sub = if d.os.is_empty() { seen } else { format!("{} · {seen}", d.os) };
    ui.text(Rect::new(x + 50.0, y + 28.0, tw, 17.0), &sub, &TextStyle::new(12.5, paper::muted()).ellipsis());
}

/// "Desktop PC changed 3 keys at 21:14. Laptop changed 2 keys at 19:40. Pick what to keep."
fn conflict_text(c: &Conflict) -> String {
    let side = |who: &str, n: usize, at: Option<i64>| match (c.kind == Kind::Keybinds, at) {
        (true, None) => t!("sync.conflict.keys", device = who, count = n),
        (true, Some(t)) => t!("sync.conflict.keys_at", device = who, count = n, time = timefmt::clock(t)),
        (false, None) => t!("sync.conflict.things", device = who, count = n),
        (false, Some(t)) => t!("sync.conflict.things_at", device = who, count = n, time = timefmt::clock(t)),
    };
    t!("sync.conflict.text", here = side(&c.here_device, c.here_changes, c.here_at), cloud = side(&c.cloud_device, c.cloud_changes, c.cloud_at))
}

fn conflict_height(ui: &mut Ui, c: &Conflict, w: f32) -> f32 {
    let body = ui.text_height(&conflict_text(c), &TextStyle::new(13.0, paper::ink2()).line(18.0).wrap(), w - 32.0).1;
    let title = conflict_title_h(ui, c, w - 32.0);
    let buttons = conflict_buttons(ui, w - 32.0).last().map_or(40.0, |b| b.1 + 40.0);
    16.0 + title + 8.0 + body + 8.0 + c.rows.len().min(3) as f32 * 22.0 + 8.0 + 8.0 + buttons + 16.0
}

fn conflict_title_style() -> TextStyle {
    TextStyle::new(16.0, Color::hex(0x5c2e00)).weight(500).wrap().top()
}

/// The title's height: one line, or two when a language needs them.
fn conflict_title_h(ui: &mut Ui, c: &Conflict, w: f32) -> f32 {
    let title = t!("sync.conflict.title", kind = c.kind.title());
    ui.text_height(&title, &conflict_title_style(), w).1.clamp(22.0, 44.0)
}

/// The three choices as (x, y, width) inside the card's inner width: thirds when every label fits its third, else
/// widths that follow the words, else the two Keeps side by side over Merge, else one under the other.
fn conflict_buttons(ui: &mut Ui, w: f32) -> Vec<(f32, f32, f32)> {
    let st = TextStyle::new(14.0, paper::ink()).weight(500);
    let need: Vec<f32> = [t!("sync.conflict.keep_here"), t!("sync.conflict.keep_cloud"), t!("sync.conflict.merge")].iter().map(|l| ui.measure(l, &st).ceil() + 20.0).collect();
    let third = (w - 16.0) / 3.0;
    if need.iter().all(|n| *n <= third) {
        return (0..3).map(|i| (i as f32 * (third + 8.0), 0.0, third)).collect();
    }
    let sum: f32 = need.iter().sum();
    if sum + 16.0 <= w {
        let extra = (w - 16.0 - sum) / 3.0;
        let mut x = 0.0;
        return need
            .iter()
            .map(|n| {
                let b = (x, 0.0, n + extra);
                x += n + extra + 8.0;
                b
            })
            .collect();
    }
    let half = (w - 8.0) / 2.0;
    if need[0] <= half && need[1] <= half {
        return vec![(0.0, 0.0, half), (half + 8.0, 0.0, half), (0.0, 48.0, w)];
    }
    (0..3).map(|i| (0.0, i as f32 * 48.0, w)).collect()
}

fn conflict_card(ui: &mut Ui, c: &Conflict, r: Rect, busy: bool, cmds: &mut Vec<Cmd>) {
    ui.rect(r, &BoxStyle::solid(Color::hex(0xfff4e5)).radius(14.0).border(1.0, Color::hex(0xf2c98a)));
    let (x, w) = (r.x + 16.0, r.w - 32.0);
    let dark = Color::hex(0x4a2a00);
    let mut y = r.y + 16.0;
    let title = t!("sync.conflict.title", kind = c.kind.title());
    let th = conflict_title_h(ui, c, w);
    let st = if th > 22.0 { conflict_title_style() } else { TextStyle::new(16.0, Color::hex(0x5c2e00)).weight(500).ellipsis() };
    ui.text(Rect::new(x, y, w, th), &title, &st);
    y += th + 8.0;
    let text = conflict_text(c);
    let st = TextStyle::new(13.0, dark).line(18.0).wrap().top();
    let h = ui.text_height(&text, &st, w).1;
    ui.text(Rect::new(x, y, w, h), &text, &st);
    y += h + 12.0;
    for d in c.rows.iter().take(3) {
        // right to left so the two values can be bold
        let mut right = x + w;
        let mut part = |ui: &mut Ui, s: &str, weight: u16| {
            let st = TextStyle::new(13.0, dark).weight(weight);
            let tw = ui.measure(s, &st);
            right -= tw;
            ui.text(Rect::new(right, y, tw + 2.0, 22.0), s, &st);
        };
        // "R on this PC · G in cloud", drawn in pieces so the values can be bold
        part(ui, &format!(" {}", t!("sync.conflict.row.in_cloud")), 400);
        part(ui, &d.cloud, 600);
        part(ui, &format!(" {} · ", t!("sync.conflict.row.on_this_pc")), 400);
        part(ui, &d.here, 600);
        ui.text(Rect::new(x, y, (right - x - 8.0).max(40.0), 22.0), &d.what, &TextStyle::new(13.0, dark).ellipsis());
        y += 22.0;
    }
    y += 12.0;
    let at = conflict_buttons(ui, w);
    for (i, (label, choice)) in [(t!("sync.conflict.keep_here"), Choice::ThisPc), (t!("sync.conflict.keep_cloud"), Choice::Cloud), (t!("sync.conflict.merge"), Choice::Merge)].into_iter().enumerate() {
        let kind = if choice == Choice::Merge { Pill::Primary } else { Pill::Outline };
        let (bx, by, bw) = at[i];
        if paper::pill(ui, Id::new("sync.choice").with(i), Rect::new(x + bx, y + by, bw, 40.0), label, 14.0, kind, !busy) {
            cmds.push(Cmd::Resolve(c.kind, choice));
        }
    }
}
