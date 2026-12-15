//! Any S3-compatible store (AWS, R2, MinIO), with AWS Signature Version 4 query signing. The service uses
//! presigned URLs for its own `HEAD`, `GET` and `DELETE` too. Turn on the bucket's server-side encryption.

use std::time::Duration;

use futures_util::future::BoxFuture;
use jello_network_proto::Millis;
use jello_network_proto::error::ErrorCode;
use jello_network_proto::limits::SIGNED_URL_SECS;
use jello_network_proto::sync::SignedUrl;
use percent_encoding::{AsciiSet, NON_ALPHANUMERIC, utf8_percent_encode};
use reqwest::{Method, Response, StatusCode, header};

use super::Storage;
use crate::error::{Error, Result};
use crate::util;

/// AWS leaves only these unescaped.
const ESCAPE: &AsciiSet = &NON_ALPHANUMERIC.remove(b'-').remove(b'.').remove(b'_').remove(b'~');

pub struct S3Storage {
    scheme: String,
    host: String,
    bucket: String,
    region: String,
    access_key: String,
    secret_key: String,
    path_style: bool,
    http: reqwest::Client,
}

fn escape(value: &str) -> String {
    utf8_percent_encode(value, ESCAPE).to_string()
}

impl S3Storage {
    pub fn new(
        endpoint: &str,
        bucket: &str,
        region: &str,
        access_key: &str,
        secret_key: &str,
        path_style: bool,
    ) -> std::result::Result<Self, String> {
        let (scheme, host) = endpoint
            .split_once("://")
            .filter(|(scheme, host)| matches!(*scheme, "http" | "https") && !host.is_empty() && !host.contains('/'))
            .ok_or("JELLO_S3_ENDPOINT must look like https://host or http://host:port")?;
        let http = reqwest::Client::builder()
            .timeout(Duration::from_secs(30))
            .build()
            .map_err(|e| e.to_string())?;
        Ok(S3Storage {
            scheme: scheme.to_string(),
            host: host.to_string(),
            bucket: bucket.to_string(),
            region: region.to_string(),
            access_key: access_key.to_string(),
            secret_key: secret_key.to_string(),
            path_style,
            http,
        })
    }

    /// A presigned URL. `length` is signed when given, so the store refuses any other size.
    fn presign(&self, method: &str, key: &str, length: Option<u64>, now: Millis, expires_secs: u64) -> String {
        let (host, root) = if self.path_style {
            (self.host.clone(), format!("/{}", escape(&self.bucket)))
        } else {
            (format!("{}.{}", self.bucket, self.host), String::new())
        };
        let path = format!("{root}/{}", key.split('/').map(escape).collect::<Vec<_>>().join("/"));

        let date = util::amz_date(now);
        let day = &date[..8];
        let scope = format!("{day}/{}/s3/aws4_request", self.region);
        let (headers, signed) = match length {
            Some(n) => (format!("content-length:{n}\nhost:{host}\n"), "content-length;host"),
            None => (format!("host:{host}\n"), "host"),
        };
        let query = format!(
            "X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential={}&X-Amz-Date={date}&X-Amz-Expires={expires_secs}&X-Amz-SignedHeaders={}",
            escape(&format!("{}/{scope}", self.access_key)),
            escape(signed),
        );
        let request = format!("{method}\n{path}\n{query}\n{headers}\n{signed}\nUNSIGNED-PAYLOAD");
        let to_sign = format!(
            "AWS4-HMAC-SHA256\n{date}\n{scope}\n{}",
            util::hex(&util::sha256(request.as_bytes()))
        );

        let mut signing_key = util::hmac_sha256(format!("AWS4{}", self.secret_key).as_bytes(), day.as_bytes());
        for part in [self.region.as_str(), "s3", "aws4_request"] {
            signing_key = util::hmac_sha256(&signing_key, part.as_bytes());
        }
        let signature = util::hex(&util::hmac_sha256(&signing_key, to_sign.as_bytes()));

        format!("{}://{host}{path}?{query}&X-Amz-Signature={signature}", self.scheme)
    }

    fn signed(&self, method: &str, key: &str, length: Option<u64>) -> SignedUrl {
        let now = util::now_ms();
        SignedUrl {
            url: self.presign(method, key, length, now, SIGNED_URL_SECS),
            method: method.to_string(),
            expires_at: now + SIGNED_URL_SECS as i64 * 1000,
        }
    }

    async fn call(&self, method: Method, key: &str) -> Result<Response> {
        let url = self.presign(method.as_str(), key, None, util::now_ms(), 60);
        self.http.request(method, url).send().await.map_err(|e| {
            // The URL carries a signature: leave it out of the log.
            tracing::warn!("object storage: {}", e.without_url());
            Error::new(ErrorCode::Unavailable)
        })
    }

    fn refused(response: &Response) -> Error {
        tracing::warn!("object storage answered {}", response.status());
        Error::new(ErrorCode::Unavailable)
    }
}

impl Storage for S3Storage {
    fn upload_url(&self, key: &str, size: u64, _sha256: &str) -> SignedUrl {
        self.signed("PUT", key, Some(size))
    }

    fn download_url(&self, key: &str) -> SignedUrl {
        self.signed("GET", key, None)
    }

    fn size<'a>(&'a self, key: &'a str) -> BoxFuture<'a, Result<Option<u64>>> {
        Box::pin(async move {
            let response = self.call(Method::HEAD, key).await?;
            match response.status() {
                StatusCode::NOT_FOUND => Ok(None),
                s if s.is_success() => response
                    .headers()
                    .get(header::CONTENT_LENGTH)
                    .and_then(|v| v.to_str().ok()?.parse().ok())
                    .map(Some)
                    .ok_or_else(|| Error::internal("object storage sent no length")),
                _ => Err(S3Storage::refused(&response)),
            }
        })
    }

    fn get<'a>(&'a self, key: &'a str) -> BoxFuture<'a, Result<Option<Vec<u8>>>> {
        Box::pin(async move {
            let response = self.call(Method::GET, key).await?;
            match response.status() {
                StatusCode::NOT_FOUND => Ok(None),
                s if s.is_success() => {
                    let bytes = response
                        .bytes()
                        .await
                        .map_err(|_| Error::new(ErrorCode::Unavailable))?;
                    Ok(Some(bytes.to_vec()))
                }
                _ => Err(S3Storage::refused(&response)),
            }
        })
    }

    fn delete<'a>(&'a self, key: &'a str) -> BoxFuture<'a, Result<()>> {
        Box::pin(async move {
            let response = self.call(Method::DELETE, key).await?;
            match response.status() {
                StatusCode::NOT_FOUND => Ok(()),
                s if s.is_success() => Ok(()),
                _ => Err(S3Storage::refused(&response)),
            }
        })
    }
}
