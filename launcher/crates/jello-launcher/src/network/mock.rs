//! `JELLO_NETWORK_MOCK`: made-up friends, a party and a synced account, as on the Jello 6 boards.
//! Commands change the data in place so every screen can be clicked through without a server.
use super::config::AccountCfg;
use super::sync::Diff;
use super::types::*;
use super::{Choice, Cmd, Conflict, KindRow, Link, NetState, SyncView, UiEv, now_ms};
use std::sync::mpsc;

pub const ME: &str = "4a1f0000-0000-4000-8000-000000000001";

const MIN: i64 = 60_000;
const HOUR: i64 = 60 * MIN;
const DAY: i64 = 24 * HOUR;

fn uuid(n: u8) -> String {
    format!("4a1f0000-0000-4000-8000-0000000000{n:02}")
}

/// Today at `h:m` local time.
fn today(h: i64, m: i64) -> i64 {
    let offset = jello_ui::platform::local_utc_offset_secs();
    let now = now_ms() / 1000 + offset;
    (now - now.rem_euclid(86400) + h * 3600 + m * 60 - offset) * 1000
}

fn playing(n: u8, name: &str, server: &str, address: &str, dimension: &str) -> Friend {
    Friend {
        uuid: uuid(n),
        name: name.into(),
        since: Some(now_ms() - 70 * DAY),
        presence: Presence {
            state: PresenceState::InGame,
            activity: Some(Activity::Multiplayer),
            server: Some(ServerRef { address: address.into(), name: Some(server.into()) }),
            dimension: Some(dimension.into()),
            players: Some(4),
            last_seen_at: None,
        },
    }
}

fn away(n: u8, name: &str, ago: i64) -> Friend {
    Friend {
        uuid: uuid(n),
        name: name.into(),
        since: Some(now_ms() - 120 * DAY),
        presence: Presence { last_seen_at: Some(now_ms() - ago), ..Presence::default() },
    }
}

fn friends() -> Friends {
    Friends {
        friends: vec![
            playing(2, "Mira_Fox", "Pinegrove SMP", "play.pinegrove.example", "minecraft:overworld"),
            playing(3, "KaitoDev", "Bluecove Survival", "bluecove.example", "minecraft:the_nether"),
            playing(4, "Juno_Ray", "Skyfall Creative", "skyfall.example", "minecraft:overworld"),
            away(5, "Pixelpine", 40 * MIN),
            away(6, "Bramble", 2 * HOUR),
            away(7, "TessaWave", 3 * HOUR),
            away(8, "Cobalt9", DAY),
        ],
        incoming: vec![FriendRequest { id: "request-1".into(), from: UserRef { uuid: uuid(9), name: "Wrenfield".into() }, to: UserRef { uuid: ME.into(), name: "Nova_K".into() } }],
        ..Friends::default()
    }
}

fn profile(f: &Friend) -> FriendProfile {
    FriendProfile {
        friend: f.clone(),
        mutual_count: 5,
        mutual: ["KaitoDev", "Juno_Ray", "Pixelpine", "Bramble", "TessaWave"].iter().enumerate().map(|(i, n)| UserRef { uuid: uuid(10 + i as u8), name: n.to_string() }).collect(),
        shared_folders: vec![SharedFolder { id: "folder-1".into(), name: "Pinegrove crew".into(), waypoint_count: 4 }],
    }
}

fn member(uuid: String, name: &str, ready: bool) -> Member {
    Member { uuid, name: name.into(), ready, online: true }
}

fn party() -> Party {
    Party {
        id: "party-1".into(),
        leader: ME.into(),
        members: vec![member(ME.into(), "Nova_K", true), member(uuid(2), "Mira_Fox", true), member(uuid(3), "KaitoDev", false)],
        invites: Vec::new(),
        profile: Some(LaunchProfile { name: "Default".into(), version: "26.3".into(), client: "jello".into() }),
        server: Some(ServerRef { address: "play.pinegrove.example".into(), name: Some("Pinegrove SMP".into()) }),
    }
}

