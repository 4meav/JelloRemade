//! Friends: who is playing, requests, adding a friend, and the selected friend's profile card.
use crate::launcher::{Launcher, Screen};
use crate::network::types::{Activity, Friend, Presence, PresenceState};
use crate::network::{Cmd, Link, NetState};
use crate::screens::join;
use crate::screens::paper::{self, Pill};
use crate::shell::{self, Wall};
use crate::timefmt;
use jello_core::t;
use jello_ui::style::BoxStyle;
use jello_ui::widgets;
use jello_ui::{Align, Color, Id, Rect, TextStyle, Ui};

pub const NAV: usize = 6;

/// What the page keeps between frames.
#[derive(Default)]
pub struct FriendsState {
    /// The friend whose card is shown (uuid).
    pub selected: Option<String>,
    add: String,
    /// "remove" or "block" pressed once: press again to do it.
    confirm: Option<&'static str>,
    reporting: bool,
}

pub fn dimension_name(d: &str) -> &str {
    match d {
        "minecraft:overworld" => t!("friends.dimension.overworld"),
        "minecraft:the_nether" => t!("friends.dimension.nether"),
        "minecraft:the_end" => t!("friends.dimension.end"),
        other => other.rsplit(':').next().unwrap_or(other),
    }
}

pub fn dimension_dot(d: Option<&str>) -> Color {
    Color::hex(match d {
        Some("minecraft:the_nether") => 0xff8a4c,
        Some("minecraft:the_end") => 0xb39ddb,
        _ => 0x6fcf7f,
    })
}

/// "Pinegrove SMP · Overworld", "In the launcher", "Last seen 3 h ago".
pub fn status_line(p: &Presence, now: i64) -> String {
    match p.state {
        PresenceState::InGame => match (&p.server, p.activity) {
            (Some(s), _) => match &p.dimension {
                Some(d) => format!("{} · {}", s.label(), dimension_name(d)),
                None => s.label().to_string(),
            },
            (None, Some(Activity::Singleplayer)) => t!("friends.status.singleplayer").into(),
            _ => t!("friends.status.in_game").into(),
        },
        PresenceState::Online => match p.activity {
            Some(Activity::Menu) => t!("friends.status.menu").into(),
            _ => t!("friends.status.launcher").into(),
        },
        _ => match p.last_seen_at {
            Some(t) => t!("friends.status.last_seen", ago = timefmt::ago(t, now)),
            None => t!("friends.status.offline").into(),
        },
    }
}

/// The presence dot on a head's corner.
pub fn presence_dot(ui: &mut Ui, head: Rect, state: PresenceState, ring: Color) {
    if state == PresenceState::Offline {
        return;
    }
    let c = if state == PresenceState::InGame { Color::hex(0x3d99f6) } else { Color::hex(0x6fcf7f) };
    let r = Rect::new(head.right() - 10.0, head.bottom() - 10.0, 15.0, 15.0);
    ui.rect(r, &BoxStyle::solid(c).radius(7.5).border(2.0, ring));
}

