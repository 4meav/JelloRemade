//! "How updates stay safe" (`autoupdate-Trust`), from Settings, Updates, Read. Every sentence here is what
//! `updater.rs` and `selfupdate.rs` do.
use crate::launcher::{Launcher, Screen};
use crate::screens::updates::card;
use crate::shell::{self, Wall};
use jello_ui::style::BoxStyle;
use jello_ui::{Color, Icon, Rect, TextStyle, Ui};

const WHITE: Color = Color::WHITE;

fn block(ui: &mut Ui, r: Rect, icon: &Icon, title: &str, body: &str, foot: Option<&str>, wide: bool) {
    card(ui, r);
    let (tile, tx) = if wide { (Rect::new(r.x + 24.0, r.y + 30.0, 40.0, 40.0), r.x + 82.0) } else { (Rect::new(r.x + 28.0, r.y + 28.0, 48.0, 48.0), r.x + 90.0) };
    ui.rect(tile, &BoxStyle::solid(Color::white(0.14)).radius(12.0).border(1.0, Color::white(0.4)));
    ui.icon(icon, tile, 20.0, WHITE);
    let st = TextStyle::new(15.0, Color::white(0.88)).wrap().top().line(22.0);
    if wide {
        ui.text(Rect::new(tx, r.y + 26.0, r.w - 110.0, 24.0), title, &TextStyle::new(18.0, WHITE).weight(600));
        ui.text(Rect::new(tx, r.y + 54.0, r.w - 110.0, r.h - 60.0), body, &st);
        return;
    }
    ui.text(Rect::new(tx, tile.y, r.w - 110.0, tile.h), title, &TextStyle::new(20.0, WHITE).weight(600));
    ui.text(Rect::new(r.x + 28.0, r.y + 96.0, r.w - 56.0, r.h - 140.0), body, &st);
    if let Some(f) = foot {
        ui.text(Rect::new(r.x + 28.0, r.bottom() - 40.0, r.w - 56.0, 18.0), f, &TextStyle::new(12.5, Color::white(0.78)));
    }
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Shade(0.2));
    let mut go = l.sidebar(ui, Some(0), false, true);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);
    shell::page_title(ui, "How updates stay safe", "In plain words. This page is under Settings, Updates.");
    let sz = ui.size();
    let (x0, top) = (268.0, 140.0);
    let gw = (sz.x - x0 - 64.0).min(948.0);
    let cw = ((gw - 28.0) / 2.0).floor();
    let ch = ((sz.y - top - 20.0 - 120.0 - 2.0 * 15.0) / 2.0).clamp(150.0, 205.0);
    let ic = &l.icons;
    let xf = ui.rise(12.0, 0.0, 0.5, jello_ui::Ease::SPRING);
    ui.with_xf(xf, |ui| {
        let a = Rect::new(x0, top, cw, ch);
        let b = Rect::new(x0 + cw + 28.0, top, cw, ch);
        let c = Rect::new(x0, top + ch + 15.0, cw, ch);
        let d = Rect::new(x0 + cw + 28.0, top + ch + 15.0, cw, ch);
        block(ui, a, &ic.lock, "Only from the Jello releases page", "Updates come from the project's releases on GitHub, over HTTPS. Jello refuses any other address, even if a link points somewhere else.", Some("github.com / releases · HTTPS only"), false);
        block(ui, b, &ic.shield, "Checked before it is installed", "Jello compares the file's checksum to the published one. If it does not match, the file is deleted and nothing is installed.", Some("SHA-256 checksum, signature when available"), false);
        block(ui, c, &ic.folder, "Your things are never touched", "Saves, settings, accounts, screenshots and mods you added stay exactly where they are. An update only replaces Jello's own files.", Some("worlds · options · accounts · profiles"), false);
        block(ui, d, &ic.eye, "Nothing personal is sent", "A check asks GitHub for the list of releases. It sends no name, account, hardware or play data, only a plain 'jello-launcher' label.", Some("No tracking · no account needed"), false);
        let e = Rect::new(x0, top + 2.0 * (ch + 15.0), gw, 105.0);
        block(ui, e, &ic.undo, "If anything looks wrong, Jello goes back", "A bad download changes nothing. A new launcher that does not start is replaced by the old one automatically. You can turn automatic updates off any time.", None, true);
    });
    shell::window_chrome(ui, tb);
    go
}