fn diff(what: &str, here: &str, cloud: &str) -> Diff {
    Diff { what: what.into(), here: here.into(), cloud: cloud.into() }
}

fn device(n: u8, name: &str, seen: i64, current: bool) -> Device {
    Device { id: uuid(20 + n), name: name.into(), os: "Windows 11".into(), app: "launcher".into(), last_seen_at: now_ms() - seen, current }
}

fn activity(who: &str, action: &str, kind: &str, at: i64) -> SyncActivity {
    SyncActivity { device_name: who.into(), action: action.into(), kind: kind.into(), at }
}

fn cloud() -> SyncView {
    let now = now_ms();
    let row = |bytes: u64, at: Option<i64>| KindRow { bytes, synced_at: at, needs_choice: false };
    let mut keys = row(4 * 1024, Some(now - 2 * MIN));
    keys.needs_choice = true;
    SyncView {
        rows: [
            row(38 * 1024, Some(now - 2 * MIN)),
            keys,
            row(12 * 1024, Some(now - 2 * MIN)),
            row(96 * 1024, Some(today(21, 14))),
            row((18.4 * 1024.0 * 1024.0) as u64, None),
            row(6 * 1024, Some(now - 2 * MIN)),
        ],
        quota: 50 * 1024 * 1024,
        used: 200 * 1024,
        devices: vec![device(1, "Desktop PC", 2 * MIN, true), device(2, "Laptop", 3 * HOUR, false), device(3, "Living-room PC", 12 * DAY, false)],
        activity: vec![
            activity("Desktop PC", "upload", "waypoints", today(21, 14)),
            activity("Laptop", "upload", "keybinds", today(19, 40)),
            activity("Living-room PC", "quiet", "", now - 12 * DAY),
        ],
        conflict: Some(Conflict {
            kind: Kind::Keybinds,
            here_device: "Desktop PC".into(),
            here_changes: 3,
            here_at: Some(today(21, 14)),
            cloud_device: "Laptop".into(),
            cloud_changes: 2,
            cloud_at: Some(today(19, 40)),
            rows: vec![diff("Toggle Sprint", "R", "G"), diff("Open Wardrobe", "B", "V"), diff("Open Atlas", "M", "N")],
        }),
        busy: false,
        last_sync: Some(now - 2 * MIN),
        error: None,
    }
}

pub fn state(joined: bool) -> NetState {
    let mut cfg = AccountCfg { name: "Nova_K".into(), joined, joined_at: now_ms() - 60 * DAY, ..AccountCfg::default() };
    cfg.sync.enabled = joined;
    let server = Some(super::ServerInfo { url: "https://orbit.mybox.net".into(), name: "Home server".into(), safety: super::config::Safety::Secure, from_env: false });
    let mut s = NetState { server, account: Some(ME.into()), name: "Nova_K".into(), cfg, ..NetState::default() };
    if joined {
        fill(&mut s);
    }
    s
}

fn fill(s: &mut NetState) {
    s.link = Link::Online { ping_ms: Some(34) };
    s.friends = friends();
    s.profiles = s.friends.friends.iter().map(|f| (f.uuid.clone(), profile(f))).collect();
    s.party = Some(party());
    s.sync = cloud();
}

