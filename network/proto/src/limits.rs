//! Sizes and counts of `network/PROTOCOL.md`, so clients can check before asking.

pub const PARTY_MAX_MEMBERS: usize = 8;
pub const PARTY_INVITE_SECS: u64 = 5 * 60;
/// A member with no connected client for this long leaves the party.
pub const PARTY_IDLE_SECS: u64 = 3 * 60;

pub const FRIENDS_MAX: i64 = 500;
pub const BLOCKS_MAX: i64 = 1000;
pub const MESSAGE_MAX_CHARS: usize = 500;
pub const MESSAGE_KEEP_DAYS: i64 = 30;
pub const REPORT_NOTE_MAX_CHARS: usize = 500;
pub const REPORT_KEEP_DAYS: i64 = 90;

pub const SYNC_QUOTA_BYTES: u64 = 50 * 1024 * 1024;
pub const SYNC_NOTE_MAX_CHARS: usize = 100;
pub const SIGNED_URL_SECS: u64 = 15 * 60;
pub const DEVICES_MAX: i64 = 20;

pub const EMOTES_MAX: usize = 16;

/// Live pings per party member; a fourth replaces the oldest.
pub const PINGS_PER_MEMBER: usize = 3;
/// A ping target's registry id (`minecraft:zombie`).
pub const PING_KEY_MAX_CHARS: usize = 96;
/// A pinged item stack's size, 1 to this.
pub const PING_COUNT_MAX: u32 = 999;
pub const COSMETICS_BATCH_MAX: usize = 64;

pub const FOLDERS_MAX: i64 = 20;
pub const WAYPOINTS_PER_FOLDER_MAX: i64 = 200;
pub const WAYPOINT_NAME_MAX_CHARS: usize = 48;

pub const NONCE_SECS: u64 = 60;
pub const ACCESS_TOKEN_SECS: u64 = 15 * 60;
pub const REFRESH_TOKEN_SECS: u64 = 60 * 24 * 3600;

pub const BODY_MAX_BYTES: usize = 64 * 1024;
pub const WS_FRAME_MAX_BYTES: usize = 8 * 1024;
pub const WS_FRAMES_PER_SEC: u32 = 20;
pub const WS_CONNECTIONS_PER_USER: usize = 4;
pub const WS_AUTH_SECS: u64 = 10;
pub const WS_IDLE_SECS: u64 = 60;
