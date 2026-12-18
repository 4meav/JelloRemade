//! Accounts: the popup that opens from the sidebar's account card (list, switch, add), and the
//! account actions Settings > Accounts shares with it.
use crate::launcher::{Launcher, Notice, Screen};
use jello_auth::Account;
use jello_core::t;
use jello_ui::style::{self, BoxStyle};
use jello_ui::{Align, Color, Ease, Id, Rect, TextStyle, Ui, Xf, vec2};

const WHITE: Color = Color::WHITE;

/// Face and hair colours for an account without a skin: the same two-tone head the mock draws, picked from the uuid.
pub fn face(uuid: &str) -> (u32, u32) {
    const FACES: [(u32, u32); 5] = [(0xc99a74, 0x4a3222), (0xe0b48a, 0xf5c542), (0xb98363, 0x2a1c14), (0xd9a77f, 0x7a4a2a), (0xc08a69, 0x1c1c24)];
    let h = uuid.bytes().fold(0u32, |a, b| a.wrapping_mul(31).wrapping_add(b as u32));
    FACES[h as usize % FACES.len()]
}

/// A 34 px head: face colour with a hair band across the top (the mock's `inset 0 9px 0`).
pub fn head(ui: &mut Ui, r: Rect, uuid: &str) {
    let (f, h) = face(uuid);
    ui.rect(r, &BoxStyle::solid(Color::hex(f)).radius(8.0));
    ui.with_clip(Rect::new(r.x, r.y, r.w, r.h * 9.0 / 34.0), |ui| ui.rect(r, &BoxStyle::solid(Color::hex(h)).radius(8.0)));
}

impl Launcher {
    /// Make `id` the account that plays.
    pub fn select_account(&mut self, id: &str) {
        if let Some(Err(e)) = self.accounts.as_mut().map(|a| a.select(id)) {
            self.notice = Some(Notice { text: e.user_message(), error: true, sign_in: false });
        }
        self.network_account();
    }

    /// Sign out: forget the account and its saved sign-in.
    pub fn remove_account(&mut self, id: &str) {
        if let Some(Err(e)) = self.accounts.as_mut().map(|a| a.remove(id)) {
            self.notice = Some(Notice { text: e.user_message(), error: true, sign_in: false });
        }
        self.network_account();
    }
}

struct Row {
    /// None for the development account (cannot be switched).
    account: Option<Account>,
    name: String,
    uuid: String,
    sub: &'static str,
    on: bool,
}

fn rows(l: &Launcher) -> Vec<Row> {
    let mut v = Vec::new();
    if let Some(n) = &l.dev_offline {
        v.push(Row { account: None, name: n.clone(), uuid: n.clone(), sub: t!("accounts.offline_dev"), on: true });
    }
    if let Some(a) = &l.accounts {
        let sel = a.selected().map(|s| s.id.clone());
        for acc in a.list() {
            let on = l.dev_offline.is_none() && sel.as_deref() == Some(acc.id.as_str());
            v.push(Row { account: Some(acc.clone()), name: acc.name.clone(), uuid: acc.uuid.clone(), sub: t!("accounts.signed_in"), on });
        }
    }
    v
}

