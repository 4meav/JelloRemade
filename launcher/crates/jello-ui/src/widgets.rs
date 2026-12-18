//! The widget set. Every widget is a plain function taking the `Ui`, a stable `Id` and the rect to
//! draw in. State that must survive between frames (hover fades, scroll offsets, caret) lives in the
//! `Ui`, keyed by the `Id`.
use crate::anim::Ease;
use crate::geom::{Color, Rect};
use crate::icons::Icon;
use crate::input::Key;
use crate::style::{self, BoxStyle};
use crate::text::{Align, TextStyle};
use crate::ui::{Cursor, Id, Response, Ui};

const WHITE: Color = Color::WHITE;

/// A glass panel (the mocks' `.glass`).
pub fn glass_card(ui: &mut Ui, r: Rect, radius: f32) {
    ui.rect(r, &style::glass(radius));
}

/// Single-line label.
pub fn label(ui: &mut Ui, r: Rect, s: &str, size: f32, weight: u16, color: Color) -> f32 {
    ui.text(r, s, &TextStyle::new(size, color).weight(weight))
}

/// Sidebar navigation row: 38 px high, 11 px radius, icon + label, highlighted when active.
pub fn nav_item(ui: &mut Ui, id: Id, r: Rect, icon: &Icon, label: &str, active: bool) -> bool {
    let resp = ui.interact(id, r);
    let h = ui.hover_t(id, resp.hovered);
    let bg = if active { Color::white(0.24) } else { Color::white(0.14 * h) };
    ui.rect(r, &BoxStyle::solid(bg).radius(11.0));
    ui.icon(icon, Rect::new(r.x + 12.0, r.y, 18.0, r.h), 18.0, WHITE);
    // long translations end in "…" and show the whole label on hover (board L3)
    let ts = TextStyle::new(15.0, WHITE).weight(if active { 500 } else { 400 });
    let lr = Rect::new(r.x + 12.0 + 18.0 + 11.0, r.y, r.w - 41.0, r.h);
    let cut = ui.measure(label, &ts) > lr.w;
    ui.text(lr, label, &if cut { ts.ellipsis() } else { ts });
    if cut {
        ui.tip(id.with("tip"), r, resp.hovered, label);
    }
    resp.clicked
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum ButtonKind {
    /// `.chip.glass`: glass pill.
    Glass,
    /// Glass pill that is "on" (blue tint), e.g. Follow / Wrap lines.
    GlassOn,
    /// Soft white pill (the "Join" button).
    Soft,
    /// Red pill (Force quit).
    Danger,
}

/// Pill button with a text label. Width is up to the caller; use `button_width` to fit the text.
pub fn button(ui: &mut Ui, id: Id, r: Rect, label: &str, kind: ButtonKind) -> Response {
    let resp = ui.interact(id, r);
    let h = ui.hover_t(id, resp.hovered);
    let radius = r.h * 0.5;
    let base = match kind {
        ButtonKind::Glass => style::glass(radius).border(1.0, Color::white(0.26)),
        ButtonKind::GlassOn => {
            let mut s = style::glass(radius).border(1.0, Color::white(0.26));
            s.fill = [Color::rgba(61, 153, 246, 0.55); 3];
            s
        }
        ButtonKind::Soft => BoxStyle::solid(Color::white(0.22)).radius(radius),
        ButtonKind::Danger => BoxStyle::solid(Color::rgba(255, 95, 87, 0.32)).radius(radius).border(1.0, Color::rgba(255, 140, 130, 0.55)),
    };
    ui.rect(r, &base);
    if h > 0.001 {
        // `filter: brightness(1.15)` approximated by a white veil that fades in
        ui.rect(r, &BoxStyle::solid(Color::white(0.10 * h)).radius(radius));
    }
    let weight = if kind == ButtonKind::Soft { 500 } else { 400 };
    ui.text(r, label, &TextStyle::new(13.0, WHITE).weight(weight).align(Align::Center));
    resp
}

/// Width that fits `label` in a pill button with `pad` px each side.
pub fn button_width(ui: &mut Ui, label: &str, pad: f32) -> f32 {
    ui.measure(label, &TextStyle::new(13.0, WHITE)) + pad * 2.0
}

/// The big blue call-to-action. Grows to 1.05x on hover with the client's overshoot ease.
pub fn primary_button(ui: &mut Ui, id: Id, r: Rect, icon: Option<&Icon>, label: &str) -> Response {
    let resp = ui.interact(id, r);
    let h = ui.tween(id.with("grow"), if resp.hovered { 1.0 } else { 0.0 }, 0.16, Ease::SPRING);
    let xf = crate::ui::Xf::scale_about(r.center(), 1.0 + 0.05 * h);
    ui.with_xf(xf, |ui| {
        let mut st = style::primary(r.h * 0.5);
        let hv = h.clamp(0.0, 1.0);
        st.hi_top = 0.6 + 0.1 * hv;
        st.shadow_blur = 34.0 + 10.0 * hv;
        st.shadow_dy = 12.0 + 4.0 * hv;
        st.shadow = Color::rgba(20, 90, 180, 0.45 + 0.15 * hv);
        ui.rect(r, &st);
        let ts = TextStyle::new(21.0, WHITE).weight(600).spacing(0.2);
        let tw = ui.measure(label, &ts);
        let iw = if icon.is_some() { 16.0 + 10.0 } else { 0.0 };
        let x0 = r.x + (r.w - tw - iw) * 0.5;
        if let Some(ic) = icon {
            ui.icon(ic, Rect::new(x0, r.y, 16.0, r.h), 16.0, WHITE);
        }
        ui.text(Rect::new(x0 + iw, r.y, tw + 2.0, r.h), label, &ts);
    });
    resp
}

/// 40x22 switch. Returns true when it was flipped this frame.
pub fn toggle(ui: &mut Ui, id: Id, r: Rect, on: &mut bool) -> bool {
    let resp = ui.interact(id, r);
    if resp.clicked {
        *on = !*on;
    }
    let t = ui.tween(id.with("on"), if *on { 1.0 } else { 0.0 }, 0.18, Ease::EASE);
    let off = Color::white(0.25);
    let onc = Color::rgba(0x3D, 0x99, 0xF6, 1.0);
    ui.rect(r, &BoxStyle::solid(off.lerp(onc, t)).radius(r.h * 0.5));
    let knob = r.h - 4.0;
    let x = r.x + 2.0 + (r.w - 4.0 - knob) * t;
    ui.rect(Rect::new(x, r.y + 2.0, knob, knob), &BoxStyle::solid(WHITE).radius(knob * 0.5));
    resp.clicked
}

/// Inline segmented control (rounded track, selected pill). Right-aligned to `right`, centred on `cy`.
/// Returns true when the selection changed.
pub fn segmented(ui: &mut Ui, id: Id, right: f32, cy: f32, opts: &[&str], sel: &mut usize) -> bool {
    let ts = TextStyle::new(13.0, WHITE).align(Align::Center);
    let widths: Vec<f32> = opts.iter().map(|o| ui.measure(o, &ts).ceil() + 24.0).collect();
    let total: f32 = widths.iter().sum::<f32>() + 6.0;
    let track = Rect::new(right - total, cy - 16.0, total, 32.0);
    ui.rect(track, &BoxStyle::solid(Color::black(0.2)).radius(15.0));
    let mut x = track.x + 3.0;
    let mut changed = false;
    for (i, o) in opts.iter().enumerate() {
        let item = Rect::new(x, track.y + 3.0, widths[i], 26.0);
        let resp = ui.interact(id.with(i), item);
        let on = ui.tween(id.with(("sel", i)), if *sel == i { 1.0 } else { 0.0 }, 0.14, Ease::EASE);
        let hv = ui.hover_t(id.with(("h", i)), resp.hovered && *sel != i);
        ui.rect(item, &BoxStyle::solid(Color::white(0.3 * on + 0.10 * hv)).radius(13.0));
        ui.text(item, o, &ts);
        if resp.clicked && *sel != i {
            *sel = i;
            changed = true;
        }
        x += widths[i];
    }
    changed
}

/// One entry of a `pill_tabs` group.
pub struct Tab<'a> {
    pub label: &'a str,
    /// Small status dot before the label (colour, pulsing).
    pub dot: Option<(Color, bool)>,
    /// Count badge after the label.
    pub badge: Option<(String, Color)>,
}

