//! Play: logo, the big Play button and three cards. Once the account is on Jello Network the cards
//! become the friends who are playing and the party.
use crate::launcher::{Launcher, Phase, Screen};
use crate::network::types::{PARTY_MAX, PresenceState};
use crate::network::{Cmd, NetState};
use crate::screens::friends::{self, dimension_dot, dimension_name, jello_tag};
use crate::screens::paper;
use crate::shell::{self, Wall};
use crate::updater::ClientPhase;
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets::{self, ButtonKind};
use jello_ui::{Align, Color, Ease, Id, Rect, TextStyle, Ui, Xf};

const WHITE: Color = Color::WHITE;

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    let sz = ui.size();
    // parallax: pointer x relative to the window, eased like the mock's 0.35 s transition
    let mx = if ui.input.mouse_inside { (ui.input.mouse.x / sz.x).clamp(0.0, 1.0) } else { 0.5 };
    let d = ui.tween(Id::new("parallax"), mx - 0.5, 0.35, Ease::OUT);
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Parallax(d));

    let mut go = l.sidebar(ui, Some(0), true, false);
    let (tb, to) = l.toolbar(ui, true);
    go = to.or(go);

    // centre column
    let cx = 252.0 + (sz.x - 252.0) * 0.5;
    let logo = l.assets.as_ref().unwrap().logo;
    let network = l.net.joined();
    // the friends and party cards are taller, so the logo gives them room
    let lw = if !network { 400.0 } else if sz.y >= 720.0 { 250.0 } else { 180.0 };
    let lh = (lw * logo.h / logo.w).round();
    let logo_y = if !network { 150.0 } else if sz.y >= 720.0 { (174.0 - lh * 0.5).max(84.0).round() } else { 66.0 };
    let logo_r = Rect::new((cx - lw * 0.5).round(), logo_y, lw, lh);
    let xf = ui.pop(logo_r.center(), 0.1, 0.65);
    ui.with_xf(xf, |ui| ui.image_fit(logo, logo_r));

    let label = match l.play.as_ref().map(|p| &p.phase) {
        Some(Phase::Preparing) => "Starting…",
        Some(Phase::Running) => "Playing",
        _ => "Play",
    };
    let btn_y = if network && sz.y >= 720.0 { 244.0 } else { logo_r.bottom() + if network { 10.0 } else { 26.0 } };
    let client = l.updates.client.as_ref().map(|j| (j.version.clone(), j.phase.clone()));
    let btn = if client.is_some() { Rect::new((cx - 191.0).round(), btn_y, 382.0, 60.0) } else { Rect::new((cx - 118.0).round(), btn_y, 236.0, 60.0) };
    let xf = ui.pop(btn.center(), 0.25, 0.65);
    ui.with_xf(xf, |ui| {
        if let Some((v, phase)) = &client {
            updating_button(l, ui, btn, v, phase);
        } else if widgets::primary_button(ui, Id::new("play"), btn, Some(&l.icons.play), label).clicked {
            match l.play.as_ref().map(|p| &p.phase) {
                Some(Phase::Preparing) => go = Some(Screen::Launching),
                Some(Phase::Running) => go = Some(Screen::Logs),
                _ => l.start_play(),
            }
        }
    });
    let cap = Rect::new(252.0, btn.bottom() + if network && sz.y < 720.0 { 8.0 } else { 20.0 }, sz.x - 252.0, 17.0);
    let profile = l.selected_profile().name.clone();
    let running = l.play.as_ref().is_some_and(|p| p.running());
    let xf = ui.rise(28.0, 0.35, 0.7, Ease::OUT);
    ui.with_xf(xf, |ui| {
        // text-shadow: 0 1px 6px rgba(0,0,0,.25), approximated with a soft dark copy
        let s = if let Some((_, phase)) = &client {
            if *phase == ClientPhase::WaitingForGame {
                "Jello never changes files while Minecraft is open. The update waits and starts when you close the game.".to_string()
            } else {
                "Updating happens before the game starts. Close this window and it stops safely.".to_string()
            }
        } else if running {
            format!("{profile} profile · Minecraft is running")
        } else if network && let Some(p) = &l.net.state.party {
            let version = l.selected_profile().version.clone();
            match &p.server {
                Some(sv) => format!("{profile} profile · Jello {version} · Your party is joining {}", sv.label()),
                None => format!("{profile} profile · Jello {version} · In a party of {}", p.members.len()),
            }
        } else {
            format!("{profile} profile · Jello {}", l.selected_profile().version)
        };
        ui.text(cap.translate(0.0, 1.0), &s, &TextStyle::new(13.0, Color::black(0.12)).align(Align::Center));
        ui.text(cap, &s, &TextStyle::new(13.0, Color::white(0.86)).align(Align::Center));
    });
    notice(l, ui, Rect::new(252.0, cap.bottom() + 14.0, sz.x - 252.0, 0.0));

    if network {
        go = network_cards(l, ui).or(go);
        shell::window_chrome(ui, tb);
        return go;
    }

    // cards
    let gx = 262.0;
    let gw = sz.x - gx - 20.0;
    let cw = (gw - 28.0) / 3.0;
    let xf = ui.rise(28.0, 0.35, 0.7, Ease::OUT);
    ui.with_xf(xf, |ui| {
        for i in 0..3 {
            let r = Rect::new((gx + i as f32 * (cw + 14.0)).round(), sz.y - 20.0 - 156.0, cw.round(), 156.0);
            let id = Id::new("card").with(i);
            let hov = ui.hovered(Rect::new(r.x, r.y - 4.0, r.w, r.h + 4.0));
            let h = ui.tween(id, if hov { 1.0 } else { 0.0 }, 0.2, Ease::SPRING);
            ui.with_xf(Xf::offset(0.0, -4.0 * h), |ui| {
                ui.rect(r, &style::glass(22.0));
                let (x, y, w) = (r.x + 19.0, r.y + 17.0, r.w - 38.0);
                let head = TextStyle::new(12.0, Color::white(0.7)).weight(600).spacing(0.5);
                match i {
                    0 => {
                        ui.text(Rect::new(x, y, w, 16.0), "WHAT'S NEW", &head);
                        ui.text(Rect::new(x, y + 23.0, w, 23.0), "Wardrobe, emotes and skins", &TextStyle::new(17.0, WHITE).weight(500));
                        ui.text(Rect::new(x, y + 53.0, w, 36.0), "Free capes, wings, hats and emotes. A skin library you can switch with one click.", &TextStyle::new(13.0, Color::white(0.82)).line(18.0).wrap().top());
                        ui.text(Rect::new(x, r.bottom() - 17.0 - 17.0, w, 17.0), "Read more", &TextStyle::new(13.0, WHITE).weight(500));
                    }
                    1 => {
                        ui.text(Rect::new(x, y, w, 16.0), "JUMP BACK IN", &head);
                        let rows = [("[server you played]", "Multiplayer", 0x5aa9ff, 0x2f6fd6), ("Survival world", "Singleplayer", 0x7ee08a, 0x3e8f3a)];
                        for (k, (name, sub, c0, c1)) in rows.iter().enumerate() {
                            let ry = y + 22.0 + k as f32 * 44.0;
                            ui.rect(Rect::new(x, ry + 6.0, 32.0, 32.0), &BoxStyle::gradient(135.0, Color::hex(*c0), Color::hex(*c1)).radius(8.0));
                            ui.text(Rect::new(x + 42.0, ry + 4.5, w - 120.0, 19.0), name, &TextStyle::new(14.0, WHITE).weight(500).ellipsis());
                            ui.text(Rect::new(x + 42.0, ry + 23.5, w - 120.0, 16.0), sub, &TextStyle::new(12.0, Color::white(0.7)));
                            let bw = widgets::button_width(ui, "Join", 14.0);
                            widgets::button(ui, id.with(k), Rect::new(x + w - bw, ry + 8.0, bw, 28.0), "Join", ButtonKind::Soft);
                        }
                    }
                    _ => {
                        ui.text(Rect::new(x, y, w, 17.0), "SCREENSHOTS", &head);
                        ui.text(Rect::new(x, y, w, 17.0), "See all", &TextStyle::new(13.0, WHITE).weight(500).align(Align::Right));
                        let th = r.bottom() - 17.0 - (y + 27.0);
                        let tw = (w - 16.0) / 3.0;
                        let cols = [(0x8fb4ff, 0x5d8a3a, 0.52), (0xff9a5a, 0x3b2a4a, 0.45), (0x1b2340, 0x2a2f3a, 0.60)];
                        for (k, (a, b, at)) in cols.iter().enumerate() {
                            ui.rect(Rect::new(x + k as f32 * (tw + 8.0), y + 27.0, tw, th), &BoxStyle::split(180.0, Color::hex(*a), Color::hex(*b), *at).radius(10.0));
                        }
                    }
                }
            });
        }
    });

    shell::window_chrome(ui, tb);
    go
}

