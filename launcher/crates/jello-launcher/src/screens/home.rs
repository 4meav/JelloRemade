//! Play: logo, the big Play button and three cards. Once the account is on Jello Network the cards
//! become the friends who are playing and the party.
use crate::launcher::{Launcher, Phase, Screen};
use crate::network::types::{PARTY_MAX, PresenceState};
use crate::network::{Cmd, NetState};
use crate::screens::friends::{self, dimension_dot, dimension_name, jello_tag};
use crate::screens::paper;
use crate::shell::{self, Wall};
use crate::jellodata;
use crate::updater::{self, ClientPhase};
use jello_core::t;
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
        Some(Phase::Preparing) => t!("home.play.starting"),
        Some(Phase::Running) => t!("home.play.playing"),
        _ => t!("home.play"),
    };
    let btn_y = if network && sz.y >= 720.0 { 244.0 } else { logo_r.bottom() + if network { 10.0 } else { 26.0 } };
    let client = l.updates.client.as_ref().map(|j| (j.version.clone(), j.phase.clone()));
    let safe_run = l.play.as_ref().is_some_and(|p| p.running() && p.safe_mode);
    let btn = if client.is_some() {
        Rect::new((cx - 191.0).round(), btn_y, 382.0, 60.0)
    } else if safe_run {
        Rect::new((cx - 195.0).round(), btn_y, 390.0, 60.0)
    } else {
        Rect::new((cx - 118.0).round(), btn_y, 236.0, 60.0)
    };
    let idle = l.play.as_ref().is_none_or(|p| matches!(p.phase, Phase::Finished));
    let xf = ui.pop(btn.center(), 0.25, 0.65);
    let (mut play, mut safe, mut more) = (false, false, false);
    ui.with_xf(xf, |ui| {
        if let Some((v, phase)) = &client {
            updating_button(l, ui, btn, v, phase);
        } else if safe_run {
            if safe_mode_pill(l, ui, btn) {
                go = Some(Screen::Logs);
            }
        } else if idle {
            // Play, and a chevron for its menu; Shift+click is safe mode, as Shift held while the game loads is
            let (p, m) = split_play_button(l, ui, btn);
            (play, more) = (p && !ui.input.shift, m);
            safe = p && ui.input.shift;
        } else if widgets::primary_button(ui, Id::new("play"), btn, Some(&l.icons.play), label).clicked {
            match l.play.as_ref().map(|p| &p.phase) {
                Some(Phase::Preparing) => go = Some(Screen::Launching),
                _ => go = Some(Screen::Logs),
            }
        }
    });
    if more {
        l.play_menu_open = !l.play_menu_open;
    }
    if play {
        l.start_play();
    } else if safe {
        l.start_play_safe();
    }
    if !idle || client.is_some() {
        l.play_menu_open = false;
    }
    let cap = Rect::new(252.0, btn.bottom() + if network && sz.y < 720.0 { 8.0 } else { 20.0 }, sz.x - 252.0, 17.0);
    let profile = l.selected_profile().name.clone();
    let running = l.play.as_ref().is_some_and(|p| p.running());
    // a newer Jello client goes in at Play (board R3)
    let installed = l.installed_client();
    let waiting = l.updates.client_waiting(installed.as_deref()).map(|r| r.version.clone());
    let addons_from = l.updates.target.as_ref().and_then(|r| r.addons.as_ref()).map(|a| {
        let mut hosts: Vec<&str> = Vec::new();
        for m in &a.mods {
            let h = if m.url.starts_with("https://cdn.modrinth.com/") { "Modrinth" } else { "GitHub" };
            if !hosts.contains(&h) {
                hosts.push(h);
            }
        }
        hosts.join(", ")
    });
    let xf = ui.rise(28.0, 0.35, 0.7, Ease::OUT);
    ui.with_xf(xf, |ui| {
        // text-shadow: 0 1px 6px rgba(0,0,0,.25), approximated with a soft dark copy
        let s = if let Some((v, phase)) = &client {
            if *phase == ClientPhase::WaitingForGame {
                t!("home.caption.update_waits").to_string()
            } else {
                // board R4: the jar from Jello's releases, then the add-ons from their own sites
                match addons_from.as_deref() {
                    Some(h) if !h.is_empty() => t!("home.caption.client_addons", version = updater::short(v), hosts = h),
                    _ => t!("home.caption.client", version = updater::short(v)),
                }
            }
        } else if safe_run {
            t!("home.caption.safe").to_string()
        } else if running {
            t!("home.caption.running", profile = profile)
        } else if let Some(v) = &waiting {
            t!("home.caption.client_waiting", profile = profile, version = updater::short(v))
        } else if network && let Some(p) = &l.net.state.party {
            let version = l.selected_profile().version.clone();
            match &p.server {
                Some(sv) => t!("home.caption.party_joining", profile = profile, version = version, server = sv.label()),
                None => t!("home.caption.party", profile = profile, version = version, count = p.members.len()),
            }
        } else {
            t!("home.profile_line", profile = profile, version = l.selected_profile().version)
        };
        ui.text(cap.translate(0.0, 1.0), &s, &TextStyle::new(13.0, Color::black(0.12)).align(Align::Center));
        ui.text(cap, &s, &TextStyle::new(13.0, Color::white(0.86)).align(Align::Center));
    });
    let below = Rect::new(252.0, cap.bottom() + 14.0, sz.x - 252.0, 0.0);
    if l.notice.is_some() {
        notice(l, ui, below);
    } else if safe_run && safe_mode_notice(l, ui, below) {
        go = Some(Screen::Mods);
    }

    // a notice or a pulled version (board L3), at the top of the content area
    go = notice_banner(l, ui).or(go);

    if network {
        go = network_cards(l, ui).or(go);
        if l.play_menu_open {
            go = play_menu(l, ui, btn).or(go);
        }
        shell::window_chrome(ui, tb);
        return go;
    }

    // the What's new card's words: the Jello data's news (board L3), else the built-in card
    let news = l.data.data.news.as_ref().map(|(_, n)| (jellodata::pick(&n.headline).to_string(), jellodata::pick(&n.text).to_string(), n.link().map(String::from)));
    let mut open_news: Option<String> = None;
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
                        ui.text(Rect::new(x, y, w, 16.0), t!("home.card.news.title"), &head);
                        let (headline, text) = match &news {
                            Some((h, t, _)) => (h.as_str(), t.as_str()),
                            None => (t!("home.card.news.headline"), t!("home.card.news.text")),
                        };
                        ui.text(Rect::new(x, y + 23.0, w, 23.0), headline, &TextStyle::new(17.0, WHITE).weight(500).ellipsis());
                        ui.text(Rect::new(x, y + 53.0, w, 36.0), text, &TextStyle::new(13.0, Color::white(0.82)).line(18.0).lines(2).top());
                        let more = Rect::new(x, r.bottom() - 17.0 - 17.0, w, 17.0);
                        match &news {
                            // news: Read more opens its page (one of the project's own)
                            Some((_, _, Some(link))) => {
                                let mw = ui.measure(t!("home.card.news.more"), &TextStyle::new(13.0, WHITE).weight(500)) + 4.0;
                                let hit = Rect::new(more.x, more.y - 4.0, mw, more.h + 8.0);
                                let resp = ui.interact(Id::new("news.more"), hit);
                                let a = if resp.hovered { 1.0 } else { 0.9 };
                                ui.text(more, t!("home.card.news.more"), &TextStyle::new(13.0, Color::white(a)).weight(500));
                                if resp.clicked {
                                    open_news = Some(link.clone());
                                }
                            }
                            Some((_, _, None)) => {}
                            None => {
                                ui.text(more, t!("home.card.news.more"), &TextStyle::new(13.0, WHITE).weight(500));
                            }
                        }
                    }
                    1 => {
                        ui.text(Rect::new(x, y, w, 16.0), t!("home.card.recent.title"), &head);
                        let rows = [("[server you played]", t!("home.multiplayer"), 0x5aa9ff, 0x2f6fd6), ("Survival world", t!("home.singleplayer"), 0x7ee08a, 0x3e8f3a)];
                        for (k, (name, sub, c0, c1)) in rows.iter().enumerate() {
                            let ry = y + 22.0 + k as f32 * 44.0;
                            ui.rect(Rect::new(x, ry + 6.0, 32.0, 32.0), &BoxStyle::gradient(135.0, Color::hex(*c0), Color::hex(*c1)).radius(8.0));
                            ui.text(Rect::new(x + 42.0, ry + 4.5, w - 120.0, 19.0), name, &TextStyle::new(14.0, WHITE).weight(500).ellipsis());
                            ui.text(Rect::new(x + 42.0, ry + 23.5, w - 120.0, 16.0), sub, &TextStyle::new(12.0, Color::white(0.7)));
                            let bw = widgets::button_width(ui, t!("home.join"), 14.0);
                            widgets::button(ui, id.with(k), Rect::new(x + w - bw, ry + 8.0, bw, 28.0), t!("home.join"), ButtonKind::Soft);
                        }
                    }
                    _ => {
                        ui.text(Rect::new(x, y, w, 17.0), t!("home.card.shots.title"), &head);
                        ui.text(Rect::new(x, y, w, 17.0), t!("home.card.shots.all"), &TextStyle::new(13.0, WHITE).weight(500).align(Align::Right));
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
    if let Some(link) = open_news
        && !l.snapshot
    {
        crate::backend::open_url(&link);
    }

    if l.play_menu_open {
        go = play_menu(l, ui, btn).or(go);
    }
    shell::window_chrome(ui, tb);
    go
}

