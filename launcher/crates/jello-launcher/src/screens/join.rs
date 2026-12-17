//! Join Jello Network: the opt-in sheet. The Friends, Party and Cloud sync pages show it until the
//! selected account has joined. Nothing is sent before Join is pressed.
use crate::launcher::{Launcher, Screen};
use crate::network::Cmd;
use crate::screens::paper::{self, Pill};
use crate::shell::{self, Wall};
use jello_ui::style::BoxStyle;
use jello_ui::widgets;
use jello_ui::{Align, Color, Id, Rect, TextStyle, Ui};

/// The sheet every Network page draws into.
pub fn sheet_rect(ui: &Ui) -> Rect {
    let sz = ui.size();
    Rect::new(262.0, 72.0, sz.x - 282.0, sz.y - 92.0)
}

pub fn draw(l: &mut Launcher, ui: &mut Ui, nav: usize) -> Option<Screen> {
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Blurred);
    let mut go = l.sidebar(ui, Some(nav), false, false);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);

    let r = sheet_rect(ui);
    let xf = ui.rise(20.0, 0.05, 0.55, jello_ui::Ease::OUT);
    let mut not_now = false;
    let mut join = false;
    let mut privacy = None;
    let mut sync = None;
    let s = l.net.state.clone();
    ui.with_xf(xf, |ui| {
        paper::sheet(ui, r);
        let lw = (r.w * 0.33).clamp(240.0, 330.0).round();
        left(l, ui, Rect::new(r.x, r.y, lw, r.h), &s.account, &s.name);

        // right column, with less room around it on a small window
        let pad = if r.w >= 800.0 { 34.0 } else { 22.0 };
        let x = r.x + lw + pad;
        let w = r.right() - pad - x;
        let y = r.y + 30.0;
        ui.text(Rect::new(x, y, w, 32.0), "Choose what you share", &TextStyle::new(26.0, paper::ink()).weight(300).ellipsis());
        ui.text(Rect::new(x, y + 36.0, w, 20.0), "Change any of these later in Settings, Orbit.", &TextStyle::new(14.0, paper::muted()).ellipsis());
        chip(l, ui, x + w, y, w, &s.account, &s.name);

        let bottom = r.bottom() - 28.0 - 48.0;
        let area = Rect::new(x, y + 70.0, w, bottom - 10.0 - (y + 70.0));
        let p = s.cfg.privacy;
        let rows: [(&str, &str, bool); 5] = [
            ("Appear offline", "Friends see you as offline. You still see them.", p.appear_offline),
            ("Show my server to friends", "Friends see server and dimension, never coordinates.", p.show_server),
            ("Share my position with my party only", "Live position goes to party members and stops when you leave.", p.share_position),
            ("Show my cosmetics to Jello users", "Wings, capes and emotes. Everyone else sees your normal skin.", p.show_cosmetics),
            ("Cloud sync", "Sync settings, keybinds, HUD layouts and waypoints between PCs.", s.cfg.sync.enabled),
        ];
        let two = w >= 500.0;
        let stores_h = if two { 102.0 } else { 190.0 };
        let content = 5.0 * 66.0 + 4.0 * 8.0 + 14.0 + stores_h;
        widgets::scroll_view(ui, Id::new("join.scroll"), area, content, |ui, off| {
            let mut y = area.y - off;
            for (i, (title, desc, on)) in rows.iter().enumerate() {
                let row = Rect::new(x, y, w, 66.0);
                paper::fill(ui, row, paper::soft(), 12.0);
                let tight = w < 460.0;
                let inset = if tight { 10.0 } else { 16.0 };
                let tile = Rect::new(row.x + inset, row.y + 15.0, 36.0, 36.0);
                paper::fill(ui, tile, Color::WHITE, 10.0);
                let ic = [&l.icons.eye_off, &l.icons.monitor, &l.icons.pin, &l.icons.sparkle, &l.icons.network[2]][i];
                ui.icon(ic, tile, 19.0, paper::link_blue());
                let tx = tile.right() + if tight { 10.0 } else { 14.0 };
                let tw = row.right() - inset - 46.0 - if tight { 8.0 } else { 12.0 } - tx;
                let one_line = ui.measure(desc, &TextStyle::new(13.0, paper::muted())) <= tw;
                let ty = if one_line { row.y + 13.5 } else { row.y + 6.0 };
                ui.text(Rect::new(tx, ty, tw, 19.0), title, &TextStyle::new(if tight { 14.0 } else { 16.0 }, paper::ink()).weight(500).ellipsis());
                ui.text(Rect::new(tx, ty + 21.0, tw, 36.0), desc, &TextStyle::new(13.0, paper::muted()).line(if one_line { 18.0 } else { 16.0 }).wrap().top());
                if paper::switch(ui, Id::new("join.switch").with(i), row.right() - inset - 46.0, row.y + 19.0, *on) {
                    let mut p = s.cfg.privacy;
                    let mut sp = s.cfg.sync;
                    match i {
                        0 => p.appear_offline = !p.appear_offline,
                        1 => p.show_server = !p.show_server,
                        2 => p.share_position = !p.share_position,
                        3 => p.show_cosmetics = !p.show_cosmetics,
                        _ => sp.enabled = !sp.enabled,
                    }
                    if i == 4 {
                        sync = Some(sp);
                    } else {
                        privacy = Some(p);
                    }
                }
                y += 74.0;
            }
            y += 6.0;
            let boxr = Rect::new(x, y, w, stores_h);
            ui.rect(boxr, &BoxStyle::solid(Color::WHITE).radius(12.0).border(1.0, Color::hex(0xe1e5eb)));
            let cols = [
                ("JELLO ORBIT STORES", ["Your Minecraft name and UUID", "Your friends and these choices", "Synced files, only if sync is on"]),
                ("IT NEVER STORES", ["Passwords or Microsoft tokens", "Chat from servers you play on", "Coordinates, except to your party"]),
            ];
            for (c, (head, lines)) in cols.iter().enumerate() {
                let cw = if two { (w - 32.0 - 16.0) / 2.0 } else { w - 32.0 };
                let cx = boxr.x + 16.0 + if two { c as f32 * (cw + 16.0) } else { 0.0 };
                let cy = boxr.y + 14.0 + if two { 0.0 } else { c as f32 * 88.0 };
                ui.text(Rect::new(cx, cy, cw, 15.0), head, &TextStyle::new(12.0, paper::muted()).weight(600).spacing(0.5));
                for (k, t) in lines.iter().enumerate() {
                    ui.text(Rect::new(cx, cy + 20.0 + 18.0 * k as f32, cw, 18.0), t, &TextStyle::new(13.0, paper::ink2()).ellipsis());
                }
            }
        });

        // buttons
        let no_server = s.server.is_none() && !l.net.is_mock();
        let label = if no_server { "Add a server" } else if s.joining { "Joining…" } else { "Join Jello Orbit" };
        let jw = paper::pill_width(ui, "Join Jello Orbit", 16.0, 28.0);
        let jr = Rect::new(x, bottom, jw, 48.0);
        ui.rect(jr, &BoxStyle::solid(paper::blue()).radius(24.0).shadow(8.0, 22.0, Color::rgba(27, 116, 214, 0.32)));
        join = paper::pill(ui, Id::new("join.go"), jr, label, 16.0, Pill::Primary, !s.joining);
        let nw = paper::pill_width(ui, "Not now", 16.0, 22.0);
        let nr = Rect::new(jr.right() + 14.0, bottom, nw, 48.0);
        not_now = paper::pill(ui, Id::new("join.not"), nr, "Not now", 16.0, Pill::Outline, true);
        let tx = nr.right() + 18.0;
        let tw = x + w - tx;
        if no_server {
            ui.text(Rect::new(tx, bottom + 2.0, tw.max(120.0), 48.0), "Jello Orbit runs on a server you pick: your own, or a friend’s.", &TextStyle::new(13.0, paper::muted()).line(18.0).wrap().top());
        } else if let Some(e) = &s.error {
            ui.text(Rect::new(tx, bottom + 2.0, tw.max(120.0), 48.0), e, &TextStyle::new(13.0, paper::red()).line(18.0).wrap().top());
        } else if tw >= 230.0 {
            ui.text(Rect::new(tx, bottom + 6.0, tw, 18.0), "Nothing is sent until you press Join.", &TextStyle::new(13.0, paper::muted()));
            ui.text(Rect::new(tx, bottom + 24.0, tw, 18.0), "Leave and delete your data any time.", &TextStyle::new(13.0, paper::muted()));
        }
    });

    if let Some(p) = privacy {
        l.net.send(Cmd::SetPrivacy(p));
    }
    if let Some(sp) = sync {
        l.net.send(Cmd::SetSync(sp));
    }
    if join && l.net.state.server.is_none() && !l.net.is_mock() {
        l.settings_ui.tab = crate::data::SETTINGS_TABS.iter().position(|t| *t == "Orbit").unwrap_or(5);
        crate::screens::orbit_server::open(l);
        go = Some(Screen::Settings);
    } else if join {
        if l.net.state.account.is_some() {
            l.net.send(Cmd::Join);
        } else if l.dev_offline.is_some() {
            l.show_toast("Jello Orbit needs a Microsoft account.");
        } else {
            l.enter_sign_in(l.screen);
            go = Some(Screen::SignIn);
        }
    }
    if not_now {
        go = Some(Screen::Home);
    }
    shell::window_chrome(ui, tb);
    go
}

