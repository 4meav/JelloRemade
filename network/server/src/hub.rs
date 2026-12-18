//! The realtime state: connections, presence, party positions and pings, and who watches whose cosmetics.
//! All of it is in memory and none of it is written down. Methods never block or await.

use std::collections::{HashMap, HashSet};
use std::sync::{Arc, Mutex, MutexGuard};
use std::time::{Duration, Instant};

use jello_network_proto::account::Privacy;
use jello_network_proto::Millis;
use jello_network_proto::auth::App;
use jello_network_proto::limits::{PINGS_PER_MEMBER, WS_CONNECTIONS_PER_USER};
use jello_network_proto::ping::{PartyPing, PingKind, PingSend};
use jello_network_proto::social::{Activity, Presence, PresenceState};
use jello_network_proto::ws::{MemberPosition, PresenceSet, ServerMessage};
use tokio::sync::mpsc;
use uuid::Uuid;

pub type ConnId = u64;

/// How long a player with no connection still shows as online, so a restart of the game is not news.
pub const OFFLINE_GRACE: Duration = Duration::from_secs(10);

const QUEUE: usize = 512;

/// What a connection's writer sends.
pub enum Out {
    Text(Arc<str>),
    Close(u16),
}

struct Conn {
    user: Uuid,
    session: Uuid,
    app: App,
    tx: mpsc::Sender<Out>,
    presence: PresenceSet,
    updated: Instant,
    /// Players this client asked to see, and whether it may.
    watching: HashMap<Uuid, bool>,
}

struct User {
    privacy: Privacy,
    conns: HashSet<ConnId>,
    gone_since: Option<Instant>,
    /// What friends were last told.
    published: Option<Presence>,
}

#[derive(Default)]
struct Inner {
    next: ConnId,
    conns: HashMap<ConnId, Conn>,
    users: HashMap<Uuid, User>,
    dirty: HashSet<Uuid>,
    party_of: HashMap<Uuid, Uuid>,
    parties: HashMap<Uuid, HashSet<Uuid>>,
    positions: HashMap<Uuid, MemberPosition>,
    /// Live pings per party, oldest first. Never written down.
    pings: HashMap<Uuid, Vec<PartyPing>>,
    /// Per party, the pairs of members in a block (either way round, smaller uuid first). Nothing passes between
    /// them: no pings, positions or emotes, and neither is told.
    blocks: HashMap<Uuid, Blocks>,
    watchers: HashMap<Uuid, HashSet<ConnId>>,
    /// Party members with no connection, since when.
    idle: HashMap<Uuid, Instant>,
}

/// Which rate-limit bucket a ping spends from.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum PingCost {
    /// A new ping: 3 in 3 s and 20 a minute.
    New,
    /// An update of a live ping (same id), or On my way: the separate 10 in 10 s.
    Light,
}

/// Why a ping was not sent.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum PingRefused {
    NoParty,
    /// The sender appears offline.
    Hidden,
    /// Another member's ping already has that id.
    NotYours,
    /// On my way: the ping it joins has ended.
    TargetGone,
    /// On my way: only another member's ping can be joined, and not an On my way.
    BadTarget,
    /// On my way: one per member per ping.
    AlreadyOnWay,
}

type Blocks = HashSet<(Uuid, Uuid)>;

fn pair(a: Uuid, b: Uuid) -> (Uuid, Uuid) {
    if a < b { (a, b) } else { (b, a) }
}

/// Whether `viewer` may be sent a ping from `from`: never past a block, and an On my way only to those who see the
/// ping it joins (`joined`, that ping's sender).
fn sees(blocks: Option<&Blocks>, viewer: Uuid, from: Uuid, joined: Option<Uuid>) -> bool {
    let Some(blocks) = blocks else { return true };
    !blocks.contains(&pair(viewer, from)) && joined.is_none_or(|j| !blocks.contains(&pair(viewer, j)))
}

/// The sender of the ping an On my way joins, while that ping is live.
fn joined_from(list: &[PartyPing], ping: &PartyPing) -> Option<Uuid> {
    if ping.kind != PingKind::Omw {
        return None;
    }
    let target = joins(ping)?;
    list.iter().find(|p| p.id == target).map(|p| p.from)
}

/// A ping that ended.
struct Gone {
    from: Uuid,
    id: Uuid,
    /// For an On my way, the sender of the ping it joined.
    joined: Option<Uuid>,
}

/// A presence change friends have not been told yet.
pub struct Change {
    pub user: Uuid,
    pub presence: Presence,
    /// The player disconnected, as opposed to hiding or changing activity.
    pub left: bool,
    pub hidden: bool,
}

#[derive(Default)]
pub struct Hub {
    inner: Mutex<Inner>,
}

fn encode(message: &ServerMessage) -> Arc<str> {
    serde_json::to_string(message).expect("server messages serialize").into()
}

fn push(conn: &mut Conn, out: Out) {
    let closing = matches!(out, Out::Close(_));
    if conn.tx.try_send(out).is_err() && closing {
        // The queue is full: dropping the sender ends the connection all the same.
        conn.tx = mpsc::channel(1).0;
    }
}

impl Inner {
    /// What friends should see of a connected (or just disconnected) player.
    fn view(&self, user: &User) -> Presence {
        if user.conns.is_empty() {
            return user.published.clone().unwrap_or_else(|| Presence::offline(None));
        }
        if user.privacy.appear_offline {
            return Presence::offline(None);
        }
        let best = user
            .conns
            .iter()
            .filter_map(|id| self.conns.get(id))
            .max_by_key(|c| (c.presence.state == PresenceState::InGame, c.updated));
        match best {
            None => Presence::offline(None),
            Some(_) if !user.privacy.show_server => Presence {
                state: PresenceState::Online,
                ..Presence::offline(None)
            },
            Some(c) => Presence {
                state: c.presence.state,
                activity: c.presence.activity,
                server: c.presence.server.clone(),
                dimension: c.presence.dimension.clone(),
                players: c.presence.players,
                last_seen_at: None,
            },
        }
    }

    fn send_user(&mut self, user: Uuid, text: &Arc<str>, app: Option<App>) {
        let Some(u) = self.users.get(&user) else { return };
        let ids: Vec<ConnId> = u.conns.iter().copied().collect();
        for id in ids {
            if let Some(conn) = self.conns.get_mut(&id)
                && app.is_none_or(|a| a == conn.app)
            {
                push(conn, Out::Text(text.clone()));
            }
        }
    }