/// "Home server · 34 ms": the link, named by the server it is to.
pub fn link_line(s: &NetState) -> (String, Color) {
    let name = s.server.as_ref().map_or("Jello Orbit", |v| v.name.as_str());
    match s.link {
        Link::Online { ping_ms: Some(p) } => (t!("friends.link.ping", server = name, ms = p), paper::green()),
        Link::Online { ping_ms: None } => (name.to_string(), paper::green()),
        Link::Connecting => (t!("friends.link.connecting", server = name), paper::muted()),
        _ => (t!("friends.link.offline", server = name), Color::hex(0x8a919e)),
    }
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
    let now = timefmt::now_ms();
    let r = join::sheet_rect(ui);
    let card_w = if r.w >= 760.0 { 340.0 } else { 290.0 };
    let selected = l
        .friends_ui
        .selected
        .clone()
        .filter(|u| s.friends.friends.iter().any(|f| &f.uuid == u))
        .or_else(|| s.friends.friends.first().map(|f| f.uuid.clone()));
    let mut cmds: Vec<Cmd> = Vec::new();
    let mut join_addr: Option<String> = None;
    let xf = ui.rise(20.0, 0.05, 0.55, jello_ui::Ease::OUT);
    ui.with_xf(xf, |ui| {
        paper::sheet(ui, r);
        let x = r.x + 28.0;
        let w = r.w - card_w - 56.0;
        let mut y = r.y + 26.0;
        ui.text(Rect::new(x, y, w, 36.0), t!("friends.title"), &TextStyle::new(30.0, paper::ink()).weight(300));
        let (link, dot) = link_line(&s);
        let lw = ui.measure(&link, &TextStyle::new(13.0, paper::muted())).ceil();
        ui.rect(Rect::new(x + w - lw - 14.0, y + 14.0, 8.0, 8.0), &BoxStyle::solid(dot).radius(4.0));
        ui.text(Rect::new(x + w - lw, y + 9.0, lw + 2.0, 18.0), &link, &TextStyle::new(13.0, paper::muted()));
        y += 38.0;
        let counts = format!("{} · {}", t!("friends.count.online", count = s.online_friends()), t!("friends.count.in_game", count = s.playing_friends()));
        ui.text(Rect::new(x, y, w, 18.0), &counts, &TextStyle::new(14.0, paper::muted()));
        y += 30.0;

        // add a friend
        let add_label = t!("friends.add.button");
        let add_w = paper::pill_width(ui, add_label, 14.0, 18.0);
        let field = Rect::new(x, y, w - add_w - 10.0, 40.0);
        paper::fill(ui, field, paper::soft(), 20.0);
        let ts = TextStyle::new(14.0, paper::ink());
        let inner = Rect::new(field.x + 18.0, field.y, field.w - 36.0, field.h);
        let entered = ui.input.keys.contains(&jello_ui::Key::Enter) && ui.focus == Some(Id::new("friends.add"));
        widgets::text_field_on(ui, Id::new("friends.add"), inner, &mut l.friends_ui.add, t!("friends.add.placeholder"), &ts, paper::muted(), paper::ink());
        let valid = valid_name(l.friends_ui.add.trim());
        let pressed = paper::pill(ui, Id::new("friends.addgo"), Rect::new(x + w - add_w, y, add_w, 40.0), add_label, 14.0, Pill::Primary, valid);
        if valid && (pressed || entered) {
            cmds.push(Cmd::AddFriend(std::mem::take(&mut l.friends_ui.add).trim().to_string()));
        }
        y += 52.0;

        // footer: appear offline
        let foot = Rect::new(x, r.bottom() - 62.0, w, 44.0);
        ui.text(Rect::new(x, foot.y + 4.0, w - 60.0, 19.0), t!("friends.offline.title"), &TextStyle::new(14.0, paper::ink()).weight(500).ellipsis());
        ui.text(Rect::new(x, foot.y + 24.0, w - 60.0, 16.0), t!("friends.offline.sub"), &TextStyle::new(12.0, paper::muted()).ellipsis());
        if paper::switch(ui, Id::new("friends.offline"), x + w - 46.0, foot.y + 8.0, s.cfg.privacy.appear_offline) {
            let mut p = s.cfg.privacy;
            p.appear_offline = !p.appear_offline;
            cmds.push(Cmd::SetPrivacy(p));
        }
        paper::fill(ui, Rect::new(x, foot.y - 8.0, w, 1.0), paper::line(), 0.0);

        // the list
        let area = Rect::new(x, y, w, foot.y - 16.0 - y);
        let groups = [(t!("friends.group.in_game"), PresenceState::InGame), (t!("friends.group.online"), PresenceState::Online), (t!("friends.group.offline"), PresenceState::Offline)];
        let members = |g: PresenceState| -> Vec<&Friend> {
            s.friends.friends.iter().filter(|f| if g == PresenceState::Offline { matches!(f.presence.state, PresenceState::Offline | PresenceState::Unknown) } else { f.presence.state == g }).collect()
        };
        let mut content = 0.0;
        if !s.friends.incoming.is_empty() {
            content += 26.0 + s.friends.incoming.len() as f32 * 54.0 + 8.0;
        }
        for (_, g) in groups {
            let n = members(g).len();
            if n > 0 {
                content += 26.0 + n as f32 * 54.0 + 8.0;
            }
        }
        content += s.friends.outgoing.len() as f32 * 20.0;
        let selected = selected.as_deref();
        let in_party = |uuid: &str| s.party.as_ref().is_some_and(|p| p.members.iter().any(|m| m.uuid == uuid) || p.invites.iter().any(|i| i.to.uuid == uuid));
        let profile = l.launch_profile();
        widgets::scroll_view(ui, Id::new("friends.list"), area, content, |ui, off| {
            let mut y = area.y - off;
            if s.friends.friends.is_empty() && s.friends.incoming.is_empty() {
                ui.text(Rect::new(x, y + 8.0, w, 60.0), t!("friends.empty"), &TextStyle::new(14.0, paper::muted()).line(20.0).wrap().top());
            }
            if !s.friends.incoming.is_empty() {
                paper::heading(ui, Rect::new(x, y, w, 16.0), &format!("{} · {}", t!("friends.requests.heading"), s.friends.incoming.len()));
                y += 26.0;
                for (i, q) in s.friends.incoming.iter().enumerate() {
                    l.faces.draw(ui, Rect::new(x + 8.0, y + 8.0, 36.0, 36.0), 9.0, &q.from.uuid, &q.from.name);
                    let (accept, decline) = (t!("friends.request.accept"), t!("friends.request.decline"));
                    let aw = paper::pill_width(ui, accept, 13.0, 14.0);
                    let dw = paper::pill_width(ui, decline, 13.0, 14.0);
                    let tw = w - 56.0 - aw - dw - 24.0;
                    ui.text(Rect::new(x + 56.0, y + 8.0, tw, 19.0), &q.from.name, &TextStyle::new(15.0, paper::ink()).weight(500).ellipsis());
                    ui.text(Rect::new(x + 56.0, y + 28.0, tw, 16.0), t!("friends.request.sub"), &TextStyle::new(12.0, paper::muted()).ellipsis());
                    if paper::pill(ui, Id::new("req.accept").with(i), Rect::new(x + w - aw - dw - 16.0, y + 11.0, aw, 30.0), accept, 13.0, Pill::Primary, true) {
                        cmds.push(Cmd::Accept(q.id.clone()));
                    }
                    if paper::pill(ui, Id::new("req.decline").with(i), Rect::new(x + w - dw - 8.0, y + 11.0, dw, 30.0), decline, 13.0, Pill::Outline, true) {
                        cmds.push(Cmd::Decline(q.id.clone()));
                    }
                    y += 54.0;
                }
                y += 8.0;
            }
            for (title, g) in groups {
                let list = members(g);
                if list.is_empty() {
                    continue;
                }
                paper::heading(ui, Rect::new(x, y, w, 16.0), &format!("{title} · {}", list.len()));
                y += 26.0;
                for f in list {
                    let row = Rect::new(x, y, w, 52.0);
                    let id = Id::new("friend").with(f.uuid.as_str());
                    let resp = ui.interact(id, row);
                    let h = ui.hover_t(id, resp.hovered);
                    let on = selected == Some(f.uuid.as_str());
                    if on {
                        paper::fill(ui, row, paper::soft(), 12.0);
                    } else if h > 0.0 {
                        paper::fill(ui, row, Color::black(0.03 * h), 12.0);
                    }
                    let head = Rect::new(x + 8.0, y + 8.0, 36.0, 36.0);
                    l.faces.draw(ui, head, 9.0, &f.uuid, &f.name);
                    presence_dot(ui, head, f.presence.state, if on { paper::soft() } else { Color::WHITE });
                    let join = f.presence.server.as_ref().filter(|s| f.presence.state == PresenceState::InGame && !s.address.is_empty());
                    let invite = f.presence.state != PresenceState::Offline && !in_party(&f.uuid);
                    let mut right = row.right() - 8.0;
                    if let Some(server) = join {
                        let bw = paper::pill_width(ui, t!("friends.join"), 13.0, 16.0);
                        right -= bw;
                        if paper::pill(ui, id.with("join"), Rect::new(right, y + 11.0, bw, 30.0), t!("friends.join"), 13.0, Pill::Primary, true) {
                            join_addr = Some(server.address.clone());
                        }
                        right -= 8.0;
                    }
                    if invite {
                        let bw = paper::pill_width(ui, t!("friends.invite"), 13.0, 14.0);
                        right -= bw;
                        if paper::pill(ui, id.with("invite"), Rect::new(right, y + 11.0, bw, 30.0), t!("friends.invite"), 13.0, Pill::Outline, true) {
                            cmds.push(Cmd::Invite { uuid: f.uuid.clone(), profile: profile.clone() });
                        }
                        right -= 8.0;
                    }
                    let tw = right - (x + 56.0);
                    ui.text(Rect::new(x + 56.0, y + 8.0, tw, 19.0), &f.name, &TextStyle::new(15.0, paper::ink()).weight(500).ellipsis());
                    ui.text(Rect::new(x + 56.0, y + 28.0, tw, 16.0), &status_line(&f.presence, now), &TextStyle::new(12.0, paper::muted()).ellipsis());
                    if resp.clicked && l.friends_ui.selected.as_deref() != Some(f.uuid.as_str()) {
                        l.friends_ui.selected = Some(f.uuid.clone());
                        l.friends_ui.confirm = None;
                        l.friends_ui.reporting = false;
                        cmds.push(Cmd::Profile(f.uuid.clone()));
                    }
                    y += 54.0;
                }
                y += 8.0;
            }
            for q in &s.friends.outgoing {
                ui.text(Rect::new(x, y, w, 18.0), &t!("friends.outgoing", player = q.to.name), &TextStyle::new(12.0, paper::muted()).ellipsis());
                y += 20.0;
            }
        });

        // profile card
        let c = Rect::new(r.right() - card_w, r.y, card_w, r.h);
        ui.rect(c, &BoxStyle::solid(paper::soft()).radius(20.0));
        ui.rect(Rect::new(c.x, c.y, 24.0, c.h), &BoxStyle::solid(paper::soft()));
        match selected.and_then(|u| s.friends.friends.iter().find(|f| f.uuid == u)) {
            Some(f) => profile_card(l, ui, c, f, &s, now, &mut cmds, &mut join_addr),
            None => {
                ui.text(Rect::new(c.x + 24.0, c.y, c.w - 48.0, c.h), t!("friends.card.empty"), &TextStyle::new(14.0, paper::muted()).align(Align::Center).wrap());
            }
        }
    });

    for c in cmds {
        l.net.send(c);
    }
    if let Some(a) = join_addr {
        l.join_server(&a);
        go = Some(l.screen);
    }
    shell::window_chrome(ui, tb);
    go
}

