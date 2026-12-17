# Pending tasks

## Phase 0 (wave 1, running since 2026-12-11; F1/F2/F3/F4 first cuts merged)
- [ ] V Old-client reference capture

## Phase 1 (running since contracts-v1 @ b7abff9)
- [ ] Checkpoints 05:00 / 06:30 / 08:00 / 09:30 PST: each lane reports; integrator merges and checks build + runClient
- [ ] A, B, C1, C2, D, W1, W2, V, M1–M7 (see the plan §6 lane cards)
- [ ] Integrator adds Baritone API jar, MinecraftAuth, discord-ipc to build.gradle when lanes request them

## Phase 2
- [ ] Phase 2 freeze: remove dev-only harnesses (W2 `mixin/w2dev/**` and its fabric.mod.json line; F2 CompatTestScreen if not gated) — all marked TODO(release-remove)

- [ ] Merge freeze, compatibility matrix, visual report, config migration test, release jar

## Jello Legit follow-ups
- [ ] Decide whether to delete the unreachable Classic code

## Backlog (day 2+)
- [ ] P1 leftovers
- [ ] P2 modules
- [ ] Anti-aliasing LUT calibration
- [ ] RearView, music player, minigames
- [ ] Bump to 26.4 when official Baritone ships

## Background feature agents (Agent tool, worktree isolation)
Running since ~03:00: MU music (yt-dlp + JAAD m4a player), VIA (ViaFabricPlus reflective integration + Jello version selector), SCHEM (schematic parsers, Printer, Baritone builder, Schematics screen), HWY (HighwayBuilder, Tunneler), FARM (AutoFarm, AutoBreed, AutoShear), ESPE (ItemESP, Chams, SkeletonESP, EntityOwner), PREVIEW (InventoryPreview: shulker/echest/map/peek; plus `.peek` and ItemHighlight).
On each completion: merge the branch (ownership check plus build), apply its reported ModuleRegistry and fabric.mod.json lines, boot, then launch the next queued agent if free RAM is over about 6 GB.

