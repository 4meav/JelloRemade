//! The sheet that moves a profile with worlds to another Minecraft version (boards V2 and V3). It asks once: make a
//! copy on the new version (the default) or switch and keep a backup of the worlds, with the player's own mods
//! brought along and the add-ons that aren't out for that version yet named. Then it shows the copy's progress, with
//! Stop. It opens from the toolbar's version menu and the profile editor (`Launcher::pick_version`); the move itself
//! is `Launcher::switch_version`, off the UI thread.
use crate::launcher::Launcher;
use crate::screens::storage::gb;
use crate::screens::update_overlay::modal_card;
use crate::screens::updates::{btn_row, progress_bar};
use crate::version_switch::{How, SwitchJob};
use crate::version_words as words;
use jello_core::{Profile, t};
use jello_core::version_move::MovePlan;
use jello_ui::style::BoxStyle;
use jello_ui::{Align, Color, Icon, Id, Key, Rect, TextStyle, Ui, widgets};

const WHITE: Color = Color::WHITE;
const W: f32 = 580.0;
const PAD: f32 = 32.0;
const BLUE: u32 = 0x8cc2ff;

pub struct MoveSheet {
    pub id: String,
    name: String,
    from: String,
    to: String,
    worlds: Vec<String>,
    /// What the worlds take (sample data sets a size to show).
    pub saves_bytes: u64,
    /// The copy's name, "Survival 26.4.1".
    copy_name: String,
    /// Where a backup goes, "backups/saves-26.3-2026-12-17".
    backup: String,
    mods_along: usize,
    mods_not_for: Vec<String>,
    not_out: Vec<String>,
    how: How,
    bring: bool,
    /// The sheet's top while it asked: the progress stays there.
    top: Option<f32>,
}

impl MoveSheet {
    /// `not_out`: the add-ons the profile has on that aren't out for `plan.to` yet (`version_switch::not_out_yet`).
    pub fn new(p: &Profile, plan: &MovePlan, copy_name: String, date: &str, not_out: Vec<String>) -> MoveSheet {
        MoveSheet {
            id: p.id.clone(),
            name: p.name.clone(),
            from: p.version.clone(),
            to: plan.to.clone(),
            worlds: plan.worlds.clone(),
            saves_bytes: plan.saves_bytes,
            copy_name,
            backup: format!("backups/saves-{}-{date}", p.version),
            mods_along: plan.mods_along.len(),
            mods_not_for: plan.mods_not_for.clone(),
            not_out,
            how: How::Copy,
            bring: true,
            top: None,
        }
    }
}

enum Act {
    None,
    Cancel,
    Go,
    Stop,
}

/// Draws the sheet over everything, while there is one.
pub fn overlay(l: &mut Launcher, ui: &mut Ui) {
    let Some(mut sheet) = l.move_sheet.take() else { return };
    // the profile went (deleted, or a sync replaced the list): nothing to move
    let Some(held) = l.profiles.get(&sheet.id).map(|p| l.hold_for(p).config) else { return };
    ui.layer();
    let sz = ui.size();
    // the screen beneath takes no clicks; the top strip stays free for the window buttons
    ui.interact(Id::new("mv.block"), Rect::new(0.0, 32.0, sz.x, sz.y - 32.0));
    let act = match &l.version_switch {
        Some(job) => progress(ui, &sheet, job),
        None => choose(ui, &mut sheet, held, &l.icons.check),
    };
    match act {
        Act::None => l.move_sheet = Some(sheet),
        Act::Cancel => {}
        Act::Go => {
            let (id, to, how, bring) = (sheet.id.clone(), sheet.to.clone(), sheet.how, sheet.bring);
            l.switch_version(&id, &to, how, bring);
            // the sheet stays for the progress; a switch that didn't start says why in a toast
            if l.version_switch.is_some() {
                l.move_sheet = Some(sheet);
            }
        }
        Act::Stop => {
            if let Some(job) = &l.version_switch {
                job.stop();
            }
            l.move_sheet = Some(sheet);
        }
    }
    if l.version_switch.is_some() {
        ui.request_frame_in(0.1);
    }
}