    /// The other members of the user's party.
    fn party_others(&self, user: Uuid) -> Vec<Uuid> {
        self.party_of
            .get(&user)
            .and_then(|p| self.parties.get(p))
            .map(|members| members.iter().copied().filter(|m| *m != user).collect())
            .unwrap_or_default()
    }

    fn clear_position(&mut self, user: Uuid) {
        if self.positions.remove(&user).is_some() {
            let text = encode(&ServerMessage::PartyPosClear { from: user });
            for other in self.party_others(user) {
                if !self.blocked(user, other) {
                    self.send_user(other, &text, Some(App::Mod));
                }
            }
        }
    }

    /// Whether the two are in one party and one of them blocked the other.
    fn blocked(&self, a: Uuid, b: Uuid) -> bool {
        self.party_of
            .get(&a)
            .and_then(|p| self.blocks.get(p))
            .is_some_and(|blocks| blocks.contains(&pair(a, b)))
    }

    fn has_conn(&self, user: Uuid) -> bool {
        self.users.get(&user).is_some_and(|u| !u.conns.is_empty())
    }

    fn members(&self, party: Uuid) -> Vec<Uuid> {
        self.parties.get(&party).map(|m| m.iter().copied().collect()).unwrap_or_default()
    }

    /// Forgets the party's expired pings. Clients time them out on their own, so nothing is sent.
    fn prune_pings(&mut self, party: Uuid, now: Millis) {
        if let Some(list) = self.pings.get_mut(&party) {
            list.retain(|p| p.expires_at > now);
            if list.is_empty() {
                self.pings.remove(&party);
            }
        }
    }

    /// Removes the party's pings that match, and the On my way pings that joined them.
    fn remove_pings(&mut self, party: Uuid, matches: impl Fn(&PartyPing) -> bool) -> Vec<Gone> {
        let Some(list) = self.pings.get_mut(&party) else { return Vec::new() };
        let ids: HashSet<Uuid> = list.iter().filter(|p| matches(p)).map(|p| p.id).collect();
        let joined = |p: &PartyPing| p.kind == PingKind::Omw && joins(p).is_some_and(|t| ids.contains(&t));
        let gone: Vec<Gone> = list
            .iter()
            .filter(|p| ids.contains(&p.id))
            .chain(list.iter().filter(|p| !ids.contains(&p.id) && joined(p)))
            .map(|p| Gone {
                from: p.from,
                id: p.id,
                joined: joined_from(list, p),
            })
            .collect();
        list.retain(|p| !ids.contains(&p.id) && !joined(p));
        if list.is_empty() {
            self.pings.remove(&party);
        }
        gone
    }

    /// Tells the members' game clients that pings ended, but not past a block.
    fn send_clears(&mut self, party: Uuid, to: &[Uuid], gone: &[Gone]) {
        for g in gone {
            let text = encode(&ServerMessage::PingClear { from: g.from, id: g.id });
            for member in to {
                if sees(self.blocks.get(&party), *member, g.from, g.joined) {
                    self.send_user(*member, &text, Some(App::Mod));
                }
            }
        }
    }
}

/// The ping an On my way joins.
fn joins(ping: &PartyPing) -> Option<Uuid> {
    ping.target.as_ref().and_then(|t| t.ping)
}

