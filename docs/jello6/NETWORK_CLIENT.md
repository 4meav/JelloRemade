# Jello Network in the game

Code: `jello/network/**` (client, screens, tags, toasts), `jello/hud/party/PartyHud`, `jello/cosmetics/RemoteCosmetics`,
`mixin/network/`. Protocol: `network/PROTOCOL.md` (the server's lane).

## Shared config with the launcher: `network.json`

The launcher's format (`launcher/crates/jello-launcher/src/network/config.rs`), which the game follows as is:

```json
{ "version": 1, "server": "https://…",
  "accounts": { "<uuid with dashes>": { "name": "…", "joined": true, "joinedAt": 0,
      "privacy": { "appearOffline": false, "showServer": true, "sharePosition": true, "showCosmetics": true },
      "sync": { "enabled": false } } } }
```

- Agreed with launcher-j6. Path: the launcher passes `-Djello.network.file=<absolute path>` (its own `network.json`,
  outside any profile). A game it did not start uses `<gameDir>/sigma5/network.json`.
- The launcher also passes `-Djello.network.device=<uuid>`, one id per PC; without it the game makes its own.
- The game re-reads it when it changes. It writes only `appearOffline` and `showCosmetics`, keeping every other key.
- Server: `-Djello.network.url`, then `JELLO_NETWORK_URL`, then `"server"`, then `http://127.0.0.1:8787`. Only https,
  or http to this computer.
- No file, no account entry or `joined: false` means nothing is sent at all.
- The launcher's refresh token is never in this file. The game signs in itself (its own Mojang `join`) and keeps its
  own refresh token in `<gameDir>/sigma5/network-session.json`. Tokens are never logged.

## What the game sends

- Presence: activity, and the server, dimension and player count when `showServer` is on. Nothing while appearing
  offline. Never coordinates.
- Position: only to a party of two or more, only with `sharePosition`, never while appearing offline, never in a Jello
  Legit profile, and not on the large servers in `ServerRules` unless turned on for that server.
- Loadout and emotes: only with `showCosmetics`.
- Non-Jello modes: nothing. Both client styles have the Network; the style only changes its look.

## Tags

- Party members: name and distance, also far away (from the shared position). On a `ServerRules` server only while in
  plain sight.
- Other Jello users: J badge, name, emote, and a card under the crosshair, only while the player could see them anyway
  (line of sight, not sneaking or invisible, within 32 blocks).

## Trying it

- Mock, no service: `-Djello.network.mock=true`. J opens the friends list.
- Shots: `tests/visual/new-client-run.sh tests/visual/scenarios/jello-network.txt 1920 1080 2 <out>` with
  `JAVA_TOOL_OPTIONS=-Djello.network.mock=true`.

Board pixels are used as UI 6 logical units, so at 1920x1080 the UI is smaller relative to the window than on the
1280x720 boards.