/// Board V2: copy or switch, the mods, what isn't out yet.
fn choose(ui: &mut Ui, s: &mut MoveSheet, held: bool, check: &Icon) -> Act {
    let sz = ui.size();
    let iw = W - 2.0 * PAD;
    let body_st = TextStyle::new(15.0, Color::white(0.9)).wrap().top().line(22.0);
    let sub_st = TextStyle::new(12.5, Color::white(0.8)).wrap().top().line(18.0);
    let note_st = TextStyle::new(12.5, Color::white(0.9)).wrap().top().line(18.0);
    let body = words::move_body(&s.from, &s.to);
    let opts = [
        (words::copy_option(&s.to), words::copy_option_sub(&s.name, &s.copy_name, &s.from), How::Copy),
        (t!("version.move.backup").to_string(), words::backup_option_sub(&s.name, &s.to, &s.backup), How::Backup),
    ];
    let sub_w = iw - 50.0 - 20.0;
    let body_h = ui.text_height(&body, &body_st, iw).1;
    let opt_h = [0, 1].map(|k| 14.0 + 19.0 + 5.0 + ui.text_height(&opts[k].1, &sub_st, sub_w).1 + 14.0);
    let not_for = (!s.mods_not_for.is_empty()).then(|| words::mods_not_for(&s.mods_not_for, &s.to));
    let mods_h = match (s.mods_along > 0, not_for.is_some()) {
        (true, true) => 20.0 + 4.0 + 16.0,
        (true, false) => 20.0,
        (false, true) => 16.0,
        (false, false) => 0.0,
    };
    let note = (!s.not_out.is_empty()).then(|| words::not_out_yet(&s.not_out, &s.to));
    let note_h = note.as_ref().map_or(0.0, |n| 12.0 + ui.text_height(n, &note_st, iw - 26.0).1 + 12.0);
    let content_h = 30.0 + 10.0 + body_h + 8.0 + 15.0 + 18.0 + opt_h[0] + 10.0 + opt_h[1] + if mods_h > 0.0 { 18.0 + mods_h } else { 0.0 } + if note.is_some() { 16.0 + note_h } else { 0.0 };
    let want = PAD + content_h + 28.0 + 38.0 + 26.0;
    let top = ((sz.y - want) * 0.5).round().max(36.0);
    s.top = Some(top);
    let card = Rect::new(((sz.x - W) * 0.5).round(), top, W, want.min(sz.y - top - 16.0).max(220.0));
    modal_card(ui, card);
    ui.interact(Id::new("mv.card"), card);
    let (ix, foot_y) = (card.x + PAD, card.bottom() - 26.0 - 38.0);
    let area = Rect::new(ix, card.y + PAD, iw + 20.0, (foot_y - 20.0 - card.y - PAD).max(60.0));

    widgets::scroll_view(ui, Id::new("mv.scroll"), area, content_h, |ui, off| {
        let mut y = area.y - off;
        ui.text(Rect::new(ix, y, iw, 30.0), &words::move_title(&s.name, &s.to), &TextStyle::new(23.0, WHITE).weight(600).ellipsis());
        y += 40.0;
        ui.text(Rect::new(ix, y, iw, body_h), &body, &body_st);
        y += body_h + 8.0;
        ui.text(Rect::new(ix, y, iw, 15.0), &words::move_worlds(&s.worlds, &gb(s.saves_bytes)), &TextStyle::new(12.0, Color::white(0.75)).ellipsis());
        y += 15.0 + 18.0;

        for (k, (title, sub, how)) in opts.iter().enumerate() {
            let r = Rect::new(ix, y, iw, opt_h[k]);
            let id = Id::new("mv.opt").with(k);
            let resp = ui.interact(id, r);
            let on = s.how == *how;
            let hv = ui.hover_t(id, resp.hovered && !on);
            let st = if on {
                BoxStyle::solid(Color::rgba(90, 170, 255, 0.18)).radius(16.0).border(1.5, Color::rgba(150, 200, 255, 0.9))
            } else {
                BoxStyle::solid(Color::white(0.06 + 0.05 * hv)).radius(16.0).border(1.0, Color::white(0.24))
            };
            ui.rect(r, &st);
            let dot = Rect::new(r.x + 18.0, r.y + 15.0, 18.0, 18.0);
            ui.rect(dot, &BoxStyle::solid(Color::TRANSPARENT).radius(9.0).border(2.0, if on { Color::hex(BLUE) } else { Color::white(0.7) }));
            if on {
                ui.rect(dot.inset(4.5), &BoxStyle::solid(Color::hex(BLUE)).radius(4.5));
            }
            let tst = TextStyle::new(15.0, WHITE).weight(600);
            let tw = ui.measure(title, &tst).ceil();
            ui.text(Rect::new(r.x + 50.0, r.y + 14.0, tw + 2.0, 19.0), title, &tst);
            if k == 0 {
                let bst = TextStyle::new(11.0, Color::hex(0xa8f0c6)).weight(600).align(Align::Center);
                let bw = ui.measure(t!("version.move.recommended"), &bst).ceil() + 16.0;
                let b = Rect::new(r.x + 50.0 + tw + 10.0, r.y + 15.0, bw, 18.0);
                ui.rect(b, &BoxStyle::solid(Color::rgba(60, 190, 120, 0.28)).radius(9.0));
                ui.text(b, t!("version.move.recommended"), &bst);
            }
            ui.text(Rect::new(r.x + 50.0, r.y + 14.0 + 19.0 + 5.0, sub_w, opt_h[k] - 52.0), sub, &sub_st);
            if resp.clicked {
                s.how = *how;
            }
            y += opt_h[k] + 10.0;
        }
        y -= 10.0;

        if mods_h > 0.0 {
            y += 18.0;
            let mut x = ix;
            if s.mods_along > 0 {
                let label = words::bring_mods(s.mods_along);
                let lst = TextStyle::new(14.0, WHITE).weight(500);
                let lw = ui.measure(&label, &lst).ceil();
                let id = Id::new("mv.bring");
                let resp = ui.interact(id, Rect::new(ix - 4.0, y - 4.0, 28.0 + lw + 8.0, 28.0));
                let b = Rect::new(ix, y + 1.0, 18.0, 18.0);
                if s.bring {
                    ui.rect(b, &BoxStyle::solid(Color::hex(0x3d99f6)).radius(5.0));
                    ui.icon(check, b, 12.0, WHITE);
                } else {
                    let hv = ui.hover_t(id, resp.hovered);
                    ui.rect(b, &BoxStyle::solid(Color::white(0.08 + 0.08 * hv)).radius(5.0).border(1.5, Color::white(0.7)));
                }
                ui.text(Rect::new(ix + 28.0, y, lw + 2.0, 20.0), &label, &lst);
                if resp.clicked {
                    s.bring = !s.bring;
                }
                x = ix + 28.0;
                y += 24.0;
            }
            if let Some(line) = &not_for {
                ui.text(Rect::new(x, y, ix + iw - x, 16.0), line, &TextStyle::new(12.0, Color::white(0.75)).ellipsis());
                y += 16.0;
            }
        }

        if let Some(n) = &note {
            y += 16.0;
            let r = Rect::new(ix, y, iw, note_h);
            ui.rect(r, &BoxStyle::solid(Color::black(0.2)).radius(12.0).border(1.0, Color::white(0.2)));
            ui.text(Rect::new(r.x + 13.0, r.y + 12.0, r.w - 26.0, note_h - 24.0), n, &note_st);
        }
    });

    // the buttons stay at the foot; while the game has the profile open it only says so
    let right = card.right() - PAD;
    let primary = if s.how == How::Copy { t!("version.move.make_copy") } else { t!("version.move.switch") };
    let hit = if held {
        ui.text(Rect::new(ix, foot_y, iw - 120.0, 38.0), t!("version.close_game"), &TextStyle::new(13.0, Color::hex(0xffd59a)).ellipsis());
        btn_row(ui, right, foot_y, "mv.btn", &[(None, t!("version.move.cancel"), false)], false).map(|_| 0)
    } else {
        btn_row(ui, right, foot_y, "mv.btn", &[(None, t!("version.move.cancel"), false), (None, primary, true)], false)
    };
    match hit {
        Some(1) => Act::Go,
        Some(_) => Act::Cancel,
        None if ui.input.keys.contains(&Key::Escape) => Act::Cancel,
        None => Act::None,
    }
}

