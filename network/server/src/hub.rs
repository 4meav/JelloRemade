//! The realtime state: connections, presence, party positions and who watches whose cosmetics.
//! All of it is in memory and none of it is written down. Methods never block or await.

use std::collections::{HashMap, HashSet};
use std::sync::{Arc, Mutex, MutexGuard};
use std::time::{Duration, Instant};

use jello_network_proto::account::Privacy;
use jello_network_proto::auth::App;
use jello_network_proto::limits::WS_CONNECTIONS_PER_USER;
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
    watchers: HashMap<Uuid, HashSet<ConnId>>,
    /// Party members with no connection, since when.
    idle: HashMap<Uuid, Instant>,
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
                self.send_user(other, &text, Some(App::Mod));
            }
        }
    }

    fn has_conn(&self, user: Uuid) -> bool {
        self.users.get(&user).is_some_and(|u| !u.conns.is_empty())
    }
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

    /// Records who is in a party now. An empty list ends it.
    pub fn set_party(&self, party: Uuid, members: &[Uuid]) {
        let mut inner = self.lock();
        let old = inner.parties.get(&party).cloned().unwrap_or_default();
        for user in old.iter().filter(|u| !members.contains(u)) {
            inner.clear_position(*user);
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
            inner.send_user(other, &text, Some(App::Mod));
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
            .filter_map(|m| inner.positions.get(m).cloned())
            .collect()
    }

    /// Ping here: to the other members' game clients. False without a party.
    pub fn ping(&self, ping: MemberPosition) -> bool {
        let mut inner = self.lock();
        let from = ping.from;
        if !inner.party_of.contains_key(&from) {
            return false;
        }
        let text = encode(&ServerMessage::Ping(ping));
        for other in inner.party_others(from) {
            inner.send_user(other, &text, Some(App::Mod));
        }
        true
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

    /// An emote goes to the clients watching the player that may see them.
    pub fn emote(&self, from: Uuid, message: &ServerMessage) {
        let text = encode(message);
        let mut inner = self.lock();
        let ids: Vec<ConnId> = inner.watchers.get(&from).into_iter().flatten().copied().collect();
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
