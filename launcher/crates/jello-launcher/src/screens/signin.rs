//! Sign in: the Welcome card, and beside it the device code and what happens after.
//!
//! The flow runs on the backend runtime (`backend::sign_in`): ask Microsoft for a code, show it,
//! poll until the user finishes on microsoft.com/link, then save the account. Cancel drops the task.
use crate::backend::{self, SignEv, SignInHandle, SignInJob};
use crate::launcher::{Launcher, Screen};
use crate::shell::{self, Wall};
use jello_auth::{Account, AuthError};
use jello_core::t;
use jello_ui::style::{self, BoxStyle};
use jello_ui::{Align, Color, Ease, Id, Rect, TextStyle, Ui, Xf, vec2};
use std::time::{Duration, Instant};

const WHITE: Color = Color::WHITE;
/// How long "You're signed in" stays up before the launcher goes Home by itself.
const SUCCESS_HOLD: Duration = Duration::from_millis(1600);

#[derive(Clone)]
pub struct Code {
    pub user_code: String,
    pub uri: String,
    pub expires_in: u64,
    since: Instant,
    /// `ui.time()` of the last press on Copy.
    copied_at: Option<f32>,
}

impl Code {
    /// Whole seconds until the code stops working.
    fn left(&self) -> u64 {
        self.expires_in.saturating_sub(self.since.elapsed().as_secs())
    }
}

#[derive(Clone)]
pub enum Stage {
    /// Nothing started: the Welcome card on its own.
    Welcome,
    /// Asking Microsoft for a code.
    Starting,
    /// The code is on screen and the task is polling.
    Code(Code),
    /// Signed in as this player name.
    Success(String),
    /// An `AuthError::user_message()`.
    Failed(String),
}

pub struct SignInState {
    pub stage: Stage,
    /// Where Not now goes back to.
    pub return_to: Screen,
    handle: Option<SignInHandle>,
    /// Open the Microsoft page by itself once the code is here ("Sign in with Microsoft", not "Use a code instead").
    open_browser: bool,
    done_at: Option<Instant>,
}

impl SignInState {
    pub fn new() -> Self {
        SignInState { stage: Stage::Welcome, return_to: Screen::Home, handle: None, open_browser: true, done_at: None }
    }
    /// A request is in flight; snapshots wait for it.
    pub fn busy(&self) -> bool {
        matches!(self.stage, Stage::Starting | Stage::Code(_))
    }
}

impl Launcher {
    /// No selected account and no development account: the first-run case.
    pub fn needs_sign_in(&self) -> bool {
        self.dev_offline.is_none() && self.accounts.as_ref().is_none_or(|a| a.selected().is_none())
    }

    /// Show the Sign-in screen; Not now returns to `from`.
    pub fn enter_sign_in(&mut self, from: Screen) {
        self.signin.handle = None;
        self.signin.return_to = if from == Screen::SignIn { Screen::Home } else { from };
        self.signin.stage = Stage::Welcome;
        self.signin.done_at = None;
        self.accounts_open = false;
        self.screen = Screen::SignIn;
    }

    fn start_sign_in(&mut self, open_browser: bool) {
        self.signin.handle = None;
        self.signin.open_browser = open_browser;
        self.signin.stage = Stage::Starting;
        let job = SignInJob { secrets: self.secrets.clone(), mock: self.mock_auth.clone() };
        self.signin.handle = Some(self.backend.sign_in(job));
    }

    /// Stop polling (the task is aborted) and go back to the Welcome card.
    fn cancel_sign_in(&mut self) {
        self.signin.handle = None;
        if self.signin.busy() {
            self.signin.stage = Stage::Welcome;
        }
    }

    /// Apply what the sign-in task reported.
    pub fn pump_sign_in(&mut self) {
        let evs: Vec<SignEv> = match &self.signin.handle {
            Some(h) => h.events.try_iter().collect(),
            None => return,
        };
        for ev in evs {
            match ev {
                SignEv::Code { user_code, uri, expires_in } => {
                    // never open a page for a snapshot or for the mock's made-up code
                    if self.signin.open_browser && !self.snapshot && self.mock_auth.is_none() {
                        backend::open_url(&uri);
                    }
                    self.signin.stage = Stage::Code(Code { user_code, uri, expires_in, since: Instant::now(), copied_at: None });
                }
                SignEv::Done(account) => {
                    self.signin.handle = None;
                    self.finish_sign_in(account);
                }
                SignEv::Failed(m) => {
                    self.signin.handle = None;
                    self.signin.stage = Stage::Failed(m);
                }
            }
        }
    }