impl<'a> Tab<'a> {
    pub fn new(label: &'a str) -> Self {
        Tab { label, dot: None, badge: None }
    }
}

/// Look of a `pill_tabs` group.
#[derive(Clone, Copy)]
pub struct TabsLook {
    pub item_h: f32,
    pub pad_x: f32,
    pub font: f32,
    pub gap: f32,
    /// Weight of the selected label.
    pub sel_weight: u16,
    pub sel_alpha: f32,
}

impl TabsLook {
    /// Settings tabs.
    pub const SETTINGS: TabsLook = TabsLook { item_h: 32.0, pad_x: 16.75, font: 14.0, gap: 0.0, sel_weight: 500, sel_alpha: 0.28 };
    /// Logs run picker and level filter.
    pub const COMPACT: TabsLook = TabsLook { item_h: 30.0, pad_x: 14.0, font: 13.0, gap: 0.0, sel_weight: 400, sel_alpha: 0.26 };
}

fn tab_widths(ui: &mut Ui, tabs: &[Tab], sel: usize, look: TabsLook) -> Vec<f32> {
    let ts = |w: u16| TextStyle::new(look.font, WHITE).weight(w);
    let mut widths = Vec::new();
    for (i, t) in tabs.iter().enumerate() {
        let mut w = ui.measure(t.label, &ts(if i == sel { look.sel_weight } else { 400 })).ceil() + look.pad_x * 2.0;
        if t.dot.is_some() {
            w += 7.0 + 7.0;
        }
        if let Some((b, _)) = &t.badge {
            let bw = (ui.measure(b, &TextStyle::new(11.0, WHITE).weight(600)) + 10.0).max(18.0);
            w += 6.0 + bw;
        }
        widths.push(w);
    }
    widths
}

