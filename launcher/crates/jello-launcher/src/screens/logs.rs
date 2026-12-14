//! Logs: run picker, level filter with counts, search, Follow / Wrap, coloured lines.
use crate::data::{self, Level, LogLine};
use crate::launcher::{Launcher, Screen};
use crate::shell::{self, SidebarOpts, ToolbarClick, Wall};
use jello_ui::style;
use jello_ui::widgets::{self, ButtonKind, Tab, TabsLook};
use jello_ui::{Align, BoxStyle, Color, Ease, Id, Rect, TextStyle, Ui, vec2};

const WHITE: Color = Color::WHITE;

pub struct LogsState {
    pub run: usize,
    pub level: usize,
    pub query: String,
    pub follow: bool,
    pub wrap: bool,
    /// When the visible list was last rebuilt (run / filter change), for the per-line entrance.
    pub list_t0: f32,
    lines: Vec<LogLine>,
}

impl LogsState {
    pub fn new() -> Self {
        LogsState { run: 0, level: 0, query: String::new(), follow: true, wrap: false, list_t0: 0.0, lines: data::run_lines(0) }
    }
    fn set_run(&mut self, run: usize, now: f32) {
        self.run = run;
        self.level = 0;
        self.query.clear();
        self.lines = data::run_lines(run);
        self.list_t0 = now;
    }
}

fn level_color(l: Level) -> Color {
    match l {
        Level::Info => Color::rgba(120, 230, 190, 0.9),
        Level::Warn => Color::hex(0xffd08a),
        Level::Error => Color::hex(0xff8a80),
    }
}

