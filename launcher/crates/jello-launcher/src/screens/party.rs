//! Party: up to eight friends who launch the same profile and server together.
use crate::launcher::{Launcher, Screen};
use crate::network::types::{LaunchProfile, PARTY_MAX, Party, PresenceState, ServerRef};
use crate::network::{Cmd, NetState, safe_address};
use crate::screens::friends::{self, status_line};
use crate::screens::join;
use crate::screens::paper::{self, Pill};
use crate::shell::{self, Wall};
use crate::timefmt;
use jello_ui::style::BoxStyle;
use jello_ui::widgets;
use jello_core::t;
use jello_ui::{Color, Id, Rect, TextStyle, Ui};

pub const NAV: usize = 7;

#[derive(Default)]
pub struct PartyUi {
    server: String,
}

struct Actions {
    cmds: Vec<Cmd>,
    launch: bool,
    /// "Make a 26.4.1 profile for this party", and whether this player was ready already.
    make: Option<(LaunchProfile, bool)>,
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
    let side_w = if r.w >= 760.0 { 340.0 } else { 290.0 };
    let mut a = Actions { cmds: Vec::new(), launch: false, make: None };
    let xf = ui.rise(20.0, 0.05, 0.55, jello_ui::Ease::OUT);
    ui.with_xf(xf, |ui| {
        paper::sheet(ui, r);
        let x = r.x + 28.0;
        let w = r.w - side_w - 56.0;
        ui.text(Rect::new(x, r.y + 26.0, w, 36.0), t!("nav.party"), &TextStyle::new(30.0, paper::ink()).weight(300));
        ui.text(Rect::new(x, r.y + 66.0, w, 18.0), t!("party.subtitle"), &TextStyle::new(14.0, paper::muted()).ellipsis());
        members(l, ui, Rect::new(x, r.y + 100.0, w, r.bottom() - 16.0 - (r.y + 100.0)), &s, &mut a);
        let side = Rect::new(r.right() - side_w, r.y, side_w, r.h);
        ui.rect(side, &BoxStyle::solid(paper::soft()).radius(20.0));
        ui.rect(Rect::new(side.x, side.y, 24.0, side.h), &BoxStyle::solid(paper::soft()));
        match &s.party {
            Some(p) => launch_side(l, ui, side, &s, p, &mut a),
            None => invites_side(l, ui, side, &s, &mut a),
        }
    });

    // the new profile is selected; the player joins the party's start, or its game if it started already
    if let Some((q, ready)) = a.make.take()
        && l.make_party_profile(&q)
    {
        if !ready {
            a.cmds.push(Cmd::SetReady(true));
        }
        a.launch |= s.launching;
    }
    for c in a.cmds {
        l.net.send(c);
    }
    if a.launch
        && let Some(p) = l.net.state.party.clone()
    {
        l.net.state.launching = false;
        l.launch_party(&p);
        go = Some(l.screen);
    }
    shell::window_chrome(ui, tb);
    go
}

