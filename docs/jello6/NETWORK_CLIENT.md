# Jello Network in the game (Orbit)

Players see the Network as **Orbit** ("Jello Orbit" where a full product name is needed: the welcome tour). Code,
packages, the server, the protocol, logs and keybind ids keep the Network names.

## Orbit

- Main menu: the seventh round button after Jello Settings (`network/ui/OrbitMenuButton`), same 128 px texture box and
  122 px pitch; the row re-centres (`JelloMainMenu.method13447`). It marks the states of the design's "Button states"
  board: not joined (accent dot), signing in (turning ring), offline (grey dot), signed in (green dot), unread
  messages plus friend requests plus party invites (badge), a party invite (`OrbitInviteCard` under the row), no
  Microsoft account (faded). The hover label says which. Skins and Wardrobe moved from the top-left links into Orbit.
- Hub: `network/ui/OrbitHubScreen`, opened by the button, by the friends key (J) in the main menu and in a world, and by
  Spotlight's "Open Orbit". Side menu: Home, Friends, Messages, Party; You: Your profile, Skins, Wardrobe and emotes;
  Settings: Privacy and visibility, Account (sign out, download my data, delete my account: `/auth/logout`,
  `/me/export`, `DELETE /me`). Friends, Messages, the profile, Skins and the Wardrobe are their own screens and come
  back to the hub on Escape (Skins and the Wardrobe through `NetworkEntry.reopenHubAfter`).
- Before joining, Home is the Join step: the same four switches and `NetworkClient.join` as the welcome tour's page.
  Skins and the Wardrobe work without joining.
- Jello Legit has Orbit too, with party positions allowed per server (below).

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
- Position: only to a party of two or more, only with `sharePosition`, never while appearing offline, and only where
  `NetworkClient.positionAllowedHere()`: in Jello on every server except the large ones in `ServerRules` (unless
  turned on for that server); in Jello Legit only on servers the player allowed (below).
- Loadout and emotes: only with `showCosmetics`.
- Non-Jello modes: nothing. Both client styles have the Network; the style only changes its look.

## Jello Legit: party positions per server

One switch per server, "Party positions here", covers both ways: the player's position, shared pins and pings, and
seeing the party's (Atlas markers, compass, MiniMap 2, in-world tags, the list's distances). Off until allowed.
`network/LegitServers` keeps it in `sigma5/config.json` as `"legitPartyServers"` (host to `allowed`, `at`, `how`),
apart from Jello's `"networkPositionServers"`, plus `"legitPartyAsk"`.

- Servers in `ServerRules`' list stay off in Legit with no override, and say why.
- Where: the friends panel's gear (first row in Legit), the once-per-server ask ("Share party positions here?",
  `Toasts.askPositions`, from `NetworkEntry` while in a party on an undecided server; Not now is remembered), and
  Orbit > Privacy > Jello Legit (every server decided so far, and "Ask when I join a party on a new server").
- Before a server is allowed, the party list shows names and online or away only, over "Positions off on this server".
  Party members see "Position not shared", as for anyone who switched sharing off.
- Singleplayer and LAN worlds have no address and are always on.

## The party list

`hud/party/PartyHud` ("Party list", id `network.party`): Expanded (252 x 26 header + 44 a row, board units) or
Compact (190 wide, 28 a row, no header), and Compact by itself above five members. Rows: the leader's crown, a dot
(green online, amber away, hollow offline), and Online / In view / In the Nether or End / Away · n min / Position not
shared / Offline / On <server>, with the way and distance, an eye and the distance in view, or the dimension.

- Away: the shared position has not moved for 5 minutes (`NetworkClient.awayMinutes`, worked out in the game).
- In view: the Atlas markers report which party tags were on screen (`PartySource.onScreen`).
- While the list is shown the compass strip leaves party heads out (`PartySource.compassHeads`) unless "Party on the
  compass" is on; MiniMap 2 keeps them.
- Options (`PartyListOptions`, `"partyList"` in `config.json`): Size, Order (Nearest first or Party order), Direction
  arrows, Distances, Away and offline members, Party on the compass. The card (`PartyListOptionsScreen`) opens by
  right-click in the HUD editor (`SigmaHudElement.openOptions`; H still hides) and from Orbit > Party.
