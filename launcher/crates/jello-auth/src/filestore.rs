//! `secrets.dat` in the Jello folder: the sign-ins, encrypted.
//!
//! - **Windows**: DPAPI, for the current Windows user. Any program running as that user could read Credential
//!   Manager too, so the protection is the same; the difference is that deleting the Jello folder deletes them,
//!   and a copy of the folder on another PC or Windows account carries no working sign-ins.
//! - **Mac and Linux**: ChaCha20-Poly1305 with one 256-bit key. The key lives in the login Keychain (Mac) or the
//!   Secret Service (Linux: GNOME Keyring, KWallet) as one item, [`KEY_ITEM`] under "Jello Launcher", so an unsigned
//!   Mac build asks for the Keychain password once per update, not once per account. Where no Secret Service runs
//!   (some tiling setups, Steam Deck game mode) the key goes in `secrets.key` next to the file, readable only by
//!   this user (mode 600). A `secrets.dat` written as plain JSON by an older launcher is read once and rewritten
//!   encrypted.

use std::collections::BTreeMap;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};

use crate::error::{AuthError, Result};
use crate::secrets::SecretStore;

/// The file name in the Jello folder.
pub const SECRETS_FILE: &str = "secrets.dat";
/// Mac and Linux, no Secret Service: the key for `secrets.dat`, next to it.
pub const KEY_FILE: &str = "secrets.key";
/// Mac and Linux: the name of the one Keychain / Secret Service item that holds the key.
pub const KEY_ITEM: &str = "secrets.dat key";

/// Where the key that unlocks `secrets.dat` is kept, for Settings → Storage.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum KeyPlace {
    /// Windows: DPAPI, tied to this Windows user.
    Windows,
    /// The login Keychain (Mac) or the Secret Service (Linux).
    Vault,
    /// `secrets.key` next to `secrets.dat`, mode 600.
    File,
    /// No key yet (nothing has been saved).
    None,
}

/// One encrypted file holding every secret. Reads and writes the whole file each time (there are a
/// handful of entries).
pub struct FileSecretStore {
    path: PathBuf,
    lock: Mutex<()>,
    /// Sealed with a key of our own (Mac and Linux), not DPAPI (Windows).
    sealed: bool,
    /// Where that key is kept: the Keychain or the Secret Service (a memory store in tests).
    vault: Option<Arc<dyn SecretStore>>,
}

impl std::fmt::Debug for FileSecretStore {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("FileSecretStore").field("path", &self.path).finish_non_exhaustive()
    }
}

impl FileSecretStore {
    /// The file at `path`, with this computer's way of keeping the key: DPAPI on Windows, the Keychain or the
    /// Secret Service ("Jello Launcher") elsewhere.
    pub fn new(path: impl Into<PathBuf>) -> Self {
        FileSecretStore { path: path.into(), lock: Mutex::new(()), sealed: !cfg!(windows), vault: default_vault() }
    }

    /// Sealed with a key kept in `vault` (`None`: only in `secrets.key`), as on Mac and Linux, on any system.
    pub fn with_vault(path: impl Into<PathBuf>, vault: Option<Arc<dyn SecretStore>>) -> Self {
        FileSecretStore { path: path.into(), lock: Mutex::new(()), sealed: true, vault }
    }

    /// `secrets.dat` in `root`.
    pub fn in_folder(root: &Path) -> Self {
        Self::new(root.join(SECRETS_FILE))
    }

    pub fn path(&self) -> &Path {
        &self.path
    }

    fn key_file(&self) -> PathBuf {
        self.path.with_file_name(KEY_FILE)
    }

    /// Where the key is kept now. Reading the Keychain may ask for its password on an unsigned Mac build.
    pub fn key_place(&self) -> KeyPlace {
        if !self.sealed {
            return KeyPlace::Windows;
        }
        if self.key_file().is_file() {
            return KeyPlace::File;
        }
        match self.vault.as_ref().map(|v| v.get(KEY_ITEM)) {
            Some(Ok(Some(_))) => KeyPlace::Vault,
            _ => KeyPlace::None,
        }
    }

    /// Remove Jello: delete the key from the Keychain or the Secret Service (the folder, with `secrets.dat` and
    /// `secrets.key`, goes separately). Windows has no key to delete.
    pub fn forget_key(&self) -> Result<()> {
        if !self.sealed {
            return Ok(());
        }
        let _ = std::fs::remove_file(self.key_file());
        match &self.vault {
            Some(v) => v.delete(KEY_ITEM),
            None => Ok(()),
        }
    }

