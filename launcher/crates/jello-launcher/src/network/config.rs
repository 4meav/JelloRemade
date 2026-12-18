//! `<data root>/network.json`: the opt-in and privacy choices, shared with the game. The launcher starts
//! the game with `-Djello.network.file=<this file>`. No tokens live here: the launcher's Jello refresh
//! token is in the OS keyring and the game does its own Mojang handshake.
//!
//! ```json
//! { "version": 1, "server": "https://…",
//!   "servers": [ { "name": "Home server", "url": "https://…" } ],
//!   "accounts": { "<uuid with dashes>": { "name": "…", "joinedOn": { "https://…": 0 },
//!       "privacy": { "appearOffline": false, "showServer": true, "sharePosition": true, "showCosmetics": true },
//!       "sync": { "enabled": false, "settings": true, "keybinds": true, "hud": true,
//!                 "waypoints": true, "atlas": false, "profiles": true } } } }
//! ```
//!
//! `server` is the one in use; none means no server, until the player adds one. `joinedOn` maps each server
//! the account joined to when. Beta 1 wrote one `joined` flag per account instead: it still counts, for
//! [`THIS_PC`] only, until the account has a `joinedOn`. The game reads this file with the same rules.
//!
//! Unknown keys are kept: every write re-reads the file, changes only its own fields and replaces the
//! file atomically.
use super::types::{Kind, Privacy, SyncPrefs};
use jello_core::t;
use serde_json::{Map, Value, json};
use std::path::{Path, PathBuf};

/// Where a server run on this PC listens (network/README.md). Offered in one click when it answers; never
/// used on its own.
pub const THIS_PC: &str = "http://127.0.0.1:8787";

/// How far an Orbit address can be trusted with a session. The game applies the same rule.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Safety {
    /// https.
    Secure,
    /// Plain http to this computer: nothing crosses the network.
    ThisPc,
    /// Plain http to a home-network or Tailscale address typed as numbers: allowed, said plainly.
    Unencrypted,
    Refused,
}

impl Safety {
    pub fn allowed(self) -> bool {
        self != Safety::Refused
    }
}

/// https anywhere; plain http to this computer, or to 10/8, 172.16/12, 192.168/16 or 100.64/10 typed as
/// numbers. Host names stay https-only, whatever they resolve to.
pub fn safety(url: &str) -> Safety {
    let Ok(u) = reqwest::Url::parse(url) else { return Safety::Refused };
    if !u.username().is_empty() || u.password().is_some() {
        return Safety::Refused;
    }
    let Some(host) = u.host_str() else { return Safety::Refused };
    match u.scheme() {
        "https" => Safety::Secure,
        "http" if matches!(host, "localhost" | "127.0.0.1" | "[::1]") => Safety::ThisPc,
        "http" => match host.parse::<std::net::Ipv4Addr>().map(|ip| ip.octets()) {
            Ok([10, ..]) | Ok([192, 168, ..]) => Safety::Unencrypted,
            Ok([172, b, ..]) if (16..=31).contains(&b) => Safety::Unencrypted,
            Ok([100, b, ..]) if (64..=127).contains(&b) => Safety::Unencrypted,
            _ => Safety::Refused,
        },
        _ => Safety::Refused,
    }
}

/// An address as stored and compared: trimmed, without a trailing slash.
pub fn origin(url: &str) -> String {
    url.trim().trim_end_matches('/').to_string()
}

/// "orbit.mybox.net", or "192.168.1.20:8787": what a server row shows under its name.
pub fn host_of(url: &str) -> String {
    match reqwest::Url::parse(url) {
        Ok(u) => match (u.host_str(), u.port()) {
            (Some(h), Some(p)) => format!("{h}:{p}"),
            (Some(h), None) => h.to_string(),
            _ => url.to_string(),
        },
        Err(_) => url.to_string(),
    }
}

/// A saved server.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Saved {
    pub name: String,
    pub url: String,
}

#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct AccountCfg {
    pub name: String,
    /// Joined on the server in use.
    pub joined: bool,
    pub joined_at: i64,
    pub privacy: Privacy,
    pub sync: SyncPrefs,
}

#[derive(Clone, Debug)]
pub struct NetFile {
    path: PathBuf,
}

/// "0123…" (32 hex) -> "01234567-89ab-cdef-0123-456789abcdef", lowercase. Other input is returned as is.
pub fn dashed(uuid: &str) -> String {
    let u: String = uuid.chars().filter(|c| *c != '-').collect::<String>().to_ascii_lowercase();
    if u.len() != 32 || !u.bytes().all(|b| b.is_ascii_hexdigit()) {
        return uuid.to_ascii_lowercase();
    }
    format!("{}-{}-{}-{}-{}", &u[..8], &u[8..12], &u[12..16], &u[16..20], &u[20..])
}