/// A banner at the top of Home (board L3).
struct Banner {
    /// Hidden for good with × (kept in settings).
    id: String,
    warning: bool,
    title: String,
    text: String,
    /// Details: a page of the project's, or the Updates screen.
    link: Option<String>,
    updates: bool,
}

/// The banners that apply now, warnings first: the selected profile's client was pulled, this launcher was pulled,
/// then the Jello data's notices for this system and these versions.
fn banners(l: &mut Launcher) -> Vec<Banner> {
    let hidden = l.settings.updates.hidden_notices.clone();
    let installed = l.installed_client();
    let mut out = Vec::new();
    if let Some(v) = &installed
        && let Some(p) = l.data.data.pulled_reason("client", v)
    {
        let back = match l.updates.client_waiting(Some(v)) {
            Some(t) => t!("home.pulled.client.back", version = updater::short(&t.version)),
            None => t!("home.pulled.client.look").into(),
        };
        let reason = jellodata::pick(&p.reason);
        let text = if reason.is_empty() { back } else { format!("{reason} {back}") };
        out.push(Banner { id: format!("pulled:client:{v}"), warning: true, title: t!("home.pulled.client.title", version = updater::short(v)), text, link: None, updates: true });
    }
    if let Some(p) = l.data.data.pulled_reason("launcher", updater::VERSION) {
        let reason = jellodata::pick(&p.reason);
        let back = t!("home.pulled.launcher.back");
        let text = if reason.is_empty() { back.to_string() } else { format!("{reason} {back}") };
        out.push(Banner { id: format!("pulled:launcher:{}", updater::VERSION), warning: true, title: t!("home.pulled.launcher.title", version = updater::short(updater::VERSION)), text, link: None, updates: true });
    }
    let mut notices: Vec<&jellodata::Notice> = l.data.data.notices_for(installed.as_deref(), &hidden);
    notices.sort_by_key(|n| !n.warning());
    out.extend(notices.into_iter().map(|n| Banner {
        id: n.id.clone(),
        warning: n.warning(),
        title: jellodata::pick(&n.title).to_string(),
        text: jellodata::pick(&n.text).to_string(),
        link: n.link().map(String::from),
        updates: false,
    }));
    out.retain(|b| !hidden.contains(&b.id));
    out
}