### Queue (launch in this order; same brief template as the running agents: owned paths, frozen list, no downloads, env-gated harness, Jello only)
1. CMD: `.server`, `.spectate`, `.dismount`, `.inventory`, `.save-map`, plus macros (keybind → chat/command sequence with delays, Jello Macros screen). `.friend` is lane D's; `.peek` is PREVIEW's; `.locate` is SEED's.
2. PROTECT: AntiCrash/AntiLag (malicious packets: particles, explosions, huge NBT, books and signs, positions, long strings; lag books), PacketCanceller (C2S/S2C packet lists), SoundBlocker, IgnoreServerPacks (ignore forced resource packs).
3. POPS: totem-pop notifications (chat + Jello notification via M6's NotificationManager), visual-range notifications, totem-pop ghosts (fading player model).
4. PLAYERX: GhostHand, AntiHunger, AutoMend, NoInteract, FakePlayer.
5. VISX: boss-bar stacking, custom FOV, time changer. The weather changer is M5's Weather module (M5 told).
6. CRAFT: AutoCraft, AutoSmelt, AutoBrew.
7. BASEHUNT: TrailFinder, TunnelESP (render: needs lane B's world mode).
8. ESPB, relaunch (first try failed on a worktree race): HoleESP, VoidESP, BreakIndicators, BlockSelection in `module/impl/render/extra/**`.
9. SEED: OreSim, `.seed`, `.locate` (seed-based structures, /locate fallback), slime chunks.
- [ ] Clean up the orphan worktree `.claude/worktrees/agent-aafd09affa8852ec7` (failed ESPB launch; empty checkout, locked).
- [ ] Ask the user to approve the MinecraftAuth 5.0.2 dependency download (C2's alt manager) with file names, source and sizes, when C2 needs it.

## Agents/queue as of ~04:10
- Running agents: SCHEM, UX, CMD (commands+macros), VISX (pops, visual range, bossbar stack, custom FOV, time changer).
- Moved to lanes: PLAYERX -> M3 (GhostHand, AntiHunger, AutoMend, NoInteract, FakePlayer); PROTECT -> C2 (NoResourcePack, SoundBlocker, PacketCanceller, AntiCrash/AntiLag).
- CRAFT agent launched ~04:30. Queue emptied into lanes ~04:35: SEED (.seed, OreSim, SlimeChunks, .locate) -> M3; BASEHUNT (TrailFinder, TunnelESP) + ESPB (HoleESP, VoidESP, BreakIndicators, BlockSelection) -> M4 after XRay.
- Tell M5 to drop Weather's custom-time settings when VISX's TimeChanger lands.
- Route CMD's CommandManager lines to D (F3), UX patches to owners (W2 MapFrame, M6 HUD registry, A KeyManager).

## ~05:05 notes
- CMD agent's run was flagged by a safety check (no reason given): review its full diff (esp. .server/.spectate/macros running commands) before merging; don't merge blindly.
- .gitignore build-output rules anchored to root (a235b03) after `build/` silently dropped jello/schematic/build from SCHEM's commit. Check other agent branches for ignored src dirs before merging.
- SCHEM merged: route CR-SCHEM-1 (PathingService.buildSchematic/isBuilding/BuildSpec) to W1 after W1's commit; `.schematic` command spec in CONTRACT_CHANGES to D.
- HWY could switch to lane A's BreakHold (on main @9686c7d) instead of sequence-0 dig packets: P2 follow-up.
- VIA follow-ups (P2): ViaCompat.sendOpenInventory() for M2 FakeInv on <=1.11.1; with an old VFP target in singleplayer the first key change NPEs in VFP's sendInputPacket (no Via connection) - harmless in real use, note for testers. M2: omni-sprint bypassed by VFP easierUnderwaterSprinting on <=1.21.4 (needs M2's own wrap).
- 05:15 merged: CMD, D .schematic, B (lastBind/AA/stencil/cull/rounded, then SDF fonts+tabular()), C1 motion + hi-DPI, C2 protect, M5 weather, M2 VIA + omni, A VIA gates, M6 ActiveMods + HUD Esc, CRAFT (registered), UX (patches 01/02/04 applied; test bumped to 6 binds), MU instant play. Main boots clean @cd7ee29.
- Open: UX patch 03 -> W2 (sent). W1 asks from UX: PathingService.currentPath(), ARRIVED event, map tiles (after W1 commit). UX in-world route not visible (W2 checking). Overlaps to decide in Phase 2: old Spotlight vs palette, PathingNotifier Arrived/POPS vs pill. F4 porting Snake/Bird games. Awaiting M3 seed, M4 XRay+ESPs.
- 05:25 W1 has all 4 queued items done (processLabel grace, Baritone pool shutdown, currentPath/ARRIVED/map tiles, CR-SCHEM-1 buildSchematic) but UNCOMMITTED until user types "commit" in W1's session. DONE 14:10: W1 merged, SCHEM on buildSchematic (F3), RouteOverlay.install (W1), mapTile forwarders (W2). OPEN: W1 pill/card overlap + renderOverride + stale card; W2 build-job pill text + full-frame blur during builds; M6 MiniMap. DiscordPresence live test SKIPPED by user choice (2026-12-11); offline checks only.

- Remove the 6 app-locked PvP agent worktrees + branches once the app unlocks them (content already in 313040d).
- In-game check of the PvP mods on a real server (combat visuals, shaders, chat hooks, Hypixel patterns, Replay record/playback).

## Chain triggers (W2, dispatched 2026-12-13)
- [x] W2 chain triggers merged 94e44b0 (only Inventory full tested in game)

## After the 2026-12-13 night merges (main @993b478)
- [ ] F2 Jello UI scale @c66894b on claude/lane-f2-4c7ef9: handed in, not reviewed or merged (shots in f2/0455-jello-ui-scale/).
- [ ] Fix small-window (854x480) layout issues found in the 47e8f72 capture sweep (C2 Settings/Multiplayer, M6 Stats, M4 halo, M1 Mini Inventory, M1/M5 card overlap, W1 pill) — dispatched 2026-12-13 night to C2, M6, M4, M1, W1; review hand-ins (854x480 + 1080p shots) and merge on user OK.
- [ ] Release cleanup: W2 perf/w2dev, SpotlightScreen.devTimeScale, ProfileDevHarness, DevShot helpers, F2 CompatTestScreen.

## Jello UI 6 (branch claude/jello6-ui-engine-2bbef5, 2026-12-15)
- [ ] First in-game run of the UI 6 proof (F9 HUD, F10 sample screen) at 1080p GUI scale 2 and 4K GUI scale 4; fix any visual faults (nothing was run in game by the lane).
- [ ] Decide the UI scale default (GUI scale following gives 2x on Auto at 1080p) and wire a Jello UI scale setting plus Glass Tinted to Ui6Scale / Ui6Theme.glassTinted().
- [ ] M2 engine items listed in docs/jello6/UI_ENGINE.md section 14 (MSDF text, scroll/drag, gradients, arcs, glass over UI).

## Jello Studio (branch claude/j6-studio-cdb5a8, 2026-12-15)
- [ ] Integrator: delete the unused screens in gui/impl/jello/replay (keep ReplaysHolder).
- [ ] Release: decide how players get ffmpeg (see docs/jello6/STUDIO.md).
- [ ] Not checked in game by hand: F8 and pause-menu entry, mouse editing on the timeline and path, the launcher's open.json, instant replay on a real server.
## Jello Network in the game (branch claude/j6-network-client-8436d9)
- [ ] Still not run for real: Mojang sign-in, two game clients, a real Minecraft server (cosmetics and emotes were drawn on client-made stand-ins).
- [ ] LAN worlds: positions carry no server address, so members show only while their entity is loaded.
- [ ] Atlas party map: the "pinged here" label can sit over the pinger's own head label.
- [ ] Orbit: Join again after Sign out needs a Mojang session join; only run where Mojang is reachable (the test harness is offline).
- [ ] Orbit hub: the Skins tile says "Your skin library" (the board shows the worn skin and library count); the Friends page is still the old friends screen, not a hub page.
## Jello Atlas HUD (after merging claude/j6-atlas-hud-091f41)
- [ ] Remove the unsubscribed old drawing in MiniMap, Compass, Waypoints and Beacons (BeaconWorld/BeaconHud); M3BeaconsCheck still expects the old Beacons tags and card.

## Jello 6 welcome tour (branch claude/j6-welcome-a1ac63)
- [ ] Not checked by hand: a real fresh install through the launcher, Join with a real Microsoft sign-in, the import from a real 5.1 folder.
- [ ] Jello settings has no Look, Network or Replay pages; the tour points to Jello Options, the launcher and Studio instead. Change the copy if those pages are added.
## Jello 6 Spotlight (branch claude/j6-spotlight-1c9739)
- [ ] Footer line of the mockups (what Return/Tab/Alt+Return do) not built: the look stays as before.
- [ ] Server ping is only what the Multiplayer screen last read; the Spotlight never pings.
- [ ] Join, message, invite and share have only run against the network mock.
- [ ] Release cleanup: `ux/dev/SpotlightCapture` and `Ui6SpotlightScreen.devTimeScale`.

## Jello UI 6 port follow-ups (branch claude/j6-ui6-port-8dbdb6, 2026-12-16)
- [ ] The Credits text (Base64 in `CreditsScreen`) still names Sigma; the player-facing brand is Jello. The user's call, it is attribution.

## Jello 6 plugins (branch claude/j6-plugins-dfc5e9, 2026-12-16)
- [ ] A plugin that failed while loading can only retry at the next start ("Try again" asks to close the game); retrying in-session would need undoing its half-done registrations.
- [ ] Plugin settings on the plugin's page: Boolean, Number (click to set, no drag), Mode (click cycles), Color (shown only); other setting types show their value only.
- [ ] Plugin off/safe mode stops only Jello-side features; a plugin's mixins still load (Fabric). Documented.
- [ ] Party list / Legit switch: not yet run against the real Orbit server (mock only); Away needs a real party.pos stream to check.

## Add-on jars out of the repository (CR-LIBS-1, branch claude/loving-curie-745e76, 2026-12-17)
- [ ] Integrator: review and merge CR-LIBS-1 (`build.gradle` is frozen). Other sessions' first build after the merge downloads about 11 MB once.
- [ ] User decision: the jars stay in git history and in the four public release tags' source archives. Options in docs/CONTRACT_CHANGES.md (keep, filter-repo, one fresh commit, re-create the repo).
- [ ] Still other authors' files in the release jar: MinecraftAuth 5.0.2 and lenni0451 httpclient/gson 1.9.2 are nested (`include`).

## ViaFabricPlus add-on (CR-VIA-1, branch claude/via-addon, 2026-12-17)
- [ ] Integrator: merge CR-VIA-1; rename launcher/release/notes/client-next.md to the next client version's notes.
- [ ] Integrator: merge the CR-VIA-1 client gaps (branch claude/strange-lichterman-2f63db): Jello Multiplayer's Jello Portal, Legit warning for servers that ban ViaFabricPlus (server-rules.json revision 3, `versionMods`), Legit gates in ViaGates.
- [ ] Still open from CR-VIA-1: no "Needs ViaFabricPlus" hint when it is off.
- [ ] `SpotlightSearchTest` fails on main 0adf06aa (2 of 8): a blank query now adds a SUGGESTED "quick:try" row, and `settingsMatchByNameAndDescriptionsRankLast` hits a null `W2Services.mc`. Found 2026-12-17 while checking the VIA gaps branch; not caused by it.
- [ ] Capture runs are not offline for server pings: `-PcaptureOffline`'s dead SOCKS proxy stops authlib, but the server list pinged pvplegacy.net and mc.hypixel.net for real (netty ignores the JVM proxy). A scenario that joins a real address would really connect.
- [ ] Client gaps found, not built: Jello Multiplayer has no version slider (only vanilla's screen gets the Jello Portal); no "Needs ViaFabricPlus" hint when it is off; Legit mode ignores the protocol version and the "ViaFabric banned" server note in server-rules.json; ViaGates/MovementVersions adaptations don't look at Legit mode.

## MinecraftAuth on the launcher's classpath (CR-LIBS-2 launcher half, branch claude/wonderful-hermann-0a5e11, 2026-12-17)
- [ ] Integrator: merge this before or with CR-LIBS-2's client branch (claude/dreamy-grothendieck-02c235); the first client release without nested jars sets `launcher_min` to the launcher release that has this.
- [ ] `JELLO_DEV_JAR` runs skip Play's client update, so they get no libraries unless a release Play already recorded them in that mods folder.
- [ ] Still other authors' files in the release jar: MinecraftAuth 5.0.2 and lenni0451 httpclient/gson 1.9.2 are nested (`include`). Prototype: CR-LIBS-2 below.

## MinecraftAuth out of the Jello jar (CR-LIBS-2, branch claude/dreamy-grothendieck-02c235, 2026-12-17)
- [ ] Launcher lane: `libraries` in compatible-mods.json (Maven Central, SHA-256 pins), download to game/libraries, add to the classpath (`jello-game` `assemble`/`Prepared::load`), and a make-release.ps1 check. Test Microsoft login in a launcher-started game.
- [ ] Integrator: merge CR-LIBS-2 only together with or after that launcher change, with `launcher_min` raised; merged alone, Microsoft login says "not installed" for every player.
- [ ] User decision: Microsoft login outside the Jello launcher (other launchers): leave off, Jello downloads the jars on first use, or Jello's own device-code flow instead of MinecraftAuth (options in docs/CONTRACT_CHANGES.md).