pub fn undashed(uuid: &str) -> String {
    uuid.chars().filter(|c| *c != '-').collect::<String>().to_ascii_lowercase()
}

fn read(path: &Path) -> Value {
    std::fs::read_to_string(path)
        .ok()
        .and_then(|t| serde_json::from_str::<Value>(t.trim_start_matches('\u{feff}')).ok())
        .filter(Value::is_object)
        .unwrap_or_else(|| json!({ "version": 1 }))
}

fn flag(v: &Value, key: &str, default: bool) -> bool {
    v.get(key).and_then(Value::as_bool).unwrap_or(default)
}

impl NetFile {
    pub fn new(root: &Path) -> NetFile {
        NetFile { path: root.join("network.json") }
    }

    pub fn path(&self) -> &Path {
        &self.path
    }

    /// The server in use: `JELLO_NETWORK_URL`, then the file. None until the player adds one.
    pub fn server(&self) -> Option<String> {
        env_server().or_else(|| read(&self.path).get("server").and_then(Value::as_str).map(origin).filter(|s| !s.is_empty()))
    }

    /// The saved servers, in the order they were added.
    pub fn servers(&self) -> Vec<Saved> {
        read(&self.path)
            .get("servers")
            .and_then(Value::as_array)
            .map(|a| {
                a.iter()
                    .filter_map(|e| Some(Saved { name: e.get("name")?.as_str()?.trim().to_string(), url: origin(e.get("url")?.as_str()?) }))
                    .filter(|s| !s.url.is_empty())
                    .collect()
            })
            .unwrap_or_default()
    }

    /// What a server is called here: its saved name, "This PC" for this computer, else its host.
    pub fn name_of(&self, url: &str) -> String {
        let url = origin(url);
        if let Some(s) = self.servers().into_iter().find(|s| s.url == url && !s.name.is_empty()) {
            return s.name;
        }
        if safety(&url) == Safety::ThisPc { t!("common.this_pc").into() } else { host_of(&url) }
    }

    /// Save a server (or rename a saved one), and make it the one in use when `use_it`.
    pub fn save_server(&self, name: &str, url: &str, use_it: bool) -> std::io::Result<()> {
        let url = origin(url);
        self.edit(|root| {
            let list = root.entry("servers").or_insert_with(|| json!([]));
            if !list.is_array() {
                *list = json!([]);
            }
            let list = list.as_array_mut().expect("array");
            let entry = json!({ "name": name.trim(), "url": url });
            match list.iter_mut().find(|e| e.get("url").and_then(Value::as_str).map(origin).as_deref() == Some(url.as_str())) {
                Some(e) => *e = entry,
                None => list.push(entry),
            }
            if use_it {
                root.insert("server".into(), json!(url));
            }
        })
    }

    /// Make a server the one in use (None: no server).
    pub fn use_server(&self, url: Option<&str>) -> std::io::Result<()> {
        self.edit(|root| match url {
            Some(u) => {
                root.insert("server".into(), json!(origin(u)));
            }
            None => {
                root.remove("server");
            }
        })
    }

    /// Forget a saved server; the one in use becomes no server.
    pub fn remove_server(&self, url: &str) -> std::io::Result<()> {
        let url = origin(url);
        self.edit(|root| {
            if let Some(list) = root.get_mut("servers").and_then(Value::as_array_mut) {
                list.retain(|e| e.get("url").and_then(Value::as_str).map(origin).as_deref() != Some(url.as_str()));
            }
            if root.get("server").and_then(Value::as_str).map(origin).as_deref() == Some(url.as_str()) {
                root.remove("server");
            }
        })
    }

    /// The servers an account has joined.
    pub fn joined_on(&self, uuid: &str) -> Vec<String> {
        let v = read(&self.path);
        let Some(a) = v.get("accounts").and_then(|a| a.get(dashed(uuid))) else { return Vec::new() };
        match a.get("joinedOn").and_then(Value::as_object) {
            Some(on) => on.keys().map(|k| origin(k)).collect(),
            None if flag(a, "joined", false) => vec![THIS_PC.to_string()],
            None => Vec::new(),
        }
    }

    /// The choices of one account, with `joined` for the server in use; defaults (not joined) when none.
    #[cfg(test)]
    pub fn account(&self, uuid: &str) -> AccountCfg {
        self.account_on(uuid, self.server().as_deref())
    }