/// Total width of a `pill_tabs` group.
pub fn pill_tabs_width(ui: &mut Ui, tabs: &[Tab], sel: usize, look: TabsLook) -> f32 {
    tab_widths(ui, tabs, sel, look).iter().sum::<f32>() + look.gap * tabs.len().saturating_sub(1) as f32 + 8.0
}

/// A glass pill holding a row of selectable labels (settings tabs, run picker, level filter).
/// Returns the clicked index, if any. `at` is the top-left; the group is 40 px high.
pub fn pill_tabs(ui: &mut Ui, id: Id, at: crate::geom::Vec2, tabs: &[Tab], sel: usize, look: TabsLook) -> Option<usize> {
    let widths = tab_widths(ui, tabs, sel, look);
    let total = widths.iter().sum::<f32>() + look.gap * tabs.len().saturating_sub(1) as f32 + 8.0;
    // wider than the window (long translations, a small window): the pill scrolls sideways and its edges fade,
    // the text never gets smaller (board L3)
    let room = (ui.size().x - at.x - 20.0).max(160.0);
    if total > room {
        let bar = Rect::new(at.x, at.y, room, 40.0);
        ui.rect(bar, &style::glass(20.0));
        let off = tabs_offset(ui, id, bar, &widths, sel, look.gap, total);
        let mut clicked = None;
        ui.with_clip(Rect::new(bar.x + 4.0, bar.y, bar.w - 8.0, bar.h), |ui| {
            clicked = tab_items(ui, id, bar, tabs, sel, look, &widths, off, true);
        });
        return clicked;
    }
    let bar = Rect::new(at.x, at.y, total, 40.0);
    ui.rect(bar, &style::glass(20.0));
    tab_items(ui, id, bar, tabs, sel, look, &widths, 0.0, false)
}

/// How far a scrolling tabs pill is moved: by the wheel, and so that a newly picked tab is in view.
fn tabs_offset(ui: &mut Ui, id: Id, bar: Rect, widths: &[f32], sel: usize, gap: f32, total: f32) -> f32 {
    let max = total - bar.w;
    let mut st = ui.scrolls.get(&id).copied().unwrap_or_default();
    if ui.hovered(bar) && ui.input.wheel != 0.0 {
        st.target += ui.input.wheel;
    }
    let seen = id.with("seen");
    let last = ui.scrolls.get(&seen).map(|s| s.offset);
    if last != Some(sel as f32) {
        let sx = 4.0 + widths[..sel.min(widths.len())].iter().sum::<f32>() + gap * sel as f32;
        let sw = widths.get(sel).copied().unwrap_or(0.0);
        if sx - st.target < 28.0 {
            st.target = sx - 28.0;
        } else if sx + sw - st.target > bar.w - 28.0 {
            st.target = sx + sw - bar.w + 28.0;
        }
        if last.is_none() {
            st.offset = st.target.clamp(0.0, max);
        }
        ui.scrolls.insert(seen, crate::ui::ScrollState { offset: sel as f32, ..Default::default() });
    }
    st.target = st.target.clamp(0.0, max);
    let diff = st.target - st.offset;
    if diff.abs() > 0.3 {
        st.offset += diff * (1.0 - (-ui.dt() * 20.0).exp());
        ui.request_frame_in(0.0);
    } else {
        st.offset = st.target;
    }
    st.offset = st.offset.clamp(0.0, max);
    ui.scrolls.insert(id, st);
    st.offset
}

