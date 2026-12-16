//! Where sync blobs live. Clients move the bytes themselves through short-lived signed URLs.

mod local;
mod s3;

use futures_util::future::BoxFuture;
use jello_network_proto::sync::SignedUrl;

use crate::error::Result;

pub use local::LocalStorage;
pub use s3::S3Storage;

pub trait Storage: Send + Sync {
    /// A URL the client `PUT`s exactly `size` bytes to.
    fn upload_url(&self, key: &str, size: u64, sha256: &str) -> SignedUrl;

    /// A URL the client `GET`s the object from.
    fn download_url(&self, key: &str) -> SignedUrl;

    /// The stored size, or `None` when there is no such object.
    fn size<'a>(&'a self, key: &'a str) -> BoxFuture<'a, Result<Option<u64>>>;

    /// The whole object, for the data export.
    fn get<'a>(&'a self, key: &'a str) -> BoxFuture<'a, Result<Option<Vec<u8>>>>;

    /// Deleting a missing object succeeds.
    fn delete<'a>(&'a self, key: &'a str) -> BoxFuture<'a, Result<()>>;
}
