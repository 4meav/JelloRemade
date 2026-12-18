//! Join Jello Network: the opt-in sheet. The Friends, Party and Cloud sync pages show it until the
//! selected account has joined. Nothing is sent before Join is pressed.
use crate::launcher::{Launcher, Screen};
use crate::network::Cmd;
use crate::screens::paper::{self, Pill};
use crate::shell::{self, Wall};
use jello_core::t;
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
        ui.text(Rect::new(x, y, w, 32.0), t!("join.title"), &TextStyle::new(26.0, paper::ink()).weight(300).ellipsis());
        ui.text(Rect::new(x, y + 36.0, w, 20.0), t!("join.sub"), &TextStyle::new(14.0, paper::muted()).ellipsis());
        // the chip steps aside when the title or the line under it needs its room
        let words = ui.measure(t!("join.title"), &TextStyle::new(26.0, paper::ink()).weight(300)).max(ui.measure(t!("join.sub"), &TextStyle::new(14.0, paper::muted())));
        chip(l, ui, x + w, y, w, (words.ceil() + 24.0).max(290.0), &s.account, &s.name);

        let bottom = r.bottom() - 28.0 - 48.0;
        let area = Rect::new(x, y + 70.0, w, bottom - 10.0 - (y + 70.0));
        let p = s.cfg.privacy;
        let rows: [(&str, &str, bool); 5] = [
            (t!("join.offline.title"), t!("join.offline.sub"), p.appear_offline),
            (t!("join.server.title"), t!("join.server.sub"), p.show_server),
            (t!("join.position.title"), t!("join.position.sub"), p.share_position),
            (t!("join.cosmetics.title"), t!("join.cosmetics.sub"), p.show_cosmetics),
            (t!("join.sync.title"), t!("join.sync.sub"), s.cfg.sync.enabled),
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
                (t!("join.stores.heading"), [t!("join.stores.name"), t!("join.stores.friends"), t!("join.stores.files")]),
                (t!("join.never.heading"), [t!("join.never.passwords"), t!("join.never.chat"), t!("join.never.coordinates")]),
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
        let (add, joining, join_label) = (t!("join.add_server"), t!("join.joining"), t!("join.join"));
        let label = if no_server { add } else if s.joining { joining } else { join_label };
        // as wide as the longest of the three, so the button doesn't change size as it changes label
        let jw = [add, joining, join_label].map(|lbl| paper::pill_width(ui, lbl, 16.0, 28.0)).into_iter().fold(0.0, f32::max);
        let jr = Rect::new(x, bottom, jw, 48.0);
        ui.rect(jr, &BoxStyle::solid(paper::blue()).radius(24.0).shadow(8.0, 22.0, Color::rgba(27, 116, 214, 0.32)));
        join = paper::pill(ui, Id::new("join.go"), jr, label, 16.0, Pill::Primary, !s.joining);
        let not_now_label = t!("join.not_now");
        let nw = paper::pill_width(ui, not_now_label, 16.0, 22.0);
        let nr = Rect::new(jr.right() + 14.0, bottom, nw, 48.0);
        not_now = paper::pill(ui, Id::new("join.not"), nr, not_now_label, 16.0, Pill::Outline, true);
        let tx = nr.right() + 18.0;
        let tw = x + w - tx;
        if no_server {
            ui.text(Rect::new(tx, bottom + 2.0, tw.max(120.0), 54.0), t!("join.no_server"), &TextStyle::new(13.0, paper::muted()).line(18.0).lines(3).top());
        } else if let Some(e) = &s.error {
            ui.text(Rect::new(tx, bottom + 2.0, tw.max(120.0), 48.0), e, &TextStyle::new(13.0, paper::red()).line(18.0).wrap().top());
        } else if tw >= 230.0 {
            ui.text(Rect::new(tx, bottom + 6.0, tw, 18.0), t!("join.nothing_sent"), &TextStyle::new(13.0, paper::muted()).ellipsis());
            ui.text(Rect::new(tx, bottom + 24.0, tw, 18.0), t!("join.leave_any_time"), &TextStyle::new(13.0, paper::muted()).ellipsis());
        }
    });

    if let Some(p) = privacy {
        l.net.send(Cmd::SetPrivacy(p));
    }
    if let Some(sp) = sync {
        l.net.send(Cmd::SetSync(sp));
    }
    if join && l.net.state.server.is_none() && !l.net.is_mock() {
        l.settings_ui.tab = crate::data::ORBIT_TAB;
        crate::screens::orbit_server::open(l);
        go = Some(Screen::Settings);
    } else if join {
        if l.net.state.account.is_some() {
            l.net.send(Cmd::Join);
        } else if l.dev_offline.is_some() {
            l.show_toast(t!("join.needs_microsoft"));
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
fn chip(l: &mut Launcher, ui: &mut Ui, right: f32, y: f32, room: f32, beside: f32, account: &Option<String>, name: &str) {
    let (title, sub) = match account {
        Some(_) => (name, t!("join.chip.owned")),
        None => (t!("join.chip.signed_out"), t!("join.chip.sign_in")),
    };
    let tw = ui.measure(sub, &TextStyle::new(12.0, paper::muted())).max(ui.measure(title, &TextStyle::new(14.0, paper::ink()).weight(500))).ceil();
    let w = 8.0 + 28.0 + 10.0 + tw + 10.0 + 16.0 + 14.0;
    // no room beside the heading on a small window
    if room < w + beside {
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
    // the title takes a second line when a language needs it
    let title = t!("join.left.title");
    let tst = TextStyle::new(if w >= 250.0 { 30.0 } else { 24.0 }, paper::ink()).weight(300);
    if ui.measure(title, &tst) > w {
        let two = tst.line(36.0).lines(2).top();
        let th = ui.text_height(title, &two, w).1;
        ui.text(Rect::new(x, y, w, th), title, &two);
        y += th - 36.0;
    } else {
        ui.text(Rect::new(x, y, w, 36.0), title, &tst.ellipsis());
    }
    y += 52.0;
    let body = TextStyle::new(15.0, paper::ink2()).line(22.0).wrap().top();
    let intro = t!("join.left.intro");
    let h = ui.text_height(intro, &body, w).1;
    ui.text(Rect::new(x, y, w, h), intro, &body);
    y += h + 16.0;
    paper::fill(ui, Rect::new(x, y, w, 1.0), Color::hex(0xdde3ea), 0.0);
    y += 17.0;

    let lock_text = t!("join.left.lock");
    let small = TextStyle::new(13.0, paper::ink2()).line(18.0).wrap().top();
    let lock_h = ui.text_height(lock_text, &small, w - 56.0).1 + 24.0;
    let pinned = c.bottom() - 32.0 - lock_h;

    let steps = [
        if account.is_some() { t!("join.step.vouch", player = name) } else { t!("join.step.vouch_you").to_string() },
        t!("join.step.check").to_string(),
        t!("join.step.session").to_string(),
    ];
    let st = TextStyle::new(14.0, paper::ink2()).line(20.0).wrap().top();
    let heights = steps.each_ref().map(|t| ui.text_height(t, &st, w - 36.0).1);
    // the heading wraps to a second line when a language needs it
    let how = t!("join.how.heading");
    let how_st = TextStyle::new(12.0, paper::muted()).weight(600).spacing(0.6).line(16.0).wrap().top();
    // measured on one line: a wrapping style measures its longest word
    let how_one = TextStyle::new(12.0, paper::muted()).weight(600).spacing(0.6);
    let how_extra = if ui.measure(how, &how_one) > w { ui.text_height(how, &how_st, w).1 - 15.0 } else { 0.0 };
    let steps_h = 31.0 + how_extra + heights.iter().map(|h| h.max(24.0) + 12.0).sum::<f32>();

    // the lock note sits at the foot of the column; a short column scrolls and the note follows the steps
    let fits = y + steps_h + 8.0 <= pinned;
    let area = if fits { Rect::new(c.x, y, c.w, c.bottom() - y) } else { Rect::new(c.x, y, c.w, c.bottom() - 16.0 - y) };
    let content = if fits { area.h } else { steps_h + lock_h + 8.0 };
    let lock_icon = &l.icons.lock;
    widgets::scroll_view(ui, Id::new("join.how"), area, content, |ui, off| {
        let top = y - off;
        if how_extra > 0.0 {
            ui.text(Rect::new(x, top, w, 15.0 + how_extra), how, &how_st);
        } else {
            paper::heading(ui, Rect::new(x, top, w, 15.0), how);
        }
        let mut y = top + 31.0 + how_extra;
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
