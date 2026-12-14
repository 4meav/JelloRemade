//! The list of signed-in accounts, kept in `accounts.json`.
//!
//! The file holds names, UUIDs and which account is selected. No tokens: those
//! go through the [`SecretStore`].

use std::fs;
use std::path::{Path, PathBuf};
use std::sync::Arc;

use serde::{Deserialize, Serialize};

use crate::error::{AuthError, Result};
use crate::secrets::SecretStore;
use crate::types::Account;

#[derive(Debug, Default, Serialize, Deserialize)]
struct Data {
    #[serde(default)]
    selected: Option<String>,
    #[serde(default)]
    accounts: Vec<Account>,
}

pub struct AccountStore {
    path: PathBuf,
    secrets: Arc<dyn SecretStore>,
    data: Data,
}

impl AccountStore {
    /// `accounts.json` under the launcher data root (`JELLO_HOME`, see [`jello_core::Paths`]).
    pub fn open_default(secrets: Arc<dyn SecretStore>) -> Result<Self> {
        let paths = jello_core::Paths::from_env().map_err(|e| AuthError::Store(e.to_string()))?;
        Self::open(paths.accounts_file(), secrets)
    }

    /// Loads the file, or starts empty if it doesn't exist. A file that exists but
    /// can't be parsed is an error; it is never silently replaced.
    pub fn open(path: impl Into<PathBuf>, secrets: Arc<dyn SecretStore>) -> Result<Self> {
        let path = path.into();
        let data = match fs::read(&path) {
            Ok(bytes) => serde_json::from_slice(&bytes)
                .map_err(|e| AuthError::Store(format!("{} is not valid: {e}", path.display())))?,
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => Data::default(),
            Err(e) => return Err(AuthError::Store(format!("{}: {e}", path.display()))),
        };
        Ok(AccountStore { path, secrets, data })
    }

    pub fn path(&self) -> &Path {
        &self.path
    }

    pub fn list(&self) -> &[Account] {
        &self.data.accounts
    }

    pub fn get(&self, id: &str) -> Option<&Account> {
        self.data.accounts.iter().find(|a| a.id == id)
    }

    pub fn selected(&self) -> Option<&Account> {
        self.data.selected.as_deref().and_then(|id| self.get(id))
    }

    /// Adds the account, or updates it if the same id is already there. The first
    /// account added becomes the selected one.
    pub fn add(&mut self, account: Account) -> Result<()> {
        match self.data.accounts.iter_mut().find(|a| a.id == account.id) {
            Some(existing) => *existing = account,
            None => {
                if self.data.selected.is_none() {
                    self.data.selected = Some(account.id.clone());
                }
                self.data.accounts.push(account);
            }
        }
        self.save()
    }

    /// Makes `id` the selected account.
    pub fn select(&mut self, id: &str) -> Result<()> {
        if self.get(id).is_none() {
            return Err(AuthError::Store(format!("no account with id {id}")));
        }
        self.data.selected = Some(id.to_owned());
        self.save()
    }

    /// Removes the account and its refresh token. Returns whether it existed. If it was
    /// selected, the first remaining account (if any) is selected instead.
    pub fn remove(&mut self, id: &str) -> Result<bool> {
        let Some(pos) = self.data.accounts.iter().position(|a| a.id == id) else {
            return Ok(false);
        };
        self.secrets.delete(id)?;
        self.data.accounts.remove(pos);
        if self.data.selected.as_deref() == Some(id) {
            self.data.selected = self.data.accounts.first().map(|a| a.id.clone());
        }
        self.save()?;
        Ok(true)
    }

    fn save(&self) -> Result<()> {
        let err = |e: &dyn std::fmt::Display| AuthError::Store(format!("{}: {e}", self.path.display()));
        if let Some(dir) = self.path.parent() {
            fs::create_dir_all(dir).map_err(|e| err(&e))?;
        }
        let json = serde_json::to_vec_pretty(&self.data).map_err(|e| err(&e))?;
        // Write beside the file, then rename, so a crash never leaves half a file.
        let tmp = self.path.with_extension("json.tmp");
        fs::write(&tmp, json).map_err(|e| err(&e))?;
        fs::rename(&tmp, &self.path).map_err(|e| err(&e))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::secrets::MemorySecretStore;
    use crate::types::AccountKind;

    fn acct(id: &str) -> Account {
        Account { id: id.into(), name: format!("name-{id}"), uuid: id.into(), kind: AccountKind::Microsoft }
    }

    fn temp_path(tag: &str) -> PathBuf {
        let dir = std::env::temp_dir().join(format!("jello-auth-test-{}-{tag}", std::process::id()));
        let _ = fs::remove_dir_all(&dir);
        dir.join("accounts.json")
    }

    #[test]
    fn add_select_remove_persist_and_clean_secrets() {
        let path = temp_path("store");
        let secrets = Arc::new(MemorySecretStore::new());
        secrets.set("a", "refresh-a").unwrap();
        secrets.set("b", "refresh-b").unwrap();

        let mut store = AccountStore::open(&path, secrets.clone()).unwrap();
        assert!(store.list().is_empty());
        store.add(acct("a")).unwrap();
        store.add(acct("b")).unwrap();
        assert_eq!(store.selected().unwrap().id, "a", "first account is selected");

        store.select("b").unwrap();
        assert!(store.select("zzz").is_err());

        // Reload from disk.
        let mut store = AccountStore::open(&path, secrets.clone()).unwrap();
        assert_eq!(store.list().len(), 2);
        assert_eq!(store.selected().unwrap().id, "b");

        // File never contains the tokens.
        let text = fs::read_to_string(&path).unwrap();
        assert!(!text.contains("refresh-"));

        assert!(store.remove("b").unwrap());
        assert!(!store.remove("b").unwrap());
        assert_eq!(store.selected().unwrap().id, "a", "selection falls back");
        assert_eq!(secrets.get("b").unwrap(), None, "token removed with the account");
        assert!(secrets.get("a").unwrap().is_some());

        // Re-adding the same id updates in place.
        let mut renamed = acct("a");
        renamed.name = "renamed".into();
        store.add(renamed).unwrap();
        assert_eq!(store.list().len(), 1);
        assert_eq!(store.list()[0].name, "renamed");
        let _ = fs::remove_dir_all(path.parent().unwrap());
    }

    #[test]
    fn corrupt_file_is_an_error_not_overwritten() {
        let path = temp_path("corrupt");
        fs::create_dir_all(path.parent().unwrap()).unwrap();
        fs::write(&path, "{ not json").unwrap();
        assert!(AccountStore::open(&path, Arc::new(MemorySecretStore::new())).is_err());
        assert_eq!(fs::read_to_string(&path).unwrap(), "{ not json");
        let _ = fs::remove_dir_all(path.parent().unwrap());
    }
}
