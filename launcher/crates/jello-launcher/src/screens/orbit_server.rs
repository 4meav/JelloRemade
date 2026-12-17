//! Settings → Orbit → Change: the Orbit server sheet. Pick a saved server, or add a private one by its
//! address after it has answered `GET /v1/status` as a Jello Orbit server. Each server keeps its own sign-in.
use crate::launcher::Launcher;
use crate::network::config::{self, NetFile, Safety, THIS_PC};
use crate::network::{Checked, Cmd, Link};
use crate::screens::update_overlay::{dim, modal_card};
use jello_ui::widgets::{self, ButtonKind};
use jello_ui::{Align, BoxStyle, Color, Id, Key, Rect, TextStyle, Ui};

const GREEN: u32 = 0x9be8ad;
const AMBER: u32 = 0xffd28a;
const RED: u32 = 0xffb4ab;

#[derive(Default)]
pub struct Sheet {
    addr: String,
    name: String,
    /// The address being checked, and its answer once it came.
    check: Option<(String, Option<Checked>)>,
    /// The typed address was refused before any request.
    refused: bool,
    /// What answered on 127.0.0.1:8787 when the sheet opened.
    this_pc: Option<Checked>,
    /// Asking before switching to this address.
    confirm: Option<String>,
}

impl Sheet {
    /// An answer to [`Cmd::Check`].
    pub fn checked(&mut self, url: &str, c: Checked) {
        if url == THIS_PC {
            self.this_pc = Some(c.clone());
        }
        if let Some((u, answer)) = &mut self.check
            && u == url
            && answer.is_none()
        {
            if self.name.is_empty() {
                self.name = if config::safety(url) == Safety::ThisPc { "This PC".into() } else { config::host_of(url) };
            }
            *answer = Some(c);
        }
    }
}

/// Open the sheet; asks this PC's usual address whether a server runs there.
pub fn open(l: &mut Launcher) {
    l.settings_ui.server = Some(Sheet::default());
    let file = NetFile::new(l.paths.root());
    let known = file.servers().iter().any(|s| s.url == THIS_PC) || file.server().as_deref() == Some(THIS_PC);
    if !known {
        l.net.send(Cmd::Check(THIS_PC.into()));
    }
}

/// "https://" is added when no scheme was typed.
fn normalise(typed: &str) -> String {
    let t = typed.trim();
    config::origin(&if t.contains("://") { t.to_string() } else { format!("https://{t}") })
}

fn eyebrow(ui: &mut Ui, x: f32, y: f32, w: f32, s: &str) {
    ui.text(Rect::new(x, y, w, 15.0), s, &TextStyle::new(11.5, Color::white(0.75)).weight(600).spacing(1.0));
}

/// A tinted box with a bold first sentence; returns its height.
fn note(ui: &mut Ui, x: f32, y: f32, w: f32, tint: u32, bold: &str, body: &str) -> f32 {
    let st = TextStyle::new(13.0, Color::WHITE).wrap().top().line(18.0);
    let text = if body.is_empty() { bold.to_string() } else { format!("{bold} {body}") };
    let h = ui.text_height(&text, &st, w - 28.0).1 + 20.0;
    let c = Color::hex(tint);
    ui.rect(Rect::new(x, y, w, h), &BoxStyle::solid(c.with_alpha(0.13)).radius(12.0).border(1.0, c.with_alpha(0.45)));
    ui.text(Rect::new(x + 14.0, y + 10.0, w - 28.0, h - 20.0), &text, &st);
    h
}

fn radio(ui: &mut Ui, cx: f32, cy: f32, on: bool) {
    if on {
        ui.rect(Rect::new(cx - 10.0, cy - 10.0, 20.0, 20.0), &BoxStyle::solid(Color::hex(0x3d99f6)).radius(10.0));
        ui.rect(Rect::new(cx - 4.0, cy - 4.0, 8.0, 8.0), &BoxStyle::solid(Color::WHITE).radius(4.0));
    } else {
        ui.rect(Rect::new(cx - 10.0, cy - 10.0, 20.0, 20.0), &BoxStyle::solid(Color::rgba(0, 0, 0, 0.0)).radius(10.0).border(1.5, Color::white(0.55)));
    }
}

enum Act {
    Pick(String),
    Remove(String),
    UseThisPc,
    Check,
    Cancel,
    Save { use_it: bool },
    Switch(String),
    Back,
    Close,
}