    /// Save the account, make it the selected one, and show the success state.
    fn finish_sign_in(&mut self, account: Account) {
        let (name, id) = (account.name.clone(), account.id.clone());
        let saved = match self.accounts.as_mut() {
            Some(store) => store.add(account).and_then(|_| store.select(&id)).map_err(|e| e.user_message()),
            None => Err(AuthError::Store(String::new()).user_message()),
        };
        match saved {
            Ok(()) => {
                self.network_account();
                if self.notice.as_ref().is_some_and(|n| n.sign_in) {
                    self.notice = None;
                }
                self.signin.stage = Stage::Success(name);
                self.signin.done_at = Some(Instant::now());
            }
            Err(m) => self.signin.stage = Stage::Failed(m),
        }
    }
}

enum Act {
    None,
    Primary,
    Secondary,
    NotNow,
    Copy,
    OpenLink,
}

fn host_of(uri: &str) -> String {
    uri.trim_start_matches("https://").trim_start_matches("http://").trim_start_matches("www.").trim_end_matches('/').to_string()
}

fn mm_ss(s: u64) -> String {
    format!("{}:{:02}", s / 60, s % 60)
}

/// Greedy word wrap, so each line can be centred on its own (the engine centres a wrapped block, not its lines).
fn wrap_lines(ui: &mut Ui, text: &str, st: &TextStyle, max_w: f32) -> Vec<String> {
    let mut lines: Vec<String> = Vec::new();
    let mut cur = String::new();
    for (space, word) in break_units(text) {
        let next = if cur.is_empty() { word.clone() } else if space { format!("{cur} {word}") } else { format!("{cur}{word}") };
        if !cur.is_empty() && ui.measure(&next, st) > max_w {
            lines.push(std::mem::take(&mut cur));
            cur = word;
        } else {
            cur = next;
        }
    }
    if !cur.is_empty() {
        lines.push(cur);
    }
    lines
}

/// The pieces a line may break between, each with "a space came before it": words, and in Chinese and Japanese
/// single characters (closing punctuation stays with the character before it, opening brackets with the one after).
fn break_units(text: &str) -> Vec<(bool, String)> {
    fn cjk(c: char) -> bool {
        matches!(c, '\u{3000}'..='\u{30FF}' | '\u{3400}'..='\u{4DBF}' | '\u{4E00}'..='\u{9FFF}' | '\u{F900}'..='\u{FAFF}' | '\u{FF00}'..='\u{FFEF}')
    }
    fn closing(c: char) -> bool {
        "、。，．：；？！）」』】〉》ー…,.:;!?)".contains(c)
    }
    fn opening(c: char) -> bool {
        "（「『【〈《(".contains(c)
    }
    let mut out = Vec::new();
    let (mut cur, mut space, mut hold) = (String::new(), false, false);
    for c in text.chars() {
        if c.is_whitespace() {
            if !cur.is_empty() {
                out.push((space, std::mem::take(&mut cur)));
            }
            space = true;
            hold = false;
            continue;
        }
        let starts_unit = !cur.is_empty() && !hold && !closing(c) && (cjk(c) || cur.chars().last().is_some_and(cjk));
        if starts_unit {
            out.push((space, std::mem::take(&mut cur)));
            space = false;
        }
        cur.push(c);
        hold = opening(c);
    }
    if !cur.is_empty() {
        out.push((space, cur));
    }
    out
}

/// The tall blue button of the mock (17 px label, 50 px high).
fn big_button(ui: &mut Ui, id: Id, r: Rect, label: &str, enabled: bool) -> bool {
    let resp = ui.interact(id, r);
    let hov = resp.hovered && enabled;
    let h = ui.tween(id.with("grow"), if hov { 1.0 } else { 0.0 }, 0.16, Ease::SPRING);
    let xf = Xf::scale_about(r.center(), 1.0 + 0.03 * h);
    ui.with_xf(xf, |ui| {
        let mut st = style::primary(r.h * 0.5);
        if !enabled {
            st = st.mul_alpha(0.6);
        }
        ui.rect(r, &st);
        let a = if enabled { 1.0 } else { 0.8 };
        ui.text(r, label, &TextStyle::new(17.0, Color::white(a)).weight(600).align(Align::Center));
    });
    enabled && resp.clicked
}

