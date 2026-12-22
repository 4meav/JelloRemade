//! The toolbar's version menu: the Minecraft versions Jello can play (`jello_core::versions::all`: the built-in ones
//! and those a client release was found for since),
//! with a check on the selected profile's. Picking one moves that profile there (`Launcher::pick_version`): a profile
//! with worlds asks first in the move sheet, so no world is opened in a newer Minecraft by surprise.
use crate::launcher::Launcher;
use jello_core::t;
use jello_ui::style::{self, BoxStyle};
use jello_ui::{Color, Ease, Id, Rect, TextStyle, Ui, Xf, vec2};

const WHITE: Color = Color::WHITE;

/// Draws the menu under the toolbar pill `tb`.
pub fn overlay(l: &mut Launcher, ui: &mut Ui, tb: Rect) {
    ui.layer();
    let sz = ui.size();
    // a click anywhere else closes it (the top strip stays free for the window buttons)
    if ui.interact(Id::new("ver.away"), Rect::new(0.0, 32.0, sz.x, sz.y - 32.0)).clicked {
        l.versions_open = false;
    }
    let profile = l.profiles.selected().clone();
    let versions = jello_core::versions::all();
    let w = 260.0;
    let h = 10.0 + 29.0 + versions.len() as f32 * 46.0 + 13.0 + 30.0 + 6.0;
    let r = Rect::new(tb.x, tb.bottom() + 8.0, w, h);
    // the panel itself takes presses, so a click on its empty parts is not "away"
    ui.interact(Id::new("ver.panel"), r);
    let t = ui.tween(Id::new("versionspop"), 1.0, 0.45, Ease::SPRING);
    let xf = Xf { origin: vec2(r.x, r.y), scale: 0.96 + 0.04 * t, offset: vec2(0.0, -8.0 * (1.0 - t)), alpha: t.clamp(0.0, 1.0) };
    let mut pick = None;
    ui.with_xf(xf, |ui| {
        ui.rect(r, &style::glass(22.0).shadow(20.0, 60.0, Color::rgba(0, 10, 25, 0.45)));
        let x = r.x + 10.0;
        let iw = w - 20.0;
        let mut y = r.y + 10.0;
        ui.text(Rect::new(x + 10.0, y + 6.0, iw, 15.0), t!("version.menu.title"), &TextStyle::new(12.0, Color::white(0.7)).weight(600).spacing(0.5));
        y += 29.0;
        for (i, v) in versions.iter().enumerate() {
            let row = Rect::new(x, y, iw, 44.0);
            let on = profile.version == *v;
            let id = Id::new("ver.row").with(i);
            let resp = ui.interact(id, row);
            let hv = ui.hover_t(id, resp.hovered && !on);
            let bg = if on { 0.16 } else { 0.08 * hv };
            if bg > 0.0 {
                ui.rect(row, &BoxStyle::solid(Color::white(bg)).radius(14.0));
            }
            ui.text(Rect::new(row.x + 14.0, row.y + 5.0, iw - 60.0, 19.0), &format!("Jello {v}"), &TextStyle::new(15.0, WHITE).weight(500));
            let sub = if i == 0 { t!("version.menu.latest") } else { t!("version.menu.older") };
            ui.text(Rect::new(row.x + 14.0, row.y + 24.0, iw - 60.0, 15.0), sub, &TextStyle::new(12.0, Color::white(0.72)));
            if on {
                ui.icon(&l.icons.check, Rect::new(row.right() - 36.0, row.y, 26.0, row.h), 15.0, WHITE);
            }
            if resp.clicked && !on {
                pick = Some(v.to_string());
            }
            y += 46.0;
        }
        ui.rect(Rect::new(x + 4.0, y + 4.0, iw - 8.0, 1.0), &BoxStyle::solid(Color::white(0.2)));
        y += 13.0;
        ui.text(Rect::new(x + 10.0, y, iw - 20.0, 30.0), t!("version.menu.footer"), &TextStyle::new(12.0, Color::white(0.6)));
    });
    if let Some(v) = pick {
        l.versions_open = false;
        l.pick_version(&profile.id, &v);
    }
}
