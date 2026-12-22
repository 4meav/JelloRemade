//! Language (boards L1, L2): the sheet behind Settings → General → Language, and the language pill on the
//! first-start window. Picking a language is saved as `general.language` (a tag, or empty for "Match this
//! computer") and the next frame draws the new words.
use std::sync::OnceLock;

use crate::icons::Icons;
use crate::launcher::Launcher;
use crate::screens::update_overlay::modal_card;
use jello_core::i18n::{self, LANGUAGES};
use jello_core::t;
use jello_ui::{Align, BoxStyle, Cjk, Color, Icon, Id, Key, Platform, Rect, TextStyle, Ui};

/// Where contributors start (Help translate Jello).
const GUIDE: &str = "https://github.com/4meav/JelloRemade/blob/main/launcher/crates/jello-launcher/locales/README.md";

fn globe() -> &'static Icon {
    static G: OnceLock<Icon> = OnceLock::new();
    G.get_or_init(|| Icon::stroke(24.0, 1.8, &["M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0", "M3.6 9h16.8M3.6 15h16.8", "M12 3a14 14 0 0 1 0 18a14 14 0 0 1 0-18"]))
}

/// Hand the UI language to the text system (Han shapes, taller CJK lines). Every frame; cheap.
pub fn sync(ui: &mut Ui) {
    ui.set_text_locale(i18n::language().font_locale);
}

/// The name of `LANGUAGES[i]` in the language in use ("German", "Deutsch", "ドイツ語").
pub fn name(i: usize) -> &'static str {
    i18n::get(&format!("language.name.{}", LANGUAGES[i].tag))
}

/// Pick `tag` ("" = match this computer): use it now. The caller saves it.
fn apply(tag: &str) {
    i18n::set_language(tag);
}

/// Where a "Match this computer" language came from: "From Windows", or that the system's isn't translated.
fn from_system(ui: &Ui) -> &'static str {
    if i18n::system().is_none() {
        return t!("language.from.none");
    }
    match ui.platform {
        Platform::Windows => t!("language.from.windows"),
        Platform::Mac => t!("language.from.mac"),
        #[allow(unreachable_patterns)]
        _ => t!("language.from.linux"),
    }
}

/// How far a language is: "72% done" (and greyed), or a machine draft's "Draft". None when a native speaker has
/// checked nearly all of it, or nothing is known of it yet.
fn note(i: usize) -> Option<(String, bool)> {
    let p = i18n::progress_known(i)?;
    if p.complete() {
        None
    } else if p.translated < 90 {
        Some((t!("language.percent_done", percent = p.translated), true))
    } else {
        Some((t!("language.draft.short").to_string(), false))
    }
}

/// The right-hand note of a language row (board L4): "Downloaded", "Downloading 64 %" (with its bar),
/// "Can't download it now", or what a download would bring ("0.1 MB · Draft"). The fraction is the bar's.
fn pack_note(l: &Launcher, i: usize) -> (Option<String>, bool, Option<f32>) {
    if let Some((done, total)) = l.data.lang_progress(i) {
        let f = if total > 0 { done as f32 / total as f32 } else { 0.0 };
        return (Some(t!("language.pack.downloading", percent = (f * 100.0).round() as i64)), false, Some(f));
    }
    if l.data.lang_failed == Some(i) {
        return (Some(t!("language.pack.offline").into()), true, None);
    }
    if i18n::installed(i) {
        return (Some(t!("language.pack.downloaded").into()), false, None);
    }
    let (how, greyed) = note(i).map_or((None, false), |(s, g)| (Some(s), g));
    match (l.data.lang_part(i), how) {
        (Some(p), Some(h)) => (Some(t!("language.pack.size", size = mb(p.size), what = h)), greyed, None),
        (Some(p), None) => (Some(mb(p.size)), false, None),
        (None, h) => (h, greyed, None),
    }
}

/// "0.1 MB": a pack's size, never less than 0.1.
fn mb(bytes: u64) -> String {
    i18n::fmt::mb((bytes as f64 / 1_048_576.0).max(0.1))
}