/// Play while Jello's own files are updated first (`autoupdate-PlayUpdate`): the progress fills the button; while
/// the game has the files open it waits, greyed, as "Game is running".
fn updating_button(l: &Launcher, ui: &mut Ui, r: Rect, version: &str, phase: &ClientPhase) {
    let radius = r.h * 0.5;
    let ts = TextStyle::new(19.0, WHITE).weight(600);
    if *phase == ClientPhase::WaitingForGame {
        ui.rect(r, &BoxStyle::solid(Color::white(0.12)).radius(radius).border(1.0, Color::white(0.35)));
        let label = "Game is running";
        let ts = TextStyle::new(19.0, Color::white(0.72)).weight(500);
        let tw = ui.measure(label, &ts).ceil();
        let x0 = r.x + (r.w - tw - 28.0) * 0.5;
        ui.icon(&l.icons.pause, Rect::new(x0, r.y, 16.0, r.h), 14.0, Color::white(0.72));
        ui.text(Rect::new(x0 + 28.0, r.y, tw + 2.0, r.h), label, &ts);
        ui.request_frame_in(1.0);
        return;
    }
    let frac = match phase {
        ClientPhase::Downloading { done, total } if *total > 0 => *done as f32 / *total as f32,
        ClientPhase::Swapping => 1.0,
        _ => 0.0,
    };
    let f = ui.tween(Id::new("play.update"), frac, 0.3, Ease::OUT);
    ui.rect(r, &style::glass(radius));
    if f > 0.001 {
        ui.with_clip(Rect::new(r.x, r.y, r.w * f, r.h), |ui| ui.rect(r, &style::primary(radius)));
    }
    let label = match phase {
        ClientPhase::Planning => "Checking Jello's files".to_string(),
        ClientPhase::Swapping => format!("Installing Jello {}", crate::updater::short(version)),
        _ => format!("Updating Jello to {} · {:.0}%", crate::updater::short(version), (frac * 100.0).floor()),
    };
    let tw = ui.measure(&label, &ts).ceil();
    let x0 = r.x + (r.w - tw - 26.0) * 0.5;
    ui.icon(&l.icons.download, Rect::new(x0, r.y, 16.0, r.h), 16.0, WHITE);
    ui.text(Rect::new(x0 + 26.0, r.y, tw + 2.0, r.h), &label, &ts);
}

