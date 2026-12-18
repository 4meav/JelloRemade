//! Where refresh tokens live. Account metadata never carries them.

use std::collections::HashMap;
use std::fmt;
use std::sync::Mutex;

use crate::error::{AuthError, Result};

/// Stores one secret string per key (the key is the account id).
pub trait SecretStore: Send + Sync {
    fn get(&self, key: &str) -> Result<Option<String>>;
    fn set(&self, key: &str, value: &str) -> Result<()>;
    /// Deleting a key that doesn't exist is not an error.
    fn delete(&self, key: &str) -> Result<()>;
}

/// Keeps secrets in memory only. For tests, examples and development.
#[derive(Default)]
pub struct MemorySecretStore {
    map: Mutex<HashMap<String, String>>,
}

impl MemorySecretStore {
    pub fn new() -> Self {
        Self::default()
    }
}

impl fmt::Debug for MemorySecretStore {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str("MemorySecretStore { .. }")
    }
}

impl SecretStore for MemorySecretStore {
    fn get(&self, key: &str) -> Result<Option<String>> {
        Ok(self.map.lock().unwrap_or_else(|e| e.into_inner()).get(key).cloned())
    }
    fn set(&self, key: &str, value: &str) -> Result<()> {
        self.map.lock().unwrap_or_else(|e| e.into_inner()).insert(key.into(), value.into());
        Ok(())
    }
    fn delete(&self, key: &str) -> Result<()> {
        self.map.lock().unwrap_or_else(|e| e.into_inner()).remove(key);
        Ok(())
    }
}

/// The operating system's credential vault: Windows Credential Manager, the macOS login Keychain, or the Linux
/// Secret Service (GNOME Keyring, KWallet).
#[cfg(any(windows, target_os = "macos", target_os = "linux"))]
#[derive(Debug, Clone)]
pub struct KeyringSecretStore {
    service: String,
}

#[cfg(any(windows, target_os = "macos", target_os = "linux"))]
impl KeyringSecretStore {
    /// Credential Manager's blob limit (CRED_MAX_CREDENTIAL_BLOB_SIZE).
    const MAX_BYTES: usize = 2560;

    pub fn new() -> Self {
        Self::with_service("Jello Launcher")
    }

    pub fn with_service(service: impl Into<String>) -> Self {
        KeyringSecretStore { service: service.into() }
    }

    fn entry(&self, key: &str) -> Result<keyring::Entry> {
        keyring::Entry::new(&self.service, key).map_err(map_err)
    }
}

#[cfg(any(windows, target_os = "macos", target_os = "linux"))]
impl Default for KeyringSecretStore {
    fn default() -> Self {
        Self::new()
    }
}

#[cfg(any(windows, target_os = "macos", target_os = "linux"))]
fn map_err(e: keyring::Error) -> AuthError {
    // keyring errors carry no secret material.
    AuthError::Secrets(e.to_string())
}

#[cfg(any(windows, target_os = "macos", target_os = "linux"))]
impl SecretStore for KeyringSecretStore {
    fn get(&self, key: &str) -> Result<Option<String>> {
        match self.entry(key)?.get_secret() {
            Ok(bytes) => String::from_utf8(bytes)
                .map(Some)
                .map_err(|_| AuthError::Secrets("stored secret is not valid UTF-8".into())),
            Err(keyring::Error::NoEntry) => Ok(None),
            Err(e) => Err(map_err(e)),
        }
    }

    fn set(&self, key: &str, value: &str) -> Result<()> {
        // Stored as raw UTF-8 bytes (set_secret) so the 2560-byte limit isn't halved by UTF-16.
        if value.len() > Self::MAX_BYTES {
            return Err(AuthError::Secrets(format!(
                "secret is {} bytes, more than the {} the credential vault accepts",
                value.len(),
                Self::MAX_BYTES
            )));
        }
        self.entry(key)?.set_secret(value.as_bytes()).map_err(map_err)
    }

    fn delete(&self, key: &str) -> Result<()> {
        match self.entry(key)?.delete_credential() {
            Ok(()) | Err(keyring::Error::NoEntry) => Ok(()),
            Err(e) => Err(map_err(e)),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn memory_store_round_trip() {
        let s = MemorySecretStore::new();
        assert_eq!(s.get("a").unwrap(), None);
        s.set("a", "one").unwrap();
        s.set("a", "two").unwrap();
        assert_eq!(s.get("a").unwrap().as_deref(), Some("two"));
        s.delete("a").unwrap();
        s.delete("a").unwrap();
        assert_eq!(s.get("a").unwrap(), None);
    }
}