/// The left column: who is in the party, who is invited, and friends to invite.
fn members(l: &mut Launcher, ui: &mut Ui, area: Rect, s: &NetState, a: &mut Actions) {
    let me = s.account.clone().unwrap_or_default();
    let party = s.party.as_ref();
    let taken = |uuid: &str| party.is_some_and(|p| p.members.iter().any(|m| m.uuid == uuid) || p.invites.iter().any(|i| i.to.uuid == uuid));
    let free: Vec<_> = s.friends.friends.iter().filter(|f| f.presence.state != PresenceState::Offline && !taken(&f.uuid)).collect();
    let full = party.is_some_and(|p| p.members.len() >= PARTY_MAX);
    let n_members = party.map_or(0, |p| p.members.len() + p.invites.len());
    let content = party.map_or(0.0, |_| 26.0 + n_members as f32 * 56.0 + 12.0) + 26.0 + free.len().max(1) as f32 * 52.0;
    let (x, w) = (area.x, area.w);
    let now = timefmt::now_ms();
    let profile = l.launch_profile();
    widgets::scroll_view(ui, Id::new("party.list"), area, content, |ui, off| {
        let mut y = area.y - off;
        if let Some(p) = party {
            paper::heading(ui, Rect::new(x, y, w, 16.0), &t!("party.members.heading", count = p.members.len(), max = PARTY_MAX));
            y += 26.0;
            for m in &p.members {
                let leader = m.uuid == p.leader;
                let head = Rect::new(x, y + 6.0, 40.0, 40.0);
                l.faces.draw(ui, head, 10.0, &m.uuid, &m.name);
                if leader {
                    ui.icon(&l.icons.crown, Rect::new(head.x - 7.0, head.y - 8.0, 16.0, 16.0), 16.0, Color::hex(0xe0a800));
                }
                let name = if m.uuid == me { t!("party.member.you", name = m.name.as_str()) } else { m.name.clone() };
                ui.text(Rect::new(x + 52.0, y + 8.0, w - 160.0, 19.0), &name, &TextStyle::new(15.0, paper::ink()).weight(500).ellipsis());
                let sub = if leader { t!("party.member.leader") } else if m.online { t!("party.member.online") } else { t!("party.member.away") };
                ui.text(Rect::new(x + 52.0, y + 28.0, w - 160.0, 16.0), sub, &TextStyle::new(12.0, paper::muted()));
                if !leader {
                    let (label, bg, fg) = if m.ready { (t!("party.member.ready"), Color::hex(0xe3f4ea), paper::green()) } else { (t!("party.member.not_ready"), paper::soft(), paper::muted()) };
                    let tw = ui.measure(label, &TextStyle::new(12.0, fg).weight(500)).ceil() + 16.0;
                    paper::tag(ui, x + w - tw - 8.0, y + 26.0, label, bg, fg);
                }
                y += 56.0;
            }
            for i in &p.invites {
                l.faces.draw(ui, Rect::new(x, y + 6.0, 40.0, 40.0), 10.0, &i.to.uuid, &i.to.name);
                ui.text(Rect::new(x + 52.0, y + 8.0, w - 160.0, 19.0), &i.to.name, &TextStyle::new(15.0, paper::ink()).weight(500).ellipsis());
                ui.text(Rect::new(x + 52.0, y + 28.0, w - 160.0, 16.0), t!("party.invite.sent"), &TextStyle::new(12.0, paper::muted()));
                y += 56.0;
            }
            y += 12.0;
        }
        paper::heading(ui, Rect::new(x, y, w, 16.0), t!("party.invite.heading"));
        y += 26.0;
        if free.is_empty() {
            let why = if s.friends.friends.is_empty() { t!("party.invite.no_friends") } else { t!("party.invite.nobody_online") };
            ui.text(Rect::new(x, y, w, 20.0), why, &TextStyle::new(13.0, paper::muted()).ellipsis());
        }
        for (i, f) in free.iter().enumerate() {
            let head = Rect::new(x, y + 6.0, 36.0, 36.0);
            l.faces.draw(ui, head, 9.0, &f.uuid, &f.name);
            friends::presence_dot(ui, head, f.presence.state, Color::WHITE);
            let bw = paper::pill_width(ui, t!("friends.invite"), 13.0, 14.0);
            let tw = w - 48.0 - bw - 16.0;
            ui.text(Rect::new(x + 48.0, y + 6.0, tw, 19.0), &f.name, &TextStyle::new(15.0, paper::ink()).weight(500).ellipsis());
            ui.text(Rect::new(x + 48.0, y + 26.0, tw, 16.0), &status_line(&f.presence, now), &TextStyle::new(12.0, paper::muted()).ellipsis());
            if paper::pill(ui, Id::new("party.invite").with(i), Rect::new(x + w - bw - 8.0, y + 9.0, bw, 30.0), t!("friends.invite"), 13.0, Pill::Outline, !full) {
                a.cmds.push(Cmd::Invite { uuid: f.uuid.clone(), profile: profile.clone() });
            }
            y += 52.0;
        }
    });
}

