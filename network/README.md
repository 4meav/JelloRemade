# Jello Network

The service behind Jello's friends, parties, cloud sync, cosmetics others can see and shared waypoints. One Rust
binary (axum and Postgres): REST under `/v1`, a WebSocket at `/v1/ws` and a small admin page at `/admin`.

- `PROTOCOL.md` is the contract with the launcher and the mod.
- `proto/` (crate `jello-network-proto`) holds the request, response and message types.
- `server/` is the service; its schema is in `server/migrations/`.

Nothing here is deployed. Jello works the same without it.

## Run it on this PC

You need Rust and a Postgres 15 or newer: your own, or the one in `docker-compose.yml`.

```powershell
cd network
$env:JELLO_DB_PASSWORD = "<pick one>"
docker compose up -d postgres
$env:JELLO_DATABASE_URL = "postgres://jello:$($env:JELLO_DB_PASSWORD)@127.0.0.1:5432/jello_network"
cargo run --release
```

The service creates its tables at start and listens on `http://127.0.0.1:8787`. Check it:

```powershell
curl.exe http://127.0.0.1:8787/v1/status
```

## Tests

```powershell
cd network
cargo test --workspace
```

No database is needed: the tests cover the message shapes (`proto`), the in-memory hub (party pings: relay, the
cap of 3, updates, take-backs, On my way, expiry, leaving, late joiners), ping validation, the rate buckets and
the kill switches.

## Settings

Environment variables only; nothing secret belongs in the repository.

| Variable | Default | Meaning |
|---|---|---|
| `JELLO_DATABASE_URL` (or `DATABASE_URL`) | required | Postgres connection string |
| `JELLO_BIND` | `127.0.0.1:8787` | Address to listen on |
| `JELLO_PUBLIC_URL` | `http://<bind>` | The origin clients use; local blob URLs start with it |
| `JELLO_JWT_SECRET` | random per run | At least 32 characters. Set it in production |
| `JELLO_ADMIN_TOKEN` | unset (no admin page) | At least 16 characters; the password on `/admin` |
| `JELLO_STORAGE` | `local` | `local` or `s3` |
| `JELLO_STORAGE_DIR` | `data/blobs` | Folder for `local` |
| `JELLO_S3_ENDPOINT`, `_BUCKET`, `_ACCESS_KEY`, `_SECRET_KEY` | | For `s3` |
| `JELLO_S3_REGION` | `us-east-1` | R2 uses `auto` |
| `JELLO_S3_PATH_STYLE` | off | `1` for MinIO |
| `JELLO_DISABLED_FEATURES` | none | Comma list of `signups`, `messages`, `parties`, `sync`, `cosmetics`, `waypoints`, `positions`, `pings` |
| `JELLO_TRUST_PROXY` | off | `1` behind your own reverse proxy, to read `X-Forwarded-For` |
| `JELLO_MOJANG_SESSION_URL` | Mojang's | A stand-in for tests only: whoever answers it decides who signs in |
| `RUST_LOG` | `info` | `jello_network=debug` logs each request's method, path and status |

A feature can also be paused from `/admin`; that choice is kept in the database.

## Sign-in without the clients

The handshake needs a real Minecraft access token (PROTOCOL.md, Sign-in). For local work without one, point
`JELLO_MOJANG_SESSION_URL` at a small stub that answers `GET /session/minecraft/hasJoined` with
`{"id":"<32 hex uuid>","name":"<name>"}`.

## Before any real use

- Put it behind TLS (a reverse proxy) and set `JELLO_PUBLIC_URL`, `JELLO_JWT_SECRET` and `JELLO_TRUST_PROXY`.
- Run **one instance**: presence, party positions, rate-limit counters and open nonces live in memory.
- Use `s3` storage with the bucket's server-side encryption on. The `local` backend does not encrypt.
- Back up Postgres nightly, off the box, and let backups expire within 35 days.
- Publish a short privacy policy and terms.

## What is stored

Minecraft UUIDs and names, friend links, blocks, privacy settings, cosmetic loadouts, party membership while a
party lasts, shared waypoints, messages for 30 days, sync blobs the player turns on, devices and sessions
(refresh tokens only as hashes) and last-seen time. No password and no Microsoft or Minecraft token ever arrives.
Live positions, pings and presence are memory only. IP addresses are only salted-hash rate-limit keys in memory.

Deleting an account removes its rows at once and its blobs within the hour. Two things stay: sanctions (so a ban
cannot be undone by deleting), and reports other players filed about the account, for at most 90 days.