impl Hub {
    fn lock(&self) -> MutexGuard<'_, Inner> {
        self.inner.lock().unwrap()
    }

    /// Adds a connection; `None` when the player already has the most allowed.
    pub fn register(
        &self,
        user: Uuid,
        session: Uuid,
        app: App,
        privacy: Privacy,
    ) -> Option<(ConnId, mpsc::Receiver<Out>)> {
        let mut inner = self.lock();
        if inner.users.get(&user).is_some_and(|u| u.conns.len() >= WS_CONNECTIONS_PER_USER) {
            return None;
        }
        let (tx, rx) = mpsc::channel(QUEUE);
        inner.next += 1;
        let id = inner.next;
        inner.conns.insert(
            id,
            Conn {
                user,
                session,
                app,
                tx,
                presence: PresenceSet {
                    state: PresenceState::Online,
                    activity: Some(match app {
                        App::Launcher => Activity::Launcher,
                        App::Mod => Activity::Menu,
                    }),
                    server: None,
                    dimension: None,
                    players: None,
                },
                updated: Instant::now(),
                watching: HashMap::new(),
            },
        );
        let entry = inner.users.entry(user).or_insert_with(|| User {
            privacy,
            conns: HashSet::new(),
            gone_since: None,
            published: None,
        });
        entry.privacy = privacy;
        entry.gone_since = None;
        entry.conns.insert(id);
        inner.idle.remove(&user);
        inner.dirty.insert(user);
        Some((id, rx))
    }

    pub fn unregister(&self, id: ConnId) {
        let mut inner = self.lock();
        let Some(conn) = inner.conns.remove(&id) else { return };
        for target in conn.watching.keys() {
            if let Some(set) = inner.watchers.get_mut(target) {
                set.remove(&id);
                if set.is_empty() {
                    inner.watchers.remove(target);
                }
            }
        }
        let user = conn.user;
        let mut remaining = Vec::new();
        if let Some(u) = inner.users.get_mut(&user) {
            u.conns.remove(&id);
            if u.conns.is_empty() {
                u.gone_since = Some(Instant::now());
            }
            remaining = u.conns.iter().copied().collect();
        }
        // Positions come from the game: gone with the last game connection.
        if !remaining.iter().any(|c| inner.conns.get(c).is_some_and(|c| c.app == App::Mod)) {
            inner.clear_position(user);
        }
        if remaining.is_empty() && inner.party_of.contains_key(&user) {
            inner.idle.insert(user, Instant::now());
        }
        inner.dirty.insert(user);
    }

    pub fn set_presence(&self, id: ConnId, presence: PresenceSet) {
        let mut inner = self.lock();
        if let Some(conn) = inner.conns.get_mut(&id) {
            conn.presence = presence;
            conn.updated = Instant::now();
            let user = conn.user;
            inner.dirty.insert(user);
        }
    }

    pub fn set_privacy(&self, user: Uuid, privacy: Privacy) {
        let mut inner = self.lock();
        if let Some(u) = inner.users.get_mut(&user) {
            u.privacy = privacy;
            inner.dirty.insert(user);
        }
        if !privacy.share_position {
            inner.clear_position(user);
        }
    }

    /// What friends see right now; `None` when the player is not tracked (offline).
    pub fn presence(&self, user: Uuid) -> Option<Presence> {
        let inner = self.lock();
        inner.users.get(&user).map(|u| inner.view(u))
    }

    pub fn online(&self, user: Uuid) -> bool {
        self.lock().has_conn(user)
    }

    /// The presence changes since the last call. Called once a second, which coalesces them.
    pub fn changes(&self) -> Vec<Change> {
        let mut inner = self.lock();
        let mut changes = Vec::new();

        let gone: Vec<Uuid> = inner
            .users
            .iter()
            .filter(|(_, u)| u.conns.is_empty() && u.gone_since.is_some_and(|t| t.elapsed() >= OFFLINE_GRACE))
            .map(|(id, _)| *id)
            .collect();
        for user in gone {
            if let Some(u) = inner.users.remove(&user) {
                changes.push(Change {
                    user,
                    presence: Presence::offline(None),
                    left: true,
                    hidden: u.privacy.appear_offline,
                });
            }
        }

        let dirty: Vec<Uuid> = inner.dirty.drain().collect();
        for user in dirty {
            let Some(u) = inner.users.get(&user) else { continue };
            if u.conns.is_empty() {
                continue;
            }
            let presence = inner.view(u);
            let hidden = u.privacy.appear_offline;
            // A player who connects hidden was already offline to friends.
            let same = match &u.published {
                Some(p) => *p == presence,
                None => presence.state == PresenceState::Offline,
            };
            if same {
                continue;
            }
            if let Some(u) = inner.users.get_mut(&user) {
                u.published = Some(presence.clone());
            }
            changes.push(Change {
                user,
                presence,
                left: false,
                hidden,
            });
        }
        changes
    }

    pub fn send(&self, user: Uuid, message: &ServerMessage) {
        self.lock().send_user(user, &encode(message), None);
    }

    pub fn send_many(&self, users: impl IntoIterator<Item = Uuid>, message: &ServerMessage) {
        let text = encode(message);
        let mut inner = self.lock();
        for user in users {
            inner.send_user(user, &text, None);
        }
    }

    pub fn send_conn(&self, id: ConnId, message: &ServerMessage) {
        let text = encode(message);
        if let Some(conn) = self.lock().conns.get_mut(&id) {
            push(conn, Out::Text(text));
        }
    }

    pub fn broadcast(&self, message: &ServerMessage) {
        let text = encode(message);
        for conn in self.lock().conns.values_mut() {
            push(conn, Out::Text(text.clone()));
        }
    }

    pub fn close_conn(&self, id: ConnId, code: u16) {
        if let Some(conn) = self.lock().conns.get_mut(&id) {
            push(conn, Out::Close(code));
        }
    }

    pub fn close_user(&self, user: Uuid, code: u16) {
        for conn in self.lock().conns.values_mut().filter(|c| c.user == user) {
            push(conn, Out::Close(code));
        }
    }

    pub fn close_sessions(&self, sessions: &[Uuid], code: u16) {
        for conn in self.lock().conns.values_mut().filter(|c| sessions.contains(&c.session)) {
            push(conn, Out::Close(code));
        }
    }

    pub fn close_all(&self, code: u16) {
        for conn in self.lock().conns.values_mut() {
            push(conn, Out::Close(code));
        }
    }

    /// Records who is in a party now, and which pairs of them are in a block (as blocker and blocked). An empty list
    /// ends it. A member who left takes their pings along. A member who joined, or is no longer in a block with a
    /// sender, gets the live pings they may now see.
    pub fn set_party(&self, party: Uuid, members: &[Uuid], blocks: &[(Uuid, Uuid)], now: Millis) {
        let mut inner = self.lock();
        let old = inner.parties.get(&party).cloned().unwrap_or_default();
        for user in old.iter().filter(|u| !members.contains(u)) {
            inner.clear_position(*user);
        }
        let left: HashSet<Uuid> = old.iter().filter(|u| !members.contains(u)).copied().collect();
        if members.is_empty() {
            inner.pings.remove(&party);
        } else if !left.is_empty() {
            let gone = inner.remove_pings(party, |p| left.contains(&p.from));
            let stay: Vec<Uuid> = members.iter().filter(|u| old.contains(u)).copied().collect();
            inner.send_clears(party, &stay, &gone);
        }
        let before = inner.blocks.remove(&party);
        let after: Blocks = blocks
            .iter()
            .filter(|(a, b)| a != b && members.contains(a) && members.contains(b))
            .map(|(a, b)| pair(*a, *b))
            .collect();
        inner.prune_pings(party, now);
        let live = inner.pings.get(&party).cloned().unwrap_or_default();
        for user in members {
            for ping in live.iter().filter(|p| p.from != *user) {
                let joined = joined_from(&live, ping);
                let had = old.contains(user) && sees(before.as_ref(), *user, ping.from, joined);
                if !had && sees(Some(&after), *user, ping.from, joined) {
                    let text = encode(&ServerMessage::Ping(Box::new(ping.clone())));
                    inner.send_user(*user, &text, Some(App::Mod));
                }
            }
        }
        if !after.is_empty() {
            inner.blocks.insert(party, after);
        }
        for user in old.iter().filter(|u| !members.contains(u)) {
            if inner.party_of.get(user) == Some(&party) {
                inner.party_of.remove(user);
                inner.idle.remove(user);
            }
        }
        if members.is_empty() {
            inner.parties.remove(&party);
            return;
        }
        for user in members {
            inner.party_of.insert(*user, party);
            if !inner.has_conn(*user) {
                inner.idle.entry(*user).or_insert_with(Instant::now);
            }
        }
        inner.parties.insert(party, members.iter().copied().collect());
    }

    /// Party members who have had no connection for `longer_than`.
    pub fn idle_members(&self, longer_than: Duration) -> Vec<Uuid> {
        self.lock()
            .idle
            .iter()
            .filter(|(_, since)| since.elapsed() >= longer_than)
            .map(|(id, _)| *id)
            .collect()
    }

    /// Relays a live position to the party's game clients, if the sender shares it.
    pub fn position(&self, position: MemberPosition) {
        let mut inner = self.lock();
        let from = position.from;
        let shares = inner.users.get(&from).is_some_and(|u| u.privacy.share_position);
        if !shares || !inner.party_of.contains_key(&from) {
            return;
        }
        let text = encode(&ServerMessage::PartyPos(position.clone()));
        inner.positions.insert(from, position);
        for other in inner.party_others(from) {
            if !inner.blocked(from, other) {
                inner.send_user(other, &text, Some(App::Mod));
            }
        }
    }

    pub fn clear_positions(&self) {
        let mut inner = self.lock();
        let users: Vec<Uuid> = inner.positions.keys().copied().collect();
        for user in users {
            inner.clear_position(user);
        }
    }

    /// The last positions of the other members of the user's party.
    pub fn positions_for(&self, user: Uuid) -> Vec<MemberPosition> {
        let inner = self.lock();
        inner
            .party_others(user)
            .iter()
            .filter(|m| !inner.blocked(user, **m))
            .filter_map(|m| inner.positions.get(m).cloned())
            .collect()
    }

    /// Which bucket this ping spends from: an update of a live ping of yours, or On my way, is light.
    pub fn ping_cost(&self, from: Uuid, id: Option<Uuid>, kind: PingKind, now: Millis) -> PingCost {
        if kind == PingKind::Omw {
            return PingCost::Light;
        }
        let inner = self.lock();
        let live = id.is_some_and(|id| {
            inner
                .party_of
                .get(&from)
                .and_then(|party| inner.pings.get(party))
                .is_some_and(|list| list.iter().any(|p| p.id == id && p.from == from && p.expires_at > now))
        });
        if live { PingCost::Light } else { PingCost::New }
    }

    /// Sends a ping (already validated) to the other members' game clients and keeps it live until it expires.
    /// Without an id or a kind (a beta 2 client) it gets a new id and is Go here. The same id from the same sender
    /// updates that ping. A fourth live ping replaces the sender's oldest, and everyone is told with `ping.clear`.
    pub fn ping(&self, from: Uuid, ping: PingSend, now: Millis) -> Result<PartyPing, PingRefused> {
        let mut inner = self.lock();
        let party = *inner.party_of.get(&from).ok_or(PingRefused::NoParty)?;
        if inner.users.get(&from).is_some_and(|u| u.privacy.appear_offline) {
            return Err(PingRefused::Hidden);
        }
        inner.prune_pings(party, now);
        let kind = ping.kind.unwrap_or(PingKind::Go);
        let id = ping.id.unwrap_or_else(Uuid::new_v4);
        let list = inner.pings.get(&party).map(Vec::as_slice).unwrap_or_default();
        let existing = list.iter().find(|p| p.id == id);
        if existing.is_some_and(|p| p.from != from) {
            return Err(PingRefused::NotYours);
        }
        let update = existing.is_some();

        let mut expires_at = now + kind.lifetime_ms();
        let mut target = ping.target;
        // For On my way, the sender of the ping it joins.
        let mut joined_by = None;
        if kind == PingKind::Omw {
            if let Some(joined) = target.as_ref().and_then(|t| t.ping) {
                // A ping from past a block was never sent to this member, so it is as good as gone.
                let goal = list
                    .iter()
                    .find(|p| p.id == joined && !inner.blocked(from, p.from))
                    .ok_or(PingRefused::TargetGone)?;
                if goal.from == from || goal.kind == PingKind::Omw {
                    return Err(PingRefused::BadTarget);
                }
                if list
                    .iter()
                    .any(|p| p.from == from && p.id != id && p.kind == PingKind::Omw && joins(p) == Some(joined))
                {
                    return Err(PingRefused::AlreadyOnWay);
                }
                expires_at = goal.expires_at;
                joined_by = Some(goal.from);
            }
        } else if let Some(t) = target.as_mut() {
            // Only On my way joins another ping.
            t.ping = None;
        }

        let sent = PartyPing {
            from,
            id,
            kind,
            position: ping.position,
            target,
            far: ping.far.filter(|far| *far),
            at: now,
            expires_at,
        };
        let mut gone = Vec::new();
        if update {
            let list = inner.pings.entry(party).or_default();
            if let Some(slot) = list.iter_mut().find(|p| p.id == id) {
                *slot = sent.clone();
            }
            // On my way pings that joined this one end with it.
            for p in list.iter_mut().filter(|p| p.kind == PingKind::Omw && joins(p) == Some(id)) {
                p.expires_at = expires_at;
            }
            if kind == PingKind::Omw {
                // It no longer stands on its own: whoever joined it before is let go.
                gone = inner.remove_pings(party, |p| p.kind == PingKind::Omw && joins(p) == Some(id));
            }
        } else {
            let mine: Vec<Uuid> = list.iter().filter(|p| p.from == from).map(|p| p.id).collect();
            if mine.len() >= PINGS_PER_MEMBER {
                let oldest = mine[0];
                gone = inner.remove_pings(party, |p| p.id == oldest);
            }
            inner.pings.entry(party).or_default().push(sent.clone());
        }

        let members = inner.members(party);
        inner.send_clears(party, &members, &gone);
        let text = encode(&ServerMessage::Ping(Box::new(sent.clone())));
        let to: Vec<Uuid> = members
            .into_iter()
            .filter(|m| *m != from && sees(inner.blocks.get(&party), *m, from, joined_by))
            .collect();
        for other in to {
            inner.send_user(other, &text, Some(App::Mod));
        }
        Ok(sent)
    }

    /// Takes back one of the player's live pings, or all of them without an id. The whole party, the sender's own
    /// game clients included, gets a `ping.clear` for each. Returns how many ended.
    pub fn ping_clear(&self, from: Uuid, id: Option<Uuid>, now: Millis) -> usize {
        let mut inner = self.lock();
        let Some(party) = inner.party_of.get(&from).copied() else { return 0 };
        inner.prune_pings(party, now);
        let gone = inner.remove_pings(party, |p| p.from == from && id.is_none_or(|id| p.id == id));
        let members = inner.members(party);
        inner.send_clears(party, &members, &gone);
        gone.len()
    }

    /// The live pings of the user's party, the user's own included, for `ready`. None from past a block.
    pub fn pings_for(&self, user: Uuid, now: Millis) -> Vec<PartyPing> {
        let mut inner = self.lock();
        let Some(party) = inner.party_of.get(&user).copied() else { return Vec::new() };
        inner.prune_pings(party, now);
        let list = inner.pings.get(&party).map(Vec::as_slice).unwrap_or_default();
        let blocks = inner.blocks.get(&party);
        list.iter()
            .filter(|p| sees(blocks, user, p.from, joined_from(list, p)))
            .cloned()
            .collect()
    }

    /// Ends every live ping, for the kill switch.
    pub fn clear_pings(&self) {
        let mut inner = self.lock();
        let parties: Vec<Uuid> = inner.pings.keys().copied().collect();
        for party in parties {
            let gone = inner.remove_pings(party, |_| true);
            let members = inner.members(party);
            inner.send_clears(party, &members, &gone);
        }
    }

    /// Replaces the list of players a connection watches.
    pub fn watch(&self, id: ConnId, allowed: HashMap<Uuid, bool>) {
        let mut inner = self.lock();
        let Some(conn) = inner.conns.get_mut(&id) else { return };
        let old = std::mem::replace(&mut conn.watching, allowed);
        let new: Vec<Uuid> = conn.watching.keys().copied().collect();
        for target in old.keys() {
            if let Some(set) = inner.watchers.get_mut(target) {
                set.remove(&id);
                if set.is_empty() {
                    inner.watchers.remove(target);
                }
            }
        }
        for target in new {
            inner.watchers.entry(target).or_default().insert(id);
        }
    }

    /// The connections watching a player, with the user behind each.
    pub fn watchers(&self, target: Uuid) -> Vec<(ConnId, Uuid)> {
        let inner = self.lock();
        inner
            .watchers
            .get(&target)
            .into_iter()
            .flatten()
            .filter_map(|id| inner.conns.get(id).map(|c| (*id, c.user)))
            .collect()
    }

    pub fn set_allowed(&self, id: ConnId, target: Uuid, allowed: bool) {
        if let Some(conn) = self.lock().conns.get_mut(&id)
            && let Some(entry) = conn.watching.get_mut(&target)
        {
            *entry = allowed;
        }
    }

    /// An emote goes to the clients watching the player that may see them, and never past a block in a party.
    pub fn emote(&self, from: Uuid, message: &ServerMessage) {
        let text = encode(message);
        let mut inner = self.lock();
        let ids: Vec<ConnId> = inner
            .watchers
            .get(&from)
            .into_iter()
            .flatten()
            .copied()
            .filter(|id| inner.conns.get(id).is_some_and(|c| !inner.blocked(from, c.user)))
            .collect();
        for id in ids {
            if let Some(conn) = inner.conns.get_mut(&id)
                && conn.user != from
                && conn.watching.get(&from) == Some(&true)
            {
                push(conn, Out::Text(text.clone()));
            }
        }
    }

    /// (connected players, live parties), for the admin page.
    pub fn counts(&self) -> (usize, usize) {
        let inner = self.lock();
        let players = inner.users.values().filter(|u| !u.conns.is_empty()).count();
        (players, inner.parties.len())
    }
}