/// The popup, drawn above the screen. Returns the screen a click asks for.
pub fn overlay(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    ui.layer();
    let sz = ui.size();
    let list = rows(l);
    let n = list.len().max(1);

    // a click anywhere else closes it (the top strip stays free for the window buttons)
    if ui.interact(Id::new("acc.away"), Rect::new(0.0, 32.0, sz.x, sz.y - 32.0)).clicked {
        l.accounts_open = false;
    }

    let w = 300.0;
    let h = 10.0 + 29.0 + n as f32 * 52.0 - 2.0 + 13.0 + 52.0 + 32.0 + 10.0;
    let r = Rect::new(22.0, sz.y - 82.0 - h, w, h);
    // the panel itself takes presses, so a click on its empty parts is not "away"
    ui.interact(Id::new("acc.panel"), r);
    let t = ui.tween(Id::new("accountspop"), 1.0, 0.45, Ease::SPRING);
    let xf = Xf { origin: vec2(r.x, r.bottom()), scale: 0.96 + 0.04 * t, offset: vec2(0.0, 12.0 * (1.0 - t)), alpha: t.clamp(0.0, 1.0) };
    let mut go = None;
    let (mut pick, mut add, mut manage) = (None::<String>, false, false);
    ui.with_xf(xf, |ui| {
        ui.rect(r, &style::glass(22.0).shadow(20.0, 60.0, Color::rgba(0, 10, 25, 0.45)));
        let x = r.x + 10.0;
        let iw = w - 20.0;
        let mut y = r.y + 10.0;
        ui.text(Rect::new(x + 10.0, y + 6.0, iw, 15.0), t!("accounts.title"), &TextStyle::new(12.0, Color::white(0.7)).weight(600).spacing(0.5));
        y += 29.0;
        if list.is_empty() {
            let row = Rect::new(x, y, iw, 50.0);
            ui.rect(Rect::new(row.x + 10.0, row.y + 8.0, 34.0, 34.0), &BoxStyle::solid(Color::white(0.14)).radius(8.0));
            ui.text(Rect::new(row.x + 56.0, row.y + 8.0, iw - 90.0, 19.0), t!("accounts.none.title"), &TextStyle::new(15.0, WHITE).weight(500).ellipsis());
            ui.text(Rect::new(row.x + 56.0, row.y + 27.0, iw - 90.0, 16.0), t!("accounts.none.sub"), &TextStyle::new(12.0, Color::white(0.72)).ellipsis());
            y += 52.0;
        }
        for (i, a) in list.iter().enumerate() {
            let row = Rect::new(x, y, iw, 50.0);
            let id = Id::new("acc.row").with(i);
            let resp = ui.interact(id, row);
            let hv = ui.hover_t(id, resp.hovered && a.account.is_some() && !a.on);
            let bg = if a.on { 0.16 } else { 0.08 * hv };
            if bg > 0.0 {
                ui.rect(row, &BoxStyle::solid(Color::white(bg)).radius(14.0));
            }
            head(ui, Rect::new(row.x + 10.0, row.y + 8.0, 34.0, 34.0), &a.uuid);
            ui.text(Rect::new(row.x + 56.0, row.y + 8.0, iw - 90.0, 19.0), &a.name, &TextStyle::new(15.0, WHITE).weight(500).ellipsis());
            ui.text(Rect::new(row.x + 56.0, row.y + 27.0, iw - 90.0, 16.0), a.sub, &TextStyle::new(12.0, Color::white(0.72)).ellipsis());
            if a.on {
                ui.icon(&l.icons.check, Rect::new(row.right() - 36.0, row.y, 26.0, row.h), 15.0, WHITE);
            }
            if resp.clicked {
                match &a.account {
                    Some(acc) if !a.on => pick = Some(acc.id.clone()),
                    _ => {}
                }
            }
            y += 52.0;
        }
        y -= 2.0;
        ui.rect(Rect::new(x + 4.0, y + 6.0, iw - 8.0, 1.0), &BoxStyle::solid(Color::white(0.2)));
        y += 13.0;
        let row = Rect::new(x, y, iw, 52.0);
        let id = Id::new("acc.add");
        let resp = ui.interact(id, row);
        let hv = ui.hover_t(id, resp.hovered);
        ui.rect(row, &BoxStyle::solid(Color::white(0.08 * hv)).radius(14.0));
        let plus = Rect::new(row.x + 10.0, row.y + 9.0, 34.0, 34.0);
        ui.rect(plus, &BoxStyle::solid(Color::white(0.16)).radius(17.0));
        ui.text(plus, "+", &TextStyle::new(18.0, WHITE).align(Align::Center));
        ui.text(Rect::new(row.x + 56.0, row.y, iw - 66.0, row.h), t!("accounts.add"), &TextStyle::new(14.0, WHITE).ellipsis());
        add = resp.clicked;
        y += 52.0;
        let row = Rect::new(x, y, iw, 32.0);
        let id = Id::new("acc.manage");
        let resp = ui.interact(id, row);
        let hv = ui.hover_t(id, resp.hovered);
        ui.rect(row, &BoxStyle::solid(Color::white(0.08 * hv)).radius(12.0));
        ui.text(Rect::new(row.x + 10.0, row.y + 3.0, iw - 20.0, 24.0), t!("accounts.manage"), &TextStyle::new(14.0, Color::white(0.85)).ellipsis());
        manage = resp.clicked;
    });
    // pressing inside the popup must not count as "away": the rows above were drawn later, so they won the press
    if let Some(id) = pick {
        l.select_account(&id);
        l.accounts_open = false;
    }
    if add {
        let from = l.screen;
        l.enter_sign_in(from);
        go = Some(Screen::SignIn);
    }
    if manage {
        l.settings_ui.tab = 3;
        l.accounts_open = false;
        go = Some(Screen::Settings);
    }
    go
}
