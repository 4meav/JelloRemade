//! What every screen shares: wallpaper, sidebar, toolbar pill and window chrome.
use crate::assets::Assets;
use crate::data;
use jello_core::t;
use crate::icons::Icons;
use jello_ui::style::{self, BoxStyle};
use jello_ui::widgets;
use jello_ui::{Align, Color, Ease, Id, Image, Platform, Rect, TextStyle, Ui, Xf, chrome};

const WHITE: Color = Color::WHITE;

pub enum Wall {
    /// Three layers following the mouse; `d` is the pointer offset from the window centre (-0.5..0.5).
    Parallax(f32),
    /// The same layers centred, with the flat shade the Settings and Logs mocks use.
    Flat,
    /// Centred layers under a plain dark shade of this alpha (the Sign-in mock uses 0.18).
    /// (S4: the Updates mock uses 0.45.)
    Shade(f32),
    /// Blurred under a shade: behind the white Jello Network sheets and Media.
    Blurred,
}

/// Draw the wallpaper into the backdrop (the thing glass panels blur).
pub fn wallpaper(ui: &mut Ui, a: &Assets, wall: Wall) {
    let s = ui.size();
    // wide enough that the foreground layer can shift 230 px either way without showing an edge
    let ih = s.y.max((s.x + 460.0) * 1080.0 / 3840.0);
    let iw = ih * 3840.0 / 1080.0;
    let center = -(iw - s.x) / 2.0;
    let ks = [120.0, 260.0, 460.0];
    let d = if let Wall::Parallax(d) = wall { d } else { 0.0 };
    ui.backdrop(|ui| {
        for (i, img) in a.layers.iter().enumerate() {
            let x = (center - d * ks[i]).round();
            ui.image_fit(*img, Rect::new(x, ((s.y - ih) * 0.5).round(), iw, ih));
        }
        let full = Rect::new(0.0, 0.0, s.x, s.y);
        match wall {
            Wall::Parallax(_) => ui.rect(full, &BoxStyle::gradient3(180.0, Color::rgba(0, 20, 30, 0.10), 0.45, Color::rgba(0, 20, 30, 0.0), Color::rgba(0, 18, 30, 0.45))),
            Wall::Flat => ui.rect(full, &BoxStyle::solid(Color::rgba(4, 22, 32, 0.3))),
            Wall::Shade(a) => ui.rect(full, &BoxStyle::solid(Color::rgba(4, 22, 32, a))),
            Wall::Blurred => {}
        }
    });
    if matches!(wall, Wall::Blurred) {
        let full = Rect::new(0.0, 0.0, s.x, s.y);
        ui.rect(full, &BoxStyle::gradient(180.0, Color::rgba(0, 20, 34, 0.30), Color::rgba(0, 18, 32, 0.55)).backdrop(1.0));
    }
}

pub struct SidebarProfile {
    pub name: String,
    /// On the right: the client, or with profiles on different Minecraft versions, the version (board V8).
    pub mode: String,
    pub dot: u32,
    pub selected: bool,
}

/// What the sidebar shows that is not fixed chrome.
pub struct SidebarData {
    pub profiles: Vec<SidebarProfile>,
    pub account: String,
    pub account_sub: String,
    /// The number on the Friends row (0 hides it).
    pub friends_badge: usize,
}

#[derive(Default)]
pub struct SidebarClick {
    /// Nav row clicked.
    pub nav: Option<usize>,
    /// Profile row clicked (index into `SidebarData::profiles`).
    pub profile: Option<usize>,
    /// The account card at the bottom was clicked (opens the accounts popup).
    pub account: bool,
    /// The pencil on a profile row was clicked (index into `SidebarData::profiles`).
    pub edit: Option<usize>,
    /// "+ New profile" was clicked.
    pub new_profile: bool,
}

pub struct SidebarOpts<'a> {
    /// Highlighted nav row.
    pub active: Option<usize>,
    pub animate: bool,
    /// Show the "+ New profile" row (the shared shell has it, the Play mock does not).
    pub new_profile: bool,
    pub dev_nav: bool,
    pub data: &'a SidebarData,
    /// The Jello icon mark beside "Jello Launcher", once the assets are loaded.
    pub mark: Option<Image>,
    /// Scroll the selected profile into view (it changed since the last frame).
    pub reveal: bool,
}

/// A nav row's label by its number.
fn nav_name(i: usize) -> &'static str {
    match i {
        0..5 => data::nav(i),
        5 => t!("nav.logs"),
        _ => data::nav_network(i - data::NAV_NETWORK_FIRST).unwrap_or(""),
    }
}

