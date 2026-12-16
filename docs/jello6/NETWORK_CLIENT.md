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
- The game re-reads it when it changes. It writes `appearOffline` and `showCosmetics`, and, when the player presses
  Join in the welcome tour, the account's `name`, `joined`, `joinedAt` and the four privacy switches
  (`NetworkConfig.join`, in the launcher's format). Every other key is kept.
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

## Marks over players

- Party members: one label each, the Atlas HUD's marker (`atlas/hud/WorldMarkers`: face, name, distance), far ones too.
  The game's own name tag is hidden for them and `network/ui/PlayerTags` draws none.
- Other Jello users: J badge, name, emote, and a card under the crosshair, only while the player could see them anyway
  (line of sight, not sneaking or invisible, within 32 blocks).

## The party on the Atlas and the HUD

`network/NetworkPartyFeed` is both the Atlas's `AtlasPartyFeed` (Party board, Home, map) and the HUD's `PartySource`
(MiniMap 2, compass strip, markers, pings). `-Djello.atlas.demo` and `SIGMA_ATLASHUD_DEMO` keep their demo parties.

- A member is where their entity is, else where they last said they were on this server. Unknown (not sharing, another
  server, maps banned here) is `Member.NOWHERE`: listed with the reason, on no map.
- Singleplayer and LAN worlds have no address, so a shared position, ping or waypoint from another game never matches
  one. LAN members still show while their entity is loaded.
- On a `ServerRules` server members are placed only while in plain sight, and no pings are sent or shown.
- Ping here: at most one per 2 s and 20 a minute, shown 10 s. Taking one back only removes it here (no such message).
- Shared pins are the waypoint folders linked to the party, filtered to this server. Sharing makes a "Party waypoints"
  folder when there is none. A pin shared from a world with no address is filed under `local`.

## Trying it

- Mock, no service: `-Djello.network.mock=true`. J opens the friends list.
- Shots: `tests/visual/new-client-run.sh tests/visual/scenarios/jello-network.txt 1920 1080 2 <out>` with
  `JAVA_TOOL_OPTIONS=-Djello.network.mock=true`. `jello-network-atlas.txt` shows the party on the Atlas and HUD.
- A real service in singleplayer: `-Djello.network.world=<address>` makes the world count as that server, and the capture
  commands `net share` (a pin for the party), `net puppets` (the other members stand beside you), `net wear` and
  `net emote` work against it.

## Drawing

The 1280x720 boards are drawn at UI 6 density 1.5 (`NetStyle.BOARD`), so board pixels are used as they are. A screen
that would not fit a small window draws smaller (`NetScreen.density`).

Controls are the kit's (`ui6.widgets`): buttons, switches, key caps, text fields, scroll areas, the block/report dialog,
and `Ui6Toasts` for every Network notification. Ours only where the kit has none: the boards' icons on round buttons,
quiet text links, status dots, the Jello badge, faces (fetched per uuid), name tags and the party panel.

Toast buttons work over chat and over screens; in the game each card says which key to press.

## Place on the HUD

The original 5.1 arrangement stays as it is. Toasts stack bottom right, above 5.1's notifications. The party panel is a `HudColumn.Member`: it takes the next free place under whatever the
left column holds. When it would run into the Info HUD player model or the music player there (a full party, or a busy
column), it sits at x 400 under the compass strip instead. It can be moved in the HUD editor. It and the name tags are drawn at the size of the old HUD around them (window pixels at any GUI scale,
`NetStyle.hudDensity`).
