//! Play: logo, the big Play button and three cards.
use crate::launcher::{Launcher, Phase, Screen};
use crate::shell::{self, Wall};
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
    let lw = 400.0;
    let lh = (lw * logo.h / logo.w).round();
    let logo_r = Rect::new((cx - lw * 0.5).round(), 150.0, lw, lh);
    let xf = ui.pop(logo_r.center(), 0.1, 0.65);
    ui.with_xf(xf, |ui| ui.image_fit(logo, logo_r));

    let label = match l.play.as_ref().map(|p| &p.phase) {
        Some(Phase::Preparing) => "Starting…",
        Some(Phase::Running) => "Playing",
        _ => "Play",
    };
    let btn = Rect::new((cx - 118.0).round(), logo_r.bottom() + 26.0, 236.0, 60.0);
    let xf = ui.pop(btn.center(), 0.25, 0.65);
    ui.with_xf(xf, |ui| {
        if widgets::primary_button(ui, Id::new("play"), btn, Some(&l.icons.play), label).clicked {
            match l.play.as_ref().map(|p| &p.phase) {
                Some(Phase::Preparing) => go = Some(Screen::Launching),
                Some(Phase::Running) => go = Some(Screen::Logs),
                _ => l.start_play(),
            }
        }
    });
    let cap = Rect::new(252.0, btn.bottom() + 26.0, sz.x - 252.0, 17.0);
    let profile = l.selected_profile().name.clone();
    let running = l.play.as_ref().is_some_and(|p| p.running());
    let xf = ui.rise(28.0, 0.35, 0.7, Ease::OUT);
    ui.with_xf(xf, |ui| {
        // text-shadow: 0 1px 6px rgba(0,0,0,.25), approximated with a soft dark copy
        let s = if running { format!("{profile} profile · Minecraft is running") } else { format!("{profile} profile · Update installs when you press Play") };
        ui.text(cap.translate(0.0, 1.0), &s, &TextStyle::new(13.0, Color::black(0.12)).align(Align::Center));
        ui.text(cap, &s, &TextStyle::new(13.0, Color::white(0.86)).align(Align::Center));
    });
    notice(l, ui, Rect::new(252.0, cap.bottom() + 14.0, sz.x - 252.0, 0.0));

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
