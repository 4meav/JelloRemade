//! `secrets.dat` in the Jello folder: the sign-ins, encrypted with Windows DPAPI for the current
//! Windows user. Any program running as that user could read Credential Manager too, so the
//! protection is the same; the difference is that deleting the Jello folder deletes them, and a
//! copy of the folder on another PC or Windows account carries no working sign-ins.

use std::collections::BTreeMap;
use std::path::{Path, PathBuf};
use std::sync::Mutex;

use crate::error::{AuthError, Result};
use crate::secrets::SecretStore;

/// The file name in the Jello folder.
pub const SECRETS_FILE: &str = "secrets.dat";

/// One encrypted file holding every secret. Reads and writes the whole file each time (there are a
/// handful of entries).
#[derive(Debug)]
pub struct FileSecretStore {
    path: PathBuf,
    lock: Mutex<()>,
}

impl FileSecretStore {
    pub fn new(path: impl Into<PathBuf>) -> Self {
        FileSecretStore { path: path.into(), lock: Mutex::new(()) }
    }

    /// `secrets.dat` in `root`.
    pub fn in_folder(root: &Path) -> Self {
        Self::new(root.join(SECRETS_FILE))
    }

    pub fn path(&self) -> &Path {
        &self.path
    }

    fn load(&self) -> Result<BTreeMap<String, String>> {
        let data = match std::fs::read(&self.path) {
            Ok(d) => d,
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(BTreeMap::new()),
            Err(e) => return Err(AuthError::Secrets(format!("could not read {}: {e}", SECRETS_FILE))),
        };
        let plain = dpapi::unprotect(&data)?;
        serde_json::from_slice(&plain).map_err(|_| AuthError::Secrets(format!("{SECRETS_FILE} is damaged")))
    }

    fn save(&self, map: &BTreeMap<String, String>) -> Result<()> {
        let plain = serde_json::to_vec(map).map_err(|e| AuthError::Secrets(e.to_string()))?;
        let data = dpapi::protect(&plain)?;
        let tmp = self.path.with_extension(format!("dat.{}.tmp", std::process::id()));
        let io = |e: std::io::Error| AuthError::Secrets(format!("could not write {SECRETS_FILE}: {e}"));
        if let Some(dir) = self.path.parent() {
            std::fs::create_dir_all(dir).map_err(io)?;
        }
        std::fs::write(&tmp, data).map_err(io)?;
        std::fs::rename(&tmp, &self.path).map_err(|e| {
            let _ = std::fs::remove_file(&tmp);
            io(e)
        })
    }
}

impl SecretStore for FileSecretStore {
    fn get(&self, key: &str) -> Result<Option<String>> {
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        Ok(self.load()?.get(key).cloned())
    }

    fn set(&self, key: &str, value: &str) -> Result<()> {
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        let mut map = self.load()?;
        map.insert(key.to_string(), value.to_string());
        self.save(&map)
    }

    fn delete(&self, key: &str) -> Result<()> {
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        let mut map = self.load()?;
        if map.remove(key).is_some() {
            self.save(&map)?;
        }
        Ok(())
    }
}

/// Move `keys` from `from` (Credential Manager) to `to` (`secrets.dat`). Each secret is written,
/// read back, and only then deleted from `from`; a key `to` already has is only deleted from
/// `from`. Returns how many moved. On an error, what is left in `from` stays there.
pub fn migrate_secrets(from: &dyn SecretStore, to: &dyn SecretStore, keys: &[String]) -> Result<usize> {
    let mut moved = 0;
    for key in keys {
        let Some(value) = from.get(key)? else { continue };
        if to.get(key)?.is_none() {
            to.set(key, &value)?;
            if to.get(key)?.as_deref() != Some(value.as_str()) {
                return Err(AuthError::Secrets("a sign-in did not read back after it was moved".into()));
            }
            moved += 1;
        }
        from.delete(key)?;
    }
    Ok(moved)
}

#[cfg(windows)]
mod dpapi {
    use crate::error::{AuthError, Result};
    use windows_sys::Win32::Foundation::LocalFree;
    use windows_sys::Win32::Security::Cryptography::{CRYPT_INTEGER_BLOB, CRYPTPROTECT_UI_FORBIDDEN, CryptProtectData, CryptUnprotectData};

    /// Mixed into the encryption, so another program's DPAPI blobs can't be passed off as ours.
    const ENTROPY: &[u8] = b"Jello Launcher secrets.dat";

    fn blob(data: &[u8]) -> CRYPT_INTEGER_BLOB {
        CRYPT_INTEGER_BLOB { cbData: data.len() as u32, pbData: data.as_ptr() as *mut u8 }
    }

    fn take(out: CRYPT_INTEGER_BLOB) -> Vec<u8> {
        // SAFETY: on success DPAPI returns `cbData` bytes at `pbData`, allocated with LocalAlloc; we copy, then free once.
        unsafe {
            let v = std::slice::from_raw_parts(out.pbData, out.cbData as usize).to_vec();
            LocalFree(out.pbData as _);
            v
        }
    }