#[cfg(test)]
mod tests {
    use jello_network_proto::ping::{PingTarget, PingWhat};
    use jello_network_proto::ws::Position;

    use super::*;

    const T0: Millis = 1_000_000;

    struct Member {
        uuid: Uuid,
        conn: ConnId,
        rx: mpsc::Receiver<Out>,
    }

    impl Member {
        /// What this member's game client was sent since the last call.
        fn got(&mut self) -> Vec<ServerMessage> {
            let mut out = Vec::new();
            while let Ok(message) = self.rx.try_recv() {
                if let Out::Text(text) = message {
                    out.push(serde_json::from_str(&text).expect("server message parses"));
                }
            }
            out
        }

        fn pings(&mut self) -> Vec<PartyPing> {
            self.got()
                .into_iter()
                .filter_map(|m| match m {
                    ServerMessage::Ping(p) => Some(*p),
                    _ => None,
                })
                .collect()
        }

        fn clears(&mut self) -> Vec<(Uuid, Uuid)> {
            self.got()
                .into_iter()
                .filter_map(|m| match m {
                    ServerMessage::PingClear { from, id } => Some((from, id)),
                    _ => None,
                })
                .collect()
        }
    }

    fn join(hub: &Hub, privacy: Privacy) -> Member {
        let uuid = Uuid::new_v4();
        let (conn, rx) = hub.register(uuid, Uuid::new_v4(), App::Mod, privacy).expect("registers");
        Member { uuid, conn, rx }
    }

