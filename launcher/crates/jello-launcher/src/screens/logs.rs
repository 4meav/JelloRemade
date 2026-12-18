//! Logs: run picker, level filter with counts, search, Follow / Wrap, coloured lines. Shows the live
//! run while the game runs and earlier runs from the run log index.
use crate::launcher::{self, Launcher, Screen};
use crate::timefmt;
use crate::shell::{self, Wall};
use jello_core::{Level, LevelCounts, RunLine, RunRecord, t};
use jello_ui::style;
use jello_ui::widgets::{self, ButtonKind, Tab, TabsLook};
use jello_ui::{Align, BoxStyle, Color, Ease, Id, Rect, TextStyle, Ui, vec2};

const WHITE: Color = Color::WHITE;

pub struct LogsState {
    /// Runs of the selected profile, newest first (from the index).
    pub runs: Vec<RunRecord>,
    /// Selected run id; `None` picks the newest.
    sel: Option<String>,
    /// First run shown in the picker (the picker pages when the runs do not fit).
    page: usize,
    pub level: usize,
    pub query: String,
    pub follow: bool,
    pub wrap: bool,
    /// When the visible list was last rebuilt (run / filter change), for the per-line entrance.
    pub list_t0: f32,
    /// Lines of a finished run, read from disk: (run id, lines).
    loaded: (String, Vec<RunLine>),
    /// Reload `runs` from the index at the next frame.
    pub dirty: bool,
}

impl LogsState {
    pub fn new() -> Self {
        LogsState { runs: Vec::new(), sel: None, page: 0, level: 0, query: String::new(), follow: true, wrap: false, list_t0: 0.0, loaded: (String::new(), Vec::new()), dirty: true }
    }
    /// A run just started: show it, following new lines.
    pub fn select_live(&mut self, run_id: String) {
        self.sel = Some(run_id);
        self.page = 0;
        self.level = 0;
        self.query.clear();
        self.follow = true;
        self.dirty = true;
    }
    pub fn reset_for_profile(&mut self) {
        self.sel = None;
        self.page = 0;
        self.level = 0;
        self.query.clear();
        self.dirty = true;
    }
    fn select(&mut self, id: &str, now: f32) {
        self.sel = Some(id.to_string());
        self.level = 0;
        self.query.clear();
        self.list_t0 = now;
    }
    fn selected_index(&self) -> Option<usize> {
        if self.runs.is_empty() {
            return None;
        }
        Some(self.sel.as_ref().and_then(|id| self.runs.iter().position(|r| &r.id == id)).unwrap_or(0))
    }
}

fn level_color(l: Level) -> Color {
    match l {
        Level::Info | Level::Debug => Color::rgba(120, 230, 190, 0.9),
        Level::Warn => Color::hex(0xffd08a),
        Level::Error => Color::hex(0xff8a80),
    }
}

fn level_name(l: Level) -> &'static str {
    l.as_str()
}

fn refresh(l: &mut Launcher) {
    l.logs.dirty = false;
    let pid = l.profiles.selected().id.clone();
    l.logs.runs = l.runlogs.list(&pid);
    ensure_loaded(l);
}

/// Read the selected run from disk unless it is the one in memory.
fn ensure_loaded(l: &mut Launcher) {
    let Some(i) = l.logs.selected_index() else { return };
    let rec = &l.logs.runs[i];
    let mine = l.play.as_ref().is_some_and(|p| p.run_id.as_deref() == Some(rec.id.as_str()));
    if !mine && l.logs.loaded.0 != rec.id {
        let lines = l.runlogs.read(&rec.profile_id, &rec.id).unwrap_or_default();
        l.logs.loaded = (rec.id.clone(), lines);
    }
}