    fn load(&self) -> Result<BTreeMap<String, String>> {
        let data = match std::fs::read(&self.path) {
            Ok(d) => d,
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(BTreeMap::new()),
            Err(e) => return Err(AuthError::Secrets(format!("could not read {}: {e}", SECRETS_FILE))),
        };
        let parse = |plain: &[u8]| serde_json::from_slice(plain).map_err(|_| AuthError::Secrets(format!("{SECRETS_FILE} is damaged")));
        if !self.sealed {
            return parse(&dpapi::unprotect(&data)?);
        }
        if !sealed::is_sealed(&data) {
            // written as plain JSON by a launcher before beta 5: read it, then rewrite it encrypted
            let map: BTreeMap<String, String> = parse(&data)?;
            if let Err(e) = self.save(&map) {
                eprintln!("sign-ins: {SECRETS_FILE} stays unencrypted for now: {e}");
            }
            return Ok(map);
        }
        match self.key(false)? {
            Some(key) => parse(&sealed::open(&key, &data)?),
            // the key is gone for good (the Keychain or keyring item was deleted): the sign-ins can't be read, and
            // the next save starts over with a new key
            None => {
                eprintln!("sign-ins: the key for {SECRETS_FILE} is gone, so its sign-ins can't be read");
                Ok(BTreeMap::new())
            }
        }
    }

    fn save(&self, map: &BTreeMap<String, String>) -> Result<()> {
        let plain = serde_json::to_vec(map).map_err(|e| AuthError::Secrets(e.to_string()))?;
        let data = if !self.sealed {
            dpapi::protect(&plain)?
        } else {
            let key = self.key(true)?.ok_or_else(|| AuthError::Secrets("no key for secrets.dat".into()))?;
            sealed::seal(&key, &plain)?
        };
        let tmp = self.path.with_extension(format!("dat.{}.tmp", std::process::id()));
        let io = |e: std::io::Error| AuthError::Secrets(format!("could not write {SECRETS_FILE}: {e}"));
        if let Some(dir) = self.path.parent() {
            std::fs::create_dir_all(dir).map_err(io)?;
        }
        write_private(&tmp, &data).map_err(io)?;
        std::fs::rename(&tmp, &self.path).map_err(|e| {
            let _ = std::fs::remove_file(&tmp);
            io(e)
        })
    }

    /// Mac and Linux: the key, from `secrets.key` if it exists, else from the vault. With `create`, a missing key is
    /// made and stored in the vault, or in `secrets.key` when the vault can't take it. `Ok(None)`: there is no key
    /// (and `create` is false). An error: the vault could not be asked (locked, or the user said no), so nothing
    /// should be overwritten.
    fn key(&self, create: bool) -> Result<Option<[u8; 32]>> {
        let file = self.key_file();
        match std::fs::read_to_string(&file) {
            Ok(text) => return sealed::key_from_hex(&text).map(Some).ok_or_else(|| AuthError::Secrets(format!("{KEY_FILE} is damaged"))),
            Err(e) if e.kind() != std::io::ErrorKind::NotFound => return Err(AuthError::Secrets(format!("could not read {KEY_FILE}: {e}"))),
            Err(_) => {}
        }
        let stored = match &self.vault {
            Some(v) => v.get(KEY_ITEM),
            None => Ok(None),
        };
        match stored {
            Ok(Some(text)) => return sealed::key_from_hex(&text).map(Some).ok_or_else(|| AuthError::Secrets("the key for secrets.dat is damaged".into())),
            // an encrypted secrets.dat needs its key; with no vault to ask, there is nothing more to try
            Err(e) if !create => return Err(e),
            Ok(None) if !create => return Ok(None),
            _ => {}
        }
        let key = sealed::new_key()?;
        let hex = sealed::hex(&key);
        let in_vault = self.vault.as_ref().is_some_and(|v| v.set(KEY_ITEM, &hex).is_ok() && v.get(KEY_ITEM).ok().flatten().as_deref() == Some(hex.as_str()));
        if !in_vault {
            if let Some(dir) = file.parent() {
                std::fs::create_dir_all(dir).map_err(|e| AuthError::Secrets(format!("could not write {KEY_FILE}: {e}")))?;
            }
            write_private(&file, hex.as_bytes()).map_err(|e| AuthError::Secrets(format!("could not write {KEY_FILE}: {e}")))?;
            eprintln!("sign-ins: no keyring to keep the key in, so it is in {KEY_FILE} (readable only by you)");
        }
        Ok(Some(key))
    }
}