- A party of one shows "Just you so far"; no party hides it, and the HUD editor shows a dashed placeholder. In Jello
  Legit it starts hidden.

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
- Pings on the Atlas are Orbit pings (below): the Party board's kind chips pick the kind for Ping here and right-click.
- Shared pins are the waypoint folders linked to the party, filtered to this server. Sharing makes a "Party waypoints"
  folder when there is none. A pin shared from a world with no address is filed under `local`.

## Pings (look and ping, beta 5)

Look at something and press Z (`key.sigma.orbit_ping`, in Controls › Jello beside the friends key and the emote wheel).
Code in `network/ping/` (rules, key, aim, book, wire, options, sounds, text), the HUD in `atlas/hud/PingMarks`,
`PingStatus`, `CompassMarks`, `MiniMapView` and `hud/party/PingFeed`, the wheel in `network/ui/PingWheelScreen`, the Atlas
in `atlas/ui/AtlasPings`, the settings in `network/ui/PingsPage` (Orbit › Pings).

- The key (`PingKey`): a tap under 200 ms pings what you look at; holding opens the wheel (Go here, Danger, Loot, On my
  way, Help, Look; middle, Esc or right-click cancels); a second tap within 350 ms turns the ping just sent into Danger
  (the same id, so every marker changes). A tap aimed at a ping (24 px or 2.5 blocks): a member's toggles On my way,
  your own takes it back.
- Smart kind (`PingRules.smart`): hostile mob or non-party player Danger; item, chest, barrel, shulker, ore or spawner
  Loot; party member or passive mob Look; any other block Go here; nothing "Nothing to ping there".
- Aim (`PingAim`): the crosshair's target, an entity within 128 m in a small cone with line of sight, the blocks in loaded
  chunks, then in Jello (never Legit) the Atlas heights past the render distance (Overworld, reach 256/512/1024 m),
  marked "≈". Legit stops at the render distance and follows a mob only while it is in sight.
- Where it goes (`PingRules.route`): the party (2+ members, Orbit online, positions allowed here), or only you (no party,
  offline, appear offline, Legit server not allowed yet). Off: not Jello/Legit, Orbit off, Legit on a server whose rules
  ban waypoints (G3, module "Beacons"); a server whose rules ban positions keeps them local.
- Limits: 3 live per member (a 4th replaces the oldest), new pings 3 per 3 s and 20 a minute, On my way and changes 10
  per 10 s ("Slow down: a few pings at a time"). Kinds last 8 s (Danger) to 30 s (Loot, Help). Never saved.
- Seen: markers (near: ring, stem and label; far: badge and distance, shrinking to 60%; behind blocks dashed; badges
  within 28 px stack with a count and a list near the crosshair), edge arrows round the crosshair or at the screen edge,
  the compass row, MiniMap 2, the feed under the party list (last 4, 6 s, movable), the line under the crosshair, a
  toast for a ping in another dimension when the feed is off, and the Atlas (badges, a card with On my way and Copy
  coordinates, the live list with time left and who is on the way, Clear mine).
- Options (`orbitPings` in the Jello config): wheel, double tap, reach, party pings, arrows, sound and volume, colour-blind
  palette, size, Calm (no pulsing), feed. Colours follow party order (board 11).
- Contracts, additive only: `PartySource.marks()` and `Mark`; `AtlasPartyFeed.livePings()`, `ping(pos, dim, kind)`,
  `onMyWay`, `clearMine`, `pingColor`, `pingKey` (defaults keep a plain feed as it was).
- Shots: `tests/visual/scenarios/orbit-pings.txt`; `net pings demo|near|far|walls|stack|edge|feed|local|solo [keep]`,
  `net pings wheel|settings|key-wait|key-clash`, `net pings opts reset|calm|large|cb|edge|nofeed`.

## Trying it

- Mock, no service: `-Djello.network.mock=true`. J opens Orbit.
- Orbit's shots: `tests/visual/scenarios/orbit.txt` (every button state, hub pages, Join, Skins before joining, Legit):
  `net notjoined|signingin|offline|signedin|unread|invite|nomicrosoft|hub`, `net page <home|party|privacy|account|profile>`,
  `net skins`.
- The party list and Legit shots: `party-list.txt` and `party-list-legit.txt`: `net partylist|partyrows|partyrest|partyone`,
  `net partyopts compact|expanded|nearest|party|reset`, `net partyoptions`, `net gear`, `net hudshow`,
  `net server <host>|none`, `net legit reset|allow|sample`, `net page legit`.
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