pub fn apply(s: &mut NetState, c: Cmd, events: &mpsc::Sender<UiEv>) {
    let toast = |m: &str| {
        let _ = events.send(UiEv::Toast(m.to_string()));
    };
    let name_of = |s: &NetState, uuid: &str| s.friends.friends.iter().find(|f| f.uuid == uuid).map(|f| f.name.clone());
    match c {
        Cmd::Join => {
            s.cfg.joined = true;
            s.cfg.joined_at = now_ms();
            fill(s);
        }
        Cmd::Leave { .. } => *s = state(false),
        Cmd::Accept(id) => {
            if let Some(i) = s.friends.incoming.iter().position(|r| r.id == id) {
                let r = s.friends.incoming.remove(i);
                let mut f = away(30, &r.from.name, 0);
                f.uuid = r.from.uuid;
                f.presence = Presence { state: PresenceState::Online, ..Presence::default() };
                s.profiles.insert(f.uuid.clone(), profile(&f));
                s.friends.friends.push(f);
            }
        }
        Cmd::Decline(id) => s.friends.incoming.retain(|r| r.id != id),
        Cmd::AddFriend(name) => toast(&format!("Friend request sent to {}.", name.trim())),
        Cmd::RemoveFriend(uuid) => s.friends.friends.retain(|f| f.uuid != uuid),
        Cmd::Block(uuid) => {
            s.friends.friends.retain(|f| f.uuid != uuid);
            toast("Blocked. They can't see you, invite you or message you.");
        }
        Cmd::Report { .. } => toast("Report sent. They are not told who sent it."),
        Cmd::Invite { uuid, profile } => {
            let Some(name) = name_of(s, &uuid) else { return };
            let p = s.party.get_or_insert_with(|| Party { id: "party-1".into(), leader: ME.into(), members: vec![member(ME.into(), "Nova_K", true)], profile: Some(profile), ..Party::default() });
            if !p.invites.iter().any(|i| i.to.uuid == uuid) && !p.members.iter().any(|m| m.uuid == uuid) {
                p.invites.push(PartyInvite { party_id: p.id.clone(), to: UserRef { uuid, name: name.clone() }, ..PartyInvite::default() });
                toast(&format!("Invited {name}."));
            }
        }
        Cmd::SetupParty { profile, server } => {
            let p = s.party.get_or_insert_with(|| Party { id: "party-1".into(), leader: ME.into(), members: vec![member(ME.into(), "Nova_K", true)], ..Party::default() });
            p.profile = Some(profile);
            p.server = server;
        }
        Cmd::JoinParty(_) => {
            s.party = Some(party());
            s.invites.clear();
        }
        Cmd::DeclineInvite(id) => s.invites.retain(|i| i.party_id != id),
        Cmd::LeaveParty => s.party = None,
        Cmd::SetReady(ready) => {
            if let Some(m) = s.party.iter_mut().flat_map(|p| p.members.iter_mut()).find(|m| m.uuid == ME) {
                m.ready = ready;
            }
        }
        Cmd::LaunchTogether => toast("Mock mode: your party's game would start now."),
        Cmd::SyncNow => {
            for k in Kind::ALL {
                if s.cfg.sync.enabled && s.cfg.sync.get(k) && !s.sync.rows[k.index()].needs_choice {
                    s.sync.rows[k.index()].synced_at = Some(now_ms());
                }
            }
            s.sync.last_sync = Some(now_ms());
        }
        Cmd::Resolve(kind, choice) => {
            s.sync.conflict = None;
            s.sync.rows[kind.index()] = KindRow { synced_at: Some(now_ms()), needs_choice: false, ..s.sync.rows[kind.index()] };
            toast(match choice {
                Choice::ThisPc => "Kept this PC's copy.",
                Choice::Cloud => "Kept the cloud copy.",
                Choice::Merge => "Merged both copies.",
            });
        }
        Cmd::RemoveDevice(id) => s.sync.devices.retain(|d| d.id != id),
        Cmd::DeleteCloudData => {
            s.cfg.sync.enabled = false;
            s.sync.used = 0;
            s.sync.conflict = None;
            s.sync.activity.clear();
            for r in &mut s.sync.rows {
                r.synced_at = None;
                r.needs_choice = false;
            }
            toast("Your cloud data is deleted and sync is off.");
        }
        Cmd::Export(_) => toast("Mock mode: nothing to download."),
        Cmd::Check(url) => {
            let ms = if url == super::config::THIS_PC { 3 } else { 42 };
            let _ = events.send(UiEv::Checked(url, super::Checked::Orbit { ms, signups: true, off: Vec::new() }));
        }
        Cmd::ServerChanged | Cmd::Forget(_) => {}
        Cmd::Waker(_) | Cmd::Account(_) | Cmd::SetPrivacy(_) | Cmd::SetSync(_) | Cmd::Refresh | Cmd::Profile(_) | Cmd::BeforePlay(_) | Cmd::Playing(_) => {}
    }
}
