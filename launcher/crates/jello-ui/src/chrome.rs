//! Window chrome: caption buttons (Windows), traffic lights (Mac), round buttons (Linux) and drag regions.
use crate::geom::{Color, Rect};
use crate::icons::{Icon, rounded_rect};
use crate::style::BoxStyle;
use crate::ui::{Id, Platform, Ui, WindowCmd};

/// Minimise / maximise / close, 46x32 each, at the window's top right. Close hovers `#c42b1c`.
/// Draws above everything (call it last, or inside a late layer).
pub fn caption_buttons(ui: &mut Ui) {
    thread_local! {
        static ICONS: [Icon; 4] = [
            Icon::stroke(10.0, 1.0, &["M0 5.5h10"]),
            Icon::stroke(10.0, 1.0, &[&rounded_rect(0.5, 0.5, 9.0, 9.0, 1.5)]),
            Icon::stroke(10.0, 1.0, &["M0.5 0.5l9 9M9.5 0.5l-9 9"]),
            // restore: back square outline + front rounded square
            Icon::stroke(10.0, 1.0, &["M2.5 2.5V1.5a1 1 0 0 1 1-1h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-1", &rounded_rect(0.5, 2.5, 7.0, 7.0, 1.0)]),
        ];
    }
    let w = ui.size().x;
    let maxi = ui.maximized;
    ICONS.with(|icons| {
        for i in 0..3 {
            let r = Rect::new(w - 46.0 * (3 - i) as f32, 0.0, 46.0, 32.0);
            let id = Id::new("caption").with(i);
            let resp = ui.interact(id, r);
            ui.set_cursor(crate::ui::Cursor::Default);
            let h = ui.tween(id.with("h"), if resp.hovered { 1.0 } else { 0.0 }, 0.1, crate::anim::Ease::EASE);
            let hover = if i == 2 { Color::hex(0xc42b1c) } else { Color::white(0.12) };
            ui.rect(r, &BoxStyle::solid(hover.mul_alpha(h)));
            let icon = if i == 1 && maxi { &icons[3] } else { &icons[i] };
            ui.icon(icon, r, 10.0, Color::WHITE);
            if resp.clicked {
                ui.window_cmd(match i {
                    0 => WindowCmd::Minimize,
                    1 => WindowCmd::ToggleMaximize,
                    _ => WindowCmd::Close,
                });
            }
        }
    });
}

/// macOS-style traffic lights at `x`, `y` (top-left of the first dot).
pub fn traffic_lights(ui: &mut Ui, x: f32, y: f32) {
    let cols = [Color::hex(0xff5f57), Color::hex(0xfebc2e), Color::hex(0x28c840)];
    for (i, c) in cols.iter().enumerate() {
        let r = Rect::new(x + i as f32 * 20.0, y, 12.0, 12.0);
        let resp = ui.interact(Id::new("traffic").with(i), r);
        ui.rect(r, &BoxStyle::solid(*c).radius(6.0));
        if resp.clicked {
            ui.window_cmd([WindowCmd::Close, WindowCmd::Minimize, WindowCmd::ToggleMaximize][i]);
        }
    }
}

/// Linux: minimise / maximise / close as three 26 px round buttons at the top right, as GNOME (Adwaita) and KDE
/// draw them; 36 px apart, the last one 28 px from the right edge.
pub fn linux_buttons(ui: &mut Ui) {
    thread_local! {
        static ICONS: [Icon; 4] = [
            Icon::stroke(12.0, 1.6, &["M2.5 8.5h7"]),
            Icon::stroke(12.0, 1.5, &[&rounded_rect(2.5, 2.5, 7.0, 7.0, 1.0)]),
            Icon::stroke(12.0, 1.6, &["M3 3l6 6M9 3l-6 6"]),
            // restore: two overlapping squares
            Icon::stroke(12.0, 1.4, &["M4.5 2.5h4a1 1 0 0 1 1 1v4", &rounded_rect(2.5, 4.5, 5.0, 5.0, 1.0)]),
        ];
    }
    let w = ui.size().x;
    let maxi = ui.maximized;
    ICONS.with(|icons| {
        for i in 0..3 {
            let r = Rect::new(w - 126.0 + i as f32 * 36.0, 9.0, 26.0, 26.0);
            let id = Id::new("caption").with(i);
            let resp = ui.interact(id, r);
            ui.set_cursor(crate::ui::Cursor::Default);
            let h = ui.tween(id.with("h"), if resp.hovered { 1.0 } else { 0.0 }, 0.1, crate::anim::Ease::EASE);
            ui.rect(r, &BoxStyle::solid(Color::white(0.14 + 0.1 * h)).radius(13.0).border(1.0, Color::white(0.12)));
            let icon = if i == 1 && maxi { &icons[3] } else { &icons[i] };
            ui.icon(icon, r, 12.0, Color::WHITE);
            if resp.clicked {
                ui.window_cmd(match i {
                    0 => WindowCmd::Minimize,
                    1 => WindowCmd::ToggleMaximize,
                    _ => WindowCmd::Close,
                });
            }
        }
    });
}

/// Mark `r` as a title-bar area: press to drag the window, double-click to maximise.
pub fn drag_region(ui: &mut Ui, r: Rect) {
    if ui.hovered(r) && ui.input.pressed && ui.active.is_none() {
        if ui.input.double_click {
            ui.window_cmd(WindowCmd::ToggleMaximize);
        } else {
            ui.window_cmd(WindowCmd::DragMove);
        }
    }
}

pub fn is_mac(ui: &Ui) -> bool {
    ui.platform == Platform::Mac
}