/// No party yet: invites received, or start one.
fn invites_side(l: &mut Launcher, ui: &mut Ui, c: Rect, s: &NetState, a: &mut Actions) {
    let (x, w) = (c.x + 24.0, c.w - 48.0);
    let mut y = c.y + 26.0;
    if !s.invites.is_empty() {
        paper::heading(ui, Rect::new(x, y, w, 16.0), t!("party.invites.heading"));
        y += 26.0;
        for (i, v) in s.invites.iter().enumerate().take(3) {
            let b = Rect::new(x, y, w, 104.0);
            paper::fill(ui, b, Color::WHITE, 14.0);
            l.faces.draw(ui, Rect::new(x + 14.0, y + 14.0, 36.0, 36.0), 9.0, &v.from.uuid, &v.from.name);
            ui.text(Rect::new(x + 62.0, y + 14.0, w - 76.0, 19.0), &v.from.name, &TextStyle::new(15.0, paper::ink()).weight(500).ellipsis());
            let where_to = v.server.as_ref().map_or_else(|| t!("party.invites.party").to_string(), |sv| t!("party.invites.server", server = sv.label()));
            ui.text(Rect::new(x + 62.0, y + 34.0, w - 76.0, 16.0), &where_to, &TextStyle::new(12.0, paper::muted()).ellipsis());
            let jw = paper::pill_width(ui, t!("home.party.join"), 13.0, 16.0);
            if paper::pill(ui, Id::new("invite.join").with(i), Rect::new(x + 14.0, y + 62.0, jw, 30.0), t!("home.party.join"), 13.0, Pill::Primary, true) {
                a.cmds.push(Cmd::JoinParty(v.party_id.clone()));
            }
            let dw = paper::pill_width(ui, t!("friends.request.decline"), 13.0, 14.0);
            if paper::pill(ui, Id::new("invite.decline").with(i), Rect::new(x + 22.0 + jw, y + 62.0, dw, 30.0), t!("friends.request.decline"), 13.0, Pill::Outline, true) {
                a.cmds.push(Cmd::DeclineInvite(v.party_id.clone()));
            }
            y += 114.0;
        }
        y += 12.0;
    }
    paper::heading(ui, Rect::new(x, y, w, 16.0), t!("party.start.heading"));
    y += 26.0;
    let text = t!("party.start.text");
    let st = TextStyle::new(13.0, paper::ink2()).line(19.0).wrap().top();
    let h = ui.text_height(text, &st, w).1;
    ui.text(Rect::new(x, y, w, h), text, &st);
    y += h + 16.0;
    if paper::pill(ui, Id::new("party.start"), Rect::new(x, y, w, 44.0), t!("home.party.start"), 15.0, Pill::Primary, true) {
        a.cmds.push(Cmd::SetupParty { profile: l.launch_profile(), server: None });
    }
}