#[allow(clippy::too_many_arguments)]
fn tab_items(ui: &mut Ui, id: Id, bar: Rect, tabs: &[Tab], sel: usize, look: TabsLook, widths: &[f32], off: f32, fade: bool) -> Option<usize> {
    let ts = |w: u16| TextStyle::new(look.font, WHITE).weight(w);
    let mut x = bar.x + 4.0 - off;
    let mut clicked = None;
    for (i, t) in tabs.iter().enumerate() {
        let item = Rect::new(x, bar.y + (40.0 - look.item_h) * 0.5, widths[i], look.item_h);
        x += widths[i] + look.gap;
        if fade && (item.right() < bar.x || item.x > bar.right()) {
            continue;
        }
        // the edges fade: a tab partly out of the pill is drawn as faint as it is hidden
        let shown = (item.right().min(bar.right() - 4.0) - item.x.max(bar.x + 4.0)) / item.w;
        let a = if fade { shown.clamp(0.0, 1.0).powf(1.5).max(0.2) } else { 1.0 };
        let hit = if fade {
            let mut hit = None;
            ui.with_xf(crate::ui::Xf::fade(a), |ui| hit = tab_item(ui, id, i, item, t, sel, look, &ts));
            hit
        } else {
            tab_item(ui, id, i, item, t, sel, look, &ts)
        };
        if hit.is_some() {
            clicked = hit;
        }
    }
    clicked
}

#[allow(clippy::too_many_arguments)]
fn tab_item(ui: &mut Ui, id: Id, i: usize, item: Rect, t: &Tab, sel: usize, look: TabsLook, ts: &dyn Fn(u16) -> TextStyle) -> Option<usize> {
    let mut clicked = None;
    let resp = ui.interact(id.with(i), item);
    let on = ui.tween(id.with(("on", i)), if i == sel { 1.0 } else { 0.0 }, 0.14, Ease::EASE);
    let hv = ui.hover_t(id.with(("hv", i)), resp.hovered && i != sel);
    ui.rect(item, &BoxStyle::solid(Color::white(look.sel_alpha * on + 0.14 * hv)).radius(look.item_h * 0.5));
    let mut cx = item.x + look.pad_x;
    if let Some((c, pulse)) = t.dot {
        let a = if pulse {
            let ph = (ui.time() / 1.6).fract();
            ui.request_frame_in(1.0 / 30.0);
            // keyframes 0% 1, 50% 0.35, 100% 1 with ease
            let k = if ph < 0.5 { Ease::EASE.apply(ph * 2.0) } else { 1.0 - Ease::EASE.apply((ph - 0.5) * 2.0) };
            1.0 - 0.65 * k
        } else {
            1.0
        };
        ui.rect(Rect::new(cx, item.y + (item.h - 7.0) * 0.5, 7.0, 7.0), &BoxStyle::solid(c.mul_alpha(a)).radius(3.5));
        cx += 14.0;
    }
    let tw = ui.measure(t.label, &ts(if i == sel { look.sel_weight } else { 400 }));
    ui.text(Rect::new(cx, item.y, tw + 2.0, item.h), t.label, &ts(if i == sel { look.sel_weight } else { 400 }));
    if let Some((b, col)) = &t.badge {
        let bts = TextStyle::new(11.0, WHITE).weight(600).align(Align::Center);
        let bw = (ui.measure(b, &bts) + 10.0).max(18.0);
        let br = Rect::new(cx + tw + 6.0, item.y + (item.h - 18.0) * 0.5, bw, 18.0);
        ui.rect(br, &BoxStyle::solid(*col).radius(9.0));
        ui.text(br, b, &bts);
    }
    if resp.clicked {
        clicked = Some(i);
    }
    clicked
}

/// A settings-style row: title + hint on the left, divider below unless `last`. Returns the right
/// edge x and vertical centre where the control should be drawn.
pub fn list_row(ui: &mut Ui, r: Rect, title: &str, hint: &str, last: bool) -> (f32, f32) {
    ui.text(Rect::new(r.x, r.y + 12.0, r.w * 0.6, 18.0), title, &TextStyle::new(15.0, WHITE));
    ui.text(Rect::new(r.x, r.y + 30.0, r.w * 0.6, 16.0), hint, &TextStyle::new(12.0, Color::white(0.7)));
    if !last {
        ui.rect(Rect::new(r.x, r.bottom() - 1.0, r.w, 1.0), &BoxStyle::solid(Color::white(0.12)));
    }
    (r.right(), r.y + r.h * 0.5)
}