/// "Nova_K / Minecraft Java owned" in the top right of the sheet.
fn chip(l: &mut Launcher, ui: &mut Ui, right: f32, y: f32, room: f32, account: &Option<String>, name: &str) {
    let (title, sub) = match account {
        Some(_) => (name, "Minecraft Java owned"),
        None => ("Not signed in", "Sign in to join"),
    };
    let tw = ui.measure(sub, &TextStyle::new(12.0, paper::muted())).max(ui.measure(title, &TextStyle::new(14.0, paper::ink()).weight(500))).ceil();
    let w = 8.0 + 28.0 + 10.0 + tw + 10.0 + 16.0 + 14.0;
    // no room beside the heading on a small window
    if room < w + 290.0 {
        return;
    }
    let r = Rect::new(right - w, y, w, 44.0);
    paper::fill(ui, r, paper::soft(), 22.0);
    if let Some(uuid) = account {
        l.faces.draw(ui, Rect::new(r.x + 8.0, r.y + 8.0, 28.0, 28.0), 8.0, uuid, name);
    } else {
        paper::fill(ui, Rect::new(r.x + 8.0, r.y + 8.0, 28.0, 28.0), Color::hex(0xc9d2de), 8.0);
    }
    ui.text(Rect::new(r.x + 46.0, r.y + 6.0, tw + 2.0, 17.0), title, &TextStyle::new(14.0, paper::ink()).weight(500));
    ui.text(Rect::new(r.x + 46.0, r.y + 23.0, tw + 2.0, 15.0), sub, &TextStyle::new(12.0, paper::muted()));
    if account.is_some() {
        ui.icon(&l.icons.check, Rect::new(r.right() - 30.0, r.y, 16.0, r.h), 16.0, paper::green());
    }
}