/// "Friends playing now" and the party, along the bottom.
fn network_cards(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    let sz = ui.size();
    let s = l.net.state.clone();
    let height = (sz.y - 330.0).clamp(206.0, 282.0);
    let gw = sz.x - 262.0 - 20.0;
    let fw = ((gw - 14.0) * 1.75 / 2.75).round();
    let top = sz.y - 20.0 - height;
    let left = Rect::new(262.0, top, fw, height);
    let right = Rect::new(left.right() + 14.0, top, gw - fw - 14.0, height);
    let mut go = None;
    let mut join = None;
    let mut launch = false;
    let mut cmds = Vec::new();
    let xf = ui.rise(28.0, 0.35, 0.7, Ease::OUT);
    ui.with_xf(xf, |ui| {
        ui.rect(left, &style::glass(22.0));
        ui.rect(right, &style::glass(22.0));
        friends_card(l, ui, left, &s, &mut go, &mut join);
        party_card(l, ui, right, &s, &mut go, &mut cmds, &mut launch);
    });
    for c in cmds {
        l.net.send(c);
    }
    if let Some(address) = join {
        l.join_server(&address);
        go = Some(l.screen);
    }
    if launch && let Some(p) = l.net.state.party.clone() {
        l.net.state.launching = false;
        l.launch_party(&p);
        go = Some(l.screen);
    }
    go
}