/// Linux without a CJK font draws boxes: say which package fixes it.
fn font_hint(ui: &mut Ui, i: usize) -> Option<&'static str> {
    if cfg!(any(windows, target_os = "macos")) || !LANGUAGES[i].cjk {
        return None;
    }
    let c = Cjk::for_locale(LANGUAGES[i].font_locale)?;
    (!ui.has_cjk_font(c)).then(|| t!("language.cjk_fonts"))
}

fn radio(ui: &mut Ui, cx: f32, cy: f32, on: bool, a: f32) {
    if on {
        ui.rect(Rect::new(cx - 9.0, cy - 9.0, 18.0, 18.0), &BoxStyle::solid(Color::hex(0x3d99f6)).radius(9.0));
        ui.rect(Rect::new(cx - 3.5, cy - 3.5, 7.0, 7.0), &BoxStyle::solid(Color::WHITE).radius(3.5));
    } else {
        ui.rect(Rect::new(cx - 9.0, cy - 9.0, 18.0, 18.0), &BoxStyle::solid(Color::rgba(0, 0, 0, 0.0)).radius(9.0).border(1.5, Color::white(0.6 * a)));
    }
}

/// The sheet over Settings (board L1). Drawn when `l.settings_ui.language` is set.
pub fn sheet(l: &mut Launcher, ui: &mut Ui) {
    let setting = l.settings.general.language.clone();
    let chosen = if setting.is_empty() { None } else { i18n::resolve(&setting) };
    // the language being downloaded shows as picked
    let pending = l.pending_lang.as_deref().map(|t| i18n::wanted(t).unwrap_or(0));
    let notes: Vec<(Option<String>, bool, Option<f32>)> = (0..LANGUAGES.len()).map(|i| pack_note(l, i)).collect();
    // a language the data says is under half done is left out; one nothing is known of yet is listed
    let shown: Vec<usize> = (1..LANGUAGES.len()).filter(|&i| i18n::installed(i) || i18n::progress_known(i).is_none_or(|p| !p.hidden())).collect();
    // "Downloading font…" / "Couldn't download the font…" for the language whose font is being fetched
    let fonts: Vec<Option<&'static str>> = (0..LANGUAGES.len()).map(|i| l.fonts.status(i).map(|s| s.text())).collect();
    ui.layer();
    let sz = ui.size();
    let w = 460.0;
    let row_h = 42.0;
    let rows = 2 + shown.len();
    let intro_st = TextStyle::new(12.5, Color::white(0.82)).wrap().top().line(18.0);
    let (_, intro_h) = ui.text_height(t!("language.intro"), &intro_st, w - 52.0);
    let head = 26.0 + 30.0 + 6.0 + intro_h + 10.0;
    // the footer note wraps when the language's words are long (the link keeps its width)
    let link_st = TextStyle::new(12.5, Color::hex(0xa9d2ff)).align(Align::Right);
    let lw = ui.measure(t!("language.help"), &link_st) + 4.0;
    let foot_st = TextStyle::new(12.5, Color::white(0.8)).wrap().top().line(17.0);
    let (_, foot_h) = ui.text_height(t!("language.footer.download"), &foot_st, w - 52.0 - lw - 16.0);
    let foot = 16.0 + 1.0 + 44.0 + (foot_h - 17.0).max(0.0);
    let want = head + rows as f32 * row_h + foot;
    // under the toolbar, at the right of the Settings card (it ends at x 1002)
    let x0 = (1002.0 - 12.0 - w).min(sz.x - w - 12.0).max(12.0);
    let y0 = 88.0f32.min((sz.y - want - 12.0).max(12.0));
    let h = want.min(sz.y - y0 - 12.0);
    let r = Rect::new(x0, y0, w, h);
    let mut pick: Option<String> = None;
    let mut close = false;
    let mut help = false;
    let xf = ui.pop(Rect::new(r.x, r.y, r.w, 60.0).center(), 0.0, 0.45);
    ui.with_xf(xf, |ui| {
        // a click outside the sheet closes it
        if ui.interact(Id::new("lang.bg"), Rect::new(0.0, 0.0, sz.x, sz.y)).clicked && !ui.hovered(r) {
            close = true;
        }
        modal_card(ui, r);
        ui.interact(Id::new("lang.card"), r);
        let (x, iw) = (r.x + 26.0, w - 52.0);
        let mut y = r.y + 26.0;
        ui.icon(globe(), Rect::new(x, y, 20.0, 30.0), 20.0, Color::WHITE);
        ui.text(Rect::new(x + 30.0, y, iw - 70.0, 30.0), t!("language.title"), &TextStyle::new(20.0, Color::WHITE).weight(600).ellipsis());
        let cr = Rect::new(r.right() - 26.0 - 28.0, y + 1.0, 28.0, 28.0);
        let cresp = ui.interact(Id::new("lang.close"), cr);
        let hv = ui.hover_t(Id::new("lang.close"), cresp.hovered);
        ui.rect(cr, &BoxStyle::solid(Color::white(0.14 + 0.12 * hv)).radius(14.0));
        ui.text(cr, "✕", &TextStyle::new(12.0, Color::white(0.9)).align(Align::Center));
        if cresp.clicked {
            close = true;
        }
        y += 36.0;
        ui.text(Rect::new(x, y, iw, intro_h), t!("language.intro"), &intro_st);
        y += intro_h + 10.0;

        let list = Rect::new(r.x + 12.0, y, w - 24.0, r.bottom() - foot - y);
        let content_h = rows as f32 * row_h;
        jello_ui::widgets::scroll_view(ui, Id::new("lang.list"), list, content_h, |ui, off| {
            let mut ry = list.y - off;
            // (tag, title, sub, note, greyed, selected, download bar)
            let mut entries: Vec<(String, String, String, Option<String>, bool, bool, Option<f32>)> = Vec::new();
            // "English right now" while the computer's language is still downloading (or can't be)
            let now = LANGUAGES[i18n::active()].native;
            entries.push((String::new(), t!("language.match").into(), t!("language.match.now", language = now), None, false, chosen.is_none() && pending.is_none(), None));
            entries.push(("en".into(), LANGUAGES[0].native.into(), t!("language.built_in").into(), None, false, chosen == Some(0) && pending.is_none(), None));
            for &i in &shown {
                let (note, greyed, bar) = notes[i].clone();
                // the language's font being fetched (or that it failed) takes the line, and the note's room
                let (sub, note) = match fonts[i] {
                    Some(s) => (s.to_string(), None),
                    None => (font_hint(ui, i).unwrap_or_else(|| name(i)).to_string(), note),
                };
                let on = if pending.is_some() { pending == Some(i) } else { chosen == Some(i) };
                entries.push((LANGUAGES[i].tag.into(), LANGUAGES[i].native.into(), sub, note, greyed, on, bar));
            }
            for (n, (tag, title, sub, note, greyed, on, bar)) in entries.iter().enumerate() {
                let rr = Rect::new(list.x, ry, list.w - 10.0, row_h - 2.0);
                ry += row_h;
                if rr.bottom() < list.y || rr.y > list.bottom() {
                    continue;
                }
                let id = Id::new("lang.row").with(n);
                let resp = ui.interact(id, rr);
                let hv = ui.hover_t(id, resp.hovered && !on);
                let a = if *greyed { 0.55 } else { 1.0 };
                if *on || hv > 0.001 {
                    ui.rect(rr, &BoxStyle::solid(Color::white(if *on { 0.16 } else { 0.08 * hv })).radius(12.0));
                }
                radio(ui, rr.x + 22.0, rr.y + rr.h * 0.5, *on, a);
                let tx = rr.x + 44.0;
                let note_w = note.as_ref().map_or(0.0, |s| ui.measure(s, &TextStyle::new(12.0, Color::WHITE)) + 16.0);
                ui.text(Rect::new(tx, rr.y + 3.0, rr.w - 44.0 - note_w - 8.0, 20.0), title, &TextStyle::new(15.0, Color::white(a)).weight(500).ellipsis());
                ui.text(Rect::new(tx, rr.y + 21.0, rr.w - 44.0 - note_w - 8.0, 15.0), sub, &TextStyle::new(11.5, Color::white(0.7 * a)).ellipsis());
                if let Some(s) = note {
                    let c = if bar.is_some() { Color::hex(0x8cc4ff) } else { Color::white(0.62) };
                    ui.text(Rect::new(rr.right() - note_w - 4.0, rr.y, note_w, rr.h), s, &TextStyle::new(12.0, c).align(Align::Right));
                }
                if let Some(f) = bar {
                    let track = Rect::new(rr.right() - note_w - 4.0, rr.y + rr.h * 0.5 + 10.0, note_w, 3.0);
                    ui.rect(track, &BoxStyle::solid(Color::white(0.2)).radius(1.5));
                    ui.rect(Rect::new(track.x, track.y, track.w * f.clamp(0.0, 1.0), track.h), &BoxStyle::solid(Color::hex(0x3d99f6)).radius(1.5));
                }
                if resp.clicked && !on {
                    pick = Some(tag.clone());
                }
            }
        });

        let fy = r.bottom() - foot + 8.0;
        ui.rect(Rect::new(x, fy, iw, 1.0), &BoxStyle::solid(Color::white(0.16)));
        let lr = Rect::new(x + iw - lw, fy + 10.0, lw, 30.0);
        let lresp = ui.interact(Id::new("lang.help"), lr);
        ui.text(lr, t!("language.help"), &link_st.color(Color::hex(if lresp.hovered { 0xd4e8ff } else { 0xa9d2ff })));
        ui.rect(Rect::new(lr.x + 2.0, lr.y + 22.0, lw - 2.0, 1.0), &BoxStyle::solid(Color::hex(0xa9d2ff).with_alpha(0.7)));
        help = lresp.clicked;
        ui.text(Rect::new(x, fy + 16.5, iw - lw - 16.0, foot_h), t!("language.footer.download"), &foot_st);
    });
    if let Some(tag) = pick {
        // a language not downloaded yet is fetched first, and used once it is in (board L4)
        l.pick_language(&tag);
    }
    if help && !l.snapshot {
        crate::backend::open_url(GUIDE);
    }
    if close || ui.input.keys.contains(&Key::Escape) {
        l.settings_ui.language = false;
    }
}

