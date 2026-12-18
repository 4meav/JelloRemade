//! Launching: progress pill, the four steps with MB counts, Cancel and Show log.
use crate::launcher::{Launcher, Phase, Play, STEPS, Screen};
use crate::shell::{self, Wall};
use jello_core::i18n::fmt;
use jello_core::{WhilePlaying, t};
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets::{self, ButtonKind};
use jello_ui::{Color, Ease, Id, Rect, TextStyle, Ui};

const WHITE: Color = Color::WHITE;

#[derive(Clone, Copy, PartialEq, Eq)]
enum State {
    Done,
    Now,
    Next,
}

struct RowInfo {
    label: &'static str,
    note: String,
    state: State,
}

fn mb(bytes: u64) -> u64 {
    bytes.div_ceil(1 << 20)
}

fn rows(p: &Play) -> [RowInfo; 4] {
    let all_done = !p.preparing();
    let state = |i: usize| if all_done || i < p.cur { State::Done } else if i == p.cur { State::Now } else { State::Next };
    let bytes = |i: usize, s: State| -> String {
        let (d, t) = p.steps[i];
        match s {
            State::Now if t > 0 => t!("launching.mb_of", done = fmt::int(mb(d) as i64), total = fmt::int(mb(t) as i64)),
            State::Now => String::new(),
            State::Done if t > 0 => t!("unit.mb", n = fmt::int(mb(t) as i64)),
            _ => String::new(),
        }
    };
    let (s0, s1, s2, s3) = (state(0), state(1), state(2), state(3));
    let files = match s0 {
        State::Now if p.steps[0].1 > 0 => t!("launching.files_of", done = fmt::int(p.steps[0].0 as i64), count = p.steps[0].1),
        _ => String::new(),
    };
    [
        RowInfo { label: if s0 == State::Done { t!("launching.files.done") } else { t!("launching.files.now") }, note: files, state: s0 },
        RowInfo {
            label: if s1 == State::Done { t!("launching.java.done") } else { t!("launching.java.now") },
            note: if s1 == State::Done && p.steps[1].1 == 0 { t!("launching.java.included").into() } else { bytes(1, s1) },
            state: s1,
        },
        RowInfo {
            label: if s2 == State::Done { t!("launching.game.done") } else { t!("launching.game.now") },
            note: if s2 == State::Done && p.steps[2].1 == 0 { t!("launching.game.up_to_date").into() } else { bytes(2, s2) },
            state: s2,
        },
        RowInfo { label: if s3 == State::Done { t!("launching.start.done") } else { t!("launching.start.now") }, note: String::new(), state: s3 },
    ]
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    let sz = ui.size();
    let mx = if ui.input.mouse_inside { (ui.input.mouse.x / sz.x).clamp(0.0, 1.0) } else { 0.5 };
    let d = ui.tween(Id::new("parallax"), mx - 0.5, 0.35, Ease::OUT);
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Parallax(d));

    let mut go = l.sidebar(ui, Some(0), false, false);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);

    let Some(play) = l.play.as_ref() else {
        // nothing is installing (finished or cancelled): back to Home
        shell::window_chrome(ui, tb);
        return Some(Screen::Home);
    };
    let info = rows(play);
    let preparing = play.preparing();
    let (cur, step_prog) = (play.cur, play.steps[play.cur.min(3)]);
    let frac = if !preparing || cur == 3 {
        1.0
    } else if step_prog.1 == 0 {
        0.0
    } else {
        (step_prog.0 as f64 / step_prog.1 as f64).min(1.0) as f32
    };
    let pill_text = match (preparing, cur) {
        (false, _) | (_, 3) => t!("launching.pill.start").to_string(),
        (_, i) => {
            let step = [t!("launching.pill.files"), t!("launching.pill.java"), t!("launching.pill.game")][i];
            if step_prog.1 == 0 { t!("launching.pill.busy", step = step) } else { t!("launching.pill.percent", step = step, percent = (frac * 100.0).floor() as u32) }
        }
    };
    let _ = STEPS;
    if preparing {
        ui.request_frame_in(1.0 / 30.0);
    }

    let cx = 252.0 + (sz.x - 252.0) * 0.5;
    let logo = l.assets.as_ref().unwrap().logo;
    let lw = 300.0;
    let lh = (lw * logo.h / logo.w).round();
    let logo_r = Rect::new((cx - lw * 0.5).round(), 130.0, lw, lh);
    let xf = ui.pop(logo_r.center(), 0.1, 0.65);
    ui.with_xf(xf, |ui| ui.image_fit(logo, logo_r));

    // progress pill
    let pill = Rect::new((cx - 180.0).round(), logo_r.bottom() + 22.0, 360.0, 60.0);
    let fill_w = (pill.w * frac).max(if frac > 0.0 { 20.0 } else { 0.0 });
    let t = ui.time();
    let xf = ui.pop(pill.center(), 0.2, 0.65);
    ui.with_xf(xf, |ui| {
        ui.rect(pill, &BoxStyle::solid(Color::white(0.16)).radius(30.0).border(1.0, Color::white(0.45)).highlight(0.55, 0.0).backdrop(1.0));
        if fill_w > 0.0 {
            let fill = Rect::new(pill.x, pill.y, fill_w, pill.h);
            ui.with_clip(pill, |ui| {
                ui.rect(fill, &BoxStyle::gradient(90.0, Color::rgba(51, 138, 236, 0.95), Color::rgba(92, 170, 255, 0.95)).radius(30.0));
                // shimmer: a soft white band sweeping left to right every 1.6 s
                // (only over the straight part of the bar, so it never shows square corners)
                if preparing && fill.w > 70.0 {
                    let k = (t / 1.6).fract();
                    let sx = fill.x - 200.0 + (fill.w + 400.0) * k;
                    ui.with_clip(Rect::new(fill.x + 30.0, fill.y, fill.w - 60.0, fill.h), |ui| {
                        ui.rect(Rect::new(sx, fill.y, 200.0, fill.h), &BoxStyle::gradient3(90.0, Color::white(0.0), 0.5, Color::white(0.35), Color::white(0.0)));
                    });
                }
            });
        }
        ui.text(pill, &pill_text, &TextStyle::new(17.0, WHITE).weight(600).align(jello_ui::Align::Center));
    });

    // steps card
    let card = Rect::new((cx - 210.0).round(), pill.bottom() + 22.0, 420.0, 210.0);
    let xf = ui.rise(28.0, 0.3, 0.7, Ease::OUT);
    let mut hide = l.settings.general.while_playing == WhilePlaying::Hide;
    let mut toggled = false;
    ui.with_xf(xf, |ui| {
        ui.rect(card, &style::glass(22.0));
        let (x, w) = (card.x + 22.0, card.w - 44.0);
        for (i, r) in info.iter().enumerate() {
            let y = card.y + 18.0 + i as f32 * 33.0;
            let badge = Rect::new(x, y, 22.0, 22.0);
            let (bg, fg) = match r.state {
                State::Done => (Color::rgba(0x3D, 0x99, 0xF6, 1.0), WHITE),
                State::Now => (Color::white(0.35), WHITE),
                State::Next => (Color::white(0.12), Color::white(0.6)),
            };
            ui.rect(badge, &BoxStyle::solid(bg).radius(11.0));
            match r.state {
                State::Done => ui.icon(&l.icons.check, badge, 12.0, WHITE),
                State::Now => ui.rect(Rect::new(badge.x + 8.0, badge.y + 8.0, 6.0, 6.0), &BoxStyle::solid(WHITE).radius(3.0)),
                State::Next => {}
            }
            ui.text(Rect::new(x + 34.0, y, w - 34.0 - 140.0, 22.0), r.label, &TextStyle::new(14.0, fg).ellipsis());
            ui.text(Rect::new(x + w - 160.0, y, 160.0, 22.0), &r.note, &TextStyle::new(13.0, Color::white(0.7)).align(jello_ui::Align::Right));
        }
        let dy = card.y + 154.0;
        ui.rect(Rect::new(x, dy, w, 1.0), &BoxStyle::solid(Color::white(0.18)));
        let ty = card.y + 170.0;
        ui.text(Rect::new(x, ty, w - 60.0, 22.0), t!("launching.hide"), &TextStyle::new(14.0, WHITE));
        toggled = widgets::toggle(ui, Id::new("hide"), Rect::new(x + w - 40.0, ty, 40.0, 22.0), &mut hide);
    });
    if toggled {
        l.settings.general.while_playing = if hide { WhilePlaying::Hide } else { WhilePlaying::StayOpen };
        l.save_settings();
    }

    // buttons
    let (cancel_label, log_label) = (t!("common.cancel"), t!("launching.show_log"));
    let (cw, lw2) = (widgets::button_width(ui, cancel_label, 18.0), widgets::button_width(ui, log_label, 18.0));
    let by = card.bottom() + 22.0;
    let bx = (cx - (cw + 10.0 + lw2) * 0.5).round();
    let xf = ui.rise(28.0, 0.4, 0.7, Ease::OUT);
    let (mut cancel, mut log) = (false, false);
    ui.with_xf(xf, |ui| {
        cancel = widgets::button(ui, Id::new("cancel"), Rect::new(bx, by, cw, 36.0), cancel_label, ButtonKind::Glass).clicked;
        log = widgets::button(ui, Id::new("showlog"), Rect::new(bx + cw + 10.0, by, lw2, 36.0), log_label, ButtonKind::Glass).clicked;
    });
    if cancel && matches!(l.play.as_ref().map(|p| &p.phase), Some(Phase::Preparing)) {
        l.cancel_play();
        go = Some(Screen::Home);
    }
    if log {
        go = Some(Screen::Logs);
    }
    shell::window_chrome(ui, tb);
    go
}