/// The first banner that applies: orange for a warning, blue for news, with Details when there is more to read and
/// × to hide it for good.
fn notice_banner(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    let b = banners(l).into_iter().next()?;
    let sz = ui.size();
    let w = (sz.x - 262.0 - 160.0).clamp(460.0, 900.0);
    let r = Rect::new(262.0, 84.0, w, 58.0);
    let details = (b.link.is_some() || b.updates).then(|| t!("home.notice.details"));
    let bw = details.map_or(0.0, |d| widgets::button_width(ui, d, 18.0));
    let text_w = r.w - 48.0 - 16.0 - if details.is_some() { bw + 12.0 } else { 0.0 } - 36.0;
    let (mut open, mut close) = (false, false);
    let xf = ui.rise(14.0, 0.0, 0.5, Ease::SPRING);
    ui.with_xf(xf, |ui| {
        let mut st = style::glass(16.0);
        let tint = if b.warning { Color::rgba(214, 120, 18, 0.62) } else { Color::rgba(46, 132, 230, 0.50) };
        st.fill = [tint; 3];
        ui.rect(r, &st);
        let icon = if b.warning { &l.icons.warn } else { &l.icons.alert };
        ui.icon(icon, Rect::new(r.x + 16.0, r.y, 20.0, r.h), 18.0, WHITE);
        ui.text(Rect::new(r.x + 48.0, r.y + 11.0, text_w, 18.0), &b.title, &TextStyle::new(13.5, WHITE).weight(600).ellipsis());
        ui.text(Rect::new(r.x + 48.0, r.y + 31.0, text_w, 16.0), &b.text, &TextStyle::new(12.0, Color::white(0.9)).ellipsis());
        let cr = Rect::new(r.right() - 14.0 - 24.0, r.y + (r.h - 24.0) * 0.5, 24.0, 24.0);
        let cresp = ui.interact(Id::new("notice.banner.x"), cr);
        let hv = ui.hover_t(Id::new("notice.banner.x"), cresp.hovered);
        if hv > 0.001 {
            ui.rect(cr, &BoxStyle::solid(Color::white(0.16 * hv)).radius(12.0));
        }
        ui.icon(&l.icons.close, cr, 11.0, Color::white(0.9));
        close = cresp.clicked;
        if let Some(d) = details {
            let br = Rect::new(cr.x - 12.0 - bw, r.y + (r.h - 32.0) * 0.5, bw, 32.0);
            open = widgets::button(ui, Id::new("notice.banner.details"), br, d, ButtonKind::Soft).clicked;
        }
    });
    if close {
        l.settings.updates.hidden_notices.push(b.id);
        if !l.snapshot {
            l.save_settings();
        }
        return None;
    }
    if open {
        match &b.link {
            Some(link) if !l.snapshot => crate::backend::open_url(link),
            Some(_) => {}
            None => {
                crate::screens::updates::enter(l);
                return Some(Screen::Updates);
            }
        }
    }
    None
}

