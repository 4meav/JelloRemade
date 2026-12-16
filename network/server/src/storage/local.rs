//! Blobs in a folder, served by this process through HMAC-signed `/v1/blobs/…` URLs. For development:
//! the files are not encrypted.

use std::io::ErrorKind;
use std::path::PathBuf;

use futures_util::future::BoxFuture;
use jello_network_proto::limits::SIGNED_URL_SECS;
use jello_network_proto::sync::SignedUrl;
use subtle::ConstantTimeEq;

use super::Storage;
use crate::error::{Error, Result};
use crate::util;

pub struct LocalStorage {
    dir: PathBuf,
    public_url: String,
    secret: Vec<u8>,
}

impl LocalStorage {
    pub fn new(dir: PathBuf, public_url: &str, secret: &[u8]) -> std::io::Result<Self> {
        std::fs::create_dir_all(&dir)?;
        Ok(LocalStorage {
            dir,
            public_url: public_url.to_string(),
            secret: util::hmac_sha256(secret, b"blob-urls").to_vec(),
        })
    }

    /// Keys are slash-separated names of letters, digits and `-`, so they cannot leave the folder.
    fn path(&self, key: &str) -> Result<PathBuf> {
        let mut path = self.dir.clone();
        for part in key.split('/') {
            if part.is_empty() || !part.chars().all(|c| c.is_ascii_alphanumeric() || c == '-') {
                return Err(Error::not_found());
            }
            path.push(part);
        }
        Ok(path)
    }

    fn signature(&self, method: &str, key: &str, expires: i64, size: u64, sha256: &str) -> String {
        let payload = format!("{method}\n{key}\n{expires}\n{size}\n{sha256}");
        util::hex(&util::hmac_sha256(&self.secret, payload.as_bytes()))
    }

    /// Whether a URL is one this process made and still valid.
    pub fn verify(&self, method: &str, key: &str, expires: i64, size: u64, sha256: &str, signature: &str) -> bool {
        let expected = self.signature(method, key, expires, size, sha256);
        expires > util::now_ms() && bool::from(expected.as_bytes().ct_eq(signature.as_bytes()))
    }

    pub async fn write(&self, key: &str, bytes: &[u8]) -> Result<()> {
        let path = self.path(key)?;
        if let Some(parent) = path.parent() {
            tokio::fs::create_dir_all(parent).await.map_err(Error::internal)?;
        }
        let temp = path.with_extension("part");
        tokio::fs::write(&temp, bytes).await.map_err(Error::internal)?;
        tokio::fs::rename(&temp, &path).await.map_err(Error::internal)
    }
}

impl Storage for LocalStorage {
    fn upload_url(&self, key: &str, size: u64, sha256: &str) -> SignedUrl {
        let expires = util::now_ms() + SIGNED_URL_SECS as i64 * 1000;
        let signature = self.signature("PUT", key, expires, size, sha256);
        SignedUrl {
            url: format!(
                "{}/v1/blobs/{key}?exp={expires}&size={size}&sha256={sha256}&sig={signature}",
                self.public_url
            ),
            method: "PUT".into(),
            expires_at: expires,
        }
    }

    fn download_url(&self, key: &str) -> SignedUrl {
        let expires = util::now_ms() + SIGNED_URL_SECS as i64 * 1000;
        let signature = self.signature("GET", key, expires, 0, "");
        SignedUrl {
            url: format!("{}/v1/blobs/{key}?exp={expires}&sig={signature}", self.public_url),
            method: "GET".into(),
            expires_at: expires,
        }
    }

    fn size<'a>(&'a self, key: &'a str) -> BoxFuture<'a, Result<Option<u64>>> {
        Box::pin(async move {
            match tokio::fs::metadata(self.path(key)?).await {
                Ok(m) => Ok(Some(m.len())),
                Err(e) if e.kind() == ErrorKind::NotFound => Ok(None),
                Err(e) => Err(Error::internal(e)),
            }
        })
    }

    fn get<'a>(&'a self, key: &'a str) -> BoxFuture<'a, Result<Option<Vec<u8>>>> {
        Box::pin(async move {
            match tokio::fs::read(self.path(key)?).await {
                Ok(bytes) => Ok(Some(bytes)),
                Err(e) if e.kind() == ErrorKind::NotFound => Ok(None),
                Err(e) => Err(Error::internal(e)),
            }
        })
    }

    fn delete<'a>(&'a self, key: &'a str) -> BoxFuture<'a, Result<()>> {
        Box::pin(async move {
            match tokio::fs::remove_file(self.path(key)?).await {
                Ok(()) => Ok(()),
                Err(e) if e.kind() == ErrorKind::NotFound => Ok(()),
                Err(e) => Err(Error::internal(e)),
            }
        })
    }
}
