//! The update pieces that sit on top of every screen: the top-bar pill ("Checking for updates", "Downloading 36%",
//! "Update ready"), the "Launcher 6.0 beta 2 is ready" popover under it (board R3), the install window (board R7)
//! and the first-start "Jello 6 is here" card (`autoupdate-FirstStart`). Only the launcher needs a restart, so
//! only it gets the pill; the Jello client goes in when Play is pressed.
use crate::launcher::{Launcher, Screen};
use crate::screens::updates::{btn, btn_w, note_rows, progress_bar};
use crate::updater::{self, Phase};
use jello_core::t;
use jello_ui::style::{self, BoxStyle};
use jello_ui::{Align, Color, Ease, Id, Rect, TextStyle, Ui};

const WHITE: Color = Color::WHITE;

/// A small turning dot on a faint ring.
pub fn spinner(ui: &mut Ui, c: jello_ui::Vec2, r: f32, color: Color) {
    let ring = Rect::new(c.x - r, c.y - r, r * 2.0, r * 2.0);
    ui.rect(ring, &BoxStyle::solid(Color::rgba(0, 0, 0, 0.0)).radius(r).border(2.0, color.with_alpha(0.3)));
    let t = ui.time() * 5.0;
    for k in 0..3 {
        let a = t - k as f32 * 0.35;
        let (x, y) = (c.x + a.cos() * (r - 1.0), c.y + a.sin() * (r - 1.0));
        let d = 3.4 - k as f32 * 0.8;
        ui.rect(Rect::new(x - d * 0.5, y - d * 0.5, d, d), &BoxStyle::solid(color.with_alpha(1.0 - k as f32 * 0.3)).radius(d * 0.5));
    }
    ui.request_frame_in(0.0);
}

/// The pill left of the toolbar, while a check or download runs and once an update is ready. `right` is the
/// toolbar's left edge. True when it was clicked.
pub fn pill(l: &Launcher, ui: &mut Ui, right: f32, top: f32) -> bool {
    enum Kind {
        Checking,
        Downloading(f32),
        Ready,
    }
    let kind = match &l.updates.phase {
        Phase::Checking { .. } => Kind::Checking,
        Phase::Downloading { launcher, client, .. } => {
            let (d, t) = (launcher.0 + client.0, launcher.1 + client.1);
            Kind::Downloading(if t > 0 { d as f32 / t as f32 } else { 0.0 })
        }
        Phase::Ready { .. } | Phase::Installing { .. } => Kind::Ready,
        _ => return false,
    };
    let ts = TextStyle::new(14.0, WHITE).weight(500);
    let label = match kind {
        Kind::Checking => t!("update_overlay.pill.checking").to_string(),
        Kind::Downloading(f) => t!("update_overlay.pill.downloading", percent = (f * 100.0).floor() as i64),
        Kind::Ready => t!("update_overlay.pill.ready").to_string(),
    };
    let tw = ui.measure(&label, &ts).ceil();
    let extra = if matches!(kind, Kind::Downloading(_)) { 12.0 + 50.0 } else { 0.0 };
    let w = 18.0 + 16.0 + 10.0 + tw + extra + 18.0;
    let r = Rect::new((right - 25.0 - w).round(), top, w, 40.0);
    let id = Id::new("update.pill");
    let resp = ui.interact(id, r);
    let h = ui.hover_t(id, resp.hovered);
    let xf = ui.pop(r.center(), 0.0, 0.5);
    ui.with_xf(xf, |ui| {
        if matches!(kind, Kind::Ready) {
            ui.rect(r, &BoxStyle::gradient(180.0, Color::rgba(92, 170, 255, 0.97), Color::rgba(47, 128, 230, 0.97)).radius(20.0).border(1.0, Color::white(0.45)).shadow(6.0, 18.0, Color::rgba(20, 90, 180, 0.35)));
        } else {
            ui.rect(r, &style::glass(20.0));
        }
        if h > 0.001 {
            ui.rect(r, &BoxStyle::solid(Color::white(0.10 * h)).radius(20.0));
        }
        let ic = Rect::new(r.x + 18.0, r.y, 16.0, r.h);
        match kind {
            Kind::Checking => spinner(ui, ic.center(), 8.0, WHITE),
            _ => ui.icon(&l.icons.download, ic, 16.0, WHITE),
        }
        ui.text(Rect::new(ic.right() + 10.0, r.y, tw + 2.0, r.h), &label, &ts);
        if let Kind::Downloading(f) = kind {
            let b = Rect::new(r.right() - 18.0 - 50.0, r.y + 17.5, 50.0, 5.0);
            ui.rect(b, &BoxStyle::solid(Color::white(0.28)).radius(2.5));
            ui.rect(Rect::new(b.x, b.y, (b.w * f).max(5.0), b.h), &BoxStyle::solid(Color::hex(0x8cc2ff)).radius(2.5));
        }
    });
    resp.clicked
}