/// The Play button with a chevron on its right end. Returns (Play clicked, chevron clicked).
fn split_play_button(l: &Launcher, ui: &mut Ui, r: Rect) -> (bool, bool) {
    let chev = Rect::new(r.right() - 54.0, r.y, 54.0, r.h);
    let main = Rect::new(r.x, r.y, r.w - chev.w, r.h);
    let pm = ui.interact(Id::new("play"), main);
    let pc = ui.interact(Id::new("play.more"), chev);
    let h = ui.tween(Id::new("play").with("grow"), if pm.hovered || pc.hovered { 1.0 } else { 0.0 }, 0.16, Ease::SPRING);
    let hc = ui.hover_t(Id::new("play.more"), pc.hovered);
    let xf = Xf::scale_about(r.center(), 1.0 + 0.05 * h);
    ui.with_xf(xf, |ui| {
        let mut st = style::primary(r.h * 0.5);
        let hv = h.clamp(0.0, 1.0);
        st.hi_top = 0.6 + 0.1 * hv;
        st.shadow_blur = 34.0 + 10.0 * hv;
        st.shadow_dy = 12.0 + 4.0 * hv;
        st.shadow = Color::rgba(20, 90, 180, 0.45 + 0.15 * hv);
        ui.rect(r, &st);
        // the chevron's end: a lighter cap with only its right side rounded
        ui.with_clip(chev, |ui| ui.rect(r, &BoxStyle::solid(Color::white(0.14 + 0.08 * hc)).radius(r.h * 0.5)));
        ui.rect(Rect::new(chev.x, r.y + 12.0, 1.0, r.h - 24.0), &BoxStyle::solid(Color::white(0.38)));
        ui.icon(&l.icons.chevron_down, chev, 20.0, WHITE);
        let ts = TextStyle::new(21.0, WHITE).weight(600).spacing(0.2);
        let tw = ui.measure(t!("home.play"), &ts);
        let x0 = main.x + (main.w - tw - 26.0) * 0.5;
        ui.icon(&l.icons.play, Rect::new(x0, r.y, 16.0, r.h), 16.0, WHITE);
        ui.text(Rect::new(x0 + 26.0, r.y, tw + 2.0, r.h), t!("home.play"), &ts);
    });
    (pm.clicked, pc.clicked)
}