    /// [`Self::account`] with `joined` for a given server.
    pub fn account_on(&self, uuid: &str, server: Option<&str>) -> AccountCfg {
        let v = read(&self.path);
        let Some(a) = v.get("accounts").and_then(|a| a.get(dashed(uuid))) else {
            return AccountCfg::default();
        };
        let (joined, joined_at) = match (server.map(origin), a.get("joinedOn").and_then(Value::as_object)) {
            (None, _) => (false, 0),
            (Some(s), Some(on)) => match on.iter().find(|(k, _)| origin(k) == s) {
                Some((_, at)) => (true, at.as_i64().unwrap_or(0)),
                None => (false, 0),
            },
            (Some(s), None) => (flag(a, "joined", false) && s == THIS_PC, a.get("joinedAt").and_then(Value::as_i64).unwrap_or(0)),
        };
        let p = a.get("privacy").cloned().unwrap_or(Value::Null);
        let s = a.get("sync").cloned().unwrap_or(Value::Null);
        let pd = Privacy::default();
        let sd = SyncPrefs::default();
        let mut sync = SyncPrefs { enabled: flag(&s, "enabled", sd.enabled), ..sd };
        for k in Kind::ALL {
            sync.set(k, flag(&s, k.wire(), sd.get(k)));
        }
        AccountCfg {
            name: a.get("name").and_then(Value::as_str).unwrap_or_default().to_string(),
            joined,
            joined_at,
            privacy: Privacy {
                appear_offline: flag(&p, "appearOffline", pd.appear_offline),
                show_server: flag(&p, "showServer", pd.show_server),
                share_position: flag(&p, "sharePosition", pd.share_position),
                show_cosmetics: flag(&p, "showCosmetics", pd.show_cosmetics),
            },
            sync,
        }
    }

    #[cfg(test)]
    pub fn set_account(&self, uuid: &str, cfg: &AccountCfg) -> std::io::Result<()> {
        self.set_account_on(uuid, cfg, self.server().as_deref())
    }

    /// Save an account's choices, with `joined` for a given server (the others keep theirs).
    pub fn set_account_on(&self, uuid: &str, cfg: &AccountCfg, server: Option<&str>) -> std::io::Result<()> {
        let mut v = read(&self.path);
        let root = v.as_object_mut().expect("read() returns an object");
        root.entry("version").or_insert(json!(1));
        let accounts = root.entry("accounts").or_insert_with(|| Value::Object(Map::new()));
        if !accounts.is_object() {
            *accounts = Value::Object(Map::new());
        }
        let entry = accounts.as_object_mut().expect("object").entry(dashed(uuid)).or_insert_with(|| Value::Object(Map::new()));
        if !entry.is_object() {
            *entry = Value::Object(Map::new());
        }
        let e = entry.as_object_mut().expect("object");
        e.insert("name".into(), json!(cfg.name));
        // `joined` is per server: the server in use gains or loses its entry, the others keep theirs
        let legacy = (!e.contains_key("joinedOn") && flag(&Value::Object(e.clone()), "joined", false))
            .then(|| e.get("joinedAt").and_then(Value::as_i64).unwrap_or(0));
        let on = e.entry("joinedOn").or_insert_with(|| Value::Object(Map::new()));
        if !on.is_object() {
            *on = Value::Object(Map::new());
        }
        let on = on.as_object_mut().expect("object");
        if let Some(at) = legacy {
            on.insert(THIS_PC.into(), json!(at));
        }
        if let Some(server) = server.map(origin) {
            on.retain(|k, _| origin(k) != server);
            if cfg.joined {
                on.insert(server, json!(cfg.joined_at));
            }
        }
        merge(e, "privacy", [
            ("appearOffline", cfg.privacy.appear_offline),
            ("showServer", cfg.privacy.show_server),
            ("sharePosition", cfg.privacy.share_position),
            ("showCosmetics", cfg.privacy.show_cosmetics),
        ]);
        let mut sync = vec![("enabled", cfg.sync.enabled)];
        sync.extend(Kind::ALL.iter().map(|k| (k.wire(), cfg.sync.get(*k))));
        merge(e, "sync", sync);
        write_atomic(&self.path, &serde_json::to_vec_pretty(&v)?)
    }
}

impl NetFile {
    /// Re-read, change, write back atomically.
    fn edit(&self, f: impl FnOnce(&mut Map<String, Value>)) -> std::io::Result<()> {
        let mut v = read(&self.path);
        let root = v.as_object_mut().expect("read() returns an object");
        root.entry("version").or_insert(json!(1));
        f(root);
        write_atomic(&self.path, &serde_json::to_vec_pretty(&v)?)
    }
}