    fn uuids(m: &[Member]) -> Vec<Uuid> {
        m.iter().map(|m| m.uuid).collect()
    }

    /// A hub with one party of `n` members.
    fn party(n: usize) -> (Hub, Uuid, Vec<Member>) {
        let hub = Hub::default();
        let members: Vec<Member> = (0..n).map(|_| join(&hub, Privacy::default())).collect();
        let party = Uuid::new_v4();
        hub.set_party(party, &uuids(&members), &[], T0);
        (hub, party, members)
    }

    /// A hub with one party of `n` members, with blocks as (blocker, blocked) by index.
    fn party_with_blocks(n: usize, blocks: &[(usize, usize)]) -> (Hub, Uuid, Vec<Member>) {
        let (hub, party, m) = party(n);
        let pairs: Vec<(Uuid, Uuid)> = blocks.iter().map(|(a, b)| (m[*a].uuid, m[*b].uuid)).collect();
        hub.set_party(party, &uuids(&m), &pairs, T0);
        (hub, party, m)
    }

    fn at(x: f64) -> Position {
        Position {
            dim: "minecraft:overworld".into(),
            x,
            y: 64.0,
            z: 0.0,
            yaw: None,
            server: Some("play.example.net".into()),
        }
    }

    fn send(id: Uuid, kind: PingKind) -> PingSend {
        PingSend {
            id: Some(id),
            kind: Some(kind),
            position: at(1.0),
            target: None,
            far: None,
        }
    }

    fn omw(id: Uuid, joins: Uuid) -> PingSend {
        PingSend {
            target: Some(PingTarget {
                what: PingWhat::Ping,
                key: None,
                entity: None,
                uuid: None,
                count: None,
                ping: Some(joins),
            }),
            ..send(id, PingKind::Omw)
        }
    }

    #[test]
    fn relays_to_the_other_members_with_a_lifetime_from_the_kind() {
        let (hub, _, mut m) = party(3);
        let id = Uuid::new_v4();
        let sent = hub.ping(m[0].uuid, send(id, PingKind::Loot), T0).unwrap();
        assert_eq!(sent.expires_at - sent.at, 30_000);
        let sender = m[0].uuid;
        for other in &mut m[1..] {
            let got = other.pings();
            assert_eq!(got.len(), 1);
            assert_eq!((got[0].from, got[0].id, got[0].kind), (sender, id, PingKind::Loot));
            assert_eq!(got[0].expires_at, T0 + 30_000);
        }
        assert!(m[0].got().is_empty(), "the sender is not echoed");
    }

    #[test]
    fn each_kind_lasts_as_planned() {
        let want = [
            (PingKind::Go, 15_000),
            (PingKind::Danger, 8_000),
            (PingKind::Loot, 30_000),
            (PingKind::Help, 30_000),
            (PingKind::Omw, 15_000),
            (PingKind::Look, 10_000),
        ];
        for (kind, ms) in want {
            assert_eq!(kind.lifetime_ms(), ms, "{kind:?}");
        }
    }

