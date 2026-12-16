-- Times are Unix epoch milliseconds (BIGINT), as on the wire.

CREATE TABLE users (
    uuid                 UUID PRIMARY KEY,
    name                 TEXT    NOT NULL,
    name_lower           TEXT    NOT NULL,
    created_at           BIGINT  NOT NULL,
    last_seen_at         BIGINT  NOT NULL,
    appear_offline       BOOLEAN NOT NULL DEFAULT FALSE,
    show_server          BOOLEAN NOT NULL DEFAULT TRUE,
    share_position       BOOLEAN NOT NULL DEFAULT TRUE,
    cloud_sync           BOOLEAN NOT NULL DEFAULT FALSE,
    cosmetics_visible_to TEXT    NOT NULL DEFAULT 'everyone'
        CHECK (cosmetics_visible_to IN ('everyone', 'friends', 'nobody'))
);
CREATE INDEX users_name_lower ON users (name_lower);

CREATE TABLE devices (
    user_uuid    UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    id           UUID   NOT NULL,
    name         TEXT   NOT NULL,
    os           TEXT   NOT NULL,
    app          TEXT   NOT NULL CHECK (app IN ('launcher', 'mod')),
    created_at   BIGINT NOT NULL,
    last_seen_at BIGINT NOT NULL,
    PRIMARY KEY (user_uuid, id)
);

-- A session is one signed-in process. Signing out deletes the row.
CREATE TABLE sessions (
    id           UUID   PRIMARY KEY,
    user_uuid    UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    device_id    UUID   NOT NULL,
    app          TEXT   NOT NULL,
    refresh_hash BYTEA  NOT NULL,
    prev_hash    BYTEA,
    rotated_at   BIGINT NOT NULL,
    created_at   BIGINT NOT NULL,
    expires_at   BIGINT NOT NULL
);
CREATE INDEX sessions_user ON sessions (user_uuid, device_id);

-- One row per pair; user_a is the smaller UUID.
CREATE TABLE friendships (
    id                   UUID   PRIMARY KEY,
    user_a               UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    user_b               UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    requester            UUID   NOT NULL,
    status               TEXT   NOT NULL CHECK (status IN ('pending', 'accepted')),
    created_at           BIGINT NOT NULL,
    accepted_at          BIGINT,
    last_together_at     BIGINT,
    last_together_server TEXT,
    UNIQUE (user_a, user_b),
    CHECK (user_a < user_b)
);
CREATE INDEX friendships_b ON friendships (user_b);

CREATE TABLE blocks (
    blocker    UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    blocked    UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    created_at BIGINT NOT NULL,
    PRIMARY KEY (blocker, blocked)
);
CREATE INDEX blocks_blocked ON blocks (blocked);

CREATE TABLE messages (
    id         BIGSERIAL PRIMARY KEY,
    sender     UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    recipient  UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    body       TEXT   NOT NULL,
    client_id  UUID   NOT NULL,
    created_at BIGINT NOT NULL,
    read_at    BIGINT,
    UNIQUE (sender, client_id)
);
CREATE INDEX messages_pair ON messages (sender, recipient, id);
CREATE INDEX messages_unread ON messages (recipient) WHERE read_at IS NULL;

-- Moderation records. `target` has no foreign key: a report outlives the account it is about.
CREATE TABLE reports (
    id          UUID   PRIMARY KEY,
    reporter    UUID   REFERENCES users (uuid) ON DELETE CASCADE,
    target      UUID   NOT NULL,
    target_name TEXT   NOT NULL,
    reason      TEXT   NOT NULL,
    note        TEXT,
    thread      TEXT   NOT NULL,
    status      TEXT   NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'dismissed', 'actioned')),
    created_at  BIGINT NOT NULL,
    resolved_at BIGINT
);
CREATE INDEX reports_open ON reports (created_at) WHERE status = 'open';

-- Warnings, mutes and bans. No foreign key: deleting the account does not lift a ban.
CREATE TABLE sanctions (
    id         BIGSERIAL PRIMARY KEY,
    user_uuid  UUID   NOT NULL,
    kind       TEXT   NOT NULL CHECK (kind IN ('warning', 'mute', 'ban')),
    until      BIGINT,
    reason     TEXT   NOT NULL,
    created_at BIGINT NOT NULL
);
CREATE INDEX sanctions_user ON sanctions (user_uuid);

CREATE TABLE audit_log (
    id     BIGSERIAL PRIMARY KEY,
    at     BIGINT NOT NULL,
    action TEXT   NOT NULL,
    target TEXT   NOT NULL,
    detail TEXT   NOT NULL
);

-- Parties are deleted when they end.
CREATE TABLE parties (
    id          UUID   PRIMARY KEY,
    leader      UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    profile     TEXT,
    server      TEXT,
    created_at  BIGINT NOT NULL,
    launched_at BIGINT
);