/// The quieter 44 px button under it (15 px label).
fn soft_button(ui: &mut Ui, id: Id, r: Rect, label: &str) -> bool {
    let resp = ui.interact(id, r);
    let h = ui.hover_t(id, resp.hovered);
    ui.rect(r, &BoxStyle::solid(Color::white(0.12 + 0.06 * h)).radius(r.h * 0.5).border(1.0, Color::white(0.3)));
    ui.text(r, label, &TextStyle::new(15.0, WHITE).align(Align::Center));
    resp.clicked
}

/// Eight dots, one bright, going round (the mock's spinning ring).
fn spinner(ui: &mut Ui, cx: f32, cy: f32) {
    let head = ui.time() * 1.1 * 8.0;
    for i in 0..8 {
        let a = i as f32 * std::f32::consts::TAU / 8.0;
        let behind = (head - i as f32).rem_euclid(8.0) / 8.0;
        let alpha = 0.28 + 0.72 * (1.0 - behind);
        let (x, y) = (cx + 5.6 * a.sin(), cy - 5.6 * a.cos());
        ui.rect(Rect::new(x - 1.6, y - 1.6, 3.2, 3.2), &BoxStyle::solid(Color::white(alpha)).radius(1.6));
    }
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) -> Option<Screen> {
    let sz = ui.size();
    shell::wallpaper(ui, l.assets.as_ref().unwrap(), Wall::Shade(0.18));
    let stage = l.signin.stage.clone();
    let mut act = Act::None;

    match &stage {
        Stage::Starting | Stage::Code(_) => ui.request_frame_in(1.0 / 30.0),
        Stage::Success(_) => ui.request_frame_in(0.1),
        _ => {}
    }
    if matches!(stage, Stage::Success(_)) && !l.snapshot && l.signin.done_at.is_some_and(|t| t.elapsed() >= SUCCESS_HOLD) {
        l.signin.stage = Stage::Welcome;
        shell::window_chrome(ui, Rect::new(sz.x - 138.0, 10.0, 0.0, 40.0));
        return Some(Screen::Home);
    }

    // ---- sizes ---------------------------------------------------------------------------------
    let logo = l.assets.as_ref().unwrap().logo;
    let (cw, inner) = (420.0, 348.0);
    let logo_w = 210.0;
    let logo_h = (logo_w * logo.h / logo.w).round();
    let title = match &stage {
        Stage::Failed(_) => t!("signin.title.failed"),
        Stage::Success(_) => t!("signin.title.success"),
        _ => t!("signin.title.welcome"),
    };
    let body_style = TextStyle::new(15.0, Color::white(0.86)).line(21.0).align(Align::Center);
    let err_style = TextStyle::new(14.0, Color::white(0.96)).wrap().top().line(20.0);
    let body: String = match &stage {
        Stage::Success(name) => t!("signin.playing_as", player = name),
        Stage::Failed(m) => m.clone(),
        _ => t!("signin.body").to_string(),
    };
    let body_lines = wrap_lines(ui, &body, &body_style, inner);
    let body_h = match &stage {
        Stage::Failed(_) => ui.text_height(&body, &err_style, inner - 32.0).1.max(20.0) + 28.0,
        _ => body_lines.len() as f32 * 21.0,
    };
    let foot = t!("signin.foot");
    let foot_style = TextStyle::new(12.0, Color::white(0.72)).line(17.0).align(Align::Center);
    let foot_lines = wrap_lines(ui, foot, &foot_style, inner);
    let foot_h = foot_lines.len() as f32 * 17.0;
    let two_buttons = matches!(stage, Stage::Welcome | Stage::Starting | Stage::Code(_));
    let show_foot = !matches!(stage, Stage::Success(_));
    let mut lh = 36.0 + logo_h + 4.0 + 14.0 + 32.0 + 14.0 + body_h + 14.0 + 10.0 + 50.0 + 30.0;
    if two_buttons {
        lh += 14.0 + 44.0;
    }
    if show_foot {
        lh += 14.0 + 8.0 + foot_h;
    }
    let ly = ((sz.y - lh) * 0.5 - 22.0).max(44.0).round();

    // the Welcome card sits in the middle; when the code appears it moves left to make room
    let showing = matches!(stage, Stage::Code(_));
    let t_move = ui.tween(Id::new("si.move"), if showing { 1.0 } else { 0.0 }, 0.5, Ease::OUT);
    let t_a = ui.tween(Id::new("si.a"), if showing { 1.0 } else { 0.0 }, if showing { 0.6 } else { 0.18 }, Ease::SPRING);
    let t_b = ui.tween(Id::new("si.b"), if showing { 1.0 } else { 0.0 }, if showing { 0.78 } else { 0.18 }, Ease::SPRING);
    let (x_mid, x_group) = (((sz.x - cw) * 0.5).round(), ((sz.x - (cw + 50.0 + 360.0)) * 0.5).round());
    let lx = x_mid + (x_group - x_mid) * t_move.clamp(0.0, 1.0);

    // ---- left card -----------------------------------------------------------------------------
    let card = Rect::new(lx, ly, cw, lh);
    let xf = ui.pop(card.center(), 0.0, 0.65);
    ui.with_xf(xf, |ui| {
        ui.rect(card, &style::glass(28.0));
        let (x, mut y) = (card.x + 36.0, card.y + 36.0);
        ui.image_fit(logo, Rect::new(card.x + (cw - logo_w) * 0.5, y, logo_w, logo_h));
        y += logo_h + 4.0 + 14.0;
        // centred, so the title may use the card's padding too when a language needs it
        ui.text(Rect::new(card.x + 20.0, y, cw - 40.0, 32.0), title, &TextStyle::new(26.0, WHITE).weight(600).align(Align::Center));
        y += 32.0 + 14.0;
        if matches!(stage, Stage::Failed(_)) {
            let r = Rect::new(x, y, inner, body_h);
            ui.rect(r, &BoxStyle::solid(Color::rgba(255, 95, 87, 0.30)).radius(16.0).border(1.0, Color::rgba(255, 150, 140, 0.5)));
            ui.text(Rect::new(r.x + 16.0, r.y + 14.0, inner - 32.0, body_h - 28.0), &body, &err_style);
        } else {
            for (i, line) in body_lines.iter().enumerate() {
                ui.text(Rect::new(x, y + i as f32 * 21.0, inner, 21.0), line, &body_style);
            }
        }
        y += body_h + 14.0 + 10.0;
        let (l1, enabled) = match &stage {
            Stage::Welcome => (t!("signin.button.microsoft"), true),
            Stage::Starting => (t!("signin.button.contacting"), false),
            Stage::Code(_) => (t!("signin.button.open_page"), true),
            Stage::Failed(_) => (t!("common.try_again"), true),
            Stage::Success(_) => (t!("signin.button.continue"), true),
        };
        if big_button(ui, Id::new("si.primary"), Rect::new(x, y, inner, 50.0), l1, enabled) {
            act = Act::Primary;
        }
        y += 50.0;
        if two_buttons {
            y += 14.0;
            let l2 = if matches!(stage, Stage::Welcome) { t!("signin.button.use_code") } else { t!("common.cancel") };
            if soft_button(ui, Id::new("si.secondary"), Rect::new(x, y, inner, 44.0), l2) {
                act = Act::Secondary;
            }
            y += 44.0;
        }
        if show_foot {
            y += 14.0 + 8.0;
            for (i, line) in foot_lines.iter().enumerate() {
                ui.text(Rect::new(x, y + i as f32 * 17.0, inner, 17.0), line, &foot_style);
            }
        }
    });

    // Not now: back to where the user came from
    if !matches!(stage, Stage::Success(_)) {
        let ts = TextStyle::new(14.0, Color::white(0.85)).align(Align::Center);
        let not_now = t!("common.not_now");
        let tw = ui.measure(not_now, &ts) + 24.0;
        let r = Rect::new((card.x + (cw - tw) * 0.5).round(), card.bottom() + 12.0, tw, 28.0);
        let resp = ui.interact(Id::new("si.notnow"), r);
        let h = ui.hover_t(Id::new("si.notnow"), resp.hovered);
        ui.text(r, not_now, &TextStyle::new(14.0, Color::white(0.7 + 0.25 * h)).align(Align::Center));
        if resp.clicked {
            act = Act::NotNow;
        }
    }

    // ---- the code and the steps ----------------------------------------------------------------
    if let Stage::Code(code) = &stage {
        let rx = card.x + cw + 50.0;
        let (rw, pad) = (360.0, 28.0);
        let ry = card.y + 60.0;
        let ix = rx + pad;
        let iw = rw - pad * 2.0;
        let host = host_of(&code.uri);
        // one sentence drawn in three pieces: before the link, the link (the host), after it
        let line1 = t!("signin.code.before_link");
        let ts15 = TextStyle::new(15.0, Color::white(0.9)).line(21.0);
        let link_style = TextStyle::new(15.0, WHITE).weight(600).line(21.0);
        let link_w = ui.measure(&host, &link_style);
        let a_h = 26.0 + 15.0 + 12.0 + 42.0 + 12.0 + 62.0 + 12.0 + 19.0 + 8.0 + 16.0 + 26.0;
        let a = Rect::new(rx, ry, rw, a_h);
        let xf = Xf { origin: a.center(), scale: 0.93 + 0.07 * t_a, offset: vec2(0.0, 0.0), alpha: t_a.clamp(0.0, 1.0) };
        let mut copied = false;
        ui.with_xf(xf, |ui| {
            ui.rect(a, &style::glass(24.0));
            let mut y = a.y + 26.0;
            ui.text(Rect::new(ix, y, iw, 15.0), t!("signin.code.title"), &TextStyle::new(12.0, Color::white(0.7)).weight(600).spacing(0.5));
            y += 15.0 + 12.0;
            ui.text(Rect::new(ix, y, iw, 21.0), line1, &ts15);
            let lr = Rect::new(ix, y + 21.0, link_w, 21.0);
            let resp = ui.interact(Id::new("si.link"), lr);
            let h = ui.hover_t(Id::new("si.link"), resp.hovered);
            ui.text(lr, &host, &TextStyle::new(15.0, Color::white(0.85 + 0.15 * h)).weight(600).line(21.0));
            ui.rect(Rect::new(lr.x, lr.y + 18.0, link_w, 1.0), &BoxStyle::solid(Color::white(0.55 + 0.35 * h)));
            ui.text(Rect::new(lr.right(), lr.y, iw - link_w, 21.0), t!("signin.code.after_link"), &ts15);
            if resp.clicked {
                act = Act::OpenLink;
            }
            y += 42.0 + 12.0;
            // the code
            let cr = Rect::new(ix, y, iw, 62.0);
            let resp = ui.interact(Id::new("si.copy"), cr);
            let h = ui.hover_t(Id::new("si.copy"), resp.hovered);
            ui.rect(cr, &BoxStyle::solid(Color::rgba(0, 0, 0, 0.22 + 0.06 * h)).radius(16.0));
            ui.text(Rect::new(cr.x + 18.0, cr.y, iw - 100.0, cr.h), &code.user_code, &TextStyle::new(30.0, WHITE).weight(500).spacing(6.0));
            let recent = code.copied_at.is_some_and(|t| ui.time() - t < 1.6);
            ui.text(Rect::new(cr.right() - 18.0 - 70.0, cr.y, 70.0, cr.h), if recent { t!("signin.code.copied") } else { t!("signin.code.copy") }, &TextStyle::new(13.0, WHITE).weight(500).align(Align::Right));
            if resp.clicked {
                copied = true;
            }
            y += 62.0 + 12.0;
            spinner(ui, ix + 7.0, y + 9.5);
            ui.text(Rect::new(ix + 24.0, y, iw - 24.0, 19.0), t!("signin.code.waiting"), &TextStyle::new(13.0, Color::white(0.8)).ellipsis());
            y += 19.0 + 8.0;
            ui.text(Rect::new(ix, y, iw, 16.0), &t!("signin.code.expires", time = mm_ss(code.left())), &TextStyle::new(12.0, Color::white(0.62)).ellipsis());
        });
        if copied {
            act = Act::Copy;
        }

        // after you sign in
        let steps = [(t!("signin.steps.sign_in"), 1u8), (t!("signin.steps.ownership"), 2), (t!("signin.steps.download"), 2)];
        let b = Rect::new(rx, a.bottom() + 34.0, rw, 20.0 + 15.0 + 12.0 + 3.0 * 22.0 + 2.0 * 12.0 + 20.0);
        let xf = Xf { origin: b.center(), scale: 0.93 + 0.07 * t_b, offset: vec2(0.0, 0.0), alpha: t_b.clamp(0.0, 1.0) };
        let check = &l.icons.check;
        ui.with_xf(xf, |ui| {
            ui.rect(b, &style::glass(24.0));
            ui.text(Rect::new(ix, b.y + 20.0, iw, 15.0), t!("signin.steps.title"), &TextStyle::new(12.0, Color::white(0.7)).weight(600).spacing(0.5));
            for (i, (label, st)) in steps.iter().enumerate() {
                let y = b.y + 20.0 + 15.0 + 12.0 + i as f32 * 34.0;
                let badge = Rect::new(ix, y, 22.0, 22.0);
                let (bg, fg) = match st {
                    0 => (Color::rgba(0x3D, 0x99, 0xF6, 1.0), WHITE),
                    1 => (Color::white(0.35), WHITE),
                    _ => (Color::white(0.12), Color::white(0.6)),
                };
                ui.rect(badge, &BoxStyle::solid(bg).radius(11.0));
                match st {
                    0 => ui.icon(check, badge, 12.0, WHITE),
                    1 => ui.rect(Rect::new(badge.x + 8.0, badge.y + 8.0, 6.0, 6.0), &BoxStyle::solid(WHITE).radius(3.0)),
                    _ => {}
                }
                ui.text(Rect::new(ix + 34.0, y, iw - 34.0, 22.0), label, &TextStyle::new(14.0, fg).ellipsis());
            }
        });
    }

    // ---- what was pressed ----------------------------------------------------------------------
    let mut go = None;
    match act {
        Act::None => {}
        Act::Primary => match &stage {
            Stage::Welcome | Stage::Failed(_) => l.start_sign_in(true),
            Stage::Code(c) => {
                if !l.snapshot && l.mock_auth.is_none() {
                    backend::open_url(&c.uri);
                }
            }
            Stage::Success(_) => {
                l.signin.stage = Stage::Welcome;
                go = Some(Screen::Home);
            }
            Stage::Starting => {}
        },
        Act::Secondary => match &stage {
            Stage::Welcome => l.start_sign_in(false),
            _ => l.cancel_sign_in(),
        },
        Act::NotNow => {
            l.cancel_sign_in();
            l.signin.stage = Stage::Welcome;
            go = Some(l.signin.return_to);
        }
        Act::Copy => {
            if let Stage::Code(c) = &stage {
                ui.copy_to_clipboard(c.user_code.clone());
                let now = ui.time();
                if let Stage::Code(c) = &mut l.signin.stage {
                    c.copied_at = Some(now);
                }
                ui.request_frame_in(1.7);
            }
        }
        Act::OpenLink => {
            if let Stage::Code(c) = &stage
                && !l.snapshot
                && l.mock_auth.is_none()
            {
                backend::open_url(&c.uri);
            }
        }
    }
    shell::window_chrome(ui, Rect::new(sz.x - 138.0, 10.0, 0.0, 40.0));
    go
}

#[cfg(test)]
mod tests {
    use super::break_units;

    fn units(s: &str) -> Vec<(bool, &str)> {
        break_units(s).leak().iter().map(|(sp, w)| (*sp, w.as_str())).collect()
    }

    #[test]
    fn breaks_at_spaces_and_between_cjk_characters() {
        assert_eq!(units("Sign in once"), [(false, "Sign"), (true, "in"), (true, "once")]);
        assert_eq!(units("Jello が開く。"), [(false, "Jello"), (true, "が"), (false, "開"), (false, "く。")]);
        assert_eq!(units("「Jello」を"), [(false, "「Jello」"), (false, "を")]);
    }
}