/// Where the pill was clicked from: the Ready popover or the Updates screen.
pub fn pill_clicked(l: &mut Launcher) -> Option<Screen> {
    match l.updates.phase {
        Phase::Ready { .. } => {
            l.updates.pop_open = !l.updates.pop_open;
            None
        }
        _ => Some(Screen::Updates),
    }
}

/// Dim everything under a modal.
pub(crate) fn dim(ui: &mut Ui, a: f32) {
    let sz = ui.size();
    ui.rect(Rect::new(0.0, 0.0, sz.x, sz.y), &BoxStyle::solid(Color::rgba(2, 14, 24, a)));
}

pub(crate) fn modal_card(ui: &mut Ui, r: Rect) {
    let mut s = style::glass(28.0).border(1.0, Color::white(0.36)).shadow(24.0, 80.0, Color::rgba(0, 8, 20, 0.5));
    s.fill = [Color::rgba(60, 100, 130, 0.55), Color::rgba(40, 80, 110, 0.5), Color::rgba(30, 60, 90, 0.5)];
    ui.rect(r, &s);
}

/// Everything above the screen. Returns a screen to go to.
pub fn draw(l: &mut Launcher, ui: &mut Ui, toolbar: Rect) -> Option<Screen> {
    if matches!(l.updates.phase, Phase::Installing { .. }) {
        installing(l, ui);
        return None;
    }
    if l.whats_new_open && !matches!(l.screen, Screen::SignIn) {
        return whats_new(l, ui);
    }
    if l.updates.pop_open {
        popover(l, ui, toolbar);
    }
    None
}

/// "Launcher 6.0 beta 2 is ready": under the pill, centred on it.
fn popover(l: &mut Launcher, ui: &mut Ui, toolbar: Rect) {
    let Phase::Ready { release, .. } = l.updates.phase.clone() else {
        l.updates.pop_open = false;
        return;
    };
    ui.layer();
    let w = 380.0;
    let sz = ui.size();
    // the pill sits 25 px left of the toolbar; centre the popover under it
    let pill_w = 18.0 + 16.0 + 10.0 + ui.measure(t!("update_overlay.pill.ready"), &TextStyle::new(14.0, WHITE).weight(500)).ceil() + 18.0;
    let cx = toolbar.x - 25.0 - pill_w * 0.5;
    let x = (cx - w * 0.5).clamp(262.0, sz.x - 20.0 - w).round();
    let body = t!("update_overlay.ready.body");
    let bst = TextStyle::new(14.0, Color::white(0.9)).wrap().top().line(20.0);
    let bh = ui.text_height(body, &bst, w - 42.0).1;
    let h = 21.0 + 44.0 + 14.0 + bh + 18.0 + 38.0 + 21.0;
    let r = Rect::new(x, toolbar.bottom() + 12.0, w, h);
    let t = ui.tween(Id::new("update.pop"), 1.0, 0.25, Ease::OUT);
    let xf = jello_ui::Xf::offset(0.0, -8.0 * (1.0 - t));
    let mut close = false;
    let mut restart = false;
    ui.with_xf(xf, |ui| {
        let mut s = style::glass(24.0).border(1.0, Color::white(0.4)).shadow(16.0, 50.0, Color::rgba(0, 10, 25, 0.4));
        s.fill = [Color::white(0.26), Color::white(0.16), Color::white(0.12)];
        ui.rect(r, &s);
        ui.interact(Id::new("update.pop.bg"), r);
        let tile = Rect::new(r.x + 21.0, r.y + 21.0, 36.0, 36.0);
        ui.rect(tile, &BoxStyle::gradient(135.0, Color::hex(0x6aa8ff), Color::hex(0x3f7be6)).radius(10.0).border(1.0, Color::white(0.35)));
        ui.icon(&l.icons.app, tile, 18.0, WHITE);
        ui.text(Rect::new(tile.right() + 14.0, tile.y - 1.0, w - 100.0, 21.0), &t!("update_overlay.ready.title", version = updater::short(&release.version)), &TextStyle::new(16.0, WHITE).weight(600).ellipsis());
        ui.text(Rect::new(tile.right() + 14.0, tile.y + 20.0, w - 100.0, 18.0), t!("update_overlay.ready.sub"), &TextStyle::new(13.0, Color::white(0.82)).ellipsis());
        let by = tile.bottom() + 22.0;
        ui.text(Rect::new(r.x + 21.0, by, w - 42.0, bh), body, &bst);
        let y = by + bh + 18.0;
        let (restart_label, later_label) = (t!("update_overlay.ready.restart"), t!("update_overlay.ready.later"));
        let rw = btn_w(ui, restart_label, true);
        let lw = btn_w(ui, later_label, false);
        if btn(ui, Id::new("update.pop.restart"), Rect::new(r.right() - 21.0 - rw, y, rw, 38.0), Some(&l.icons.refresh), restart_label, true) {
            restart = true;
        }
        if btn(ui, Id::new("update.pop.later"), Rect::new(r.right() - 21.0 - rw - 10.0 - lw, y, lw, 38.0), None, later_label, false) {
            close = true;
        }
    });
    // a click anywhere else closes it (the pill toggles it itself)
    if ui.input.pressed && !r.contains(ui.input.mouse) && !Rect::new(r.x - 140.0, toolbar.y, w + 280.0, toolbar.h).contains(ui.input.mouse) {
        close = true;
    }
    if restart {
        l.updates.begin_install();
    } else if close {
        l.updates.pop_open = false;
    }
}