CREATE TABLE party_members (
    party_id  UUID    NOT NULL REFERENCES parties (id) ON DELETE CASCADE,
    user_uuid UUID    NOT NULL UNIQUE REFERENCES users (uuid) ON DELETE CASCADE,
    ready     BOOLEAN NOT NULL DEFAULT FALSE,
    joined_at BIGINT  NOT NULL,
    PRIMARY KEY (party_id, user_uuid)
);

CREATE TABLE party_invites (
    party_id   UUID   NOT NULL REFERENCES parties (id) ON DELETE CASCADE,
    invitee    UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    inviter    UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    created_at BIGINT NOT NULL,
    expires_at BIGINT NOT NULL,
    PRIMARY KEY (party_id, invitee)
);
CREATE INDEX party_invites_invitee ON party_invites (invitee);

-- Versions come from one sequence, so a version never repeats, even after a delete.
CREATE SEQUENCE sync_version;

CREATE TABLE sync_blobs (
    user_uuid   UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    kind        TEXT   NOT NULL,
    version     BIGINT NOT NULL,
    device_id   UUID   NOT NULL,
    device_name TEXT   NOT NULL,
    sha256      TEXT   NOT NULL,
    size        BIGINT NOT NULL,
    object_key  TEXT   NOT NULL,
    note        TEXT,
    updated_at  BIGINT NOT NULL,
    PRIMARY KEY (user_uuid, kind)
);

CREATE TABLE sync_uploads (
    id           UUID   PRIMARY KEY,
    user_uuid    UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    kind         TEXT   NOT NULL,
    base_version BIGINT NOT NULL,
    device_id    UUID   NOT NULL,
    sha256       TEXT   NOT NULL,
    size         BIGINT NOT NULL,
    object_key   TEXT   NOT NULL UNIQUE,
    note         TEXT,
    expires_at   BIGINT NOT NULL
);
CREATE INDEX sync_uploads_user ON sync_uploads (user_uuid);

CREATE TABLE sync_activity (
    id          BIGSERIAL PRIMARY KEY,
    user_uuid   UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    device_id   UUID   NOT NULL,
    device_name TEXT   NOT NULL,
    action      TEXT   NOT NULL CHECK (action IN ('upload', 'delete')),
    kind        TEXT   NOT NULL,
    at          BIGINT NOT NULL
);
CREATE INDEX sync_activity_user ON sync_activity (user_uuid, id);

-- Objects waiting to be removed from storage. No foreign key: it outlives the account.
CREATE TABLE object_deletions (
    id         BIGSERIAL PRIMARY KEY,
    object_key TEXT    NOT NULL,
    -- Not before this time: a signed upload URL could still write the object until then.
    not_before BIGINT  NOT NULL,
    attempts   INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE loadouts (
    user_uuid  UUID   PRIMARY KEY REFERENCES users (uuid) ON DELETE CASCADE,
    cape       TEXT,
    wings      TEXT,
    hat        TEXT,
    halo       TEXT,
    pet        TEXT,
    emotes     TEXT   NOT NULL DEFAULT '',
    updated_at BIGINT NOT NULL
);

CREATE TABLE waypoint_folders (
    id         UUID   PRIMARY KEY,
    owner      UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    name       TEXT   NOT NULL,
    party_id   UUID   REFERENCES parties (id) ON DELETE SET NULL,
    created_at BIGINT NOT NULL
);

CREATE TABLE folder_members (
    folder_id UUID   NOT NULL REFERENCES waypoint_folders (id) ON DELETE CASCADE,
    user_uuid UUID   NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    added_at  BIGINT NOT NULL,
    PRIMARY KEY (folder_id, user_uuid)
);
CREATE INDEX folder_members_user ON folder_members (user_uuid);

CREATE TABLE waypoints (
    id         UUID    PRIMARY KEY,
    folder_id  UUID    NOT NULL REFERENCES waypoint_folders (id) ON DELETE CASCADE,
    owner      UUID    NOT NULL REFERENCES users (uuid) ON DELETE CASCADE,
    name       TEXT    NOT NULL,
    server     TEXT,
    dim        TEXT    NOT NULL,
    x          INTEGER NOT NULL,
    y          INTEGER NOT NULL,
    z          INTEGER NOT NULL,
    color      INTEGER NOT NULL,
    icon       TEXT,
    expires_at BIGINT,
    created_at BIGINT  NOT NULL
);
CREATE INDEX waypoints_folder ON waypoints (folder_id);

-- Kill switches changed from the admin page; a row means paused.
CREATE TABLE disabled_features (
    name TEXT PRIMARY KEY
);