/// `JELLO_NETWORK_URL`, for tests and running against a server by hand. It wins over the file.
pub fn env_server() -> Option<String> {
    std::env::var("JELLO_NETWORK_URL").ok().map(|s| origin(&s)).filter(|s| !s.is_empty())
}

fn merge<'a>(e: &mut Map<String, Value>, key: &str, values: impl IntoIterator<Item = (&'a str, bool)>) {
    let slot = e.entry(key.to_string()).or_insert_with(|| Value::Object(Map::new()));
    if !slot.is_object() {
        *slot = Value::Object(Map::new());
    }
    let m = slot.as_object_mut().expect("object");
    for (k, v) in values {
        m.insert(k.to_string(), json!(v));
    }
}

/// Write to a temporary file beside the target, then rename over it.
pub fn write_atomic(path: &Path, data: &[u8]) -> std::io::Result<()> {
    if let Some(dir) = path.parent() {
        std::fs::create_dir_all(dir)?;
    }
    let mut name = path.file_name().unwrap_or_default().to_os_string();
    name.push(format!(".{}.tmp", std::process::id()));
    let tmp = path.with_file_name(name);
    std::fs::write(&tmp, data)?;
    if let Err(e) = std::fs::rename(&tmp, path) {
        let _ = std::fs::remove_file(&tmp);
        return Err(e);
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp() -> (tempfile::TempDir, NetFile) {
        let d = tempfile::tempdir().unwrap();
        let f = NetFile::new(d.path());
        (d, f)
    }

    #[test]
    fn address_rule() {
        assert_eq!(safety("https://orbit.example.net"), Safety::Secure);
        assert_eq!(safety("http://127.0.0.1:8787"), Safety::ThisPc);
        assert_eq!(safety("http://localhost:8787"), Safety::ThisPc);
        assert_eq!(safety("http://[::1]:8787"), Safety::ThisPc);
        for home in ["http://10.0.0.5:8787", "http://172.16.0.1", "http://172.31.255.1", "http://192.168.1.20:8787", "http://100.64.0.1", "http://100.127.9.9"] {
            assert_eq!(safety(home), Safety::Unencrypted, "{home}");
        }
        for bad in ["http://orbit.example.net", "http://8.8.8.8", "http://172.32.0.1", "http://100.128.0.1", "http://192.169.0.1", "https://u:p@orbit.example.net", "ftp://10.0.0.1", "nonsense"] {
            assert_eq!(safety(bad), Safety::Refused, "{bad}");
        }
    }

    #[test]
    fn no_server_until_one_is_added() {
        if env_server().is_some() {
            return;
        }
        let (_d, f) = temp();
        assert_eq!(f.server(), None);
        f.save_server("Home server", "https://orbit.example.net/", true).unwrap();
        assert_eq!(f.server().as_deref(), Some("https://orbit.example.net"));
        assert_eq!(f.name_of("https://orbit.example.net"), "Home server");
        assert_eq!(f.name_of(THIS_PC), "This PC");
        f.save_server("Home", "https://orbit.example.net", false).unwrap();
        assert_eq!(f.servers().len(), 1);
        f.remove_server("https://orbit.example.net").unwrap();
        assert_eq!(f.server(), None);
        assert!(f.servers().is_empty());
    }

    #[test]
    fn joined_is_per_server_and_beta1_counts_for_this_pc() {
        if env_server().is_some() {
            return;
        }
        let (_d, f) = temp();
        let uuid = "0123456789abcdef0123456789abcdef";
        // a beta 1 file: one flag, no server key
        let old = json!({ "version": 1, "accounts": { dashed(uuid): { "name": "Nova", "joined": true, "joinedAt": 5 } } });
        write_atomic(f.path(), old.to_string().as_bytes()).unwrap();
        assert!(!f.account(uuid).joined, "no server in use");
        f.use_server(Some(THIS_PC)).unwrap();
        assert!(f.account(uuid).joined);
        f.save_server("Home", "https://orbit.example.net", true).unwrap();
        assert!(!f.account(uuid).joined, "never joined there");
        // joining there keeps This PC
        let mut c = f.account(uuid);
        c.joined = true;
        c.joined_at = 9;
        f.set_account(uuid, &c).unwrap();
        assert!(f.account(uuid).joined);
        assert_eq!(f.joined_on(uuid).len(), 2);
        // leaving there keeps This PC too
        c.joined = false;
        f.set_account(uuid, &c).unwrap();
        assert!(!f.account(uuid).joined);
        f.use_server(Some(THIS_PC)).unwrap();
        assert!(f.account(uuid).joined);
        assert_eq!(f.account(uuid).joined_at, 5);
    }
}