/// The chevron's menu under the Play button: Play, Start in safe mode, and the Shift hint.
fn play_menu(l: &mut Launcher, ui: &mut Ui, btn: Rect) -> Option<Screen> {
    ui.layer();
    let sz = ui.size();
    let w = 320.0;
    let p = l.selected_profile().clone();
    let sub_safe = t!("home.menu.safe.text");
    let sub_st = TextStyle::new(12.0, Color::white(0.72)).wrap().top().line(17.0);
    let safe_h = ui.text_height(sub_safe, &sub_st, w - 12.0 - 53.0 - 12.0).1;
    let items = [(&l.icons.play, t!("home.play").to_string(), t!("home.profile_line", profile = p.name, version = p.version), 18.0), (&l.icons.shield, t!("home.menu.safe.title").to_string(), sub_safe.to_string(), safe_h)];
    // the Shift hint wraps when it is longer than the menu is wide
    let (hint, hint_st) = (t!("home.menu.hint"), TextStyle::new(12.0, Color::white(0.62)));
    let hint_grow = (ui.text_height(hint, &hint_st.wrap(), w - 59.0).1 - ui.text_height(hint, &hint_st, w - 59.0).1).max(0.0);
    let h = 6.0 + (10.0 + 19.0 + 2.0 + 18.0 + 10.0) + (10.0 + 19.0 + 2.0 + safe_h + 10.0) + 13.0 + 28.0 + hint_grow + 6.0;
    let r = Rect::new((btn.x - 84.0).max(262.0), btn.bottom() + 8.0, w, h);
    // a click anywhere else closes it and goes no further (the top strip stays free for the window buttons; the
    // chevron toggles it itself)
    let chev = Rect::new(btn.right() - 54.0, btn.y, 54.0, btn.h);
    if !chev.contains(ui.input.mouse) {
        let away = ui.interact(Id::new("play.menu.away"), Rect::new(0.0, 32.0, sz.x, sz.y - 32.0));
        if ui.input.pressed && away.hovered && !r.contains(ui.input.mouse) {
            l.play_menu_open = false;
        }
    }
    if ui.input.keys.contains(&jello_ui::Key::Escape) {
        l.play_menu_open = false;
    }
    ui.interact(Id::new("play.menu"), r);
    let t = ui.tween(Id::new("play.menu.t"), 1.0, 0.25, Ease::OUT);
    let mut pick = None;
    ui.with_xf(Xf::offset(0.0, -8.0 * (1.0 - t)), |ui| {
        ui.rect(r, &BoxStyle::solid(Color::rgba(8, 26, 38, 0.86)).radius(16.0).border(1.0, Color::white(0.22)).shadow(16.0, 40.0, Color::rgba(0, 10, 20, 0.45)).backdrop(1.5));
        let mut y = r.y + 6.0;
        for (i, (icon, title, sub, sub_h)) in items.iter().enumerate() {
            let item = Rect::new(r.x + 6.0, y, w - 12.0, 10.0 + 19.0 + 2.0 + sub_h + 10.0);
            let id = Id::new("play.menu.item").with(i);
            let resp = ui.interact(id, item);
            let hv = ui.hover_t(id, resp.hovered);
            if hv > 0.001 {
                ui.rect(item, &BoxStyle::solid(Color::white(0.12 * hv)).radius(10.0));
            }
            ui.icon(icon, Rect::new(item.x + 12.0, item.y + 11.0, 17.0, 17.0), 17.0, WHITE);
            ui.text(Rect::new(item.x + 41.0, item.y + 10.0, item.w - 53.0, 19.0), title, &TextStyle::new(14.0, WHITE).weight(500));
            ui.text(Rect::new(item.x + 41.0, item.y + 31.0, item.w - 53.0, *sub_h), sub, &if i == 0 { TextStyle::new(12.0, Color::white(0.65)).ellipsis() } else { sub_st });
            if resp.clicked {
                pick = Some(i);
            }
            y = item.bottom();
        }
        ui.rect(Rect::new(r.x + 14.0, y + 6.0, w - 28.0, 1.0), &BoxStyle::solid(Color::white(0.14)));
        ui.text(Rect::new(r.x + 47.0, y + 13.0, w - 59.0, 28.0 + hint_grow), hint, &hint_st.wrap());
    });
    match pick {
        Some(0) => l.start_play(),
        Some(_) => l.start_play_safe(),
        None => {}
    }
    if pick.is_some() {
        l.play_menu_open = false;
        return Some(l.screen);
    }
    None
}