    #[test]
    fn a_beta2_ping_gets_an_id_and_is_go_here() {
        let (hub, _, mut m) = party(2);
        let old = PingSend {
            id: None,
            kind: None,
            position: at(5.0),
            target: None,
            far: None,
        };
        let sent = hub.ping(m[0].uuid, old, T0).unwrap();
        assert_eq!(sent.kind, PingKind::Go);
        assert_eq!(m[1].pings()[0].id, sent.id);
    }

    #[test]
    fn launcher_connections_do_not_get_pings() {
        let (hub, party, m) = party(1);
        let other = Uuid::new_v4();
        let (_, mut launcher) = hub.register(other, Uuid::new_v4(), App::Launcher, Privacy::default()).unwrap();
        hub.set_party(party, &[m[0].uuid, other], &[], T0);
        hub.ping(m[0].uuid, send(Uuid::new_v4(), PingKind::Go), T0).unwrap();
        assert!(launcher.try_recv().is_err());
    }

    #[test]
    fn refused_without_a_party_or_while_appearing_offline() {
        let hub = Hub::default();
        let alone = join(&hub, Privacy::default());
        assert_eq!(
            hub.ping(alone.uuid, send(Uuid::new_v4(), PingKind::Go), T0).unwrap_err(),
            PingRefused::NoParty
        );
        let hidden = join(
            &hub,
            Privacy {
                appear_offline: true,
                ..Privacy::default()
            },
        );
        hub.set_party(Uuid::new_v4(), &[alone.uuid, hidden.uuid], &[], T0);
        assert_eq!(
            hub.ping(hidden.uuid, send(Uuid::new_v4(), PingKind::Go), T0).unwrap_err(),
            PingRefused::Hidden
        );
        assert!(hub.ping(alone.uuid, send(Uuid::new_v4(), PingKind::Go), T0).is_ok());
    }

    #[test]
    fn a_fourth_ping_replaces_the_oldest_and_everyone_hears_it() {
        let (hub, _, mut m) = party(2);
        let ids: Vec<Uuid> = (0..4).map(|_| Uuid::new_v4()).collect();
        for (i, id) in ids.iter().enumerate() {
            hub.ping(m[0].uuid, send(*id, PingKind::Go), T0 + i as Millis).unwrap();
        }
        assert_eq!(m[0].clears(), vec![(m[0].uuid, ids[0])], "the sender is told too");
        assert_eq!(m[1].clears(), vec![(m[0].uuid, ids[0])]);
        let live: Vec<Uuid> = hub.pings_for(m[1].uuid, T0 + 10).iter().map(|p| p.id).collect();
        assert_eq!(live, ids[1..].to_vec());
    }

    #[test]
    fn the_cap_is_per_member() {
        let (hub, _, mut m) = party(2);
        for member in [0, 1] {
            for _ in 0..3 {
                hub.ping(m[member].uuid, send(Uuid::new_v4(), PingKind::Go), T0).unwrap();
            }
        }
        assert_eq!(hub.pings_for(m[0].uuid, T0).len(), 6);
        assert!(m[0].clears().is_empty() && m[1].clears().is_empty());
    }

    #[test]
    fn the_same_id_is_an_update_and_costs_light() {
        let (hub, _, mut m) = party(2);
        let id = Uuid::new_v4();
        assert_eq!(hub.ping_cost(m[0].uuid, Some(id), PingKind::Go, T0), PingCost::New);
        hub.ping(m[0].uuid, send(id, PingKind::Go), T0).unwrap();
        assert_eq!(hub.ping_cost(m[0].uuid, Some(id), PingKind::Danger, T0 + 300), PingCost::Light);
        assert_eq!(hub.ping_cost(m[1].uuid, Some(id), PingKind::Danger, T0 + 300), PingCost::New);
        assert_eq!(hub.ping_cost(m[0].uuid, None, PingKind::Go, T0), PingCost::New);
        assert_eq!(hub.ping_cost(m[1].uuid, None, PingKind::Omw, T0), PingCost::Light);

        let updated = hub.ping(m[0].uuid, send(id, PingKind::Danger), T0 + 300).unwrap();
        assert_eq!(updated.expires_at, T0 + 300 + 8_000);
        let live = hub.pings_for(m[0].uuid, T0 + 300);
        assert_eq!(live.len(), 1);
        assert_eq!(live[0].kind, PingKind::Danger);
        let got = m[1].pings();
        assert_eq!(got.iter().map(|p| p.kind).collect::<Vec<_>>(), vec![PingKind::Go, PingKind::Danger]);
        assert!(m[1].clears().is_empty(), "an update is not a clear");
    }

    #[test]
    fn another_members_id_is_refused() {
        let (hub, _, m) = party(2);
        let id = Uuid::new_v4();
        hub.ping(m[0].uuid, send(id, PingKind::Go), T0).unwrap();
        assert_eq!(hub.ping(m[1].uuid, send(id, PingKind::Danger), T0).unwrap_err(), PingRefused::NotYours);
    }

    #[test]
    fn take_back_one_or_all() {
        let (hub, _, mut m) = party(2);
        let ids: Vec<Uuid> = (0..3).map(|_| Uuid::new_v4()).collect();
        for id in &ids {
            hub.ping(m[0].uuid, send(*id, PingKind::Go), T0).unwrap();
        }
        m[1].got();
        assert_eq!(hub.ping_clear(m[0].uuid, Some(ids[1]), T0), 1);
        assert_eq!(m[1].clears(), vec![(m[0].uuid, ids[1])]);
        assert_eq!(hub.ping_clear(m[1].uuid, Some(ids[0]), T0), 0, "only your own");
        assert_eq!(hub.ping_clear(m[0].uuid, Some(Uuid::new_v4()), T0), 0);
        assert_eq!(hub.ping_clear(m[0].uuid, None, T0), 2);
        let mut cleared = m[1].clears();
        cleared.sort();
        let mut want = vec![(m[0].uuid, ids[0]), (m[0].uuid, ids[2])];
        want.sort();
        assert_eq!(cleared, want);
        assert_eq!(m[0].clears().len(), 3, "the sender's other game clients hear it too");
        assert!(hub.pings_for(m[0].uuid, T0).is_empty());
    }