/// The install window. The launcher only gets as far as "Replacing the files"; the helper does the rest.
fn installing(l: &mut Launcher, ui: &mut Ui) {
    let Phase::Installing { release, step } = l.updates.phase.clone() else { return };
    ui.layer();
    dim(ui, 0.42);
    let sz = ui.size();
    let (w, h) = (420.0, 392.0);
    let r = Rect::new(((sz.x - w) * 0.5).round(), ((sz.y - h) * 0.5).round(), w, h);
    let xf = ui.pop(r.center(), 0.0, 0.5);
    ui.with_xf(xf, |ui| {
        modal_card(ui, r);
        ui.interact(Id::new("update.install.bg"), Rect::new(0.0, 0.0, sz.x, sz.y));
        // the logo image loses its thin strokes this small, so the word is set as light text
        ui.text(Rect::new(r.x, r.y + 28.0, w, 46.0), "Jello", &TextStyle::new(36.0, WHITE).weight(300).align(Align::Center));
        let v = updater::short(&release.version);
        ui.text(Rect::new(r.x, r.y + 84.0, w, 28.0), &t!("update_overlay.install.title", version = v), &TextStyle::new(21.0, WHITE).weight(600).align(Align::Center));
        ui.text(Rect::new(r.x, r.y + 114.0, w, 20.0), t!("update_overlay.install.sub"), &TextStyle::new(13.5, Color::white(0.85)).align(Align::Center));
        let starting = t!("update_overlay.install.step.starting", version = v);
        let steps = [t!("update_overlay.install.step.checked"), t!("update_overlay.install.step.closing"), t!("update_overlay.install.step.replacing"), &starting];
        // step 0 is "checking the file", so the first row turns into a tick once it is past
        let done = step;
        for (i, s) in steps.iter().enumerate() {
            let y = r.y + 160.0 + i as f32 * 39.0;
            let c = jello_ui::vec2(r.x + 40.0, y + 12.0);
            let row = Rect::new(c.x - 12.0, c.y - 12.0, 24.0, 24.0);
            let state = if i < done { 2 } else if i == done { 1 } else { 0 };
            match state {
                2 => {
                    ui.rect(row, &BoxStyle::solid(Color::rgba(110, 200, 170, 0.35)).radius(12.0).border(1.5, Color::rgba(150, 230, 200, 0.8)));
                    ui.icon(&l.icons.check_circle, row, 16.0, WHITE);
                }
                1 => spinner(ui, c, 11.0, WHITE),
                _ => ui.rect(row, &BoxStyle::solid(Color::rgba(0, 0, 0, 0.0)).radius(12.0).border(1.5, Color::white(0.25))),
            }
            let a = if state == 0 { 0.45 } else { 0.95 };
            ui.text(Rect::new(c.x + 24.0, y, w - 90.0, 24.0), s, &TextStyle::new(15.0, Color::white(a)).ellipsis());
        }
        let bar = Rect::new(r.x + 29.0, r.y + 322.0, w - 58.0, 6.0);
        let target = (done as f32 + 0.5) / 4.0;
        let f = ui.tween(Id::new("update.install.bar"), target, 0.6, Ease::OUT);
        progress_bar(ui, bar, Some(f));
        let old = updater::short(&l.updates.current);
        let foot = t!("update_overlay.install.foot", version = old);
        ui.text(Rect::new(r.x + 20.0, r.y + 340.0, w - 40.0, 38.0), &foot, &TextStyle::new(12.5, Color::white(0.78)).align(Align::Center).wrap().top().line(18.0));
    });
}