/// The blue-grey column: the three heads, what the Network is and how sign-in works.
fn left(l: &mut Launcher, ui: &mut Ui, c: Rect, account: &Option<String>, name: &str) {
    ui.rect(c, &BoxStyle::gradient(180.0, Color::hex(0xeaf3fe), paper::soft()).radius(20.0));
    // square off the side that meets the right column
    ui.rect(Rect::new(c.right() - 24.0, c.y, 24.0, c.h), &BoxStyle::gradient(180.0, Color::hex(0xeaf3fe), paper::soft()));
    let (x, w) = (c.x + 28.0, c.w - 56.0);
    let mut y = c.y + 32.0;
    if c.h >= 660.0 {
        let ax = (c.center().x - 138.0).round();
        let dot = |ui: &mut Ui, cx: f32, cy: f32, rad: f32, color: Color| {
            ui.rect(Rect::new(ax + cx - rad, y + cy - rad, rad * 2.0, rad * 2.0), &BoxStyle::solid(color).radius(rad));
        };
        for (x0, y0, x1, y1) in [(138.0, 30.0, 52.0, 100.0), (138.0, 30.0, 224.0, 100.0), (52.0f32, 100.0f32, 224.0f32, 100.0f32)] {
            let len = (x1 - x0).hypot(y1 - y0);
            let mut t = 0.0;
            while t < len {
                // a 5 px dash every 11 px, as three overlapping dots
                for k in [0.0, 2.0, 4.0] {
                    let u = ((t + k) / len).min(1.0);
                    dot(ui, x0 + (x1 - x0) * u, y0 + (y1 - y0) * u, 1.0, Color::rgba(61, 153, 246, 0.6));
                }
                t += 11.0;
            }
        }
        let halo = Color::hex(0x3d99f6);
        dot(ui, 138.0, 30.0, 34.0, halo.mul_alpha(0.12));
        dot(ui, 52.0, 100.0, 30.0, halo.mul_alpha(0.10));
        dot(ui, 224.0, 100.0, 30.0, halo.mul_alpha(0.10));
        l.faces.draw(ui, Rect::new(ax + 114.0, y + 6.0, 48.0, 48.0), 12.0, "art-1", "Mira_Fox");
        let (id, who) = match account {
            Some(a) => (a.as_str(), name),
            None => ("art-2", "Nova_K"),
        };
        l.faces.draw(ui, Rect::new(ax + 30.0, y + 76.0, 44.0, 44.0), 11.0, id, who);
        l.faces.draw(ui, Rect::new(ax + 202.0, y + 76.0, 44.0, 44.0), 11.0, "art-3", "KaitoDev");
        y += 132.0 + 16.0;
    }
    ui.text(Rect::new(x, y, w, 36.0), "Join Jello Orbit", &TextStyle::new(if w >= 250.0 { 30.0 } else { 24.0 }, paper::ink()).weight(300));
    y += 52.0;
    let body = TextStyle::new(15.0, paper::ink2()).line(22.0).wrap().top();
    let intro = "Friends, parties, one-click join, cloud sync and cosmetics other Jello users can see. Optional. Jello works the same without it.";
    let h = ui.text_height(intro, &body, w).1;
    ui.text(Rect::new(x, y, w, h), intro, &body);
    y += h + 16.0;
    paper::fill(ui, Rect::new(x, y, w, 1.0), Color::hex(0xdde3ea), 0.0);
    y += 17.0;

    let lock_text = "No password is ever typed into Jello. Your Microsoft and Minecraft tokens stay on this PC.";
    let small = TextStyle::new(13.0, paper::ink2()).line(18.0).wrap().top();
    let lock_h = ui.text_height(lock_text, &small, w - 56.0).1 + 24.0;
    let pinned = c.bottom() - 32.0 - lock_h;

    let who = if account.is_some() { name } else { "your account" };
    let steps = [
        format!("Jello asks Mojang's session server to vouch for {who}, with a one-time code."),
        "Jello Orbit checks Mojang's answer. That is all it learns.".to_string(),
        "You get a short-lived Jello session. The key that renews it stays in this PC's credential store; no password is kept.".to_string(),
    ];
    let st = TextStyle::new(14.0, paper::ink2()).line(20.0).wrap().top();
    let heights = steps.each_ref().map(|t| ui.text_height(t, &st, w - 36.0).1);
    let steps_h = 31.0 + heights.iter().map(|h| h.max(24.0) + 12.0).sum::<f32>();

    // the lock note sits at the foot of the column; a short column scrolls and the note follows the steps
    let fits = y + steps_h + 8.0 <= pinned;
    let area = if fits { Rect::new(c.x, y, c.w, c.bottom() - y) } else { Rect::new(c.x, y, c.w, c.bottom() - 16.0 - y) };
    let content = if fits { area.h } else { steps_h + lock_h + 8.0 };
    let lock_icon = &l.icons.lock;
    widgets::scroll_view(ui, Id::new("join.how"), area, content, |ui, off| {
        let top = y - off;
        paper::heading(ui, Rect::new(x, top, w, 15.0), "HOW SIGN-IN PROVES IT IS YOU");
        let mut y = top + 31.0;
        for (i, (t, h)) in steps.iter().zip(heights).enumerate() {
            let n = Rect::new(x, y, 24.0, 24.0);
            paper::fill(ui, n, paper::blue(), 12.0);
            ui.text(n, &(i + 1).to_string(), &TextStyle::new(13.0, Color::WHITE).weight(600).align(Align::Center));
            ui.text(Rect::new(x + 36.0, y, w - 36.0, h), t, &st);
            y += h.max(24.0) + 12.0;
        }
        let lock = Rect::new(x, if fits { pinned } else { y + 8.0 }, w, lock_h);
        paper::fill(ui, lock, Color::WHITE, 12.0);
        ui.icon(lock_icon, Rect::new(lock.x + 14.0, lock.y + 13.0, 18.0, 18.0), 18.0, paper::link_blue());
        ui.text(Rect::new(lock.x + 42.0, lock.y + 12.0, w - 56.0, lock_h - 24.0), lock_text, &small);
    });
}