    #[test]
    fn on_my_way_joins_a_live_ping_of_another_member_once() {
        let (hub, _, m) = party(3);
        let goal = Uuid::new_v4();
        hub.ping(m[0].uuid, send(goal, PingKind::Loot), T0).unwrap();

        assert_eq!(
            hub.ping(m[1].uuid, omw(Uuid::new_v4(), Uuid::new_v4()), T0).unwrap_err(),
            PingRefused::TargetGone
        );
        assert_eq!(
            hub.ping(m[0].uuid, omw(Uuid::new_v4(), goal), T0).unwrap_err(),
            PingRefused::BadTarget,
            "not your own ping"
        );
        let mine = Uuid::new_v4();
        let sent = hub.ping(m[1].uuid, omw(mine, goal), T0 + 1_000).unwrap();
        assert_eq!(sent.expires_at, T0 + 30_000, "as long as its target");
        assert_eq!(
            hub.ping(m[1].uuid, omw(Uuid::new_v4(), goal), T0 + 1_000).unwrap_err(),
            PingRefused::AlreadyOnWay
        );
        assert!(hub.ping(m[1].uuid, omw(mine, goal), T0 + 2_000).is_ok(), "the same id is an update");
        assert_eq!(
            hub.ping(m[2].uuid, omw(Uuid::new_v4(), mine), T0).unwrap_err(),
            PingRefused::BadTarget,
            "not another On my way"
        );
        assert!(hub.ping(m[2].uuid, omw(Uuid::new_v4(), goal), T0).is_ok());
    }

    #[test]
    fn on_my_way_alone_lasts_15_s() {
        let (hub, _, m) = party(2);
        let sent = hub.ping(m[1].uuid, send(Uuid::new_v4(), PingKind::Omw), T0).unwrap();
        assert_eq!(sent.expires_at, T0 + 15_000);
    }

    #[test]
    fn on_my_way_ends_with_its_target() {
        let (hub, _, mut m) = party(2);
        let goal = Uuid::new_v4();
        let mine = Uuid::new_v4();
        hub.ping(m[0].uuid, send(goal, PingKind::Go), T0).unwrap();
        hub.ping(m[1].uuid, omw(mine, goal), T0).unwrap();
        // The target changes kind: the On my way follows its new lifetime.
        hub.ping(m[0].uuid, send(goal, PingKind::Danger), T0 + 100).unwrap();
        let live = hub.pings_for(m[0].uuid, T0 + 100);
        assert!(live.iter().all(|p| p.expires_at == T0 + 100 + 8_000));
        m[1].got();
        hub.ping_clear(m[0].uuid, Some(goal), T0 + 200);
        let mut cleared = m[1].clears();
        cleared.sort();
        let mut want = vec![(m[0].uuid, goal), (m[1].uuid, mine)];
        want.sort();
        assert_eq!(cleared, want);
        assert!(hub.pings_for(m[0].uuid, T0 + 200).is_empty());
    }

    #[test]
    fn expired_pings_are_forgotten_and_do_not_count() {
        let (hub, _, mut m) = party(2);
        let first = Uuid::new_v4();
        hub.ping(m[0].uuid, send(first, PingKind::Danger), T0).unwrap();
        for _ in 0..2 {
            hub.ping(m[0].uuid, send(Uuid::new_v4(), PingKind::Loot), T0).unwrap();
        }
        let later = T0 + 8_000;
        assert_eq!(hub.pings_for(m[1].uuid, later).len(), 2, "Danger lasted 8 s");
        assert_eq!(hub.ping_cost(m[0].uuid, Some(first), PingKind::Danger, later), PingCost::New);
        hub.ping(m[0].uuid, send(Uuid::new_v4(), PingKind::Go), later).unwrap();
        assert!(m[1].clears().is_empty(), "nothing live was replaced");
        assert!(hub.pings_for(m[1].uuid, T0 + 60_000).is_empty());
    }

    #[test]
    fn leaving_takes_your_pings_and_the_on_my_ways_joined_to_them() {
        let (hub, party, mut m) = party(3);
        let goal = Uuid::new_v4();
        let mine = Uuid::new_v4();
        let keep = Uuid::new_v4();
        hub.ping(m[0].uuid, send(goal, PingKind::Go), T0).unwrap();
        hub.ping(m[1].uuid, omw(mine, goal), T0).unwrap();
        hub.ping(m[2].uuid, send(keep, PingKind::Look), T0).unwrap();
        for member in &mut m {
            member.got();
        }
        hub.set_party(party, &[m[1].uuid, m[2].uuid], &[], T0 + 10);
        let mut cleared = m[2].clears();
        cleared.sort();
        let mut want = vec![(m[0].uuid, goal), (m[1].uuid, mine)];
        want.sort();
        assert_eq!(cleared, want);
        let live: Vec<Uuid> = hub.pings_for(m[1].uuid, T0 + 10).iter().map(|p| p.id).collect();
        assert_eq!(live, vec![keep]);
        assert_eq!(
            hub.ping(m[0].uuid, send(Uuid::new_v4(), PingKind::Go), T0).unwrap_err(),
            PingRefused::NoParty
        );

        hub.set_party(party, &[], &[], T0 + 20);
        assert!(hub.pings_for(m[1].uuid, T0 + 20).is_empty(), "the party ended");
    }

    #[test]
    fn a_member_who_joins_gets_the_live_pings() {
        let (hub, party, m) = party(2);
        let a = Uuid::new_v4();
        hub.ping(m[0].uuid, send(a, PingKind::Help), T0).unwrap();
        let mut late = join(&hub, Privacy::default());
        hub.set_party(party, &[m[0].uuid, m[1].uuid, late.uuid], &[], T0 + 5_000);
        let got = late.pings();
        assert_eq!(got.len(), 1);
        assert_eq!(got[0].id, a);
        assert_eq!(got[0].expires_at, T0 + 30_000, "the original lifetime, not a new one");
    }

    #[test]
    fn ready_snapshot_includes_your_own() {
        let (hub, _, m) = party(2);
        hub.ping(m[0].uuid, send(Uuid::new_v4(), PingKind::Go), T0).unwrap();
        hub.ping(m[1].uuid, send(Uuid::new_v4(), PingKind::Go), T0).unwrap();
        assert_eq!(hub.pings_for(m[0].uuid, T0).len(), 2);
        assert!(hub.pings_for(Uuid::new_v4(), T0).is_empty());
    }

    #[test]
    fn the_kill_switch_clears_every_party() {
        let (hub, _, mut m) = party(2);
        hub.ping(m[0].uuid, send(Uuid::new_v4(), PingKind::Go), T0).unwrap();
        m[1].got();
        hub.clear_pings();
        assert_eq!(m[1].clears().len(), 1);
        assert!(hub.pings_for(m[0].uuid, T0).is_empty());
    }

    #[test]
    fn far_false_is_not_sent() {
        let (hub, _, mut m) = party(2);
        let mut ping = send(Uuid::new_v4(), PingKind::Go);
        ping.far = Some(false);
        hub.ping(m[0].uuid, ping, T0).unwrap();
        assert_eq!(m[1].pings()[0].far, None);
    }