/// The first start of Jello 6 (and Settings, Updates, "Show what's new again").
fn whats_new(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    ui.layer();
    dim(ui, 0.34);
    let sz = ui.size();
    let notes = updater::jello6_notes();
    let w = 480.0;
    let body_h = note_rows(l, ui, 0.0, 0.0, w - 60.0, &notes, true);
    let hero = 155.0;
    let (see_label, later_label) = (t!("update_overlay.whats_new.see"), t!("common.not_now"));
    let sw = btn_w(ui, see_label, true);
    let nw = btn_w(ui, later_label, false);
    // the note sits left of the buttons, or above them when the buttons' words leave it no room
    let note = t!("update_overlay.whats_new.in_game");
    let note_st = TextStyle::new(13.0, Color::white(0.8));
    let note_above = ui.measure(note, &note_st) > w - 30.0 - sw - 10.0 - nw - 12.0 - 30.0;
    let h = (hero + 38.0 + 32.0 + 30.0 + body_h + 22.0 + 38.0 + 26.0 + if note_above { 28.0 } else { 0.0 }).min(sz.y - 40.0);
    let r = Rect::new(((sz.x - w) * 0.5).round(), ((sz.y - h) * 0.5).round().max(20.0), w, h);
    let mut act = 0;
    let xf = ui.pop(r.center(), 0.0, 0.55);
    ui.with_xf(xf, |ui| {
        modal_card(ui, r);
        ui.interact(Id::new("whatsnew.bg"), Rect::new(0.0, 0.0, sz.x, sz.y));
        // the launcher's own sky, cut to the card's top
        let a = l.assets.as_ref().unwrap();
        let top = Rect::new(r.x, r.y, w, hero);
        ui.with_clip(top, |ui| {
            for img in a.layers {
                ui.image(img, Rect::new(r.x, r.y, w, hero + 40.0), [0.3, 0.06, 0.7, 0.62], Color::rgba(178, 192, 205, 1.0), 28.0);
            }
            ui.rect(Rect::new(r.x, r.y + hero - 50.0, w, 50.0), &BoxStyle::gradient(180.0, Color::rgba(20, 50, 70, 0.0), Color::rgba(20, 50, 70, 0.35)));
        });
        let lts = TextStyle::new(40.0, WHITE).weight(300);
        let lw = ui.measure("Jello", &lts).ceil();
        let lr = Rect::new(r.x + 30.0, r.y + hero - 26.0 - 50.0, lw + 2.0, 50.0);
        ui.text(lr, "Jello", &lts);
        let b = Rect::new(lr.right() + 10.0, lr.center().y - 12.0, 34.0, 30.0);
        ui.rect(b, &BoxStyle::gradient(180.0, Color::hex(0x2f8cff), Color::hex(0x1f6fe0)).radius(15.0));
        ui.text(b, "6", &TextStyle::new(17.0, WHITE).weight(700).align(Align::Center));

        let x = r.x + 30.0;
        let mut y = r.y + hero + 28.0;
        ui.text(Rect::new(x, y, w - 60.0, 32.0), t!("update_overlay.whats_new.title"), &TextStyle::new(24.0, WHITE).weight(700).ellipsis());
        y += 36.0;
        ui.text(Rect::new(x, y, w - 60.0, 20.0), t!("update_overlay.whats_new.sub"), &TextStyle::new(14.5, Color::white(0.86)).ellipsis());
        y += 34.0;
        note_rows(l, ui, x, y, w - 60.0, &notes, false);
        let by = r.bottom() - 26.0 - 38.0;
        if note_above {
            ui.text(Rect::new(x, by - 30.0, w - 60.0, 20.0), note, &note_st.ellipsis());
        } else {
            let note_w = (r.right() - 30.0 - sw - 10.0 - nw - 12.0 - x).max(40.0);
            ui.text(Rect::new(x, by, note_w, 38.0), note, &note_st.ellipsis());
        }
        if btn(ui, Id::new("whatsnew.see"), Rect::new(r.right() - 30.0 - sw, by, sw, 38.0), Some(&l.icons.sparkle), see_label, true) {
            act = 2;
        }
        if btn(ui, Id::new("whatsnew.later"), Rect::new(r.right() - 30.0 - sw - 10.0 - nw, by, nw, 38.0), None, later_label, false) {
            act = 1;
        }
    });
    match act {
        1 => {
            l.close_whats_new();
            None
        }
        2 => {
            l.close_whats_new();
            l.see_whats_new();
            Some(l.screen)
        }
        _ => None,
    }
}
