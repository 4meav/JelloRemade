//! Settings: six tabs of rows (segmented controls, toggles, values).
use crate::data::{self, RowKind};
use crate::launcher::{Launcher, Screen};
use crate::shell::{self, SidebarOpts, ToolbarClick, Wall};
use jello_ui::style;
use jello_ui::widgets::{self, Tab, TabsLook};
use jello_ui::{Align, BoxStyle, Color, Ease, Id, Rect, TextStyle, Ui, vec2};

pub struct SettingsState {
    pub tab: usize,
    pub pages: Vec<Vec<data::Row>>,
    pub seg: Vec<Vec<usize>>,
    pub tog: Vec<Vec<bool>>,
}

impl SettingsState {
    pub fn new() -> Self {
        let pages = data::settings_pages();
        let seg = pages.iter().map(|p| p.iter().map(|r| if let RowKind::Seg(_, s) = r.kind { s } else { 0 }).collect()).collect();
        let tog = pages.iter().map(|p| p.iter().map(|r| matches!(r.kind, RowKind::Toggle(true))).collect()).collect();
        SettingsState { tab: 0, pages, seg, tog }
    }
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Flat);
    let mut go = None;
    if let Some(i) = shell::sidebar(ui, &l.icons, &SidebarOpts { active: None, animate: false, new_profile: true, dev_nav: l.dev_nav }) {
        go = l.nav_target(i);
    }
    let (tb, click) = shell::toolbar(ui, &l.icons, false);
    if let ToolbarClick::Settings = click {
        go = Some(Screen::Settings);
    }
    shell::page_title(ui, "Settings", "For the launcher and every profile. Changes save as you make them.");

    let st = &mut l.settings;
    let tabs: Vec<Tab> = data::SETTINGS_TABS.iter().map(|n| Tab::new(n)).collect();
    if let Some(i) = widgets::pill_tabs(ui, Id::new("stabs"), vec2(262.0, 96.0), &tabs, st.tab, TabsLook::SETTINGS) {
        st.tab = i;
    }

    let page = st.tab;
    let rows = st.pages[page].len();
    let h = 2.0 + 16.0 + rows as f32 * 61.0 - 1.0;
    let card = Rect::new(262.0, 152.0, 740.0, h);
    let xf = ui.rise(12.0, 0.0, 0.5, Ease::SPRING);
    ui.with_xf(xf, |ui| {
        ui.rect(card, &style::glass(24.0));
        let inner = card.pad(25.0, 9.0, 25.0, 9.0);
        for i in 0..rows {
            let r = Rect::new(inner.x, inner.y + i as f32 * 61.0, inner.w, 60.0);
            let row = &st.pages[page][i];
            let last = i == rows - 1;
            ui.text(Rect::new(r.x, r.y + 11.0, r.w * 0.6, 20.0), row.name, &TextStyle::new(15.0, Color::WHITE));
            ui.text(Rect::new(r.x, r.y + 33.0, r.w * 0.6, 16.0), row.hint, &TextStyle::new(12.0, Color::white(0.7)));
            if !last {
                ui.rect(Rect::new(r.x, r.y + 60.0, r.w, 1.0), &BoxStyle::solid(Color::white(0.12)));
            }
            let (right, cy) = (r.right(), r.y + 30.0);
            let id = Id::new("srow").with((page, i));
            match &row.kind {
                RowKind::Seg(opts, _) => {
                    let mut sel = st.seg[page][i];
                    if widgets::segmented(ui, id, right, cy, opts, &mut sel) {
                        st.seg[page][i] = sel;
                        if row.name == "Motion" {
                            ui.set_reduced_motion(sel == 1);
                        }
                    }
                }
                RowKind::Toggle(_) => {
                    let mut on = st.tog[page][i];
                    if widgets::toggle(ui, id, Rect::new(right - 40.0, cy - 11.0, 40.0, 22.0), &mut on) {
                        st.tog[page][i] = on;
                    }
                }
                RowKind::Text(v) => {
                    ui.text(r, v, &TextStyle::new(14.0, Color::white(0.85)).align(Align::Right));
                }
            }
        }
    });
    shell::window_chrome(ui, tb);
    go
}