/// Board V7: the party plays a version this player has no profile of. Says so, and offers a fresh profile of that
/// version with the party's client (only for a version Jello plays). Returns the y under it.
#[allow(clippy::too_many_arguments)]
fn no_profile(l: &Launcher, ui: &mut Ui, x: f32, mut y: f32, w: f32, q: &LaunchProfile, p: &Party, me: &str, a: &mut Actions) -> f32 {
    let words_st = TextStyle::new(12.5, Color::hex(0x5c4813)).wrap().top().line(18.0);
    let text = crate::version_words::party_no_profile(&q.version);
    let th = ui.text_height(&text, &words_st, w - 28.0).1;
    let b = Rect::new(x, y, w, th + 22.0);
    ui.rect(b, &BoxStyle::solid(Color::hex(0xfff6dc)).radius(12.0).border(1.0, Color::hex(0xf0d98c)));
    ui.text(Rect::new(x + 14.0, y + 11.0, w - 28.0, th), &text, &words_st);
    y += b.h + 12.0;
    if !jello_core::MINECRAFT_VERSIONS.contains(&q.version.as_str()) {
        return y;
    }
    if paper::pill(ui, Id::new("party.makeprofile"), Rect::new(x, y, w, 40.0), &crate::version_words::party_make_profile(&q.version), 14.0, Pill::Primary, true) {
        let ready = p.members.iter().any(|m| m.uuid == me && m.ready);
        a.make = Some((q.clone(), ready));
    }
    y += 40.0 + 10.0;
    let name = l.profiles.versioned_name(&q.name, &q.version).unwrap_or_else(|_| q.version.clone());
    let list = l.profiles.list();
    let one = list.first().map(|f| f.version.as_str()).filter(|v| list.iter().all(|o| o.version == *v));
    let note = crate::version_words::party_profile_note(&name, one);
    let st = TextStyle::new(11.5, paper::muted()).wrap().top().line(16.0);
    let nh = ui.text_height(&note, &st, w).1;
    ui.text(Rect::new(x, y, w, nh), &note, &st);
    y + nh + 6.0
}