fn friends_card(l: &mut Launcher, ui: &mut Ui, r: Rect, s: &NetState, go: &mut Option<Screen>, join: &mut Option<String>) {
    let (x, w) = (r.x + 18.0, r.w - 36.0);
    let head = TextStyle::new(12.0, Color::white(0.86)).weight(600).spacing(0.5);
    ui.text(Rect::new(x, r.y + 18.0, w, 16.0), "FRIENDS PLAYING NOW", &head);

    let count = format!("{} of {} online", s.online_friends(), s.friends.friends.len());
    let ts = TextStyle::new(13.0, WHITE).weight(500);
    let cw = ui.measure(&count, &ts).ceil();
    let more = Rect::new(r.right() - 18.0 - cw - 18.0, r.y + 14.0, cw + 18.0, 24.0);
    let resp = ui.interact(Id::new("home.friends"), more);
    ui.text(Rect::new(more.x, more.y, cw + 2.0, more.h), &count, &ts);
    ui.icon(&l.icons.chevron_right, Rect::new(more.right() - 12.0, more.y, 12.0, more.h), 12.0, WHITE);
    if resp.clicked {
        *go = Some(Screen::Friends);
    }

    let playing: Vec<_> = s.friends.friends.iter().filter(|f| f.presence.state == PresenceState::InGame).collect();
    let y = r.y + 46.0;
    let h = r.bottom() - 18.0 - y;
    if playing.is_empty() {
        let text = if s.friends.friends.is_empty() { "Add friends by their Minecraft name and you can join them from here." } else { "Nobody is playing right now." };
        ui.text(Rect::new(x, y, w, h - 40.0), text, &TextStyle::new(14.0, Color::white(0.8)).align(Align::Center).wrap());
        let label = if s.friends.friends.is_empty() { "Add a friend" } else { "See everyone" };
        let bw = widgets::button_width(ui, label, 18.0);
        if widgets::button(ui, Id::new("home.addfriend"), Rect::new(x + (w - bw) * 0.5, y + h - 40.0, bw, 34.0), label, ButtonKind::Soft).clicked {
            *go = Some(Screen::Friends);
        }
        return;
    }
    let n = if r.w >= 540.0 { 3 } else { 2 };
    let tw = (w - 12.0 * (n as f32 - 1.0)) / n as f32;
    for (i, f) in playing.iter().take(n).enumerate() {
        let t = Rect::new(x + i as f32 * (tw + 12.0), y, tw, h);
        ui.rect(t, &BoxStyle::solid(Color::white(0.14)).radius(16.0).border(1.0, Color::white(0.18)));
        let face = Rect::new(t.x + 14.0, t.y + 14.0, 44.0, 44.0);
        l.faces.draw(ui, face, 11.0, &f.uuid, &f.name);
        friends::presence_dot(ui, face, PresenceState::InGame, Color::rgba(40, 60, 80, 0.9));
        let nx = face.right() + 10.0;
        ui.text(Rect::new(nx, face.y + 2.0, t.right() - 10.0 - nx, 19.0), &f.name, &TextStyle::new(15.0, WHITE).weight(500).ellipsis());
        jello_tag(ui, nx, face.y + 33.0, Color::white(0.16), WHITE);

        let server = f.presence.server.as_ref();
        let place = server.map_or("Singleplayer", |sv| sv.label());
        ui.text(Rect::new(t.x + 14.0, t.y + 67.0, t.w - 28.0, 19.0), place, &TextStyle::new(14.0, WHITE).weight(500).ellipsis());
        if let Some(d) = &f.presence.dimension {
            ui.rect(Rect::new(t.x + 14.0, t.y + 97.0, 8.0, 8.0), &BoxStyle::solid(dimension_dot(Some(d))).radius(4.0));
            ui.text(Rect::new(t.x + 28.0, t.y + 92.0, t.w - 40.0, 18.0), dimension_name(d), &TextStyle::new(13.0, Color::white(0.86)).ellipsis());
        }
        if let Some(sv) = server.filter(|sv| !sv.address.is_empty()) {
            let b = Rect::new(t.x + 14.0, t.bottom() - 14.0 - 36.0, t.w - 28.0, 36.0);
            if paper::pill(ui, Id::new("home.join").with(i), b, "Join", 14.0, paper::Pill::Primary, true) {
                *join = Some(sv.address.clone());
            }
        }
    }
}