/// Single-line text input. Draws only the text, caret and placeholder; wrap it in your own chrome.
/// Returns true when the content changed.
pub fn text_field(ui: &mut Ui, id: Id, r: Rect, text: &mut String, placeholder: &str, st: &TextStyle) -> bool {
    text_field_on(ui, id, r, text, placeholder, st, Color::white(0.55), WHITE)
}

/// [`text_field`] with its own placeholder and caret colours, for fields on light panels.
#[allow(clippy::too_many_arguments)]
pub fn text_field_on(ui: &mut Ui, id: Id, r: Rect, text: &mut String, placeholder: &str, st: &TextStyle, hint: Color, caret_color: Color) -> bool {
    let hov = ui.hovered(r);
    if hov {
        ui.set_cursor(Cursor::Text);
    }
    let focused = ui.focus == Some(id);
    let mut caret = ui.fields.get(&id).copied().unwrap_or(text.len()).min(text.len());
    let scale = ui.scale();
    if hov && ui.input.pressed {
        ui.focus = Some(id);
        // place the caret where the user clicked
        let sx = ui.fields.get(&id.with("sx")).map(|v| *v as f32 / 100.0).unwrap_or(0.0);
        let x = ui.mouse().x - r.x + sx;
        caret = ui.text.index_at(text, st, scale, x);
    } else if ui.input.pressed && focused {
        ui.focus = None;
    }
    let focused = ui.focus == Some(id);
    let mut changed = false;
    if focused {
        let typed = std::mem::take(&mut ui.input.text);
        let keys = std::mem::take(&mut ui.input.keys);
        let ctrl = ui.input.ctrl;
        let prev = |s: &str, i: usize| s[..i].char_indices().next_back().map_or(0, |(p, _)| p);
        let next = |s: &str, i: usize| s[i..].chars().next().map_or(s.len(), |c| i + c.len_utf8());
        let paste = |text: &mut String, caret: &mut usize| {
            if let Some(clip) = crate::platform::clipboard_get() {
                let clean: String = clip.chars().filter(|c| !c.is_control()).collect();
                text.insert_str(*caret, &clean);
                *caret += clean.len();
                return true;
            }
            false
        };
        for k in keys {
            match k {
                Key::Backspace if caret > 0 => {
                    let p = prev(text, caret);
                    text.replace_range(p..caret, "");
                    caret = p;
                    changed = true;
                }
                Key::Delete if caret < text.len() => {
                    let n = next(text, caret);
                    text.replace_range(caret..n, "");
                    changed = true;
                }
                Key::Left => caret = prev(text, caret),
                Key::Right => caret = next(text, caret),
                Key::Home => caret = 0,
                Key::End => caret = text.len(),
                Key::V if ctrl => changed |= paste(text, &mut caret),
                Key::Escape => ui.focus = None,
                _ => {}
            }
        }
        for c in typed.chars().filter(|c| !c.is_control()) {
            text.insert(caret, c);
            caret += c.len_utf8();
            changed = true;
        }
    }
    ui.fields.insert(id, caret);

    // horizontal scroll so the caret stays visible
    let cx = ui.text.caret_x(text, st, scale, caret);
    let mut sx = ui.fields.get(&id.with("sx")).map(|v| *v as f32 / 100.0).unwrap_or(0.0);
    if cx - sx > r.w - 2.0 {
        sx = cx - r.w + 2.0;
    }
    if cx - sx < 0.0 {
        sx = cx;
    }
    if ui.text.measure(text, st, scale) <= r.w {
        sx = 0.0;
    }
    ui.fields.insert(id.with("sx"), (sx * 100.0) as usize);

    ui.with_clip(r, |ui| {
        if text.is_empty() {
            ui.text(r, placeholder, &st.color(hint));
        } else {
            ui.text(Rect::new(r.x - sx, r.y, r.w + sx + 40.0, r.h), text, st);
        }
        if focused {
            let blink = (ui.time() % 1.06) < 0.53;
            ui.request_frame_in(0.53);
            if blink {
                let h = st.size * 1.2;
                ui.rect(Rect::new(r.x + cx - sx, r.y + (r.h - h) * 0.5, 1.0, h), &BoxStyle::solid(caret_color));
            }
        }
    });
    changed
}