/// Board V3: the copy (or backup) going, with Stop.
fn progress(ui: &mut Ui, s: &MoveSheet, job: &SwitchJob) -> Act {
    let sz = ui.size();
    let iw = W - 2.0 * PAD;
    let h = PAD + 30.0 + 10.0 + 18.0 + 22.0 + 6.0 + 10.0 + 15.0 + 22.0 + 38.0 + 26.0;
    let top = s.top.unwrap_or(((sz.y - h) * 0.5).round()).min(sz.y - h - 16.0).max(36.0);
    let card = Rect::new(((sz.x - W) * 0.5).round(), top, W, h);
    modal_card(ui, card);
    ui.interact(Id::new("mv.card"), card);
    let ix = card.x + PAD;
    let mut y = card.y + PAD;
    let title = match job.how {
        How::Copy => words::copying_title(&job.from.name, &job.to),
        How::Backup => words::backing_up_title(&job.from.name),
    };
    ui.text(Rect::new(ix, y, iw, 30.0), &title, &TextStyle::new(23.0, WHITE).weight(600).ellipsis());
    y += 40.0;
    ui.text(Rect::new(ix, y, iw, 18.0), &words::only_read(&job.from.name), &TextStyle::new(15.0, Color::white(0.9)).ellipsis());
    y += 18.0 + 22.0;
    let (done, total) = job.progress();
    progress_bar(ui, Rect::new(ix, y, iw, 6.0), Some(if total > 0 { done as f32 / total as f32 } else { 0.0 }));
    y += 6.0 + 10.0;
    let small = TextStyle::new(12.0, Color::white(0.8));
    ui.text(Rect::new(ix, y, iw * 0.5, 15.0), &words::copied_of(&gb(done), &gb(total)), &small);
    if let Some(secs) = job.seconds_left() {
        ui.text(Rect::new(ix + iw * 0.5, y, iw * 0.5, 15.0), &words::time_left(secs), &small.align(Align::Right));
    }
    let stopping = job.stopping();
    let label = if stopping { t!("version.copying.stopping") } else { t!("version.copying.stop") };
    match btn_row(ui, card.right() - PAD, card.bottom() - 26.0 - 38.0, "mv.stop", &[(None, label, false)], false) {
        Some(_) if !stopping => Act::Stop,
        _ => Act::None,
    }
}