fn party_card(l: &mut Launcher, ui: &mut Ui, r: Rect, s: &NetState, go: &mut Option<Screen>, cmds: &mut Vec<Cmd>, launch: &mut bool) {
    let (x, w) = (r.x + 18.0, r.w - 36.0);
    let head = TextStyle::new(12.0, Color::white(0.86)).weight(600).spacing(0.5);
    let button = Rect::new(x, r.bottom() - 18.0 - 40.0, w, 40.0);
    let Some(p) = &s.party else {
        ui.text(Rect::new(x, r.y + 18.0, w, 16.0), "PARTY", &head);
        ui.text(Rect::new(x, r.y + 38.0, w, 22.0), "Play together", &TextStyle::new(17.0, WHITE).weight(500));
        let text = match s.invites.first() {
            Some(v) => format!("{} invited you to their party.", v.from.name),
            None => "Everyone launches the same profile and server.".to_string(),
        };
        ui.text(Rect::new(x, r.y + 64.0, w, 40.0), &text, &TextStyle::new(13.0, Color::white(0.86)).line(18.0).wrap().top());
        match s.invites.first() {
            Some(v) => {
                let from = Rect::new(x, r.y + 112.0, 44.0, 44.0);
                l.faces.draw(ui, from, 11.0, &v.from.uuid, &v.from.name);
                if paper::pill(ui, Id::new("home.joinparty"), button, "Join party", 14.0, paper::Pill::Primary, true) {
                    cmds.push(Cmd::JoinParty(v.party_id.clone()));
                }
            }
            None => {
                if paper::pill(ui, Id::new("home.startparty"), button, "Start a party", 14.0, paper::Pill::Primary, true) {
                    cmds.push(Cmd::SetupParty { profile: l.launch_profile(), server: None });
                    *go = Some(Screen::Party);
                }
            }
        }
        return;
    };

    ui.text(Rect::new(x, r.y + 18.0, w, 16.0), &format!("PARTY · {} OF {PARTY_MAX}", p.members.len()), &head);
    let leave_w = ui.measure("Leave", &TextStyle::new(13.0, WHITE).weight(500)).ceil();
    if paper::link(ui, Id::new("home.leave"), r.right() - 18.0 - leave_w, r.y + 16.0, "Leave", 13.0, WHITE) {
        cmds.push(Cmd::LeaveParty);
    }
    let roomy = r.h >= 260.0;
    ui.text(Rect::new(x, r.y + 37.0, w, 21.0), "Play together", &TextStyle::new(17.0, WHITE).weight(500));
    if roomy {
        ui.text(Rect::new(x, r.y + 61.0, w, 18.0), "Everyone launches the same profile and server.", &TextStyle::new(13.0, Color::white(0.86)).ellipsis());
    }

    // heads, the leader crowned, then the way to invite more
    let ay = r.y + if roomy { 90.0 } else { 64.0 };
    let n = p.members.len().min(PARTY_MAX);
    let slots = n + usize::from(n < PARTY_MAX);
    let step = if slots > 1 { ((w - 44.0) / (slots as f32 - 1.0)).min(58.0) } else { 0.0 };
    let me = s.account.clone().unwrap_or_default();
    for (i, m) in p.members.iter().take(n).enumerate() {
        let a = Rect::new(x + i as f32 * step, ay, 44.0, 44.0);
        l.faces.draw(ui, a, 11.0, &m.uuid, &m.name);
        if m.uuid == p.leader {
            ui.icon(&l.icons.crown, Rect::new(a.x - 4.0, a.y - 9.0, 16.0, 16.0), 16.0, Color::hex(0xffd36a));
        } else {
            let badge = Rect::new(a.right() - 14.0, a.bottom() - 14.0, 18.0, 18.0);
            if m.ready {
                ui.rect(badge, &BoxStyle::solid(paper::green()).radius(9.0).border(1.5, Color::white(0.5)));
                ui.icon(&l.icons.check, badge, 11.0, WHITE);
            } else {
                ui.rect(badge, &BoxStyle::solid(Color::hex(0x6b7280)).radius(9.0).border(1.5, Color::white(0.5)));
                ui.rect(badge.centered(6.0, 6.0), &BoxStyle::solid(Color::white(0.85)).radius(3.0));
            }
        }
    }
    if n < PARTY_MAX {
        let a = Rect::new(x + n as f32 * step, ay, 44.0, 44.0);
        let id = Id::new("home.invite");
        let resp = ui.interact(id, a);
        let h = ui.hover_t(id, resp.hovered);
        ui.rect(a, &BoxStyle::solid(Color::white(0.10 * h)).radius(22.0).border(1.0, Color::white(0.55)));
        ui.icon(&l.icons.plus, a, 18.0, WHITE);
        if resp.clicked {
            *go = Some(Screen::Party);
        }
    }

    let info = Rect::new(x, ay + 54.0, w, (button.y - 18.0 - ay - 54.0).clamp(0.0, 60.0));
    if info.h >= 44.0 {
        ui.rect(info, &BoxStyle::solid(Color::rgba(0, 10, 25, 0.22)).radius(14.0));
        let profile = p.profile.as_ref().map_or("Not picked".into(), |q| format!("{} · {} {}", q.name, if q.client == "jello_legit" { "Jello Legit" } else { "Jello" }, q.version));
        let server = p.server.as_ref().map_or("None".into(), |sv| sv.label().to_string());
        for (k, (name, value)) in [("Profile", profile), ("Server", server)].iter().enumerate() {
            let row = Rect::new(info.x + 12.0, info.y + info.h * 0.5 - 21.0 + k as f32 * 24.0, info.w - 24.0, 18.0);
            ui.text(row, name, &TextStyle::new(13.0, Color::white(0.82)));
            ui.text(Rect::new(row.x + 56.0, row.y, row.w - 56.0, row.h), value, &TextStyle::new(13.0, WHITE).weight(600).align(Align::Right).ellipsis());
        }
    }

    let playing = l.game_running();
    let leader = s.is_leader();
    let ready = p.members.iter().any(|m| m.uuid == me && m.ready);
    let label = if playing {
        "Minecraft is running"
    } else if leader {
        "Launch together"
    } else if s.launching {
        "Launch and join them"
    } else if ready {
        "Ready · waiting for the leader"
    } else {
        "I'm ready"
    };
    let id = Id::new("home.launch");
    if paper::pill(ui, id, button, "", 14.0, paper::Pill::Primary, !playing) {
        if leader {
            cmds.push(Cmd::LaunchTogether);
        } else if s.launching {
            *launch = true;
        } else {
            cmds.push(Cmd::SetReady(!ready));
        }
    }
    let lw = ui.measure(label, &TextStyle::new(14.0, WHITE).weight(500)).ceil();
    let arrow = !playing && (leader || s.launching);
    let lx = button.x + (button.w - lw - if arrow { 18.0 } else { 0.0 }) * 0.5;
    if arrow {
        ui.icon(&l.icons.play, Rect::new(lx, button.y, 11.0, button.h), 11.0, WHITE);
    }
    ui.text(Rect::new(lx + if arrow { 18.0 } else { 0.0 }, button.y, lw + 2.0, button.h), label, &TextStyle::new(14.0, WHITE).weight(500));
}