fn level_name(l: Level) -> &'static str {
    match l {
        Level::Info => "INFO",
        Level::Warn => "WARN",
        Level::Error => "ERROR",
    }
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Flat);
    let mut go = None;
    let active = Some(if l.dev_nav { 5 } else { 0 });
    if let Some(i) = shell::sidebar(ui, &l.icons, &SidebarOpts { active, animate: false, new_profile: true, dev_nav: l.dev_nav }) {
        go = l.nav_target(i);
    }
    let (tb, click) = shell::toolbar(ui, &l.icons, false);
    if let ToolbarClick::Settings = click {
        go = Some(Screen::Settings);
    }
    shell::page_title(ui, "Logs", "What the game prints while it runs · Default · Jello 26.3");

    let sz = ui.size();
    let now = ui.time();
    let st = &mut l.logs;
    let running = st.run == 0;

    // ---- row 1: run picker + actions --------------------------------------------------------
    let dots = [(Color::hex(0x28c840), true), (Color::hex(0xff8a80), false), (Color::white(0.5), false)];
    let tabs: Vec<Tab> = data::RUN_LABELS.iter().zip(dots).map(|(n, d)| Tab { label: n, dot: Some(d), badge: None }).collect();
    if let Some(i) = widgets::pill_tabs(ui, Id::new("runs"), vec2(262.0, 96.0), &tabs, st.run, TabsLook::COMPACT) {
        st.set_run(i, now);
    }
    let mut x = sz.x - 20.0;
    let mut chip = |ui: &mut Ui, label: &str, kind: ButtonKind, id: &str| {
        let w = widgets::button_width(ui, label, 16.0);
        x -= w;
        let resp = widgets::button(ui, Id::new(id), Rect::new(x, 96.0, w, 40.0), label, kind);
        x -= 8.0;
        resp.clicked
    };
    if running {
        chip(ui, "Force quit", ButtonKind::Danger, "force");
    }
    chip(ui, "Show in folder", ButtonKind::Glass, "folder");
    let copy = chip(ui, "Copy all", ButtonKind::Glass, "copy");

    // ---- filtering ------------------------------------------------------------------------------
    let q = st.query.trim().to_lowercase();
    let count = |lv: Level| st.lines.iter().filter(|ln| ln.level == lv && !ln.cont).count();
    let total = st.lines.iter().filter(|ln| !ln.cont).count();
    let (warns, errs) = (count(Level::Warn), count(Level::Error));
    let shown: Vec<&LogLine> = st
        .lines
        .iter()
        .filter(|ln| match st.level {
            0 => true,
            1 => ln.level == Level::Warn,
            _ => ln.level == Level::Error,
        })
        .filter(|ln| q.is_empty() || format!("{} {}", ln.src, ln.msg).to_lowercase().contains(&q))
        .collect();
    if copy {
        let text: String = st.lines.iter().map(|ln| format!("{} {:5} {} {}\n", ln.time, if ln.cont { "" } else { level_name(ln.level) }, ln.src, ln.msg)).collect();
        ui.copy_to_clipboard(text);
    }

    // ---- row 2: level filter, search, follow, wrap ----------------------------------------------
    let badge = |n: usize, lv: Option<Level>| match lv {
        Some(Level::Error) if n > 0 => Color::rgba(255, 95, 87, 0.7),
        Some(Level::Warn) if n > 0 => Color::rgba(254, 188, 46, 0.55),
        _ => Color::white(0.18),
    };
    let lv_tabs = [
        Tab { label: "All", dot: None, badge: Some((total.to_string(), badge(total, None))) },
        Tab { label: "Warnings", dot: None, badge: Some((warns.to_string(), badge(warns, Some(Level::Warn)))) },
        Tab { label: "Errors", dot: None, badge: Some((errs.to_string(), badge(errs, Some(Level::Error)))) },
    ];
    let look = TabsLook { pad_x: 12.0, ..TabsLook::COMPACT };
    let lv_w = widgets::pill_tabs_width(ui, &lv_tabs, st.level, look);
    if let Some(i) = widgets::pill_tabs(ui, Id::new("levels"), vec2(262.0, 148.0), &lv_tabs, st.level, look) {
        st.level = i;
        st.list_t0 = now;
    }
    let wrap_w = widgets::button_width(ui, "Wrap lines", 16.0);
    let follow_w = 16.0 * 2.0 + 13.0 + 6.0 + ui.measure("Follow", &TextStyle::new(13.0, WHITE)).ceil();
    let wrap_r = Rect::new(sz.x - 20.0 - wrap_w, 148.0, wrap_w, 40.0);
    let follow_r = Rect::new(wrap_r.x - 10.0 - follow_w, 148.0, follow_w, 40.0);
    let search_x = 262.0 + lv_w + 10.0;
    let search = Rect::new(search_x, 148.0, (follow_r.x - 10.0 - search_x).max(80.0), 40.0);
    ui.rect(search, &style::glass(20.0));
    ui.icon(&l.icons.search, Rect::new(search.x + 15.0, search.y, 14.0, 40.0), 14.0, Color::white(0.8));
    let found = if q.is_empty() { String::new() } else { format!("{} found", shown.len()) };
    let fw = ui.measure(&found, &TextStyle::new(12.0, WHITE)).ceil();
    let fx = search.x + 15.0 + 14.0 + 8.0;
    let field = Rect::new(fx, search.y, (search.right() - 15.0 - fw - if fw > 0.0 { 8.0 } else { 0.0 }) - fx, 40.0);
    widgets::text_field(ui, Id::new("logsearch"), field, &mut st.query, "Find in log", &TextStyle::new(14.0, WHITE));
    ui.text(Rect::new(search.right() - 15.0 - fw, search.y, fw, 40.0), &found, &TextStyle::new(12.0, Color::white(0.75)).align(Align::Right));

    let kind = if st.follow { ButtonKind::GlassOn } else { ButtonKind::Glass };
    if widgets::button(ui, Id::new("follow"), follow_r, "", kind).clicked {
        st.follow = !st.follow;
    }
    ui.icon(&l.icons.follow, Rect::new(follow_r.x + 16.0, follow_r.y, 13.0, 40.0), 13.0, WHITE);
    ui.text(Rect::new(follow_r.x + 16.0 + 13.0 + 6.0, follow_r.y, follow_w, 40.0), "Follow", &TextStyle::new(13.0, WHITE));
    let kind = if st.wrap { ButtonKind::GlassOn } else { ButtonKind::Glass };
    if widgets::button(ui, Id::new("wrap"), wrap_r, "Wrap lines", kind).clicked {
        st.wrap = !st.wrap;
    }

    // ---- the log panel --------------------------------------------------------------------------
    let panel = Rect::new(262.0, 200.0, sz.x - 262.0 - 20.0, sz.y - 200.0 - 20.0);
    let xf = ui.rise(10.0, 0.0, 0.5, Ease::SPRING);
    let footer = data::run_footer(st.run, st.lines.len(), st.follow);
    let (list_t0, wrap, follow) = (st.list_t0, st.wrap, st.follow);
    let query = st.query.trim().to_string();
    let mono = |c: Color| TextStyle::new(12.5, c).mono();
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
                    let indent = if ln.cont { 24.0 } else { 0.0 };
                    ui.text_height(ln.msg, &mono(WHITE).wrap().top().line(20.0), msg_w - indent).1.max(20.0)
                } else {
                    20.0
                }
            })
            .collect();
        let content_h = 24.0 + heights.iter().sum::<f32>();
        let sid = Id::new("logscroll");
        if follow {
            widgets::scroll_to_end(ui, sid);
        }
        widgets::scroll_view(ui, sid, view, content_h, |ui, off| {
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
                        Level::Info => (Color::TRANSPARENT, None),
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
                    ui.text(line(cx, time_w + 2.0), ln.time, &mono(Color::white(0.42)));
                    cx += time_w + 12.0;
                    if !ln.cont {
                        ui.text(line(cx, lv_w), level_name(ln.level), &mono(level_color(ln.level)).weight(600));
                    }
                    cx += lv_w + 12.0;
                    ui.text(line(cx, src_w), ln.src, &mono(Color::rgba(140, 200, 255, 0.8)).ellipsis());
                    cx += src_w + 12.0;
                    let fg = match ln.level {
                        Level::Error => Color::hex(0xffb3ad),
                        Level::Warn => Color::hex(0xffe2b0),
                        Level::Info => Color::white(0.9),
                    };
                    let indent = if ln.cont { 24.0 } else { 0.0 };
                    let mr = Rect::new(cx + indent, y, msg_w - indent, h);
                    if wrap {
                        ui.text(mr, ln.msg, &mono(fg).wrap().top().line(20.0));
                    } else {
                        ui.text(mr, ln.msg, &mono(fg).ellipsis());
                    }
                });
                y += h;
            }
            if shown.is_empty() {
                let r = Rect::new(view.x, view.y + 12.0, view.w, 100.0);
                ui.text(r, &format!("Nothing matches “{query}”."), &TextStyle::new(14.0, Color::white(0.7)).align(Align::Center));
            }
        });
        let fy = panel.bottom() - 1.0 - 37.0;
        ui.rect(Rect::new(panel.x + 1.0, fy, panel.w - 2.0, 1.0), &BoxStyle::solid(Color::white(0.1)));
        ui.text(Rect::new(panel.x + 19.0, fy + 1.0, panel.w * 0.5, 36.0), &footer, &TextStyle::new(12.0, Color::white(0.72)));
        ui.text(Rect::new(panel.x + 19.0, fy + 1.0, panel.w - 38.0, 36.0), "Jello keeps the logs of your last 10 runs on this computer. Nothing is sent anywhere.", &TextStyle::new(12.0, Color::white(0.72)).align(Align::Right));
    });
    shell::window_chrome(ui, tb);
    go
}