/// Scrolling viewport. `content_h` is the full height of what `f` draws; `f` receives the current
/// scroll offset and should draw its content shifted up by it (and may skip what is off-screen).
/// Wheel, scrollbar thumb dragging and smooth easing are handled here.
pub fn scroll_view(ui: &mut Ui, id: Id, r: Rect, content_h: f32, f: impl FnOnce(&mut Ui, f32)) {
    let max = (content_h - r.h).max(0.0);
    let hov = ui.hovered(r);
    let dt = ui.dt();
    let mut st = ui.scrolls.get(&id).copied().unwrap_or_default();
    if hov && ui.input.wheel != 0.0 {
        st.target += ui.input.wheel;
    }
    // scrollbar thumb
    let thumb_h = if max > 0.0 { (r.h * r.h / content_h).max(28.0).min(r.h) } else { 0.0 };
    let travel = r.h - thumb_h;
    let thumb_y = if max > 0.0 { r.y + travel * (st.offset / max) } else { r.y };
    let track = Rect::new(r.right() - 14.0, r.y, 14.0, r.h);
    let thumb = Rect::new(r.right() - 12.0, thumb_y, 8.0, thumb_h);
    if max > 0.0 {
        if ui.input.pressed && ui.hovered(thumb) {
            st.drag = Some(ui.mouse().y - thumb_y);
        } else if ui.input.pressed && ui.hovered(track) {
            let t = ((ui.mouse().y - r.y - thumb_h * 0.5) / travel.max(1.0)).clamp(0.0, 1.0);
            st.target = t * max;
        }
        if let Some(grab) = st.drag {
            if ui.input.down {
                let t = ((ui.mouse().y - grab - r.y) / travel.max(1.0)).clamp(0.0, 1.0);
                st.target = t * max;
                st.offset = st.target;
            } else {
                st.drag = None;
            }
        }
    }
    st.target = st.target.clamp(0.0, max);
    let diff = st.target - st.offset;
    if diff.abs() > 0.3 {
        st.offset += diff * (1.0 - (-dt * 20.0).exp());
        ui.request_frame_in(0.0);
    } else {
        st.offset = st.target;
    }
    st.offset = st.offset.clamp(0.0, max);
    ui.scrolls.insert(id, st);

    let off = st.offset.round();
    ui.with_clip(r, |ui| f(ui, off));
    if max > 0.0 {
        let hot = st.drag.is_some() || ui.hovered(thumb);
        let thumb_y = r.y + travel * (st.offset / max);
        ui.rect(Rect::new(r.right() - 12.0, thumb_y, 8.0, thumb_h), &BoxStyle::solid(Color::white(if hot { 0.4 } else { 0.25 })).radius(4.0));
    }
}

/// Scroll a scroll view so `top..bottom` (in its content) is inside its `view_h` tall viewport, from the next time it is
/// drawn. Nothing moves when it already is; a view not drawn yet starts there without easing.
pub fn scroll_reveal(ui: &mut Ui, id: Id, top: f32, bottom: f32, view_h: f32) {
    let fresh = !ui.scrolls.contains_key(&id);
    let mut st = ui.scrolls.get(&id).copied().unwrap_or_default();
    if top < st.target {
        st.target = top;
    } else if bottom > st.target + view_h {
        st.target = bottom - view_h;
    }
    if fresh {
        st.offset = st.target;
    }
    ui.scrolls.insert(id, st);
}

/// Jump a scroll view to the end (for "follow" behaviour) on the next frame it is drawn.
pub fn scroll_to_end(ui: &mut Ui, id: Id) {
    let mut st = ui.scrolls.get(&id).copied().unwrap_or_default();
    st.target = f32::MAX;
    ui.scrolls.insert(id, st);
}

/// Current scroll offset and whether it is within a few px of the end for a viewport of `view_h`
/// over `content_h`.
pub fn scroll_at_end(ui: &Ui, id: Id, view_h: f32, content_h: f32) -> bool {
    let max = (content_h - view_h).max(0.0);
    ui.scrolls.get(&id).is_none_or(|s| s.target >= max - 4.0)
}

/// Convenience: a vertical stack cursor. `take(h)` hands out consecutive rects.
pub struct Stack {
    pub rect: Rect,
    pub gap: f32,
}

impl Stack {
    pub fn new(rect: Rect, gap: f32) -> Stack {
        Stack { rect, gap }
    }
    pub fn take(&mut self, h: f32) -> Rect {
        let r = self.rect.split_top(h);
        self.rect.split_top(self.gap);
        r
    }
}