    fn sorted<T: Ord>(mut v: Vec<T>) -> Vec<T> {
        v.sort();
        v
    }

    fn ids(pings: &[PartyPing]) -> Vec<Uuid> {
        sorted(pings.iter().map(|p| p.id).collect())
    }

    #[test]
    fn pings_and_their_clears_do_not_pass_a_block_either_way() {
        // 0 blocked 1. 2 is in a block with nobody.
        let (hub, _, mut m) = party_with_blocks(3, &[(0, 1)]);
        let a = Uuid::new_v4();
        let b = Uuid::new_v4();
        assert!(hub.ping(m[0].uuid, send(a, PingKind::Danger), T0).is_ok(), "the sender is not told");
        assert!(hub.ping(m[1].uuid, send(b, PingKind::Go), T0).is_ok(), "nor is the other one");
        assert!(m[0].got().is_empty());
        assert!(m[1].got().is_empty());
        assert_eq!(ids(&m[2].pings()), sorted(vec![a, b]));

        // A fourth ping replaces 0's oldest, then 0 takes the rest back: 1 hears none of it.
        for i in 0..3 {
            hub.ping(m[0].uuid, send(Uuid::new_v4(), PingKind::Go), T0 + 1 + i).unwrap();
        }
        hub.ping_clear(m[0].uuid, None, T0 + 10);
        assert!(m[1].got().is_empty());
        assert_eq!(m[2].clears().len(), 4);
    }

    #[test]
    fn positions_do_not_pass_a_block_either_way() {
        // 1 blocked 0.
        let (hub, party, mut m) = party_with_blocks(3, &[(1, 0)]);
        for member in [0, 1] {
            hub.position(MemberPosition {
                from: m[member].uuid,
                position: at(member as f64),
                at: T0,
            });
        }
        assert!(m[0].got().is_empty());
        assert!(m[1].got().is_empty());
        assert_eq!(m[2].got().len(), 2);
        assert!(hub.positions_for(m[0].uuid).is_empty(), "nor in the ready snapshot");
        assert!(hub.positions_for(m[1].uuid).is_empty());
        assert_eq!(hub.positions_for(m[2].uuid).len(), 2);

        // 0 leaves: only 2 is told to drop the position.
        hub.set_party(party, &[m[1].uuid, m[2].uuid], &[], T0 + 10);
        assert!(m[1].got().is_empty());
        let cleared: Vec<ServerMessage> = m[2].got();
        assert!(matches!(cleared.as_slice(), [ServerMessage::PartyPosClear { from }] if *from == m[0].uuid));
    }

    #[test]
    fn emotes_do_not_pass_a_block_either_way() {
        let (hub, _, mut m) = party_with_blocks(3, &[(0, 1)]);
        let everyone = |hub: &Hub, viewer: &Member, others: &[&Member]| {
            hub.watch(viewer.conn, others.iter().map(|o| (o.uuid, true)).collect());
        };
        everyone(&hub, &m[0], &[&m[1], &m[2]]);
        everyone(&hub, &m[1], &[&m[0], &m[2]]);
        everyone(&hub, &m[2], &[&m[0], &m[1]]);
        for member in [0, 1] {
            let from = m[member].uuid;
            hub.emote(
                from,
                &ServerMessage::EmotePlay {
                    from,
                    emote: Some("wave".into()),
                    at: T0,
                },
            );
        }
        assert!(m[0].got().is_empty());
        assert!(m[1].got().is_empty());
        assert_eq!(m[2].got().len(), 2);
    }

    #[test]
    fn joining_and_ready_skip_pings_from_past_a_block() {
        let (hub, party, mut m) = party(2);
        let goal = Uuid::new_v4();
        let on_way = Uuid::new_v4();
        let look = Uuid::new_v4();
        hub.ping(m[0].uuid, send(goal, PingKind::Loot), T0).unwrap();
        hub.ping(m[1].uuid, omw(on_way, goal), T0).unwrap();
        hub.ping(m[1].uuid, send(look, PingKind::Look), T0).unwrap();
        m[0].got();
        m[1].got();

        // The newcomer blocked 0: not 0's ping, nor the On my way that joins it.
        let mut late = join(&hub, Privacy::default());
        hub.set_party(party, &[m[0].uuid, m[1].uuid, late.uuid], &[(late.uuid, m[0].uuid)], T0 + 100);
        assert_eq!(ids(&late.pings()), vec![look]);
        assert_eq!(ids(&hub.pings_for(late.uuid, T0 + 100)), vec![look]);
        assert_eq!(ids(&hub.pings_for(m[1].uuid, T0 + 100)), sorted(vec![goal, on_way, look]));
        assert!(m[0].got().is_empty() && m[1].got().is_empty(), "the others are not sent them again");
    }

    #[test]
    fn on_my_way_does_not_pass_a_block() {
        // 1 blocked 0.
        let (hub, _, mut m) = party_with_blocks(3, &[(1, 0)]);
        let goal = Uuid::new_v4();
        hub.ping(m[0].uuid, send(goal, PingKind::Go), T0).unwrap();
        assert_eq!(
            hub.ping(m[1].uuid, omw(Uuid::new_v4(), goal), T0).unwrap_err(),
            PingRefused::TargetGone,
            "as if the ping were gone"
        );
        let mine = Uuid::new_v4();
        hub.ping(m[2].uuid, omw(mine, goal), T0).unwrap();
        assert!(m[1].got().is_empty(), "2 is on the way to a ping 1 never saw");
        assert_eq!(ids(&m[0].pings()), vec![mine]);

        hub.ping_clear(m[0].uuid, Some(goal), T0 + 10);
        assert!(m[1].got().is_empty());
        assert_eq!(sorted(m[2].clears()), sorted(vec![(m[0].uuid, goal), (m[2].uuid, mine)]));
    }

    #[test]
    fn unblocking_sends_the_live_pings_once() {
        let (hub, party, mut m) = party_with_blocks(2, &[(0, 1)]);
        let a = Uuid::new_v4();
        hub.ping(m[0].uuid, send(a, PingKind::Help), T0).unwrap();
        assert!(m[1].got().is_empty());
        let members = uuids(&m);
        hub.set_party(party, &members, &[], T0 + 100);
        assert_eq!(ids(&m[1].pings()), vec![a]);
        hub.set_party(party, &members, &[], T0 + 200);
        assert!(m[1].got().is_empty(), "not again");
        assert!(m[0].got().is_empty());
        hub.ping(m[0].uuid, send(Uuid::new_v4(), PingKind::Go), T0 + 300).unwrap();
        assert_eq!(m[1].pings().len(), 1, "new pings pass again");
    }
}