/// A Minecraft name: 3 to 16 letters, digits or underscores (older names can be shorter).
fn valid_name(n: &str) -> bool {
    (1..=16).contains(&n.len()) && n.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_')
}

#[allow(clippy::too_many_arguments)]
fn profile_card(l: &mut Launcher, ui: &mut Ui, c: Rect, f: &Friend, s: &NetState, now: i64, cmds: &mut Vec<Cmd>, join_addr: &mut Option<String>) {
    let (x, w) = (c.x + 24.0, c.w - 48.0);
    let mut y = c.y + 26.0;
    let head = Rect::new(x, y, 64.0, 64.0);
    l.faces.draw(ui, head, 16.0, &f.uuid, &f.name);
    presence_dot(ui, head, f.presence.state, paper::soft());
    ui.text(Rect::new(x + 78.0, y + 4.0, w - 78.0, 28.0), &f.name, &TextStyle::new(22.0, paper::ink()).weight(500).ellipsis());
    jello_tag(ui, x + 78.0, y + 46.0, Color::WHITE, paper::ink());
    y += 76.0;
    if let Some(t) = f.since {
        ui.text(Rect::new(x, y, w, 18.0), &t!("friends.card.since", date = timefmt::month_year(t)), &TextStyle::new(13.0, paper::muted()).ellipsis());
        y += 28.0;
    }

    // what they are doing now
    let playing = f.presence.state == PresenceState::InGame;
    let server = f.presence.server.as_ref();
    let box_h = if playing { 112.0 } else { 78.0 };
    let b = Rect::new(x, y, w, box_h);
    paper::fill(ui, b, Color::WHITE, 14.0);
    paper::heading(ui, Rect::new(x + 14.0, y + 12.0, w - 28.0, 16.0), if playing { t!("friends.card.playing") } else { t!("friends.card.status") });
    let first = match (playing, server) {
        (true, Some(sv)) => sv.label().to_string(),
        _ => status_line(&f.presence, now),
    };
    ui.text(Rect::new(x + 14.0, y + 32.0, w - 28.0, 19.0), &first, &TextStyle::new(15.0, paper::ink()).weight(500).ellipsis());
    if playing {
        let mut parts = Vec::new();
        if let Some(d) = &f.presence.dimension {
            parts.push(dimension_name(d).to_string());
        }
        if let Some(n) = f.presence.players {
            parts.push(t!("friends.card.players", count = n));
        }
        ui.text(Rect::new(x + 14.0, y + 52.0, w - 28.0, 16.0), &parts.join(" · "), &TextStyle::new(12.0, paper::muted()).ellipsis());
        let can_join = server.is_some_and(|sv| !sv.address.is_empty());
        let jw = paper::pill_width(ui, t!("friends.join"), 13.0, 20.0);
        if paper::pill(ui, Id::new("card.join"), Rect::new(x + 14.0, y + 74.0, jw, 28.0), t!("friends.join"), 13.0, Pill::Primary, can_join)
            && let Some(sv) = server
        {
            *join_addr = Some(sv.address.clone());
        }
        let iw = paper::pill_width(ui, t!("friends.card.invite_party"), 13.0, 14.0);
        if paper::pill(ui, Id::new("card.invite"), Rect::new(x + 22.0 + jw, y + 74.0, iw, 28.0), t!("friends.card.invite_party"), 13.0, Pill::Outline, true) {
            cmds.push(Cmd::Invite { uuid: f.uuid.clone(), profile: l.launch_profile() });
        }
    }
    y += box_h + 16.0;

    // mutual friends and shared folders, while they fit above the actions
    let limit = c.bottom() - 112.0;
    if let Some(p) = s.profiles.get(&f.uuid) {
        if p.mutual_count > 0 && y + 54.0 <= limit {
            paper::heading(ui, Rect::new(x, y, w, 16.0), &t!("friends.card.mutual", count = p.mutual_count));
            y += 24.0;
            for (i, m) in p.mutual.iter().take(5).enumerate() {
                l.faces.draw(ui, Rect::new(x + i as f32 * 36.0, y, 30.0, 30.0), 8.0, &m.uuid, &m.name);
            }
            y += 46.0;
        }
        for folder in &p.shared_folders {
            if y + 44.0 > limit {
                break;
            }
            ui.icon(&l.icons.pin, Rect::new(x, y + 6.0, 20.0, 20.0), 18.0, paper::link_blue());
            ui.text(Rect::new(x + 30.0, y, w - 30.0, 18.0), &folder.name, &TextStyle::new(14.0, paper::ink()).weight(500).ellipsis());
            ui.text(Rect::new(x + 30.0, y + 19.0, w - 30.0, 16.0), &format!("{} · {}", t!("friends.card.folder"), t!("friends.card.waypoints", count = folder.waypoint_count)), &TextStyle::new(12.0, paper::muted()).ellipsis());
            y += 44.0;
        }
    }

    // remove / block / report
    let ay = c.bottom() - 92.0;
    paper::fill(ui, Rect::new(x, ay - 10.0, w, 1.0), paper::line(), 0.0);
    if l.friends_ui.reporting {
        ui.text(Rect::new(x, ay, w, 16.0), t!("friends.report.title"), &TextStyle::new(12.0, paper::muted()).ellipsis());
        let reasons = [(t!("friends.report.harassment"), "harassment"), (t!("friends.report.spam"), "spam"), (t!("friends.report.name"), "offensive_name"), (t!("friends.report.cheating"), "cheating")];
        let mut px = x;
        for (i, (label, code)) in reasons.iter().enumerate() {
            let bw = paper::pill_width(ui, label, 12.0, 9.0);
            if paper::pill(ui, Id::new("report").with(i), Rect::new(px, ay + 22.0, bw, 26.0), label, 12.0, Pill::Outline, true) {
                cmds.push(Cmd::Report { uuid: f.uuid.clone(), reason: code });
                l.friends_ui.reporting = false;
            }
            px += bw + 6.0;
        }
        if paper::link(ui, Id::new("report.cancel"), x, ay + 56.0, t!("common.cancel"), 12.0, paper::muted()) {
            l.friends_ui.reporting = false;
        }
        return;
    }
    let remove = if l.friends_ui.confirm == Some("remove") { t!("friends.card.remove.confirm") } else { t!("friends.card.remove") };
    if paper::link(ui, Id::new("card.remove"), x, ay, remove, 13.0, paper::ink()) {
        if l.friends_ui.confirm == Some("remove") {
            cmds.push(Cmd::RemoveFriend(f.uuid.clone()));
            l.friends_ui.confirm = None;
        } else {
            l.friends_ui.confirm = Some("remove");
        }
    }
    let block = if l.friends_ui.confirm == Some("block") { t!("friends.card.block.confirm") } else { t!("friends.card.block") };
    if paper::link(ui, Id::new("card.block"), x, ay + 24.0, block, 13.0, paper::red()) {
        if l.friends_ui.confirm == Some("block") {
            cmds.push(Cmd::Block(f.uuid.clone()));
            l.friends_ui.confirm = None;
        } else {
            l.friends_ui.confirm = Some("block");
        }
    }
    let report = t!("friends.card.report");
    let rw = ui.measure(report, &TextStyle::new(13.0, paper::red()).weight(500)).ceil() + 2.0;
    if paper::link(ui, Id::new("card.report"), x + w - rw, ay + 24.0, report, 13.0, paper::red()) {
        l.friends_ui.reporting = true;
    }
    ui.text(Rect::new(x, ay + 50.0, w, 34.0), t!("friends.card.block_note"), &TextStyle::new(11.0, paper::muted()).line(15.0).wrap().top());
}

/// The "J Jello" badge.
pub fn jello_tag(ui: &mut Ui, x: f32, cy: f32, bg: Color, fg: Color) {
    let ts = TextStyle::new(12.0, fg).weight(500);
    let w = ui.measure("Jello", &ts).ceil() + 31.0;
    let r = Rect::new(x, cy - 10.0, w, 20.0);
    ui.rect(r, &BoxStyle::solid(bg).radius(10.0));
    let mark = Rect::new(r.x + 4.0, r.y + 3.0, 14.0, 14.0);
    ui.rect(mark, &BoxStyle::solid(Color::hex(0x3d99f6)).radius(4.5));
    ui.text(mark, "J", &TextStyle::new(10.0, Color::WHITE).weight(600).align(Align::Center));
    ui.text(Rect::new(r.x + 23.0, r.y, w - 23.0, r.h), "Jello", &ts);
}