/// The party's profile and server, and the launch button.
fn launch_side(l: &mut Launcher, ui: &mut Ui, c: Rect, s: &NetState, p: &Party, a: &mut Actions) {
    let (x, w) = (c.x + 24.0, c.w - 48.0);
    let mut y = c.y + 26.0;
    let leader = s.is_leader();
    let me = s.account.clone().unwrap_or_default();
    paper::heading(ui, Rect::new(x, y, w, 16.0), t!("party.profile.heading"));
    y += 24.0;
    let foot = c.bottom() - 116.0;
    if leader {
        let current = p.profile.as_ref().map(|q| q.name.clone()).unwrap_or_default();
        let list: Vec<_> = l.profiles.list().to_vec();
        let room = (((foot - y - 116.0) / 38.0).floor().max(1.0) as usize).min(list.len());
        for (i, prof) in list.iter().enumerate().take(room) {
            let row = Rect::new(x, y, w, 34.0);
            let id = Id::new("party.profile").with(i);
            let resp = ui.interact(id, row);
            let on = prof.name == current;
            let h = ui.hover_t(id, resp.hovered && !on);
            ui.rect(row, &BoxStyle::solid(Color::WHITE.mul_alpha(if on { 1.0 } else { 0.6 * h })).radius(11.0).border(1.0, if on { paper::blue() } else { Color::TRANSPARENT }));
            let dot = u32::from_str_radix(prof.colour.trim_start_matches('#'), 16).unwrap_or(0x5aa9ff);
            ui.rect(Rect::new(x + 12.0, y + 12.5, 9.0, 9.0), &BoxStyle::solid(Color::hex(dot)).radius(4.5));
            ui.text(Rect::new(x + 32.0, y, w - 150.0, 34.0), &prof.name, &TextStyle::new(14.0, paper::ink()).weight(if on { 500 } else { 400 }).ellipsis());
            ui.text(Rect::new(x, y, w - 12.0, 34.0), &format!("{} {}", prof.client.label(), prof.version), &TextStyle::new(12.0, paper::muted()).align(jello_ui::Align::Right));
            if resp.clicked && !on {
                a.cmds.push(Cmd::SetupParty { profile: Launcher::launch_profile_of(prof), server: p.server.clone() });
            }
            y += 38.0;
        }
    } else {
        let label = p.profile.as_ref().map_or_else(|| t!("party.profile.not_picked").to_string(), |q| format!("{} · {} {}", q.name, jello_core::Client::from_key(&q.client).label(), q.version));
        ui.text(Rect::new(x, y, w, 19.0), &label, &TextStyle::new(15.0, paper::ink()).weight(500).ellipsis());
        y += 24.0;
        if let Some(q) = &p.profile {
            match l.party_profile_name(q) {
                Some(mine) => {
                    ui.text(Rect::new(x, y, w, 16.0), &t!("party.profile.yours", name = mine), &TextStyle::new(12.0, paper::muted()).ellipsis());
                    y += 20.0;
                }
                None => y = no_profile(l, ui, x, y, w, q, p, &me, a),
            }
        }
    }

    y += 14.0;
    paper::heading(ui, Rect::new(x, y, w, 16.0), t!("party.server.heading"));
    y += 24.0;
    let server = p.server.as_ref().map(|sv| sv.label().to_string());
    ui.text(Rect::new(x, y, w, 19.0), server.as_deref().unwrap_or(t!("party.server.none")), &TextStyle::new(14.0, if server.is_some() { paper::ink() } else { paper::muted() }).ellipsis());
    y += 28.0;
    if leader && y + 36.0 < foot {
        let sw = paper::pill_width(ui, t!("party.server.set"), 13.0, 16.0);
        let field = Rect::new(x, y, w - sw - 8.0, 36.0);
        paper::fill(ui, field, Color::WHITE, 18.0);
        let id = Id::new("party.server");
        let entered = ui.input.keys.contains(&jello_ui::Key::Enter) && ui.focus == Some(id);
        widgets::text_field_on(ui, id, Rect::new(field.x + 14.0, field.y, field.w - 28.0, field.h), &mut l.party_ui.server, t!("party.server.address"), &TextStyle::new(13.0, paper::ink()), paper::muted(), paper::ink());
        let typed = l.party_ui.server.trim().to_string();
        let ok = safe_address(&typed);
        let set = paper::pill(ui, Id::new("party.setserver"), Rect::new(x + w - sw, y, sw, 36.0), t!("party.server.set"), 13.0, Pill::Outline, ok);
        if ok && (set || entered) {
            let profile = p.profile.clone().unwrap_or_else(|| l.launch_profile());
            a.cmds.push(Cmd::SetupParty { profile, server: Some(ServerRef { address: typed, name: None }) });
            l.party_ui.server.clear();
        }
    }

    // ready / launch / leave
    let playing = l.game_running();
    if !leader {
        let ready = p.members.iter().any(|m| m.uuid == me && m.ready);
        ui.text(Rect::new(x, foot, w - 56.0, 19.0), t!("party.ready.title"), &TextStyle::new(14.0, paper::ink()).weight(500).ellipsis());
        ui.text(Rect::new(x, foot + 20.0, w - 56.0, 16.0), t!("party.ready.sub"), &TextStyle::new(12.0, paper::muted()).ellipsis());
        if paper::switch(ui, Id::new("party.ready"), x + w - 46.0, foot + 4.0, ready) {
            a.cmds.push(Cmd::SetReady(!ready));
        }
    }
    let button = Rect::new(x, c.bottom() - 74.0, w, 44.0);
    if leader {
        let label = if playing { t!("home.party.running") } else { t!("home.party.launch") };
        if paper::pill(ui, Id::new("party.launch"), button, label, 15.0, Pill::Primary, !playing) {
            a.cmds.push(Cmd::LaunchTogether);
        }
    } else {
        let label = if playing { t!("home.party.running") } else if s.launching { t!("party.launch.join") } else { t!("party.launch.waiting") };
        if paper::pill(ui, Id::new("party.launch"), button, label, 15.0, Pill::Primary, s.launching && !playing) {
            a.launch = true;
        }
    }
    let leave = t!("party.leave");
    let lw = ui.measure(leave, &TextStyle::new(13.0, paper::red()).weight(500)).ceil();
    if paper::link(ui, Id::new("party.leave"), x + (w - lw) * 0.5, c.bottom() - 24.0, leave, 13.0, paper::red()) {
        a.cmds.push(Cmd::LeaveParty);
    }
}
