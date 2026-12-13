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
- [ ] Commit Jello Legit + ItemPhysicsState fix (waiting on the user's OK)
- [ ] Build the PvP-client mods the user picks from the researched list (FPS, Ping, ArmorStatus, PotionStatus, ReachDisplay, ComboCounter, Crosshair, HitColor, ...)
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

- Commit Legit + ItemPhysicsState fix + PvP mod set (all uncommitted in main working tree; waiting on the user's OK). Then remove the 7 agent worktrees/branches.
- In-game check of the PvP mods on a real server (combat visuals, shaders, chat hooks, Hypixel patterns, Replay record/playback).
- Mask InputSetting for secrets (LevelHead API key).