/// "Playing in safe mode" in place of the Play button, for a run the launcher started in safe mode.
fn safe_mode_pill(l: &Launcher, ui: &mut Ui, r: Rect) -> bool {
    let resp = ui.interact(Id::new("play.safe"), r);
    let h = ui.hover_t(Id::new("play.safe"), resp.hovered);
    ui.rect(r, &BoxStyle::solid(Color::white(0.14 + 0.04 * h)).radius(r.h * 0.5).border(1.0, Color::white(0.32)));
    let label = t!("home.safe.playing");
    let ts = TextStyle::new(22.0, Color::white(0.92)).weight(500);
    let tw = ui.measure(label, &ts).ceil();
    let x0 = r.x + (r.w - tw - 32.0) * 0.5;
    ui.icon(&l.icons.shield, Rect::new(x0, r.y, 20.0, r.h), 20.0, Color::white(0.92));
    ui.text(Rect::new(x0 + 32.0, r.y, tw + 2.0, r.h), label, &ts);
    resp.clicked
}

/// Under the caption during a safe-mode run: the way out is switching the plugin off. True = Open Mods.
fn safe_mode_notice(l: &Launcher, ui: &mut Ui, area: Rect) -> bool {
    let w = 520.0_f32.min(area.w - 40.0);
    let link = t!("home.safe.open_mods");
    let lst = TextStyle::new(13.0, WHITE).weight(600);
    let lw = ui.measure(link, &lst).ceil();
    let text = t!("home.safe.notice");
    let ts = TextStyle::new(12.5, Color::white(0.88)).wrap().top().line(18.0);
    let tw = w - 16.0 - 17.0 - 12.0 - 12.0 - lw - 16.0;
    let th = ui.text_height(text, &ts, tw).1.max(18.0);
    let r = Rect::new((area.x + (area.w - w) * 0.5).round(), area.y, w, th + 22.0);
    let xf = ui.rise(14.0, 0.35, 0.5, Ease::SPRING);
    let mut open = false;
    ui.with_xf(xf, |ui| {
        ui.rect(r, &BoxStyle::solid(Color::rgba(4, 14, 22, 0.55)).radius(14.0).border(1.0, Color::white(0.2)).backdrop(1.5));
        ui.icon(&l.icons.puzzle, Rect::new(r.x + 16.0, r.y, 17.0, r.h), 17.0, WHITE);
        ui.text(Rect::new(r.x + 45.0, r.y + 11.0, tw, th), text, &ts);
        let lr = Rect::new(r.right() - 16.0 - lw, r.y, lw, r.h);
        let resp = ui.interact(Id::new("play.safe.mods"), lr);
        let h = ui.hover_t(Id::new("play.safe.mods"), resp.hovered);
        ui.text(lr, link, &TextStyle::new(13.0, Color::white(0.88 + 0.12 * h)).weight(600));
        open = resp.clicked;
    });
    open
}