/// The glass sidebar. Returns the nav row or profile row that was clicked, if any.
pub fn sidebar(ui: &mut Ui, ic: &Icons, o: &SidebarOpts, mut head: impl FnMut(&mut Ui, Rect) -> bool) -> SidebarClick {
    let sz = ui.size();
    let rect = Rect::new(10.0, 10.0, 232.0, sz.y - 20.0);
    let xf = if o.animate { ui.side(24.0, 0.05, 0.6, Ease::OUT) } else { Xf::IDENTITY };
    let mut clicked = SidebarClick::default();
    let mac = ui.platform == Platform::Mac;
    ui.with_xf(xf, |ui| {
        ui.rect(rect, &style::glass(24.0));
        let (x, w) = (rect.x + 13.0, 206.0);
        let mut y = rect.y + 17.0;
        if mac {
            y += 28.0; // room for the traffic lights, which live in the window chrome layer
        } else {
            let slot = Rect::new(x + 8.0, y, 16.0, 16.0);
            match o.mark {
                Some(mark) => ui.image(mark, slot, [0.0, 0.0, 1.0, 1.0], WHITE, 3.0),
                None => ui.rect(slot, &BoxStyle::gradient(135.0, Color::hex(0x7cc0ff), Color::hex(0x2f6fd6)).radius(4.0).highlight(0.5, 0.0)),
            }
            ui.text(Rect::new(x + 32.0, y, w, 16.0), "Jello Launcher", &TextStyle::new(12.0, Color::white(0.78)));
            y += 36.0;
        }
        let top: Vec<usize> = data::NAV_TOP.iter().copied().chain(o.dev_nav.then_some(5)).collect();
        for (k, &i) in top.iter().enumerate() {
            let r = Rect::new(x, y + k as f32 * 38.0, w, 38.0);
            if widgets::nav_item(ui, Id::new("nav").with(i), r, &ic.nav[i], nav_name(i), o.active == Some(i)) {
                clicked.nav = Some(i);
            }
        }
        y += top.len() as f32 * 38.0;
        let section = TextStyle::new(11.0, Color::white(0.62)).weight(600).spacing(0.6);
        // short windows close up the headings so the profiles keep some room
        let tight = rect.h < 700.0;
        let row_h = if tight { 34.0 } else { 38.0 };
        let gap = if tight { 8.0 } else { 18.0 };
        ui.text(Rect::new(x + 12.0, y + gap, w, 15.0), "ORBIT", &section);
        y += gap + 15.0 + 6.0;
        for (k, &i) in data::NAV_ORBIT.iter().enumerate() {
            let r = Rect::new(x, y + k as f32 * row_h, w, row_h);
            let icon = if i >= data::NAV_NETWORK_FIRST { &ic.network[i - data::NAV_NETWORK_FIRST] } else { &ic.nav[i] };
            if widgets::nav_item(ui, Id::new("nav").with(i), r, icon, nav_name(i), o.active == Some(i)) {
                clicked.nav = Some(i);
            }
            if i == data::NAV_NETWORK_FIRST && o.data.friends_badge > 0 {
                let b = Rect::new(r.right() - 32.0, r.y + (row_h - 20.0) * 0.5, 20.0, 20.0);
                ui.rect(b, &BoxStyle::solid(Color::hex(0x3d99f6)).radius(10.0));
                ui.text(b, &o.data.friends_badge.min(99).to_string(), &TextStyle::new(11.0, WHITE).weight(600).align(Align::Center));
            }
        }
        y += data::NAV_ORBIT.len() as f32 * row_h;
        ui.text(Rect::new(x + 12.0, y + gap, w, 15.0), t!("nav.section.profiles"), &section);
        y += gap + 15.0 + 8.0;
        let card_top = rect.bottom() - 17.0 - 55.0;
        let rows = o.data.profiles.len() + usize::from(o.new_profile);
        // the profiles scroll between their heading and the account card when they don't all fit there; the view
        // reaches into the sidebar's right margin, so its scroll bar sits beside the rows and the names keep their room
        let area = Rect::new(x, y, w + 13.0, (card_top - 8.0 - y).max(0.0));
        let content_h = rows as f32 * 34.0;
        let sid = Id::new("sb.profiles");
        if let Some(i) = o.reveal.then(|| o.data.profiles.iter().position(|p| p.selected)).flatten() {
            widgets::scroll_reveal(ui, sid, i as f32 * 34.0, (i + 1) as f32 * 34.0, area.h);
        }
        widgets::scroll_view(ui, sid, area, content_h, |ui, off| {
            for (i, p) in o.data.profiles.iter().enumerate() {
                let r = Rect::new(x, y + i as f32 * 34.0 - off, w, 34.0);
                if r.bottom() <= area.y || r.y >= area.bottom() {
                    continue;
                }
                let id = Id::new("profile").with(i);
                let resp = ui.interact(id, r);
                let h = ui.hover_t(id, resp.hovered && !p.selected);
                if p.selected {
                    ui.rect(r, &BoxStyle::solid(Color::white(0.12)).radius(11.0));
                } else if h > 0.0 {
                    ui.rect(r, &BoxStyle::solid(Color::white(0.07 * h)).radius(11.0));
                }
                ui.rect(Rect::new(r.x + 12.0, r.y + 12.5, 9.0, 9.0), &BoxStyle::solid(Color::hex(p.dot)).radius(4.5));
                // the name gives way to a longer label ("Legit 26.4.1")
                let label_w = ui.measure(&p.mode, &TextStyle::new(12.0, WHITE)).ceil();
                ui.text(Rect::new(r.x + 32.0, r.y, (w - 60.0 - 28.0).min(w - 52.0 - label_w), r.h), &p.name, &TextStyle::new(14.0, WHITE).ellipsis());
                if resp.hovered {
                    // the mode label gives way to a pencil that opens the profile editor
                    let b = Rect::new(r.right() - 12.0 - 24.0, r.y + 5.0, 24.0, 24.0);
                    let pid = id.with("edit");
                    let pr = ui.interact(pid, b);
                    let ph = ui.hover_t(pid, pr.hovered);
                    ui.rect(b, &BoxStyle::solid(Color::white(0.16 * ph)).radius(12.0));
                    ui.icon(&ic.pencil, b, 14.0, Color::white(0.7 + 0.3 * ph));
                    if pr.clicked {
                        clicked.edit = Some(i);
                        continue;
                    }
                } else {
                    ui.text(Rect::new(r.x, r.y, w - 12.0, r.h), &p.mode, &TextStyle::new(12.0, Color::white(0.62)).align(Align::Right));
                }
                if resp.clicked {
                    clicked.profile = Some(i);
                }
            }
            if o.new_profile {
                let r = Rect::new(x, y + o.data.profiles.len() as f32 * 34.0 - off, w, 34.0);
                let id = Id::new("new-profile");
                let resp = ui.interact(id, r);
                let h = ui.hover_t(id, resp.hovered);
                ui.rect(r, &BoxStyle::solid(Color::white(0.07 * h)).radius(11.0));
                ui.text(Rect::new(r.x + 12.0, r.y, w, r.h), t!("nav.new_profile"), &TextStyle::new(14.0, Color::white(0.75 + 0.2 * h)));
                clicked.new_profile = resp.clicked;
            }
        });
        // account card
        let card = Rect::new(x, rect.bottom() - 17.0 - 55.0, w, 55.0);
        let card_resp = ui.interact(Id::new("accountcard"), card);
        let card_h = ui.hover_t(Id::new("accountcard"), card_resp.hovered);
        ui.rect(card, &BoxStyle::solid(Color::white(0.10 + 0.05 * card_h)).radius(14.0));
        clicked.account = card_resp.clicked;
        let av = Rect::new(card.x + 10.0, card.y + 11.5, 32.0, 32.0);
        if !head(ui, av) {
            ui.rect(av, &BoxStyle::solid(Color::hex(0xc99a74)).radius(8.0));
            ui.with_clip(Rect::new(av.x, av.y, 32.0, 9.0), |ui| ui.rect(av, &BoxStyle::solid(Color::hex(0x4a3222)).radius(8.0)));
        }
        ui.text(Rect::new(card.x + 52.0, card.y + 10.0, 120.0, 19.0), &o.data.account, &TextStyle::new(14.0, WHITE).weight(500).ellipsis());
        ui.text(Rect::new(card.x + 52.0, card.y + 29.0, 120.0, 16.0), &o.data.account_sub, &TextStyle::new(12.0, Color::white(0.7)).ellipsis());
        ui.icon(&ic.chevron_updown, Rect::new(card.right() - 10.0 - 14.0, card.y, 14.0, card.h), 14.0, Color::white(0.75));
    });
    clicked
}

