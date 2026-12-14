//! Play: logo, the big Play button and three cards.
use crate::launcher::{Launcher, Screen};
use crate::shell::{self, SidebarOpts, ToolbarClick, Wall};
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

    let mut go = None;
    let nav = shell::sidebar(ui, &l.icons, &SidebarOpts { active: Some(0), animate: true, new_profile: false, dev_nav: l.dev_nav });
    if let Some(i) = nav {
        go = l.nav_target(i);
    }
    let (tb, click) = shell::toolbar(ui, &l.icons, true);
    if let ToolbarClick::Settings = click {
        go = Some(Screen::Settings);
    }

    // centre column
    let cx = 252.0 + (sz.x - 252.0) * 0.5;
    let logo = l.assets.as_ref().unwrap().logo;
    let lw = 400.0;
    let lh = (lw * logo.h / logo.w).round();
    let logo_r = Rect::new((cx - lw * 0.5).round(), 150.0, lw, lh);
    let xf = ui.pop(logo_r.center(), 0.1, 0.65);
    ui.with_xf(xf, |ui| ui.image_fit(logo, logo_r));

    let btn = Rect::new((cx - 118.0).round(), logo_r.bottom() + 26.0, 236.0, 60.0);
    let xf = ui.pop(btn.center(), 0.25, 0.65);
    ui.with_xf(xf, |ui| {
        if widgets::primary_button(ui, Id::new("play"), btn, Some(&l.icons.play), "Play").clicked {
            l.last_play = Some(ui.time());
        }
    });
    let cap = Rect::new(252.0, btn.bottom() + 26.0, sz.x - 252.0, 17.0);
    let xf = ui.rise(28.0, 0.35, 0.7, Ease::OUT);
    ui.with_xf(xf, |ui| {
        // text-shadow: 0 1px 6px rgba(0,0,0,.25), approximated with a soft dark copy
        let s = "Default profile · Update installs when you press Play";
        ui.text(cap.translate(0.0, 1.0), s, &TextStyle::new(13.0, Color::black(0.12)).align(Align::Center));
        ui.text(cap, s, &TextStyle::new(13.0, Color::white(0.86)).align(Align::Center));
    });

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