/// Play while Jello's own files are updated first (`autoupdate-PlayUpdate`): the progress fills the button; while
/// the game has the files open it waits, greyed, as "Game is running".
fn updating_button(l: &Launcher, ui: &mut Ui, r: Rect, version: &str, phase: &ClientPhase) {
    let radius = r.h * 0.5;
    let ts = TextStyle::new(19.0, WHITE).weight(600);
    if *phase == ClientPhase::WaitingForGame {
        ui.rect(r, &BoxStyle::solid(Color::white(0.12)).radius(radius).border(1.0, Color::white(0.35)));
        let label = t!("home.update.game_running");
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
        ClientPhase::Planning => t!("home.update.checking").to_string(),
        ClientPhase::Swapping => t!("home.update.installing", version = updater::short(version)),
        _ => t!("home.update.progress", percent = (frac * 100.0).floor() as u32),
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
    ui.text(Rect::new(x, r.y + 18.0, w, 16.0), t!("home.friends.title"), &head);

    let count = t!("home.friends.online", online = s.online_friends(), total = s.friends.friends.len());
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
        let text = if s.friends.friends.is_empty() { t!("home.friends.empty") } else { t!("home.friends.nobody") };
        ui.text(Rect::new(x, y, w, h - 40.0), text, &TextStyle::new(14.0, Color::white(0.8)).align(Align::Center).wrap());
        let label = if s.friends.friends.is_empty() { t!("home.friends.add") } else { t!("home.friends.see_all") };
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
        let place = server.map_or(t!("home.singleplayer"), |sv| sv.label());
        ui.text(Rect::new(t.x + 14.0, t.y + 67.0, t.w - 28.0, 19.0), place, &TextStyle::new(14.0, WHITE).weight(500).ellipsis());
        if let Some(d) = &f.presence.dimension {
            ui.rect(Rect::new(t.x + 14.0, t.y + 97.0, 8.0, 8.0), &BoxStyle::solid(dimension_dot(Some(d))).radius(4.0));
            ui.text(Rect::new(t.x + 28.0, t.y + 92.0, t.w - 40.0, 18.0), dimension_name(d), &TextStyle::new(13.0, Color::white(0.86)).ellipsis());
        }
        if let Some(sv) = server.filter(|sv| !sv.address.is_empty()) {
            let b = Rect::new(t.x + 14.0, t.bottom() - 14.0 - 36.0, t.w - 28.0, 36.0);
            if paper::pill(ui, Id::new("home.join").with(i), b, t!("home.join"), 14.0, paper::Pill::Primary, true) {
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
        ui.text(Rect::new(x, r.y + 18.0, w, 16.0), t!("home.party.title"), &head);
        ui.text(Rect::new(x, r.y + 38.0, w, 22.0), t!("home.party.headline"), &TextStyle::new(17.0, WHITE).weight(500));
        let text = match s.invites.first() {
            Some(v) => t!("home.party.invited", player = v.from.name),
            None => t!("home.party.text").to_string(),
        };
        ui.text(Rect::new(x, r.y + 64.0, w, 40.0), &text, &TextStyle::new(13.0, Color::white(0.86)).line(18.0).wrap().top());
        match s.invites.first() {
            Some(v) => {
                let from = Rect::new(x, r.y + 112.0, 44.0, 44.0);
                l.faces.draw(ui, from, 11.0, &v.from.uuid, &v.from.name);
                if paper::pill(ui, Id::new("home.joinparty"), button, t!("home.party.join"), 14.0, paper::Pill::Primary, true) {
                    cmds.push(Cmd::JoinParty(v.party_id.clone()));
                }
            }
            None => {
                if paper::pill(ui, Id::new("home.startparty"), button, t!("home.party.start"), 14.0, paper::Pill::Primary, true) {
                    cmds.push(Cmd::SetupParty { profile: l.launch_profile(), server: None });
                    *go = Some(Screen::Party);
                }
            }
        }
        return;
    };

    ui.text(Rect::new(x, r.y + 18.0, w, 16.0), &t!("home.party.title_count", n = p.members.len(), max = PARTY_MAX), &head);
    let leave = t!("home.party.leave");
    let leave_w = ui.measure(leave, &TextStyle::new(13.0, WHITE).weight(500)).ceil();
    if paper::link(ui, Id::new("home.leave"), r.right() - 18.0 - leave_w, r.y + 16.0, leave, 13.0, WHITE) {
        cmds.push(Cmd::LeaveParty);
    }
    let roomy = r.h >= 260.0;
    ui.text(Rect::new(x, r.y + 37.0, w, 21.0), t!("home.party.headline"), &TextStyle::new(17.0, WHITE).weight(500));
    if roomy {
        ui.text(Rect::new(x, r.y + 61.0, w, 18.0), t!("home.party.text"), &TextStyle::new(13.0, Color::white(0.86)).ellipsis());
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
        let profile = p.profile.as_ref().map_or(t!("home.party.not_picked").into(), |q| format!("{} · {} {}", q.name, jello_core::Client::from_key(&q.client).label(), q.version));
        let server = p.server.as_ref().map_or(t!("home.party.no_server").into(), |sv| sv.label().to_string());
        for (k, (name, value)) in [(t!("home.party.profile"), profile), (t!("home.party.server"), server)].iter().enumerate() {
            let row = Rect::new(info.x + 12.0, info.y + info.h * 0.5 - 21.0 + k as f32 * 24.0, info.w - 24.0, 18.0);
            let name_st = TextStyle::new(13.0, Color::white(0.82));
            ui.text(row, name, &name_st);
            // the value starts after the name, at 56 or further for a long name
            let vx = (ui.measure(name, &name_st).ceil() + 10.0).max(56.0);
            ui.text(Rect::new(row.x + vx, row.y, row.w - vx, row.h), value, &TextStyle::new(13.0, WHITE).weight(600).align(Align::Right).ellipsis());
        }
    }

    let playing = l.game_running();
    let leader = s.is_leader();
    let ready = p.members.iter().any(|m| m.uuid == me && m.ready);
    let label = if playing {
        t!("home.party.running")
    } else if leader {
        t!("home.party.launch")
    } else if s.launching {
        t!("home.party.launch_join")
    } else if ready {
        t!("home.party.waiting")
    } else {
        t!("home.party.ready")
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
    let btn_w = if n.sign_in { widgets::button_width(ui, t!("home.notice.sign_in"), 18.0) + 12.0 } else { 0.0 };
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
            open_sign_in = widgets::button(ui, Id::new("notice.signin"), Rect::new(r.right() - 16.0 - bw, r.y + (r.h - 32.0) * 0.5, bw, 32.0), t!("home.notice.sign_in"), ButtonKind::Soft).clicked;
        }
    });
    if open_sign_in {
        l.enter_sign_in(Screen::Home);
    } else if dismiss {
        l.notice = None;
    }
}
