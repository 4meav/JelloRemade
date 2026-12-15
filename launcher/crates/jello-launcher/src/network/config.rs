//! `<data root>/network.json`: the opt-in and privacy choices, shared with the game. The launcher starts
//! the game with `-Djello.network.file=<this file>`. No tokens live here: the launcher's Jello refresh
//! token is in the OS keyring and the game does its own Mojang handshake.
//!
//! ```json
//! { "version": 1, "server": "https://…",
//!   "accounts": { "<uuid with dashes>": { "name": "…", "joined": true, "joinedAt": 0,
//!       "privacy": { "appearOffline": false, "showServer": true, "sharePosition": true, "showCosmetics": true },
//!       "sync": { "enabled": false, "settings": true, "keybinds": true, "hud": true,
//!                 "waypoints": true, "atlas": false, "profiles": true } } } }
//! ```
//!
//! Unknown keys are kept: every write re-reads the file, changes only its own fields and replaces the
//! file atomically.
use super::types::{Kind, Privacy, SyncPrefs};
use serde_json::{Map, Value, json};
use std::path::{Path, PathBuf};

/// Where the service lives when neither `JELLO_NETWORK_URL` nor the file says: the protocol's local
/// default. No public host has been chosen, so out of the box nothing leaves this PC.
pub const DEFAULT_SERVER: &str = "http://127.0.0.1:8787";

#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct AccountCfg {
    pub name: String,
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

    /// The server to use: `JELLO_NETWORK_URL`, then the file, then the built-in default.
    pub fn server(&self) -> String {
        std::env::var("JELLO_NETWORK_URL")
            .ok()
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty())
            .or_else(|| read(&self.path).get("server").and_then(Value::as_str).map(str::to_string))
            .unwrap_or_else(|| DEFAULT_SERVER.to_string())
            .trim_end_matches('/')
            .to_string()
    }

    /// The choices of one account; all defaults (not joined) when it has none.
    pub fn account(&self, uuid: &str) -> AccountCfg {
        let v = read(&self.path);
        let Some(a) = v.get("accounts").and_then(|a| a.get(dashed(uuid))) else {
            return AccountCfg::default();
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
            joined: flag(a, "joined", false),
            joined_at: a.get("joinedAt").and_then(Value::as_i64).unwrap_or(0),
            privacy: Privacy {
                appear_offline: flag(&p, "appearOffline", pd.appear_offline),
                show_server: flag(&p, "showServer", pd.show_server),
                share_position: flag(&p, "sharePosition", pd.share_position),
                show_cosmetics: flag(&p, "showCosmetics", pd.show_cosmetics),
            },
            sync,
        }
    }

    pub fn set_account(&self, uuid: &str, cfg: &AccountCfg) -> std::io::Result<()> {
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
        e.insert("joined".into(), json!(cfg.joined));
        e.insert("joinedAt".into(), json!(cfg.joined_at));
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