    pub fn protect(plain: &[u8]) -> Result<Vec<u8>> {
        let (input, entropy) = (blob(plain), blob(ENTROPY));
        let mut out = CRYPT_INTEGER_BLOB { cbData: 0, pbData: std::ptr::null_mut() };
        // SAFETY: the input blobs point at live slices for the length given; `out` is written by the call.
        let ok = unsafe { CryptProtectData(&input, std::ptr::null(), &entropy, std::ptr::null(), std::ptr::null(), CRYPTPROTECT_UI_FORBIDDEN, &mut out) };
        if ok == 0 {
            return Err(AuthError::Secrets(format!("Windows could not encrypt the sign-ins ({})", std::io::Error::last_os_error())));
        }
        Ok(take(out))
    }

    pub fn unprotect(data: &[u8]) -> Result<Vec<u8>> {
        let (input, entropy) = (blob(data), blob(ENTROPY));
        let mut out = CRYPT_INTEGER_BLOB { cbData: 0, pbData: std::ptr::null_mut() };
        // SAFETY: as in `protect`; the description out-pointer is null, so nothing else is allocated.
        let ok = unsafe { CryptUnprotectData(&input, std::ptr::null_mut(), &entropy, std::ptr::null(), std::ptr::null(), CRYPTPROTECT_UI_FORBIDDEN, &mut out) };
        if ok == 0 {
            return Err(AuthError::Secrets("the sign-ins in secrets.dat belong to another Windows user or PC".into()));
        }
        Ok(take(out))
    }
}

/// Elsewhere the file is plain JSON; only Windows builds use this store.
#[cfg(not(windows))]
mod dpapi {
    use crate::error::Result;
    pub fn protect(plain: &[u8]) -> Result<Vec<u8>> {
        Ok(plain.to_vec())
    }
    pub fn unprotect(data: &[u8]) -> Result<Vec<u8>> {
        Ok(data.to_vec())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::secrets::MemorySecretStore;

    #[test]
    fn file_round_trip_and_encrypted() {
        let t = std::env::temp_dir().join(format!("jello-secrets-test-{}", std::process::id()));
        let s = FileSecretStore::in_folder(&t);
        assert_eq!(s.get("a").unwrap(), None);
        s.set("a", "refresh-token-a").unwrap();
        s.set("b", "two").unwrap();
        s.delete("b").unwrap();
        s.delete("b").unwrap();
        // a second store on the same file sees it
        let s2 = FileSecretStore::in_folder(&t);
        assert_eq!(s2.get("a").unwrap().as_deref(), Some("refresh-token-a"));
        assert_eq!(s2.get("b").unwrap(), None);
        let raw = std::fs::read(t.join(SECRETS_FILE)).unwrap();
        if cfg!(windows) {
            assert!(!raw.windows(13).any(|w| w == b"refresh-token"), "secrets.dat is encrypted");
        }
        // damaged file: an error, not a panic
        std::fs::write(t.join(SECRETS_FILE), b"nonsense").unwrap();
        assert!(s.get("a").is_err());
        std::fs::remove_dir_all(&t).unwrap();
    }

    #[test]
    fn migrate_moves_and_keeps_on_conflict() {
        let (from, to) = (MemorySecretStore::new(), MemorySecretStore::new());
        from.set("acc1", "r1").unwrap();
        from.set("acc2", "r2").unwrap();
        to.set("acc2", "newer").unwrap();
        let keys = ["acc1".to_string(), "acc2".to_string(), "missing".to_string()];
        assert_eq!(migrate_secrets(&from, &to, &keys).unwrap(), 1);
        assert_eq!(to.get("acc1").unwrap().as_deref(), Some("r1"));
        assert_eq!(to.get("acc2").unwrap().as_deref(), Some("newer"), "what the folder has wins");
        assert_eq!(from.get("acc1").unwrap(), None);
        assert_eq!(from.get("acc2").unwrap(), None);
        // running again is a no-op
        assert_eq!(migrate_secrets(&from, &to, &keys).unwrap(), 0);
    }

    /// The real Credential Manager, under a test-only name that no launcher uses; cleaned up after.
    #[cfg(windows)]
    #[test]
    fn migrate_from_credential_manager() {
        let service = format!("Jello Launcher test {}", std::process::id());
        let from = crate::secrets::KeyringSecretStore::with_service(service);
        let t = std::env::temp_dir().join(format!("jello-secrets-migrate-{}", std::process::id()));
        let to = FileSecretStore::in_folder(&t);
        from.set("test-account", "test-refresh").unwrap();
        let keys = ["test-account".to_string(), "network:http://127.0.0.1:1:abc".to_string()];
        let r = migrate_secrets(&from, &to, &keys);
        let left = from.get("test-account");
        let _ = from.delete("test-account");
        let _ = std::fs::remove_dir_all(&t);
        assert_eq!(r.unwrap(), 1);
        assert_eq!(left.unwrap(), None, "deleted from Credential Manager after the move");
    }
}