/// Write a file only this user can read (mode 600 on Mac and Linux; Windows folders already are per user).
fn write_private(path: &Path, data: &[u8]) -> std::io::Result<()> {
    #[cfg(unix)]
    {
        use std::io::Write;
        use std::os::unix::fs::{OpenOptionsExt, PermissionsExt};
        let mut f = std::fs::OpenOptions::new().write(true).create(true).truncate(true).mode(0o600).open(path)?;
        // an existing file keeps its old mode through open(); set it again
        f.set_permissions(std::fs::Permissions::from_mode(0o600))?;
        f.write_all(data)?;
        f.sync_all()
    }
    #[cfg(not(unix))]
    {
        std::fs::write(path, data)
    }
}

/// The Keychain (Mac) or the Secret Service (Linux) under "Jello Launcher"; `JELLO_SECRETS_SERVICE` gives tests
/// their own name. Windows uses DPAPI instead, so it has none.
fn default_vault() -> Option<Arc<dyn SecretStore>> {
    #[cfg(any(target_os = "macos", target_os = "linux"))]
    {
        let service = std::env::var("JELLO_SECRETS_SERVICE").ok().map(|s| s.trim().to_string()).filter(|s| !s.is_empty());
        Some(Arc::new(crate::secrets::KeyringSecretStore::with_service(service.unwrap_or_else(|| "Jello Launcher".into()))))
    }
    #[cfg(not(any(target_os = "macos", target_os = "linux")))]
    {
        None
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

/// Only Windows has DPAPI; Mac and Linux seal the file with [`sealed`] instead.
#[cfg(not(windows))]
mod dpapi {
    use crate::error::{AuthError, Result};
    pub fn protect(_plain: &[u8]) -> Result<Vec<u8>> {
        Err(AuthError::Secrets("DPAPI is Windows only".into()))
    }
    pub fn unprotect(_data: &[u8]) -> Result<Vec<u8>> {
        Err(AuthError::Secrets("DPAPI is Windows only".into()))
    }
}

/// Mac and Linux: `secrets.dat` is `JSEC` `1`, a 12-byte nonce, then the JSON sealed with ChaCha20-Poly1305 (the
/// last 16 bytes are the tag). Built everywhere, so the tests run on Windows too.
mod sealed {
    use crate::error::{AuthError, Result};
    use ring::aead::{Aad, CHACHA20_POLY1305, LessSafeKey, NONCE_LEN, Nonce, UnboundKey};
    use ring::rand::{SecureRandom, SystemRandom};

    const MAGIC: &[u8; 5] = b"JSEC\x01";
    /// Bound into every seal, so a sealed blob from another program can't be passed off as secrets.dat.
    const AAD: &[u8] = b"Jello Launcher secrets.dat";

    pub fn is_sealed(data: &[u8]) -> bool {
        data.starts_with(MAGIC)
    }

    pub fn new_key() -> Result<[u8; 32]> {
        let mut k = [0u8; 32];
        SystemRandom::new().fill(&mut k).map_err(|_| AuthError::Secrets("no random numbers for a new key".into()))?;
        Ok(k)
    }

    fn aead(key: &[u8; 32]) -> LessSafeKey {
        LessSafeKey::new(UnboundKey::new(&CHACHA20_POLY1305, key).expect("a 32-byte ChaCha20 key"))
    }

    pub fn seal(key: &[u8; 32], plain: &[u8]) -> Result<Vec<u8>> {
        let mut nonce = [0u8; NONCE_LEN];
        SystemRandom::new().fill(&mut nonce).map_err(|_| AuthError::Secrets("no random numbers to encrypt the sign-ins".into()))?;
        let mut buf = plain.to_vec();
        aead(key)
            .seal_in_place_append_tag(Nonce::assume_unique_for_key(nonce), Aad::from(AAD), &mut buf)
            .map_err(|_| AuthError::Secrets("could not encrypt the sign-ins".into()))?;
        let mut out = Vec::with_capacity(MAGIC.len() + NONCE_LEN + buf.len());
        out.extend_from_slice(MAGIC);
        out.extend_from_slice(&nonce);
        out.extend_from_slice(&buf);
        Ok(out)
    }

    pub fn open(key: &[u8; 32], data: &[u8]) -> Result<Vec<u8>> {
        let bad = || AuthError::Secrets("the sign-ins in secrets.dat don't match the key that should unlock them".into());
        let rest = data.strip_prefix(MAGIC.as_slice()).ok_or_else(bad)?;
        if rest.len() < NONCE_LEN {
            return Err(bad());
        }
        let (nonce, sealed) = rest.split_at(NONCE_LEN);
        let nonce = Nonce::try_assume_unique_for_key(nonce).map_err(|_| bad())?;
        let mut buf = sealed.to_vec();
        let plain = aead(key).open_in_place(nonce, Aad::from(AAD), &mut buf).map_err(|_| bad())?;
        Ok(plain.to_vec())
    }

    pub fn hex(b: &[u8]) -> String {
        b.iter().map(|x| format!("{x:02x}")).collect()
    }

    pub fn key_from_hex(s: &str) -> Option<[u8; 32]> {
        let s = s.trim();
        if s.len() != 64 || !s.is_ascii() {
            return None;
        }
        let mut k = [0u8; 32];
        for (i, b) in k.iter_mut().enumerate() {
            *b = u8::from_str_radix(&s[i * 2..i * 2 + 2], 16).ok()?;
        }
        Some(k)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::secrets::MemorySecretStore;

    /// Off Windows the key goes in a memory "Keychain", so the test never touches the real one.
    fn store(dir: &Path, vault: &Arc<MemorySecretStore>) -> FileSecretStore {
        if cfg!(windows) { FileSecretStore::in_folder(dir) } else { FileSecretStore::with_vault(dir.join(SECRETS_FILE), Some(vault.clone())) }
    }

    #[test]
    fn file_round_trip_and_encrypted() {
        let t = std::env::temp_dir().join(format!("jello-secrets-test-{}", std::process::id()));
        let vault = Arc::new(MemorySecretStore::new());
        let s = store(&t, &vault);
        assert_eq!(s.get("a").unwrap(), None);
        s.set("a", "refresh-token-a").unwrap();
        s.set("b", "two").unwrap();
        s.delete("b").unwrap();
        s.delete("b").unwrap();
        // a second store on the same file sees it
        let s2 = store(&t, &vault);
        assert_eq!(s2.get("a").unwrap().as_deref(), Some("refresh-token-a"));
        assert_eq!(s2.get("b").unwrap(), None);
        let raw = std::fs::read(t.join(SECRETS_FILE)).unwrap();
        assert!(!raw.windows(13).any(|w| w == b"refresh-token"), "secrets.dat is encrypted");
        // damaged file: an error, not a panic
        std::fs::write(t.join(SECRETS_FILE), b"nonsense").unwrap();
        assert!(s.get("a").is_err());
        std::fs::remove_dir_all(&t).unwrap();
    }

    #[test]
    fn seal_and_open() {
        let key = sealed::new_key().unwrap();
        let blob = sealed::seal(&key, b"{\"a\":\"refresh-token\"}").unwrap();
        assert!(sealed::is_sealed(&blob));
        assert!(!blob.windows(13).any(|w| w == b"refresh-token"));
        assert_eq!(sealed::open(&key, &blob).unwrap(), b"{\"a\":\"refresh-token\"}");
        // two seals of the same text differ (fresh nonce)
        assert_ne!(sealed::seal(&key, b"x").unwrap(), sealed::seal(&key, b"x").unwrap());
        // another key, a flipped byte or a cut file: refused
        assert!(sealed::open(&sealed::new_key().unwrap(), &blob).is_err());
        let mut bad = blob.clone();
        *bad.last_mut().unwrap() ^= 1;
        assert!(sealed::open(&key, &bad).is_err());
        assert!(sealed::open(&key, &blob[..10]).is_err());
        // the key's text form
        let hex = sealed::hex(&key);
        assert_eq!(hex.len(), 64);
        assert_eq!(sealed::key_from_hex(&format!(" {hex}\n")), Some(key));
        assert_eq!(sealed::key_from_hex("abc"), None);
        assert_eq!(sealed::key_from_hex(&"zz".repeat(32)), None);
    }

    /// Mac and Linux logic, run against a memory vault (on Windows too: the sealing is the same code).
    fn unix_store(dir: &Path, vault: Option<Arc<dyn SecretStore>>) -> FileSecretStore {
        FileSecretStore::with_vault(dir.join(SECRETS_FILE), vault)
    }

    /// A vault that can't be reached (no Secret Service running, or the Keychain said no).
    struct DeadVault;
    impl SecretStore for DeadVault {
        fn get(&self, _: &str) -> Result<Option<String>> {
            Err(AuthError::Secrets("no Secret Service".into()))
        }
        fn set(&self, _: &str, _: &str) -> Result<()> {
            Err(AuthError::Secrets("no Secret Service".into()))
        }
        fn delete(&self, _: &str) -> Result<()> {
            Err(AuthError::Secrets("no Secret Service".into()))
        }
    }

    #[test]
    fn key_in_the_vault_then_forgotten() {
        let t = tempdir("vault");
        let vault: Arc<dyn SecretStore> = Arc::new(MemorySecretStore::new());
        let s = unix_store(&t, Some(vault.clone()));
        assert_eq!(s.key_place(), KeyPlace::None);
        s.set("acc", "refresh-token-1").unwrap();
        assert_eq!(s.key_place(), KeyPlace::Vault);
        assert!(!t.join(KEY_FILE).exists(), "no key file when the vault took the key");
        assert!(vault.get(KEY_ITEM).unwrap().is_some_and(|k| k.len() == 64));
        assert_eq!(unix_store(&t, Some(vault.clone())).get("acc").unwrap().as_deref(), Some("refresh-token-1"));
        // Remove Jello deletes the vault item; the old file then reads as empty and a new save starts over
        s.forget_key().unwrap();
        assert_eq!(vault.get(KEY_ITEM).unwrap(), None);
        assert_eq!(s.get("acc").unwrap(), None);
        s.set("acc", "refresh-token-2").unwrap();
        assert_eq!(s.get("acc").unwrap().as_deref(), Some("refresh-token-2"));
        std::fs::remove_dir_all(&t).unwrap();
    }

    #[test]
    fn no_secret_service_uses_a_private_key_file() {
        let t = tempdir("keyfile");
        let s = unix_store(&t, Some(Arc::new(DeadVault)));
        s.set("acc", "refresh-token-1").unwrap();
        assert_eq!(s.key_place(), KeyPlace::File);
        assert_eq!(s.get("acc").unwrap().as_deref(), Some("refresh-token-1"));
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            let mode = std::fs::metadata(t.join(KEY_FILE)).unwrap().permissions().mode() & 0o777;
            assert_eq!(mode, 0o600);
            let mode = std::fs::metadata(t.join(SECRETS_FILE)).unwrap().permissions().mode() & 0o777;
            assert_eq!(mode, 0o600);
        }
        std::fs::remove_dir_all(&t).unwrap();
    }

    #[test]
    fn locked_vault_never_overwrites() {
        // sealed with a key in the vault; later the vault can't be asked (locked keyring): reading fails, writing fails,
        // and the file is untouched
        let t = tempdir("locked");
        let vault: Arc<dyn SecretStore> = Arc::new(MemorySecretStore::new());
        unix_store(&t, Some(vault)).set("acc", "refresh-token-1").unwrap();
        let before = std::fs::read(t.join(SECRETS_FILE)).unwrap();
        let s = unix_store(&t, Some(Arc::new(DeadVault)));
        assert!(s.get("acc").is_err());
        assert!(s.set("acc", "other").is_err());
        assert_eq!(std::fs::read(t.join(SECRETS_FILE)).unwrap(), before);
        assert!(!t.join(KEY_FILE).exists());
        std::fs::remove_dir_all(&t).unwrap();
    }

    #[test]
    fn plain_json_is_rewritten_encrypted() {
        let t = tempdir("plain");
        std::fs::write(t.join(SECRETS_FILE), br#"{"acc":"refresh-token-old"}"#).unwrap();
        let vault: Arc<dyn SecretStore> = Arc::new(MemorySecretStore::new());
        let s = unix_store(&t, Some(vault));
        assert_eq!(s.get("acc").unwrap().as_deref(), Some("refresh-token-old"));
        let raw = std::fs::read(t.join(SECRETS_FILE)).unwrap();
        assert!(sealed::is_sealed(&raw), "rewritten encrypted on the first read");
        assert!(!raw.windows(13).any(|w| w == b"refresh-token"));
        assert_eq!(s.get("acc").unwrap().as_deref(), Some("refresh-token-old"));
        std::fs::remove_dir_all(&t).unwrap();
    }

    fn tempdir(tag: &str) -> PathBuf {
        let t = std::env::temp_dir().join(format!("jello-secrets-{tag}-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&t);
        std::fs::create_dir_all(&t).unwrap();
        t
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
