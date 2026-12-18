//! Request, response and WebSocket message types of Jello Network v1. The contract is `network/PROTOCOL.md`.

pub mod account;
pub mod auth;
pub mod catalog;
pub mod cosmetics;
pub mod error;
pub mod limits;
pub mod party;
pub mod ping;
pub mod social;
pub mod sync;
pub mod waypoint;
pub mod ws;

pub use uuid::Uuid;

/// Unix epoch milliseconds.
pub type Millis = i64;