pub fn draw(l: &mut Launcher, ui: &mut Ui) {
    let Some(sheet) = l.settings_ui.server.as_mut() else { return };
    let file = NetFile::new(l.paths.root());
    let current = l.net.state.server.clone();
    let cur_url = current.as_ref().map(|s| s.url.clone());
    let from_env = current.as_ref().is_some_and(|s| s.from_env);
    let joined_on = l.net.state.account.as_ref().map(|u| file.joined_on(u)).unwrap_or_default();
    let mut list = file.servers();
    if let Some(c) = &current
        && !list.iter().any(|s| s.url == c.url)
    {
        list.insert(0, config::Saved { name: c.name.clone(), url: c.url.clone() });
    }
    let offer_this_pc = matches!(sheet.this_pc, Some(Checked::Orbit { .. })) && !list.iter().any(|s| s.url == THIS_PC);

    ui.layer();
    dim(ui, 0.42);
    let sz = ui.size();
    let w = 540.0;
    let x0 = ((sz.x - w) * 0.5).round();
    let (x, iw) = (x0 + 28.0, w - 56.0);
    // the height is measured by drawing once off-screen would cost a pass; estimate it instead
    let rows = list.len().max(1) + offer_this_pc as usize;
    let result_h = match (&sheet.check, sheet.refused) {
        (_, true) => 96.0,
        (Some((_, Some(Checked::Orbit { .. }))), _) => 196.0,
        (Some(_), _) => 84.0,
        _ => 40.0,
    };
    let h = if sheet.confirm.is_some() { 300.0 } else { (150.0 + rows as f32 * 66.0 + 40.0 + 54.0 + result_h + 64.0 + if from_env { 64.0 } else { 0.0 }).min(sz.y - 24.0) };
    let r = Rect::new(x0, ((sz.y - h) * 0.5).round().max(12.0), w, h);
    let mut act: Option<Act> = None;
    let xf = ui.pop(r.center(), 0.0, 0.5);
    ui.with_xf(xf, |ui| {
        modal_card(ui, r);
        ui.interact(Id::new("osrv.bg"), Rect::new(0.0, 0.0, sz.x, sz.y));
        let mut y = r.y + 26.0;

        if let Some(to) = sheet.confirm.clone() {
            let name = file.name_of(&to);
            ui.text(Rect::new(x, y, iw, 28.0), &format!("Switch Orbit to {name}?"), &TextStyle::new(20.0, Color::WHITE).weight(600).ellipsis());
            y += 30.0;
            ui.text(Rect::new(x, y, iw, 18.0), &config::host_of(&to), &TextStyle::new(13.0, Color::white(0.75)));
            y += 34.0;
            let first = if joined_on.contains(&to) {
                "You’ve joined there before, so there’s nothing to sign in to.".to_string()
            } else {
                "You haven’t joined there yet: press Join after switching, and Mojang confirms your account as it did here.".to_string()
            };
            let keep = match &current {
                Some(c) => format!(" Your sign-in on {} stays, so switching back needs nothing.", c.name),
                None => String::new(),
            };
            let st = TextStyle::new(14.0, Color::white(0.92)).wrap().top().line(20.0);
            let body = first + &keep;
            let bh = ui.text_height(&body, &st, iw).1;
            ui.text(Rect::new(x, y, iw, bh), &body, &st);
            y += bh + 12.0;
            let more = "Friends, parties and cloud sync come from the new server. A running game follows within a few seconds.";
            let st2 = TextStyle::new(13.0, Color::white(0.75)).wrap().top().line(18.0);
            let mh = ui.text_height(more, &st2, iw).1;
            ui.text(Rect::new(x, y, iw, mh), more, &st2);
            if config::safety(&to) == Safety::Unencrypted {
                note(ui, x, y + mh + 10.0, iw, AMBER, "Not encrypted on your network.", "");
            }
            let bw = crate::screens::updates::btn_w(ui, "Switch", false);
            let br = Rect::new(r.right() - 28.0 - bw, r.bottom() - 24.0 - 36.0, bw, 36.0);
            if crate::screens::updates::btn(ui, Id::new("osrv.switch"), br, None, "Switch", true) {
                act = Some(Act::Switch(to.clone()));
            }
            let cw = widgets::button_width(ui, "Cancel", 18.0);
            if widgets::button(ui, Id::new("osrv.cancel"), Rect::new(br.x - 10.0 - cw, br.y, cw, 36.0), "Cancel", ButtonKind::Soft).clicked {
                act = Some(Act::Back);
            }
            return;
        }

        ui.text(Rect::new(x, y, iw - 40.0, 28.0), "Orbit server", &TextStyle::new(20.0, Color::WHITE).weight(600));
        y += 32.0;
        let intro = "Friends, parties and cloud sync come from the server you pick. You sign in to each one separately.";
        let st = TextStyle::new(13.0, Color::white(0.82)).wrap().top().line(18.0);
        let ih = ui.text_height(intro, &st, iw).1;
        ui.text(Rect::new(x, y, iw, ih), intro, &st);
        y += ih + 14.0;
        if from_env {
            y += note(ui, x, y, iw, AMBER, "JELLO_NETWORK_URL is set,", "so it decides the server until it’s removed.") + 12.0;
        }

        eyebrow(ui, x, y, iw, "YOUR SERVERS");
        y += 22.0;
        if list.is_empty() && !offer_this_pc {
            ui.text(Rect::new(x, y, iw, 40.0), "None yet. Add your own server, or a friend’s, below.", &TextStyle::new(13.5, Color::white(0.8)));
            y += 50.0;
        }
        for (i, s) in list.iter().enumerate() {
            let rr = Rect::new(x, y, iw, 58.0);
            let on = cur_url.as_deref() == Some(s.url.as_str());
            let resp = ui.interact(Id::new("osrv.row").with(i), rr);
            let fill = if on { Color::white(0.16) } else if resp.hovered && !from_env { Color::white(0.10) } else { Color::rgba(0, 20, 32, 0.22) };
            ui.rect(rr, &BoxStyle::solid(fill).radius(14.0).border(1.0, Color::white(if on { 0.40 } else { 0.16 })));
            radio(ui, rr.x + 24.0, rr.y + 29.0, on);
            let safety = config::safety(&s.url);
            let (state, tint) = if on {
                match l.net.state.link {
                    Link::Online { ping_ms: Some(p) } => (format!("Connected · {p} ms"), GREEN),
                    Link::Online { .. } => ("Connected".into(), GREEN),
                    Link::Connecting => ("Connecting…".into(), 0xffffff),
                    Link::Offline => ("Can’t reach it".into(), RED),
                    Link::Off if l.net.state.cfg.joined => ("Signed in".into(), 0xffffff),
                    Link::Off => ("Not joined yet".into(), 0xffffff),
                }
            } else if joined_on.contains(&s.url) {
                ("Joined before".into(), 0xffffff)
            } else {
                (String::new(), 0xffffff)
            };
            let rw = 150.0;
            ui.text(Rect::new(rr.x + 46.0, rr.y + 9.0, iw - 46.0 - rw - 70.0, 20.0), &s.name, &TextStyle::new(15.0, Color::WHITE).weight(600).ellipsis());
            let sub = match safety {
                Safety::Unencrypted => format!("{} · Not encrypted on your network", config::host_of(&s.url)),
                _ => config::host_of(&s.url),
            };
            let sub_c = if safety == Safety::Unencrypted { Color::hex(AMBER) } else { Color::white(0.75) };
            ui.text(Rect::new(rr.x + 46.0, rr.y + 31.0, iw - 46.0 - 80.0, 17.0), &sub, &TextStyle::new(12.5, sub_c).ellipsis());
            ui.text(Rect::new(rr.right() - 70.0 - rw, rr.y + 9.0, rw, 20.0), &state, &TextStyle::new(12.5, Color::hex(tint).with_alpha(if tint == 0xffffff { 0.72 } else { 1.0 })).weight(600).align(Align::Right).ellipsis());
            let rm = Rect::new(rr.right() - 64.0, rr.y + 17.0, 52.0, 24.0);
            let rmr = ui.interact(Id::new("osrv.rm").with(i), rm);
            ui.text(rm, "Remove", &TextStyle::new(12.5, Color::white(if rmr.hovered { 0.95 } else { 0.62 })).align(Align::Right));
            if rmr.clicked {
                act = Some(Act::Remove(s.url.clone()));
            } else if resp.clicked && !on && !from_env {
                act = Some(Act::Pick(s.url.clone()));
            }
            y += 66.0;
        }
        if offer_this_pc {
            let rr = Rect::new(x, y, iw, 58.0);
            ui.rect(rr, &BoxStyle::solid(Color::rgba(155, 232, 173, 0.10)).radius(14.0).border(1.0, Color::rgba(155, 232, 173, 0.45)));
            ui.text(Rect::new(rr.x + 18.0, rr.y + 9.0, iw - 160.0, 20.0), "This PC", &TextStyle::new(15.0, Color::WHITE).weight(600));
            let ms = match &sheet.this_pc {
                Some(Checked::Orbit { ms, .. }) => format!(" · answered in {ms} ms"),
                _ => String::new(),
            };
            ui.text(Rect::new(rr.x + 18.0, rr.y + 31.0, iw - 160.0, 17.0), &format!("A Jello Orbit server runs on this PC{ms}"), &TextStyle::new(12.5, Color::white(0.8)).ellipsis());
            let bw = crate::screens::updates::btn_w(ui, "Use it", false);
            if !from_env && crate::screens::updates::btn(ui, Id::new("osrv.thispc"), Rect::new(rr.right() - 12.0 - bw, rr.y + 11.0, bw, 36.0), None, "Use it", true) {
                act = Some(Act::UseThisPc);
            }
            y += 66.0;
        }

        y += 10.0;
        eyebrow(ui, x, y, iw, "ADD A PRIVATE SERVER");
        y += 22.0;
        let field = Rect::new(x, y, iw, 44.0);
        let fid = Id::new("osrv.addr");
        let focused = ui.focus == Some(fid);
        ui.rect(field, &BoxStyle::solid(Color::rgba(0, 20, 32, 0.34)).radius(14.0).border(1.0, if focused { Color::rgba(120, 180, 255, 0.75) } else { Color::white(0.22) }));
        let checking = matches!(sheet.check, Some((_, None)));
        let cw = widgets::button_width(ui, "Check", 18.0);
        let entered = focused && ui.input.keys.contains(&Key::Enter);
        let before = sheet.addr.clone();
        widgets::text_field(ui, fid, Rect::new(field.x + 14.0, field.y, field.w - cw - 30.0, field.h), &mut sheet.addr, "https://orbit.example.net", &TextStyle::new(14.5, Color::WHITE));
        if sheet.addr != before {
            sheet.refused = false;
            if !checking {
                sheet.check = None;
            }
        }
        let can = !sheet.addr.trim().is_empty() && !checking;
        if (widgets::button(ui, Id::new("osrv.check"), Rect::new(field.right() - 6.0 - cw, field.y + 6.0, cw, 32.0), "Check", ButtonKind::Soft).clicked || entered) && can {
            act = Some(Act::Check);
        }
        y += 54.0;
        if sheet.refused {
            note(ui, x, y, iw, AMBER, "Jello only signs in over https.", "Plain http is allowed only to this PC, or to a home-network address typed as numbers (like 192.168.1.20). Use https://, or a tunnel that gives you one. Jello didn’t contact the address.");
        } else {
            match &sheet.check {
                None => {
                    let help = "An https:// address, or http:// to this PC or your home network. Jello asks it /v1/status before saving anything.";
                    let st = TextStyle::new(12.5, Color::white(0.72)).wrap().top().line(17.0);
                    let hh = ui.text_height(help, &st, iw).1;
                    ui.text(Rect::new(x, y, iw, hh), help, &st);
                }
                Some((u, None)) => {
                    ui.rect(Rect::new(x, y, iw, 40.0), &BoxStyle::solid(Color::white(0.08)).radius(12.0));
                    ui.text(Rect::new(x + 14.0, y, iw - 120.0, 40.0), &format!("Asking {} for /v1/status…", config::host_of(u)), &TextStyle::new(13.0, Color::WHITE).ellipsis());
                    let bw = widgets::button_width(ui, "Cancel", 16.0);
                    if widgets::button(ui, Id::new("osrv.ccancel"), Rect::new(x + iw - 6.0 - bw, y + 5.0, bw, 30.0), "Cancel", ButtonKind::Soft).clicked {
                        act = Some(Act::Cancel);
                    }
                }
                Some((u, Some(Checked::Orbit { ms, signups, off }))) => {
                    let mut what = if off.is_empty() { "Friends, parties, cloud sync and cosmetics are on.".to_string() } else { format!("Switched off there: {}.", off.join(", ")) };
                    if !signups {
                        what.push_str(" It isn’t taking new players: you can only sign in if you joined there before.");
                    }
                    y += note(ui, x, y, iw, GREEN, &format!("Jello Orbit server, {ms} ms."), &what) + 8.0;
                    if config::safety(u) == Safety::Unencrypted {
                        y += note(ui, x, y, iw, AMBER, "Not encrypted on your network.", "Your Orbit sign-in crosses it as plain text. Fine at home or over Tailscale; use https anywhere else.") + 8.0;
                    }
                    ui.text(Rect::new(x, y, iw, 16.0), "Name", &TextStyle::new(12.0, Color::white(0.75)).weight(600));
                    y += 20.0;
                    let nr = Rect::new(x, y, iw, 36.0);
                    ui.rect(nr, &BoxStyle::solid(Color::rgba(0, 20, 32, 0.34)).radius(10.0).border(1.0, Color::white(0.22)));
                    widgets::text_field(ui, Id::new("osrv.name"), Rect::new(nr.x + 12.0, nr.y, nr.w - 24.0, nr.h), &mut sheet.name, "Home server", &TextStyle::new(14.0, Color::WHITE));
                    y += 46.0;
                    let ok = !sheet.name.trim().is_empty() && !from_env;
                    let uw = crate::screens::updates::btn_w(ui, "Use it", false);
                    let ur = Rect::new(x + iw - uw, y, uw, 36.0);
                    if ok && crate::screens::updates::btn(ui, Id::new("osrv.use"), ur, None, "Use it", true) {
                        act = Some(Act::Save { use_it: true });
                    }
                    let sw = widgets::button_width(ui, "Save", 18.0);
                    if !sheet.name.trim().is_empty() && widgets::button(ui, Id::new("osrv.save"), Rect::new(ur.x - 10.0 - sw, y, sw, 36.0), "Save", ButtonKind::Soft).clicked {
                        act = Some(Act::Save { use_it: false });
                    }
                }
                Some((u, Some(Checked::NotOrbit))) => {
                    note(ui, x, y, iw, RED, "That’s not a Jello Orbit server.", &format!("{} answered, but not as Orbit. Nothing was saved.", config::host_of(u)));
                }
                Some((_, Some(Checked::Nothing(why)))) => {
                    note(ui, x, y, iw, RED, why, "Nothing was saved.");
                }
            }
        }
        let dw = crate::screens::updates::btn_w(ui, "Done", false);
        if crate::screens::updates::btn(ui, Id::new("osrv.done"), Rect::new(r.right() - 28.0 - dw, r.bottom() - 22.0 - 36.0, dw, 36.0), None, "Done", true) {
            act = Some(Act::Close);
        }
    });
    if ui.input.keys.contains(&Key::Escape) && act.is_none() {
        act = Some(if sheet.confirm.is_some() { Act::Back } else { Act::Close });
    }
    let Some(act) = act else { return };
    let mut changed = false;
    let mut result = Ok(());
    match act {
        Act::Pick(u) => sheet.confirm = Some(u),
        Act::Back => sheet.confirm = None,
        Act::Close => {
            l.settings_ui.server = None;
            return;
        }
        Act::Cancel => sheet.check = None,
        Act::Check => {
            let u = normalise(&sheet.addr);
            sheet.addr = u.clone();
            sheet.name.clear();
            if config::safety(&u).allowed() {
                sheet.refused = false;
                sheet.check = Some((u.clone(), None));
                l.net.send(Cmd::Check(u));
            } else {
                sheet.refused = true;
                sheet.check = None;
            }
        }
        Act::UseThisPc => {
            result = file.save_server("This PC", THIS_PC, false);
            if cur_url.is_none() {
                result = result.and_then(|_| file.use_server(Some(THIS_PC)));
                changed = true;
            } else {
                sheet.confirm = Some(THIS_PC.into());
            }
        }
        Act::Save { use_it } => {
            if let Some((u, _)) = sheet.check.take() {
                result = file.save_server(&sheet.name, &u, false);
                sheet.addr.clear();
                sheet.name.clear();
                if use_it && cur_url.is_none() {
                    result = result.and_then(|_| file.use_server(Some(&u)));
                    changed = true;
                } else if use_it {
                    sheet.confirm = Some(u);
                }
            }
        }
        Act::Switch(u) => {
            result = file.use_server(Some(&u));
            sheet.confirm = None;
            changed = true;
        }
        Act::Remove(u) => {
            result = file.remove_server(&u);
            l.net.send(Cmd::Forget(u.clone()));
            changed = cur_url.as_deref() == Some(u.as_str());
        }
    }
    if let Err(e) = result {
        l.show_toast(format!("Could not save the Orbit server: {e}"));
    }
    if changed {
        l.net.send(Cmd::ServerChanged);
        if l.settings_ui.server.as_ref().is_some_and(|s| s.confirm.is_none()) {
            l.settings_ui.server = None;
        }
    }
}