/// The message under the caption (an error from the last Play, a crash). Click to dismiss.
fn notice(l: &mut Launcher, ui: &mut Ui, area: Rect) {
    let Some(n) = &l.notice else { return };
    let w = (area.w - 80.0).clamp(300.0, 620.0);
    let ts = TextStyle::new(13.0, Color::white(0.95)).wrap().top().line(18.0);
    // a "Sign in" button takes the right end of the box
    let btn_w = if n.sign_in { widgets::button_width(ui, "Sign in", 18.0) + 12.0 } else { 0.0 };
    let th = ui.text_height(&n.text, &ts, w - 40.0 - btn_w).1.max(18.0);
    let r = Rect::new((area.x + (area.w - w) * 0.5).round(), area.y, w, (th + 24.0).max(if n.sign_in { 58.0 } else { 0.0 }));
    let xf = ui.rise(14.0, 0.0, 0.5, Ease::SPRING);
    let (text, error, sign_in) = (n.text.clone(), n.error, n.sign_in);
    let mut dismiss = false;
    let mut open_sign_in = false;
    ui.with_xf(xf, |ui| {
        let tint = if error { Color::rgba(255, 95, 87, 0.30) } else { Color::rgba(61, 153, 246, 0.30) };
        let mut st = style::glass(16.0);
        st.fill = [tint; 3];
        ui.rect(r, &st);
        ui.text(Rect::new(r.x + 20.0, r.y + 12.0, w - 40.0 - btn_w, th), &text, &ts);
        dismiss = ui.interact(Id::new("notice"), r).clicked;
        if sign_in {
            let bw = btn_w - 12.0;
            open_sign_in = widgets::button(ui, Id::new("notice.signin"), Rect::new(r.right() - 16.0 - bw, r.y + (r.h - 32.0) * 0.5, bw, 32.0), "Sign in", ButtonKind::Soft).clicked;
        }
    });
    if open_sign_in {
        l.enter_sign_in(Screen::Home);
    } else if dismiss {
        l.notice = None;
    }
}