pub enum ToolbarClick {
    None,
    /// The "Jello 26.3" part: opens the version menu.
    Version,
    News,
    Settings,
}

/// The "Jello 26.3 | bell | gear" pill. Returns its rect so the window chrome can leave it clickable.
/// Where [`toolbar`] draws itself for `label`.
pub fn toolbar_rect(ui: &mut Ui, label: &str) -> Rect {
    let sz = ui.size();
    let tw = ui.measure(label, &TextStyle::new(14.0, WHITE).weight(500)).ceil();
    let (top, right) = match ui.platform {
        Platform::Mac => (18.0, 20.0),
        Platform::Linux => (10.0, 138.0),
        Platform::Windows => (10.0, 152.0),
    };
    let w = 2.0 + 16.0 + tw + 4.0 + 12.0 + 4.0 + 17.0 + 4.0 + 30.0 + 4.0 + 30.0 + 6.0;
    Rect::new(sz.x - right - w, top, w, 40.0)
}

/// The version pill with the bell and gear. `dot`: a new version waits (a blue dot on the bell).
pub fn toolbar(ui: &mut Ui, ic: &Icons, animate: bool, label: &str, dot: bool) -> (Rect, ToolbarClick) {
    let ts = TextStyle::new(14.0, WHITE).weight(500);
    let tw = ui.measure(label, &ts).ceil();
    let r = toolbar_rect(ui, label);
    let xf = if animate { ui.pop(r.center(), 0.15, 0.65) } else { Xf::IDENTITY };
    let mut click = ToolbarClick::None;
    ui.with_xf(xf, |ui| {
        ui.rect(r, &style::glass(20.0));
        // the version and its arrow are one button that opens the version menu
        let vr = Rect::new(r.x + 5.0, r.y + 5.0, 12.0 + tw + 4.0 + 12.0 + 8.0, 30.0);
        let vid = Id::new("toolbar.version");
        let vresp = ui.interact(vid, vr);
        let vh = ui.hover_t(vid, vresp.hovered);
        ui.rect(vr, &BoxStyle::solid(Color::white(0.14 * vh)).radius(15.0));
        if vresp.clicked {
            click = ToolbarClick::Version;
        }
        let mut x = r.x + 17.0;
        ui.text(Rect::new(x, r.y, tw + 2.0, r.h), label, &ts);
        x += tw + 4.0;
        ui.icon(&ic.chevron_down, Rect::new(x, r.y, 12.0, r.h), 12.0, WHITE);
        x += 12.0 + 4.0 + 8.0;
        ui.rect(Rect::new(x, r.y + 10.0, 1.0, 20.0), &BoxStyle::solid(Color::white(0.3)));
        x += 1.0 + 8.0 + 4.0;
        for (i, icon) in [&ic.bell, &ic.cog].into_iter().enumerate() {
            let b = Rect::new(x + i as f32 * 34.0, r.y + 5.0, 30.0, 30.0);
            let id = Id::new("toolbar").with(i);
            let resp = ui.interact(id, b);
            let h = ui.hover_t(id, resp.hovered);
            ui.rect(b, &BoxStyle::solid(Color::white(0.14 * h)).radius(15.0));
            ui.icon(icon, b, 17.0, WHITE);
            if i == 0 && dot {
                let d = Rect::new(b.center().x + 3.0, b.y + 5.0, 8.0, 8.0);
                ui.rect(d, &BoxStyle::solid(Color::hex(0x3d99f6)).radius(4.0).border(1.0, Color::white(0.9)));
            }
            if resp.clicked {
                click = if i == 0 { ToolbarClick::News } else { ToolbarClick::Settings };
            }
        }
    });
    (r, click)
}

/// Caption buttons / traffic lights and the draggable title areas. Call last, after the screen.
pub fn window_chrome(ui: &mut Ui, toolbar: Rect) {
    let sz = ui.size();
    ui.layer();
    match ui.platform {
        Platform::Windows => chrome::caption_buttons(ui),
        Platform::Mac => chrome::traffic_lights(ui, 30.0, 28.0),
        Platform::Linux => chrome::linux_buttons(ui),
    }
    chrome::drag_region(ui, Rect::new(0.0, 0.0, sz.x - 138.0, 10.0));
    chrome::drag_region(ui, Rect::new(10.0, 10.0, 232.0, 52.0));
    chrome::drag_region(ui, Rect::new(242.0, 10.0, (toolbar.x - 242.0).max(0.0), 40.0));
}

/// Page title block used by Settings and Logs (30 px title with a 14 px subtitle).
pub fn page_title(ui: &mut Ui, title: &str, sub: &str) {
    ui.text(Rect::new(266.0, 20.0, 700.0, 40.0), title, &TextStyle::new(30.0, WHITE).weight(600));
    ui.text(Rect::new(266.0, 62.0, 900.0, 19.0), sub, &TextStyle::new(14.0, Color::white(0.8)));
}
