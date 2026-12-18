# Jello Network protocol v1

The contract between the Jello Network service and its two clients (the launcher and the in-game mod). It turns
the Protocol section of the plan (`NETWORK_PLAN.md`) into exact endpoints and shapes. Rust types for everything
here are in `network/proto` (crate `jello-network-proto`). The list of differences from the plan is at the end.

- [Basics](#basics) · [Errors](#errors) · [Sign-in](#sign-in) · [Account](#account-and-privacy)
- [Friends](#friends-blocks-messages-reports) · [Parties](#parties) · [Cloud sync](#cloud-sync)
- [Cosmetics](#cosmetics) · [Waypoints](#shared-waypoints) · [WebSocket](#websocket) · [Limits](#limits)

## Basics

- Base URL: `<origin>/v1`. The origin is a client setting; the local default is `http://127.0.0.1:8787`.
  WebSocket: the same origin with `ws`/`wss`, at `/v1/ws`.
- Bodies are JSON (`Content-Type: application/json`), `snake_case` keys. Unknown keys must be ignored by clients.
- Times are **Unix epoch milliseconds** (integers).
- UUIDs are lowercase with hyphens. The server also accepts the 32-character form Mojang returns.
- Authenticated calls send `Authorization: Bearer <access_token>`.
- Network failures must never block Play or the game: use a short timeout (5 s suggested), and treat errors as
  "Network is offline".
- A user's Minecraft name, a server address, a party profile, a message and a waypoint name are all **text another
  player typed**. Render it as text, never as a command line or format string. The server strips control
  characters and `§`.

## Errors

Every non-2xx answer from `/v1` is:

```json
{ "error": { "code": "rate_limited", "message": "Too many requests.", "retry_after_ms": 12000 } }
```

`retry_after_ms` is present on `rate_limited` (also sent as a `Retry-After` header in seconds). `message` is
plain English and safe to show. Branch on `code`, not on `message`. Treat an unknown code as `internal`.

| HTTP | `code` | Meaning |
|---|---|---|
| 400 | `bad_request` | Malformed body, path or field. |
| 401 | `unauthorized` | No token, or a bad one. |
| 401 | `token_expired` | Access token expired: refresh and retry. |
| 401 | `session_revoked` | Signed out, device removed, or refresh token reused: run the handshake again. |
| 401 | `challenge_expired` | The nonce is unknown, used or older than 60 s: ask for a new one. |
| 401 | `mojang_rejected` | Mojang did not confirm the `join`. |
| 403 | `forbidden` | Not yours to do (for example a member doing a leader-only action). |
| 403 | `banned` | Network ban. Only `/me`, `/me/export` and `DELETE /me` still work. |
| 403 | `muted` | Messaging mute; `/me` has `muted_until`. |
| 403 | `not_friends` | The action needs a friendship. |
| 403 | `sync_off` | Upload while the `cloud_sync` setting is off. |
| 404 | `not_found` | No such thing. Also the answer when a block applies, so a block is never revealed. |
| 409 | `conflict` | Does not fit the current state (for example already friends). |
| 409 | `party_full` | The party has 8 members. |
| 409 | `upload_missing` | `commit` before the bytes arrived, or with the wrong size. |
| 412 | `version_conflict` | `If-Match` is not the current version. The body also has `current` (see sync). |
| 413 | `payload_too_large` | Body over the limit. |
| 413 | `quota_exceeded` | Over 50 MB of sync storage. |
| 428 | `precondition_required` | `PUT /sync/{kind}` without `If-Match`. |
| 429 | `rate_limited` | Slow down. |
| 500 | `internal` | Server bug. |
| 503 | `feature_disabled` | That feature's kill switch is on. |
| 503 | `mojang_unavailable` | Mojang's session server did not answer: back off and retry. |
| 503 | `unavailable` | Database or storage is down. |

## Status

`GET /v1/status` (no auth):

```json
{ "ok": true, "server_time": 1797300000000,
  "features": { "signups": true, "messages": true, "parties": true, "sync": true,
                "cosmetics": true, "waypoints": true, "positions": true, "pings": true } }
```

`features` is the kill-switch state. A disabled feature answers `feature_disabled`; hide or grey it out.
`pings` (6.0 beta 5) is missing from older servers: read it as `true`. A ping needs both `positions` and `pings`.
`GET /healthz` (outside `/v1`) answers `200 ok` for monitoring.

## Sign-in

Proves Minecraft ownership with Mojang's `join` / `hasJoined`. **The Minecraft access token goes to Mojang
only. Never send it, or any Microsoft, Xbox or XSTS token, to Jello Network.**

1. `POST /v1/auth/challenge` `{ "uuid": "<uuid>" }`
   → `200 { "nonce": "<43 base64url chars>", "expires_in": 60 }`
2. The client derives the server id **itself** (never accept one from the server, so this handshake can never be
   replayed against a real Minecraft server):
   `server_id = lowercase_hex( SHA-1( "jello-network:" + nonce ) )` (40 characters).
3. The client calls `POST https://sessionserver.mojang.com/session/minecraft/join` with
   `{ "accessToken": "<Minecraft token>", "selectedProfile": "<uuid, no hyphens>", "serverId": "<server_id>" }`
   (the mod: `minecraft.services().sessionService().joinServer(...)` with that server id).
4. `POST /v1/auth/verify`

```json
{ "uuid": "<uuid>", "name": "Nova_K", "nonce": "<nonce>",
  "device": { "id": "<uuid>", "name": "Desktop PC", "os": "Windows 11", "app": "launcher" },
  "privacy": { "appear_offline": false, "show_server": true, "share_position": true,
               "show_cosmetics": true, "cloud_sync": false } }
```

→ `200 { "session": Session, "user": Me, "created": true }`

- `privacy` (the choices on the Join screen) is optional and only used when the account is created.
- `device.id` is a random UUID the PC makes once and keeps; the launcher and the mod on one PC should share it
  (suggested: the launcher starts the game with `-Djello.network.device=<id>`). `device.app` is `launcher` or
  `mod`. `name` and `os` are up to 64 characters.
- **Opt-in:** call none of this before the player presses Join Jello Network.

**Session**

```json
{ "access_token": "…", "expires_in": 900, "refresh_token": "…", "refresh_expires_in": 5184000 }
```

- `POST /v1/auth/refresh` `{ "refresh_token": "…" }` → `200 { "session": Session }`. The refresh token
  **rotates**: store the new one before using the new access token. Using an old one again revokes the session.
  So each process (launcher, mod) signs in itself; never hand a refresh token to another process.
- `POST /v1/auth/logout` (bearer) → `204`. Revokes this session.

## Account and privacy

**Me**

```json
{ "uuid": "…", "name": "Nova_K", "created_at": 1797300000000,
  "privacy": { "appear_offline": false, "show_server": true, "share_position": true,
               "show_cosmetics": true, "cloud_sync": false },
  "muted_until": null, "banned": false, "warnings": 0 }
```

| Setting | Default | Effect |
|---|---|---|
| `appear_offline` | false | Friends see you as offline and get no presence. You still see them. |
| `show_server` | true | Off: friends see only that you are online (no server, dimension or activity). |
| `share_position` | true | Off: the server drops your `party.pos`. |
| `show_cosmetics` | true | Off: nobody else gets your loadout or emotes (same as `visible_to: "nobody"`). |
| `cloud_sync` | false | Off: uploads answer `sync_off`. Downloads, export and delete still work. |

- `GET /v1/me` → `Me`
- `PATCH /v1/me/privacy` with any subset of the five settings → `Me`
- `GET /v1/me/export` → `200 application/zip` (every row and sync blob). 5 per day.
- `DELETE /v1/me` → `204`. Removes the account and everything in it at once; sync blobs are deleted within the
  hour. A ban stays on record against the UUID.

## Friends, blocks, messages, reports

**UserRef** `{ "uuid": "…", "name": "Mira_Fox" }`

**Presence**

```json
{ "state": "in_game", "activity": "multiplayer",
  "server": { "address": "play.pinegrove.net", "name": "Pinegrove SMP" },
  "dimension": "minecraft:overworld", "players": 4, "last_seen_at": 1797300000000 }
```

`state` is `offline`, `online` (launcher or menu) or `in_game`. `activity` is `launcher`, `menu`,
`singleplayer` or `multiplayer`. Everything except `state` is optional. `last_seen_at` is sent only for
`offline`. A friend with several clients connected shows the most active one (`in_game` over `online`).

**Friend** `{ "uuid", "name", "since": ms, "presence": Presence, "unread": 0 }`

**FriendRequest** `{ "id": "<uuid>", "from": UserRef, "to": UserRef, "created_at": ms }`

| Call | Answer |
|---|---|
| `GET /v1/friends` | `{ "friends": [Friend], "incoming": [FriendRequest], "outgoing": [FriendRequest], "blocked": [UserRef] }` |
| `GET /v1/friends/{uuid}` | `FriendProfile` (below) |
| `POST /v1/friends/requests` `{ "name": "KaitoDev" }` or `{ "uuid": "…" }` | `201 { "request": FriendRequest }`, or `200 { "friend": Friend }` when they had already asked you. `not_found` if that player is not on Jello Network. `conflict` if already friends or already asked. |
| `POST /v1/friends/requests/{id}/accept` | `Friend` |
| `DELETE /v1/friends/requests/{id}` | `204` (decline or cancel) |
| `DELETE /v1/friends/{uuid}` | `204` |
| `POST /v1/blocks/{uuid}` | `204`. Also removes the friendship and requests, at once. |
| `DELETE /v1/blocks/{uuid}` | `204` (the friendship does not come back) |

**FriendProfile**

```json
{ "friend": Friend, "mutual_count": 5, "mutual": [UserRef],
  "shared_folders": [ { "id": "…", "name": "Pinegrove crew", "waypoint_count": 4 } ],
  "last_together": { "at": ms, "server": { "address": "…", "name": "…" } },
  "loadout": PublicLoadout }
```

`mutual` lists at most 5. `last_together` and `loadout` may be `null`.

### Messages (friends only, text only)

**Message** `{ "id": 812, "from": "<uuid>", "to": "<uuid>", "text": "…", "created_at": ms, "read_at": null, "client_id": "<uuid>" }`

| Call | Answer |
|---|---|
| `POST /v1/messages/{uuid}` `{ "text": "hi", "client_id": "<uuid>" }` | `201 Message`. `text` 1 to 500 characters. Repeating a `client_id` returns the first message instead of sending twice. |
| `GET /v1/messages/{uuid}?before=<id>&limit=50` | `{ "messages": [Message] }`, oldest first, `limit` up to 100 |
| `POST /v1/messages/{uuid}/read` `{ "up_to": <id> }` | `204` |

Messages are kept for 30 days. New ones arrive on the WebSocket as `message.new`.

### Report

`POST /v1/reports`

```json
{ "uuid": "<reported player>", "reason": "harassment", "note": "optional, up to 500 characters" }
```

`reason`: `harassment`, `spam`, `offensive_name`, `cheating`, `other`. → `202 { "id": "<uuid>" }`. The server
attaches your recent messages with that player. The reported player is never told who reported.

## Parties

Up to 8 members. A player is in at most one party. Only friends can be invited; any member can invite their own
friends. Invites expire after 5 minutes. When the leader leaves, the longest-standing member leads; an empty
party ends. A member with no connected client for 3 minutes is removed.

**ServerRef** `{ "address": "play.pinegrove.net:25565", "name": "Pinegrove SMP" }` (`name` optional)

**LaunchProfile** `{ "name": "Default", "version": "26.3", "client": "jello" }`
(`client`: `jello` or `jello_legit`, as in the launcher's profiles)

**Party**

```json
{ "id": "…", "leader": "<uuid>",
  "members": [ { "uuid": "…", "name": "Nova_K", "ready": false, "online": true, "joined_at": ms } ],
  "invites": [ PartyInvite ],
  "profile": LaunchProfile, "server": ServerRef, "created_at": ms, "launched_at": null }
```

**PartyInvite** `{ "party_id", "from": UserRef, "to": UserRef, "created_at": ms, "expires_at": ms, "profile", "server" }`

| Call | Answer |
|---|---|
| `GET /v1/parties/me` | `{ "party": Party or null, "invites": [PartyInvite] }` (invites are those sent to you) |
| `POST /v1/parties` `{ "profile"?, "server"?, "invite"?: ["<uuid>"] }` | `201 Party`. `conflict` if already in one. |
| `PATCH /v1/parties/{id}` `{ "profile"?, "server"? }` | `Party` (leader) |
| `POST /v1/parties/{id}/invites` `{ "uuid": "…" }` | `201 PartyInvite` |
| `DELETE /v1/parties/{id}/invites/me` | `204` (decline) |
| `POST /v1/parties/{id}/join` | `Party`. Needs a live invite. Leaves your current party first, except when the target is full (`party_full`). |
| `POST /v1/parties/{id}/ready` `{ "ready": true }` | `Party` |
| `POST /v1/parties/{id}/launch` | `Party` (leader). Sets `launched_at` and sends `party.event` `launch`: each member's launcher starts `profile` and connects to `server`. |
| `DELETE /v1/parties/{id}/members/me` | `204` |

## Cloud sync

Six kinds: `settings`, `keybinds`, `hud`, `waypoints`, `atlas`, `profiles`. Each is one opaque blob per user.
50 MB per user in total. Versions are numbers that only grow (not necessarily by 1), and `0` means "nothing".

**SyncItem** `{ "kind", "version", "size", "sha256": "<hex>", "device_id", "device_name", "note": "3 keys" or null, "updated_at": ms }`

**Device** `{ "id", "name", "os", "app": "launcher"|"mod", "last_seen_at": ms, "current": true }`

**SignedUrl** `{ "url": "…", "method": "PUT"|"GET", "expires_at": ms }` — use it as given, with no
`Authorization` header. It lasts 15 minutes. Do not log it.

| Call | Answer |
|---|---|
| `GET /v1/sync` | `{ "enabled": true, "quota_bytes": 52428800, "used_bytes": 190000, "items": [SyncItem], "devices": [Device], "activity": [ { "device_id", "device_name", "action": "upload"|"delete", "kind", "at" } ] }` |
| `GET /v1/sync/{kind}` | `{ "item": SyncItem, "download": SignedUrl }`, or `not_found` |
| `PUT /v1/sync/{kind}` with header `If-Match: "<version>"` and `{ "size": 4096, "sha256": "<hex>", "note"?: "…" }` | `{ "upload_id": "<uuid>", "upload": SignedUrl }` |
| `POST /v1/sync/{kind}/commit` `{ "upload_id": "…" }` | `SyncItem` |
| `DELETE /v1/sync/{kind}` · `DELETE /v1/sync` | `204` (one kind · all cloud data) |
| `GET /v1/devices` | `{ "devices": [Device] }` |
| `DELETE /v1/devices/{id}` | `204`. Signs that device out. |

**Upload:** `PUT /sync/{kind}` → send exactly `size` bytes to `upload.url` with `upload.method` → `commit`.
The uploading device is the one in your session. Verify `sha256` after a download.

**Conflicts:** `If-Match` is the version your local copy came from (`0` if none). On `412 version_conflict`
(from `PUT` or from `commit`):

```json
{ "error": { "code": "version_conflict", "message": "…" }, "current": SyncItem }
```

(`current` is `null` when the cloud copy was deleted.) Offer **Keep this PC** (upload with
`If-Match: current.version`), **Keep cloud** (download) and **Merge** (download, merge on the PC, upload with
`If-Match: current.version`). Merging and the key-by-key difference are the client's job; the server never reads
a blob.

## Cosmetics

First-party ids only (the lists in `jello_network_proto::catalog`, which match the client's `Cosmetic.java` and
`Emote.java`); nothing is uploaded.

**Loadout**

```json
{ "cape": "sunset", "wings": "dragon", "hat": null, "halo": null, "pet": null, "emotes": ["wave", "dab"] }
```

**PublicLoadout** is a Loadout without `emotes`. Emotes are the lowercase names (`wave`), at most 16.

| Call | Answer |
|---|---|
| `GET /v1/cosmetics/me` | `{ "loadout": Loadout, "visible_to": "everyone" }` |
| `PUT /v1/cosmetics/me` `{ "loadout": Loadout, "visible_to"?: "everyone"|"friends"|"nobody" }` | the same shape |
| `GET /v1/cosmetics?uuids=<uuid>,<uuid>` (up to 64) | `{ "players": { "<uuid>": PublicLoadout } }` with `Cache-Control: max-age=60` |

A UUID missing from `players` means: no Jello cosmetics to show (not a Jello user, hidden, or blocked; you
cannot tell which). "Everyone" means every Jello Network user.

## Shared waypoints

Folders are shared with a party. Linking a folder to your party makes every member (and anyone who joins while
it is linked) a member of the folder, and they stay members after the party ends.

**Folder** `{ "id", "name", "owner": UserRef, "members": [UserRef], "party_id": "…" or null, "created_at": ms, "waypoints": [Waypoint] }`

**Waypoint**

```json
{ "id": "…", "folder_id": "…", "owner": UserRef, "name": "Cherry hill base",
  "server": "play.pinegrove.net", "dim": "minecraft:overworld", "x": 380, "y": 68, "z": -12,
  "color": 4032934, "icon": "pin", "expires_at": null, "created_at": ms }
```

`color` is `0xRRGGBB` as a number. `server` is the address the waypoint belongs to (show it only there);
`null` means any. `icon` is a `WaypointIcons` key.

| Call | Answer |
|---|---|
| `GET /v1/waypoints` | `{ "folders": [Folder] }` |
| `POST /v1/waypoints/folders` `{ "name", "party_id"? }` | `201 Folder` |
| `PUT /v1/waypoints/folders/{id}/party` `{ "party_id": "…" or null }` | `Folder` (owner; you must be in that party) |
| `DELETE /v1/waypoints/folders/{id}` | `204`. The owner deletes the folder; a member leaves it. |
| `POST /v1/waypoints` `{ "folder_id", "name", "dim", "x", "y", "z", "color", "server"?, "icon"?, "expires_at"? }` | `201 Waypoint` |
| `DELETE /v1/waypoints/{id}` | `204` (the waypoint's or the folder's owner; other members get `forbidden`) |

20 folders owned per player, 200 waypoints per folder, names up to 48 characters. Live positions and Ping here
are WebSocket only.

## WebSocket

`GET /v1/ws` (upgrade). One JSON object per text frame, tagged by `"type"`. Binary frames are refused.

**First frame, within 10 seconds** (the token is never in the URL):

```json
{ "type": "auth", "token": "<access_token>", "app": "launcher" }
```

The server answers:

```json
{ "type": "ready", "user": Me,
  "presence": [ { "uuid": "…", "presence": Presence } ],
  "party": Party, "invites": [PartyInvite],
  "positions": [ PartyPos ], "pings": [ PartyPing ],
  "features": { … }, "server_time": ms }
```

`presence` covers your friends; `positions` is the last position of each sharing party member; `pings` is the
party's live pings, yours included (6.0 beta 5; missing means none). The connection
outlives the access token; it is closed if the session is revoked.

**Heartbeat:** send `{ "type": "heartbeat" }` every 25 s; the server answers `{ "type": "heartbeat_ack" }` and
closes after 60 s of silence (a WebSocket ping frame counts as a sign of life too). Reconnect with backoff (1 s doubling to 60 s, with jitter).

### Client to server

| `type` | Fields | Limit |
|---|---|---|
| `presence.set` | `state` (`online` or `in_game`), `activity`, `server`?, `dimension`?, `players`? | On change; 1 per 5 s (small bursts allowed) |
| `party.event` | `event: "ready"`, `ready` | On change. Invite, join and leave use REST. |
| `party.pos` | `dim`, `x`, `y`, `z` (numbers), `yaw`?, `server`? (string address) | 1 per s. Send only after a 2-block move or a dimension change, at most 1 per 2 s when still. |
| `ping` | `id`?, `kind`?, `dim`, `x`, `y`, `z`, `server`?, `target`?, `far`? (see Pings) | New pings: 3 per 3 s and 20 per minute. Updates and On my way: 10 per 10 s |
| `ping.clear` | `id`? (none: all of yours) | 10 per 10 s, shared with updates |
| `emote.play` | `emote` (`null` stops a looping one) | 1 per 3 s; stops are counted apart |
| `watch.cosmetics` | `uuids` (up to 64; **replaces** the previous list) | 1 per 5 s |

### Server to client

| `type` | Fields | When |
|---|---|---|
| `presence.update` | `uuid`, `presence` | A friend changed; at most 1 per second per friend |
| `friend.event` | `event`: `request` (`request`), `accepted` (`friend`), `removed` (`uuid`), `request_cancelled` (`request_id`) | |
| `message.new` | `message` | To both players' clients |
| `message.read` | `uuid` (who read), `up_to` | |
| `party.event` | `event`: `invite` (`invite`), `invite_cancelled` (`party_id`, `uuid`), `join`, `leave`, `ready`, `updated`, `launch` (all with `party`, and `uuid` of who), `removed` (`party_id`: you are no longer in it) | |
| `party.pos` | `from`, `dim`, `x`, `y`, `z`, `yaw`?, `server`?, `at` | Party members only, `mod` connections only. A member who stops sharing gets `party.pos_clear` `{ "from" }`. Never between members in a block. |
| `ping` | `from`, `id`, `kind`, `dim`, `x`, `y`, `z`, `server`?, `target`?, `far`?, `at`, `expires_at` | The other party members, `mod` connections only. Also each live ping to a member who just joined. Never between members in a block. |
| `ping.clear` | `from`, `id` | A ping ended early. The whole party, `mod` connections, the sender included, except members in a block with the sender. |
| `emote.play` | `from`, `emote` (`null`: stop), `at` | To clients watching `from`, never past a block |
| `cosmetics.update` | `players`: `{ "<uuid>": PublicLoadout or null }` | After `watch.cosmetics`, and when a watched player changes |
| `waypoint.event` | `event`: `added` (`waypoint`), `removed` (`folder_id`, `waypoint_id`), `folder` (`folder`), `folder_removed` (`folder_id`) | |
| `me.updated` | `user` | Settings changed on another client |
| `sync.updated` | `item` (SyncItem) | Another device uploaded |
| `features` | `features` | A kill switch changed |
| `error` | `code`, `message`, `for`? (the `type` you sent), `retry_after_ms`? | A message was refused |

`PartyPos` in `ready.positions` is the `party.pos` shape without `type`; `PartyPing` in `ready.pings` is the
`ping` shape without `type`.

### Pings (look and ping, 6.0 beta 5)

Additive to v1: every new field is optional on the way in, and a beta 2 client keeps working.

```json
{ "type": "ping", "id": "<uuid>", "kind": "danger",
  "dim": "minecraft:overworld", "x": 412.5, "y": 71, "z": -88.5, "server": "play.example.net",
  "target": { "what": "entity", "key": "minecraft:zombie", "entity": 4211 },
  "far": true }
```

| Field | Meaning |
|---|---|
| `id` | Made by the client. The same id from the same sender updates that live ping (tap twice for Danger). Another member's id answers `conflict`. Missing: the server makes one. |
| `kind` | `go`, `danger`, `loot`, `help`, `omw` (On my way) or `look`. Missing: `go`. Anything else answers `bad_request`. |
| `target.what` | `block`, `entity`, `player`, `item`, `ping` (On my way) or `self` (Help) |
| `target.key` | A registry id such as `minecraft:zombie`: `namespace:path`, lower case, digits, `_ . -` (and `/` in the path), at most 96 characters. Each client translates it. **A ping never carries free text.** |
| `target.entity`, `target.uuid` | The entity id on the sender's server, or a player's uuid, for following it |
| `target.count` | A dropped stack's size, 1 to 999 |
| `target.ping` | On my way only: the id of the ping it joins. Dropped from other kinds. |
| `far` | Past the sender's render distance (found on the Atlas map). `false` is not relayed. |

**Lifetime** is set by the server from the kind: Go here 15 s, Look 10 s, Danger 8 s, Loot 30 s, Help 30 s. On
my way lasts as long as the ping it joins (15 s alone). Clients show a ping for `expires_at - at` from when it
arrives, so clock skew does not matter, and drop an On my way when the ping it joins ends.

**Rules:**
- In memory only, never written down. Up to **3 live pings per member**; a fourth replaces the sender's oldest,
  and the party gets a `ping.clear` for it.
- On my way: only another member's live ping (not an On my way), one per member per ping (`conflict` for a
  second id). A gone target answers `not_found`.
- A ping ends when it expires, when it is taken back, when its sender leaves the party, or when the party ends.
  Ending a ping ends the On my way pings that joined it.
- Refused while you appear offline (`forbidden`); allowed with `share_position` off, since a ping is a
  deliberate act. Without a party: `not_found`.
- **Blocks:** two members of one party where either blocked the other get nothing from each other: no `ping`,
  `ping.clear`, `party.pos`, `party.pos_clear` or `emote.play`, in `ready` or live, and neither is told. An On my
  way that joins a ping from past a block is not sent either, and joining such a ping answers `not_found` as if it
  had ended. After an unblock, the live pings they may now see are sent once.
- Needs the `positions` and `pings` switches (`feature_disabled`). Turning either off ends every live ping.
- New pings are 3 per 3 s and 20 per minute. Updates, On my way and `ping.clear` share 10 per 10 s.

A beta 2 client sends the old shape and gets Go here; it ignores `ping.clear` and the new fields, so it sees a
plain "pinged here" and its markers time out on their own.

**Close codes:** `4400` bad frame · `4401` bad or missing auth · `4403` session revoked, device removed, account
deleted or banned · `4408` heartbeat timeout · `4429` flooding · `1001` server restarting.

## Limits

| What | Limit |
|---|---|
| Sign-in (`/auth/*`) | 10 per minute per IP |
| REST | 60 per minute per user, 300 per minute per IP |
| Friend requests | 20 per day |
| Friends | 500 |
| Messages | 20 per minute per friend, 500 characters |
| Party invites | 10 per minute |
| Reports | 10 per day |
| Exports | 5 per day |
| WebSocket | 20 frames per second, 8 KB per frame, 4 connections per user |
| Pings | 3 live per member; new: 3 per 3 s and 20 per minute; updates, On my way and take-backs: 10 per 10 s |
| Request body | 64 KB (blob uploads: their declared size) |
| Sync storage | 50 MB per user |

## Admin

`/admin` is a small web page for the report queue and the kill switches, behind HTTP Basic auth (any user name,
password `JELLO_ADMIN_TOKEN`). It is off when the token is not set. Actions on a report: dismiss, warn, mute
messaging for 7 days, ban from Network, unban.

## Differences from the plan

Additions the plan's table did not spell out:

1. **Sign-in:** `server_id` is defined as `SHA-1("jello-network:" + nonce)` in hex, computed by the client.
   `verify` takes `uuid`, `device` and (first time) `privacy`. New `POST /auth/logout`.
2. **A fifth setting, `cloud_sync`** (default off), next to the four privacy flags; it matches the Join screen's
   fifth switch. Uploads answer `sync_off` while it is off.
3. **Messages** have REST endpoints (`/messages/{uuid}`), are kept 30 days, and are 500 characters at most.
4. New calls: `GET /friends/{uuid}` (profile card), `DELETE /friends/requests/{id}`, `GET /blocks` is part of
   `GET /friends`, `GET /parties/me`, `PATCH /parties/{id}`, `DELETE /parties/{id}/invites/me`,
   `POST /parties/{id}/ready`, `POST /parties/{id}/launch`, `GET /sync`, `POST /sync/{kind}/commit`,
   `DELETE /sync…`, `GET`/`DELETE /devices`, waypoint folder calls, `GET /status`.
5. **Sync upload is two steps** (`PUT` for a signed URL, then `commit`) so the server knows the bytes arrived;
   `If-Match` is checked at both.
6. **WebSocket:** extra server messages `ready`, `friend.event`, `message.new`, `message.read`,
   `cosmetics.update`, `waypoint.event`, `me.updated`, `sync.updated`, `features`, `party.pos_clear`, `error`.
   From the client, `party.event` carries only `ready`.
7. **Emotes:** up to 16 wheel entries (the client's wheel has two pages of eight), not 8, and
   `emote.play` with `null` stops a looping emote.
8. **Waypoints** have a `server` field, and folders keep their members after a party ends.