/// The language pill in the free top-left corner of the first-start window (board L2), and its menu.
/// `setting` is what will be saved ("" = match this computer). Returns true when the language changed.
pub fn pill(ui: &mut Ui, icons: &Icons, setting: &mut String, open: &mut bool) -> bool {
    ui.layer();
    let sz = ui.size();
    // right of the traffic lights on a Mac
    let x = if ui.platform == Platform::Mac { 100.0 } else { 20.0 };
    let cur = i18n::active();
    let label_st = TextStyle::new(14.0, Color::WHITE).weight(500);
    let lw = ui.measure(LANGUAGES[cur].native, &label_st);
    let p = Rect::new(x, 16.0, 14.0 + 18.0 + 8.0 + lw + 10.0 + 12.0 + 14.0, 36.0);
    let id = Id::new("fs.lang");
    let resp = ui.interact(id, p);
    let hv = ui.hover_t(id, resp.hovered || *open);
    let mut st = jello_ui::style::glass(18.0).border(1.0, Color::white(0.26 + 0.14 * hv));
    if hv > 0.001 {
        st.fill = st.fill.map(|c| c.lerp(Color::white(0.3), 0.25 * hv));
    }
    ui.rect(p, &st);
    ui.icon(globe(), Rect::new(p.x + 14.0, p.y, 18.0, p.h), 17.0, Color::WHITE);
    ui.text(Rect::new(p.x + 40.0, p.y, lw + 4.0, p.h), LANGUAGES[cur].native, &label_st);
    ui.icon(&icons.chevron_down, Rect::new(p.right() - 14.0 - 12.0, p.y, 12.0, p.h), 12.0, Color::white(0.85));
    if resp.clicked {
        *open = !*open;
    }
    if !*open {
        return false;
    }
    let mut changed = false;
    let row_h = 32.0;
    let langs: Vec<usize> = (0..LANGUAGES.len()).filter(|&i| i18n::installed(i) || i18n::progress_known(i).is_none_or(|p| !p.hidden())).collect();
    let native_w = langs.iter().map(|&i| ui.measure(LANGUAGES[i].native, &TextStyle::new(14.0, Color::WHITE).weight(600))).fold(0.0, f32::max);
    let name_w = langs.iter().map(|&i| ui.measure(name(i), &TextStyle::new(12.0, Color::WHITE))).fold(0.0, f32::max);
    let w = (6.0 + 34.0 + native_w + 24.0 + name_w + 16.0).max(278.0).min(sz.x - x - 12.0);
    let h = 8.0 + langs.len() as f32 * row_h + 8.0 + 1.0 + 40.0;
    let m = Rect::new(x, p.bottom() + 8.0, w, h);
    let xf = ui.pop(Rect::new(m.x, m.y, m.w, 40.0).center(), 0.0, 0.35);
    let mut close = false;
    ui.with_xf(xf, |ui| {
        if ui.interact(Id::new("fs.lang.bg"), Rect::new(0.0, 0.0, sz.x, sz.y)).clicked && !ui.hovered(m) && !ui.hovered(p) {
            close = true;
        }
        modal_card(ui, Rect::new(m.x, m.y, m.w, m.h));
        ui.interact(Id::new("fs.lang.card"), m);
        let mut y = m.y + 8.0;
        for &i in &langs {
            let rr = Rect::new(m.x + 6.0, y, m.w - 12.0, row_h - 2.0);
            y += row_h;
            let rid = Id::new("fs.lang.row").with(i);
            let rresp = ui.interact(rid, rr);
            let on = i == cur;
            let hv = ui.hover_t(rid, rresp.hovered);
            if on || hv > 0.001 {
                ui.rect(rr, &BoxStyle::solid(Color::white(if on { 0.16 } else { 0.10 * hv })).radius(9.0));
            }
            if on {
                ui.icon(&icons.check, Rect::new(rr.x + 10.0, rr.y, 13.0, rr.h), 13.0, Color::WHITE);
            }
            ui.text(Rect::new(rr.x + 34.0, rr.y, native_w + 8.0, rr.h), LANGUAGES[i].native, &TextStyle::new(14.0, Color::WHITE).weight(if on { 600 } else { 400 }).ellipsis());
            let nx = rr.x + 34.0 + native_w + 16.0;
            ui.text(Rect::new(nx, rr.y, rr.right() - 10.0 - nx, rr.h), name(i), &TextStyle::new(12.0, Color::white(0.62)).align(Align::Right).ellipsis());
            if rresp.clicked {
                // picking the computer's own language means "match this computer" again
                let system = i18n::system().map_or(0, |(s, _)| s);
                let tag = if i == system { String::new() } else { LANGUAGES[i].tag.to_string() };
                if tag != *setting {
                    apply(&tag);
                    *setting = tag;
                    changed = true;
                }
                close = true;
            }
        }
        y += 8.0;
        ui.rect(Rect::new(m.x + 14.0, y, m.w - 28.0, 1.0), &BoxStyle::solid(Color::white(0.16)));
        let from = if setting.is_empty() { from_system(ui) } else { t!("language.from.you") };
        ui.icon(globe(), Rect::new(m.x + 16.0, y + 1.0, 14.0, 39.0), 13.0, Color::white(0.7));
        ui.text(Rect::new(m.x + 38.0, y + 1.0, m.w - 52.0, 39.0), from, &TextStyle::new(12.5, Color::white(0.8)).ellipsis());
    });
    if close || ui.input.keys.contains(&Key::Escape) {
        *open = false;
    }
    if changed {
        ui.request_frame_in(0.0);
    }
    changed
}