fn footer(rec: Option<&RunRecord>, live: bool, n: usize, follow: bool, now_ms: i64) -> String {
    let Some(r) = rec else { return t!("logs.footer.no_runs").into() };
    // independent facts, joined with " · "
    let lines = t!("logs.footer.lines", count = n);
    if live {
        let time = timefmt::duration(now_ms - r.started_ms);
        let mut s = format!("{lines} · {}", t!("logs.footer.running", time = time));
        if follow {
            s.push_str(" · ");
            s.push_str(t!("logs.footer.following"));
        }
        return s;
    }
    let Some(ended) = r.ended_ms else { return format!("{lines} · {}", t!("logs.footer.unfinished")) };
    let time = timefmt::duration(ended - r.started_ms);
    if r.crashed {
        let mut s = t!("logs.footer.crashed", time = time);
        if r.crash_report.is_some() {
            s.push_str(" · ");
            s.push_str(t!("logs.footer.crash_report"));
        }
        if let Some(c) = &r.likely_cause {
            s.push_str(" · ");
            s.push_str(&t!("logs.footer.likely_cause", cause = c));
        }
        s
    } else if r.exit_code == Some(0) {
        t!("logs.footer.closed", time = time)
    } else {
        t!("logs.footer.stopped", time = time)
    }
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    if l.logs.dirty {
        refresh(l);
    }
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Flat);
    let active = Some(if l.dev_nav { 5 } else { 0 });
    let mut go = l.sidebar(ui, active, false, true);
    let (tb, to) = l.toolbar(ui, false);
    go = to.or(go);
    let sub = format!("{} · {} · Jello {}", t!("logs.subtitle"), l.selected_profile().name, l.selected_profile().version);
    shell::page_title(ui, t!("logs.title"), &sub);

    let sz = ui.size();
    let now = ui.time();
    let now_ms = timefmt::now_ms();
    let play_run = l.play.as_ref().and_then(|p| p.run_id.clone());
    let play_running = l.play.as_ref().is_some_and(|p| p.running());
    let pid = l.selected_profile().id.clone();

    // ---- row 1: run picker + actions --------------------------------------------------------
    let sel_i = l.logs.selected_index();
    let labels: Vec<String> = l.logs.runs.iter().map(|r| if play_run.as_deref() == Some(r.id.as_str()) { t!("logs.run.this").to_string() } else { timefmt::run_label(r.started_ms, now_ms) }).collect();
    let dot_of = |r: &RunRecord| -> (Color, bool) {
        if play_running && play_run.as_deref() == Some(r.id.as_str()) {
            (Color::hex(0x28c840), true)
        } else if r.crashed {
            (Color::hex(0xff8a80), false)
        } else {
            (Color::white(0.5), false)
        }
    };
    let sel_live = sel_i.is_some_and(|i| play_running && play_run.as_deref() == Some(l.logs.runs[i].id.as_str()));
    let sel_path = sel_i.map(|i| {
        let r = &l.logs.runs[i];
        match (&r.crash_report, r.crashed) {
            (Some(p), true) if p.exists() => p.clone(),
            _ => l.runlogs.file_of(&r.profile_id, &r.id),
        }
    });
    let mut x = sz.x - 20.0;
    let mut chip = |ui: &mut Ui, label: &str, kind: ButtonKind, id: &str| {
        let w = widgets::button_width(ui, label, 16.0);
        x -= w;
        let resp = widgets::button(ui, Id::new(id), Rect::new(x, 96.0, w, 40.0), label, kind);
        x -= 8.0;
        resp.clicked
    };
    if sel_live && chip(ui, t!("logs.force_quit"), ButtonKind::Danger, "force") {
        l.force_quit();
    }
    if chip(ui, t!("common.show_in_folder"), ButtonKind::Glass, "folder")
        && let Some(p) = &sel_path
    {
        launcher::show_in_folder(p);
    }
    let copy = chip(ui, t!("logs.copy_all"), ButtonKind::Glass, "copy");
    let avail = (x - 262.0 - 4.0).max(100.0);

    let look = TabsLook::COMPACT;
    let page = l.logs.page.min(labels.len().saturating_sub(1));
    let dots: Vec<(Color, bool)> = l.logs.runs.iter().map(dot_of).collect();
    let all_tabs: Vec<Tab> = labels.iter().zip(&dots).map(|(n, d)| Tab { label: n, dot: Some(*d), badge: None }).collect();
    // as many tabs as fit, leaving room for the pager when the runs do not all fit
    let mut n = all_tabs.len() - page.min(all_tabs.len());
    let pager_w = 2.0 * 34.0;
    while n > 1 {
        let w = widgets::pill_tabs_width(ui, &all_tabs[page..page + n], usize::MAX, look);
        let need = if n < all_tabs.len() - page || page > 0 { pager_w } else { 0.0 };
        if w + need <= avail {
            break;
        }
        n -= 1;
    }
    let mut picked = None;
    if !all_tabs.is_empty() {
        let view = &all_tabs[page..page + n];
        let local = sel_i.and_then(|i| i.checked_sub(page)).filter(|i| *i < n).unwrap_or(usize::MAX);
        picked = widgets::pill_tabs(ui, Id::new("runs"), vec2(262.0, 96.0), view, local, look).map(|i| i + page);
        let w = widgets::pill_tabs_width(ui, view, local, look);
        let mut px = 262.0 + w + 8.0;
        let can_back = page > 0;
        let can_fwd = page + n < all_tabs.len();
        if can_back || can_fwd {
            for (k, (glyph, on)) in [("‹", can_back), ("›", can_fwd)].into_iter().enumerate() {
                let r = Rect::new(px + k as f32 * 34.0, 101.0, 30.0, 30.0);
                if on && widgets::button(ui, Id::new("runpage").with(k), r, glyph, ButtonKind::Glass).clicked {
                    l.logs.page = if k == 0 { page.saturating_sub(1) } else { page + 1 };
                }
                if !on {
                    ui.text(r, glyph, &TextStyle::new(16.0, Color::white(0.3)).align(Align::Center));
                }
            }
            px += pager_w;
        }
        let _ = px;
    }
    if let Some(i) = picked {
        let id = l.logs.runs[i].id.clone();
        l.logs.select(&id, now);
        ensure_loaded(l);
    }
    if play_running {
        ui.request_frame_in(1.0);
    }

    // ---- which lines ------------------------------------------------------------------------------
    let sel_i = l.logs.selected_index();
    let st = &mut l.logs;
    let rec = sel_i.map(|i| &st.runs[i]);
    let live_run = rec.is_some_and(|r| play_run.as_deref() == Some(r.id.as_str()));
    let lines: &[RunLine] = match (&l.play, rec) {
        (Some(p), Some(r)) if p.run_id.as_deref() == Some(r.id.as_str()) => &p.lines,
        (_, Some(r)) if st.loaded.0 == r.id => &st.loaded.1,
        _ => &[],
    };
    let counts = LevelCounts::of(lines);
    let q = st.query.trim().to_lowercase();
    let shown: Vec<&RunLine> = lines
        .iter()
        .filter(|ln| match st.level {
            0 => true,
            1 => ln.level == Level::Warn,
            _ => ln.level == Level::Error,
        })
        .filter(|ln| q.is_empty() || ln.matches(&q))
        .collect();
    if copy {
        let text: String = lines.iter().map(|ln| ln.to_text() + "\n").collect();
        ui.copy_to_clipboard(text);
    }

    // ---- row 2: level filter, search, follow, wrap ----------------------------------------------
    let badge = |n: usize, lv: Option<Level>| match lv {
        Some(Level::Error) if n > 0 => Color::rgba(255, 95, 87, 0.7),
        Some(Level::Warn) if n > 0 => Color::rgba(254, 188, 46, 0.55),
        _ => Color::white(0.18),
    };
    let lv_tabs = [
        Tab { label: t!("logs.level.all"), dot: None, badge: Some((counts.all.to_string(), badge(counts.all, None))) },
        Tab { label: t!("logs.level.warnings"), dot: None, badge: Some((counts.warnings.to_string(), badge(counts.warnings, Some(Level::Warn)))) },
        Tab { label: t!("logs.level.errors"), dot: None, badge: Some((counts.errors.to_string(), badge(counts.errors, Some(Level::Error)))) },
    ];
    let look = TabsLook { pad_x: 12.0, ..TabsLook::COMPACT };
    let lv_w = widgets::pill_tabs_width(ui, &lv_tabs, st.level, look);
    if let Some(i) = widgets::pill_tabs(ui, Id::new("levels"), vec2(262.0, 148.0), &lv_tabs, st.level, look) {
        st.level = i;
        st.list_t0 = now;
    }
    let (wrap_label, follow_label) = (t!("logs.wrap"), t!("logs.follow"));
    let wrap_w = widgets::button_width(ui, wrap_label, 16.0);
    let follow_w = 16.0 * 2.0 + 13.0 + 6.0 + ui.measure(follow_label, &TextStyle::new(13.0, WHITE)).ceil();
    let wrap_r = Rect::new(sz.x - 20.0 - wrap_w, 148.0, wrap_w, 40.0);
    let follow_r = Rect::new(wrap_r.x - 10.0 - follow_w, 148.0, follow_w, 40.0);
    let search_x = 262.0 + lv_w + 10.0;
    let search = Rect::new(search_x, 148.0, (follow_r.x - 10.0 - search_x).max(80.0), 40.0);
    ui.rect(search, &style::glass(20.0));
    ui.icon(&l.icons.search, Rect::new(search.x + 15.0, search.y, 14.0, 40.0), 14.0, Color::white(0.8));
    let found = if q.is_empty() { String::new() } else { t!("logs.found", count = shown.len()) };
    let fw = ui.measure(&found, &TextStyle::new(12.0, WHITE)).ceil();
    let fx = search.x + 15.0 + 14.0 + 8.0;
    let field = Rect::new(fx, search.y, (search.right() - 15.0 - fw - if fw > 0.0 { 8.0 } else { 0.0 }) - fx, 40.0);
    widgets::text_field(ui, Id::new("logsearch"), field, &mut st.query, t!("logs.search"), &TextStyle::new(14.0, WHITE));
    ui.text(Rect::new(search.right() - 15.0 - fw, search.y, fw, 40.0), &found, &TextStyle::new(12.0, Color::white(0.75)).align(Align::Right));

    let kind = if st.follow { ButtonKind::GlassOn } else { ButtonKind::Glass };
    if widgets::button(ui, Id::new("follow"), follow_r, "", kind).clicked {
        st.follow = !st.follow;
    }
    ui.icon(&l.icons.follow, Rect::new(follow_r.x + 16.0, follow_r.y, 13.0, 40.0), 13.0, WHITE);
    ui.text(Rect::new(follow_r.x + 16.0 + 13.0 + 6.0, follow_r.y, follow_w, 40.0), follow_label, &TextStyle::new(13.0, WHITE));
    let kind = if st.wrap { ButtonKind::GlassOn } else { ButtonKind::Glass };
    if widgets::button(ui, Id::new("wrap"), wrap_r, wrap_label, kind).clicked {
        st.wrap = !st.wrap;
    }

    // ---- the log panel --------------------------------------------------------------------------
    let panel = Rect::new(262.0, 200.0, sz.x - 262.0 - 20.0, sz.y - 200.0 - 20.0);
    let xf = ui.rise(10.0, 0.0, 0.5, Ease::SPRING);
    let foot = footer(rec, live_run && play_running, lines.len(), st.follow, now_ms);
    let (list_t0, wrap, follow) = (st.list_t0, st.wrap, st.follow && live_run && play_running);
    let query = st.query.trim().to_string();
    let no_runs = rec.is_none();
    let mono = |c: Color| TextStyle::new(12.5, c).mono();
    let scroll_id = Id::new("logscroll").with(rec.map(|r| r.id.as_str()).unwrap_or(""));
    ui.with_xf(xf, |ui| {
        ui.rect(panel, &style::dark_panel(24.0));
        let view = Rect::new(panel.x + 1.0, panel.y + 1.0, panel.w - 2.0, panel.h - 2.0 - 37.0);
        let time_w = ui.measure("21:14:02", &mono(WHITE));
        let (lv_w, src_w) = (44.0, 130.0);
        let msg_x = 18.0 + time_w + 12.0 + lv_w + 12.0 + src_w + 12.0;
        let msg_w = (view.w - msg_x - 18.0 - 14.0).max(40.0);
        let heights: Vec<f32> = shown
            .iter()
            .map(|ln| {
                if wrap {
                    let indent = if ln.continuation { 24.0 } else { 0.0 };
                    ui.text_height(&ln.message, &mono(WHITE).wrap().top().line(20.0), msg_w - indent).1.max(20.0)
                } else {
                    20.0
                }
            })
            .collect();
        let content_h = 24.0 + heights.iter().sum::<f32>();
        if follow {
            widgets::scroll_to_end(ui, scroll_id);
        }
        widgets::scroll_view(ui, scroll_id, view, content_h, |ui, off| {
            let mut y = view.y + 12.0 - off;
            for (i, ln) in shown.iter().enumerate() {
                let h = heights[i];
                if y + h < view.y || y > view.bottom() {
                    y += h;
                    continue;
                }
                let xf = ui.rise_since(list_t0, 10.0, i.min(14) as f32 * 0.03, 0.35, Ease::SPRING);
                ui.with_xf(xf, |ui| {
                    let row = Rect::new(view.x, y, view.w, h);
                    let (bg, edge) = match ln.level {
                        Level::Error => (Color::rgba(255, 80, 70, 0.12), Some(Color::hex(0xff5f57))),
                        Level::Warn => (Color::rgba(254, 188, 46, 0.07), Some(Color::hex(0xfebc2e))),
                        _ => (Color::TRANSPARENT, None),
                    };
                    if bg.0[3] > 0.0 {
                        ui.rect(row, &BoxStyle::solid(bg));
                    }
                    if let Some(e) = edge {
                        ui.rect(Rect::new(row.x, row.y, 2.0, h), &BoxStyle::solid(e));
                    }
                    // columns start after the 2 px left border + 18 px padding... the mock pads inside the border
                    let mut cx = row.x + 2.0 + 18.0 - 2.0;
                    let line = |cx: f32, w: f32| Rect::new(cx, y, w, 20.0);
                    ui.text(line(cx, time_w + 2.0), &ln.time, &mono(Color::white(0.42)));
                    cx += time_w + 12.0;
                    if !ln.continuation {
                        ui.text(line(cx, lv_w), level_name(ln.level), &mono(level_color(ln.level)).weight(600));
                    }
                    cx += lv_w + 12.0;
                    ui.text(line(cx, src_w), &ln.source, &mono(Color::rgba(140, 200, 255, 0.8)).ellipsis());
                    cx += src_w + 12.0;
                    let fg = match ln.level {
                        Level::Error => Color::hex(0xffb3ad),
                        Level::Warn => Color::hex(0xffe2b0),
                        _ => Color::white(0.9),
                    };
                    let indent = if ln.continuation { 24.0 } else { 0.0 };
                    let mr = Rect::new(cx + indent, y, msg_w - indent, h);
                    if wrap {
                        ui.text(mr, &ln.message, &mono(fg).wrap().top().line(20.0));
                    } else {
                        ui.text(mr, &ln.message, &mono(fg).ellipsis());
                    }
                });
                y += h;
            }
            if shown.is_empty() {
                let r = Rect::new(view.x, view.y + 12.0, view.w, 100.0);
                let msg = if no_runs {
                    t!("logs.empty.no_runs").to_string()
                } else if query.is_empty() {
                    t!("logs.empty.nothing").to_string()
                } else {
                    t!("logs.empty.no_match", query = query)
                };
                ui.text(r, &msg, &TextStyle::new(14.0, Color::white(0.7)).align(Align::Center));
            }
        });
        let fy = panel.bottom() - 1.0 - 37.0;
        ui.rect(Rect::new(panel.x + 1.0, fy, panel.w - 2.0, 1.0), &BoxStyle::solid(Color::white(0.1)));
        let note = t!("logs.note");
        let fs = TextStyle::new(12.0, Color::white(0.72));
        let nw = ui.measure(note, &fs).ceil();
        ui.text(Rect::new(panel.x + 19.0, fy + 1.0, (panel.w - 38.0 - nw - 24.0).max(120.0), 36.0), &foot, &fs.ellipsis());
        ui.text(Rect::new(panel.x + 19.0, fy + 1.0, panel.w - 38.0, 36.0), note, &fs.align(Align::Right));
    });
    let _ = pid;
    shell::window_chrome(ui, tb);
    go
}
