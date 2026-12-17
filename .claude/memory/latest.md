# Latest state (2026-12-11 ~02:40 PST): PHASE 1 RUNNING

## Project
Port the Sigma Jello 5.1 hacked client (SigmaRebase, a full-source MCP 1.16.4 fork) to a client-only **Fabric mod on Minecraft 26.3**.
- Product goal: a utility client with Meteor Client's feature set in Sigma's UI, which must look **exactly** like the old client.
- Baritone and waypoints with one-click Goto.

## Decisions made with the user
- **Utility client.** Harmful or abusive modules are excluded.
- **Feature goal = Meteor Client parity** (169 modules), built in Sigma's style. No Meteor (GPL) code is copied.
- **Baritone** with polished screens and one-click waypoint Goto. Baritone is bundled.
- **Pixel-faithful visuals.** The old GUI is ported verbatim on a GL-compat layer and gated by screenshot diffs.
- **Maximize parallelism.** 15 lanes. The user approved launching wave 2 early.
- **Progress screenshots:** the user wants visual updates.
  - Lanes save PNGs to `D:\Projects\SigmaRemade-progress\<lane>\`.
  - The integrator renders a status board with `D:\Projects\SigmaRemade-progress\board.py` and sends it with SendUserFile.

## Toolchain (verified)
- Temurin 25.0.5.1+2 at `%USERPROFILE%\.jdks\jdk-25.0.5.1+2`
- Gradle 9.8.2
- Loom 1.19.7, Loader 0.20.1
- Fabric API 0.169.0+26.3
- MC 26.3

## State of `main`
- **Tip:** `2a446d8`+ (~04:10). Since b53d8e4: deps (Sodium compileOnly, ViaFabricPlus dev `-PwithVia`, MinecraftAuth nested) d86b713; A batches 4-5 + screen-bind fix; M1/M2(x2)/M3/M5(x2)/M6/M7/C1/C2(x3)/D/B(drawItem, blur, R5, AA, PiP crash fix e1f6c7c)/W2(x2); agents FARM, HWY, PREVIEW, VIA, MU, ESPE merged + registered. Build green, boot clean @9c5f5ba.
- **Screens:** new-client SwitchScreen and LoadingScreen verified (`SigmaRemade-progress/f4/`); old-client targets in `SigmaRemade-progress/v/`.
- **Verified:** build green, 22/22 tests pass, and `runClient` boots ("Sigma 5.1.0b16 loaded", no mixin errors).
- **Merged:**
  - F1 core-api (`c4f908e`) and Client.addTexture/notificationManager (`ba23eca`)
  - F2 compat-signatures (`7131de3`)
  - F3 facades (`0dd6a32`)
  - F4 GUI framework/host (`e144912`)
- **Corrections and ownership changes:** recorded in `docs/CONTRACT_CHANGES.md`. Waypoints path, ContainerInput clicks, the C5/C6 changes, ChatUtil → F4, NotificationManager is F3's.

## Lanes (all sessions in own worktrees under `.claude/worktrees/`, branches `claude/lane-*`)

**Wave 1**

| Lane | Session | Status / next |
|---|---|---|
| F1 | `local_391b904b…` | Next: Client bootstrap (b), then the mixin.core hooks |
| F2 | `local_c9f94200…` | Next: minimal backend and first pixels; preload pipelines in `preloadUiShader`; re-add `RenderUtil.method11415/11414` |
| F3 | `local_a49c7146…` | Next: module stubs, ModuleRegistry, `docs/MODULE_OWNERSHIP.md` |
| F4 | `local_3bb82ee3…` | runClient check and screenshots, then "F4 done" |
| V | `local_362a41b2…` | Old client builds and runs in capture mode (`D:\Projects\SigmaRebase-capture`). 135 JDK17 textures/atlases dumped to `out/atlas-jdk17`. Gallery and references pending. |

**Wave 2** (prep mode, launched about 01:55)

| Lane | Session |
|---|---|
| C2 | `local_222719e2…` |
| W1 | `local_c568c659…` (may need the user to approve the Baritone jar download) |
| W2 | `local_28aa84ce…` |
| M1 | `local_00602693…` |
| M2 | `local_b13781fe…` |
| M3 | `local_48f83245…` |
| M4 | `local_522679f8…` |
| M5 | `local_1ddeff43…` |
| M6 | `local_3edaebd6…` |
| M7 | `local_0b5b1e59…` |

## Open cross-lane items (02:25)
- **F1:** CR-1 legacy names merged (`a4d2ab1`); now on lane-A mixin.core hooks.
- **F3:** stubs, ModuleRegistry, MODULE_OWNERSHIP fixes (AntiCactus/DebugSpeed/Unstuck→M2, Weather→M5, AntiLevitation/PortalGui/FastPlace→M3, NewChunks→M4), BoundingBox facade, `clearArea` in C5 (from W1).
- **F2:** done (`a870e0c`); now lane B. Priorities: M4 R1–R3 (world mode, boxes, stencil), V's blend/lastBind behaviours, `GalleryGL.textState` hook.
- **Ownership:** Maps-only helpers → W2. C1 switches to `KeyManager.Bound/BindType` and deletes KeybindTypes/KeybindTypesWrapper.

## Phase 1 (started at contracts-v1)
- **Lane mapping:** F1→A, F2→B, F3→D, F4→C1. Wave 2 left prep mode: drafts move from `prep/<lane>/` into `src/` over the stubs in `docs/MODULE_OWNERSHIP.md`.
- **Ownership transferred:** module stubs → module lanes; pathing, waypoint and WaypointsManager → W1; hud and NotificationManager → M6; AccountManager and MusicManager → C2. Textbox (classic clickgui) → C1.
- **Frozen** (changes only via `docs/CONTRACT_CHANGES.md`): build files, fabric.mod.json, Client, ModuleManager, ModuleRegistry (D applies additions), events, the Module/settings API, and the pathing/waypoint/hud/notification/command interfaces.
- **Lanes report** `hand-in @sha: <what>`; the integrator merges continuously.
- **Checkpoint reports:** 05:00, 06:30, 08:00, 09:30 PST.

## User decisions (2026-12-11 ~03:05)
- **Jello client only.** Classic/Sigma mode is not a priority; it only needs to not crash. All lanes and agents are told.
- The user asked for many new features and for agents to build them. Over Remote Control, sessions can't be started mid-turn, so they run as background Agent-tool agents in worktrees (`.claude/worktrees/agent-*`, branches `worktree-agent-*`). Each final report gives the branch, sha, and the ModuleRegistry / `fabric.mod.json` lines the integrator applies at merge.
- **RAM limit:** 31 GB total, about 5 GB free with 16 sessions and 7 agents running. Launch queued agents one at a time as running ones finish; see the queue in pending_tasks.md.
- **Goto works end to end:** W1's 2000-block run in a fresh instance ARRIVED. W1's follow-up fixes are uncommitted, waiting for the user's approval in W1's session.

## User decisions ~03:35-04:00
- Approved all 3 downloads (done, in build). W1 commit still needs the user's OK in W1's session.
- Polish list routed: B = alert frosted glass (readback), AA (done), native-res rounded shader, sounds.json, SDF Unicode font + tabular digits, drawEntityState for C2; C1 = springs, momentum scroll, shared-element transitions, GUI-scale-4/720p captures.
- Lane UX background agent (Spotlight Ctrl+Space, status pill, Maps upgrades via W2 patch, Now Playing, first-run tour); patches in docs/ux-patches go via integrator; send user screenshots per feature.

## Phase 1 blockers (as of ~03:00)
- W1 pathing merged (`b0f3a03`). W2 is verifying Goto end to end with a dev harness (`mixin/w2dev`, env `SIGMA_W2_TEST`; remove in Phase 2). Map tiles are still pending from W1.
- The 12 M4 modules are blocked on A's EventRender3D plus B's world mode (R1/R2).
- M1 is blocked on D's RotationService, CombatUtil and EntityUtil bodies.
- SCREEN-bind dispatch is with A. Profile restores are with D.

## Integrator procedure
- **Merging:** merge on hand-in with `--no-ff`, check paths against ownership, run `gradlew build`, and message the dependent lanes.
- **Messages:** SendMessage needs the full listed name plus the `[ref]` from ListAgents. The short names (lane-f1) don't resolve.

## ETA (as of 02:15 PST, T0 ≈ 00:55)
| Milestone | Expected |
|---|---|
| First Sigma pixels | done 02:06 (F2 compat test screen) |
| contracts-v1 | done ~02:40 (b7abff9) |
| Checkpoints | 05:00 / 06:30 / 08:00 |
| Phase 2 | from 09:30 |
| Day-one release jar | about 11:30 PST |
| P1 leftovers, P2, anti-aliasing calibration | day 2+ |
- 2026-12-11 06:30 parity decision (integrator, from user's "look exactly like the older client"): modules that existed in 1.16 keep their 1.16 display name, own row and default state; renames keep a config alias. Sent: M7 ChatCleaner (was "BetterChat"), M5 NoHurtCam (+CameraNoClip/"CameraTweaks"). Animation frames report-only, except the switch-screen fade-in (C2).
- 08:00 V parity (main e7b62f5): menus 20/31 all configs, music 12/12 @1080p, clickgui shared rows 5/33, world 0/50 (MiniMap blocked on W1 commit). Routed: B minified text -> 1.16 LINEAR bitmap (decision), C2 alt manager skin/avatars, M6 toast x @720p, F4 music 1px @720p, M4 ESP on-off (search/tracers/xray). screens/maps excluded (intentional UX). All 17 1.16 renames landed (docs by F3). Main tip c88f1d1 + V merge 1340f4e. Still waiting: user "commit" in W1; user OK for DiscordPresence test.

## 2026-12-11 ~14:00 checkpoint
- W1 merged (73f3f0c) after user approved W1's commit in its session. Build green; boot check clean (Sigma loaded, sound engine started; only vanilla OSHI perf-counter + dev Realms noise).
- Merged since 08:00: M4 ESP parity complete, C2 alt preview (mipmap + 26.3 skin kept, report-only), V fixtures/pinned skin/offline capture (-PcaptureOffline in build.gradle), B smooth-point tessellation (all settled ClickGUI shots pass at s2).
- Routed: M6 enable MiniMap on W1 tiles; W2 mapTile forwarders + route registration; F3 SCHEM -> PathingService.buildSchematic, delete schematic/baritone; W1 RouteOverlay.install (needs user OK in W1 session to commit).
- Then: V final full run (all scenarios, 4 configs, offline) -> Phase 2 harness removal + release jar.
- DiscordPresence live test: user said skip.

## 2026-12-11 ~14:50 PAUSED (user out of usage)
- Main @fe287aa, build green. All lanes stopped/idle.
- Resume list: F2 blur116 HUD-column fix (720p TabGUI/KeyStrokes, 17 world fails; see V-final-1445.md); V: unbound Hub key in keyboard fixture + recapture hud_after_screens with Escape, then re-run world ×4 configs; W1 batch UNCOMMITTED (card overlap in Jello, setRenderOverride, stale card after build, paused build -> IDLE) needs user OK in W1 session; then Phase 2 (remove harnesses, release jar, boot check).

## 26.4 port checkpoint (2026-12-11, ~17:45)
- Worktree `.claude/worktrees/port-264`, branch `port/26.4` (from 02c5202). Main stays 26.3; `release/26.3` branch kept.
- Versions bumped (MC 26.4, fabric-api 0.169.3+26.4); fabric.mod.json `~26.4`. Uncommitted (classifier blocked the WIP commit; needs the user's OK).
- Integrator fixed all non-render errors: moved RenderPipeline/ShaderSource/VertexFormat/RenderPipelines imports, MouseHandler xpos/ypos (classtweaker), MthCompat.clamp, SoundCompat.ui (forUI takes Holder), DyeCompat, KeyEvent repeat flag, extract*(graphics) signatures (mouse via graphics.mouseX()), HUD callbacks take only graphics, explosion packet lost knockback, SessionAccess discovery version id, ClientSuggestionContext, SeedWorld createForGenerator, StructureTemplate.createFromWorld.
- F2 is porting the render layer in the same worktree: SigmaPipelines, Blur116, GlWorld, GuiMasks, WorldItems, FramebufferReadback, SigmaGuiElement, ChamsRenderTypes, TooltipPreviews (GUI_TEXTURED), RearViewRenderer.
- Baritone: dev localRuntime now behind `-PwithBaritone` (jar pins ~26.3); nested copy expected to be skipped → FallbackPathing.
- Temporary `-Xmaxerrs 5000` block at end of build.gradle (PORT-26.4 TEMP) — remove before merge.
- Next: compile clean → boot on Vulkan → fix mixin apply failures → check Jello screens/world/HUD/ESP → ask user to commit + merge.

## 2026-12-13: 26.4 port paused; stub modules dispatched
- User: "i got it to work, no need to finish porting to 26.4." The port-264 worktree (branch port/26.4) is left uncommitted as-is. It compiles; boot failed on 6 mixin targets (checker at scratchpad mixcheck.py).
- User asks: finish RearView camera settings, fix Waypoints, fix modules that can't be toggled. Cause: 20 registered modules are still @InDevelopment stubs.
- Dispatched to owners (merge main @02c5202, build -x test only):
  - W1: Waypoints
  - M5: RearView FOV/Mirror/Position, plus BetterTab, Blur, ItemPhysics, NameProtect, Streaming
  - M2: DebugSpeed, Unstuck, InvMove, Phase + modes
  - M1: AutoLog
  - M4: NewChunks
  - M7: DiscordPresence, Murderer, NoteblockPlayer, PacketEssentials, CakeEater, GamePlay + modes, Disabler + modes
  - M3: FastPlace
- ~100 server-specific mode stubs (Fly/Speed/NoFall etc.) remain; not dispatched.

## 2026-12-13: Jello Legit replaces Classic on the switch screen (uncommitted on main)
- User: replace the Classic (Sigma) choice with a Jello flavour that has only PvP + utility/GUI modules a server like Hypixel allows (nothing for anarchy servers).
- `ClientMode.LEGIT` + `ClientMode.isJello()` (true for JELLO and LEGIT); every Jello UI check now uses `isJello()`. CLASSIC code stays but is not offered on the switch screen.
- Modules: `ModuleRegistry.createLegit()` (41: HUD/GUI, HitSounds, OldHitting, NoHurtCam, LowFire, Zoom, CustomFOV, Fullbright, cosmetics, AutoReconnect, DiscordPresence). New: `CPSCounter` ("CPS", GUI) and `ToggleSprint` (AutoSprint without Omni/KeepSprint/NoJumpDelay). Left out on purpose: AutoSprint, NoRender (blindness), FreeLook, RearView, NameTags, ESP, GamePlay (AutoL), Waypoints stub (Unspawn Positions), protect/anarchy modules, ChatCleaner.
- Shared config/profiles: `ModuleManager.writeModules` keeps "mods" entries of modules the mode lacks (`writeModulesOver`), and `saveAll` keeps foreign module keybinds unless the key is reused, so Legit never wipes the full Jello setup.
- Commands: `CommandManager.LEGIT_COMMANDS` whitelist (Brigadier `requires` + filtered getCommands).
- Pathing: `SigmaPathingService.syncFlavour()`: Legit gets guide mode (arrow, no auto-walk) even with Baritone; Baritone `prefixControl`/`chatControl` locked off in memory via `BaritoneFactory.lockChatCommands`.
- Switch-screen art: `assets/sigma/gui/loading/legit.png` ("Hypixel safe  Legit"), generated from jello.png.
- Build green, 203/203 tests. Switch screen verified in a DevShot (`SigmaRemade-progress/legit/switch.png`). DevShot/capture frames after that came out all black, in Jello too; each black run logged M5's `mixin.visuals.ItemPhysicsState` IllegalClassLoadError (an interface inside the mixin package) during resource reload, which drops the user's resource packs. Confirmed pre-existing: untouched HEAD 02c5202 gives the same black frames + error.
- Fixed (uncommitted): moved `ItemPhysicsState` to `jello/visuals/` (was in mixin package `mixin.visuals`). No more resource-reload error; captures render again. Scanned all mixin packages: no other non-mixin classes. Legit in-world capture checked: TabGUI shows only Player/Combat/Render/World/Misc, CPS box under KeyStrokes, ClickGUI has Gui/Combat/Render/World/Misc/Player panels (`SigmaRemade-progress/legit/world/`). Main moved to 2c13d4d meanwhile (M5/M7 merges by other sessions).
- 2026-12-13 later: user asked to add FreeLook to Legit (done, `createLegit`, 42 modules) and for a researched list of PvP-client mods (Lunar, Badlion, Feather/Dawn, Laby) that could be added. List given in chat; waiting on which to build. Research notes: Lunar ~70 mods, Badlion ~100, Dawn (took over Feather May 2026) 100+, Laby Client (LabyMod renamed Oct 2026) 190+. Third-party lists tag Freelook/Perspective, Auto Text hotkeys and Badlion MiniMap as bannable on Hypixel. Hypixel's Allowed Modifications page returned 403 to the fetcher.
- 2026-12-13: RearView added to Legit (user: keep RearView instead of building BehindYou). User asked to build EVERY other listed feature with parallel agents. 7 Sonnet Agent-tool agents in worktrees (branches `worktree-agent-*`, based on main 2c13d4d without the uncommitted Legit work), each commits to its branch and reports module FQNs for `createLegit()` + its fabric.mod.json mixin line:
  - PVP-HUD `gui/pvp`: FPS, Ping, Memory, Clock, ServerAddress, Playtime, Stopwatch, PackDisplay, Saturation, ArmorStatus, PotionStatus, ItemCounter, Cooldowns
  - PVP-COMBAT `combat/pvp`: ReachDisplay, ComboCounter, PvPInfo, MouseStrokes, TNTCountdown, HitColor, Hitbox; Kill Sounds option in HitSounds
  - PVP-VISUALS `render/pvp`: Crosshair, ParticleChanger, GlintColorizer, ShinyPots, 2DItems, ClearGlass, MotionBlur, FogCustomizer, ColorSaturation, ChunkBorders
  - PVP-TWEAKS `render/tweaks`: Scoreboard, BossBar, Titles, Overlays (legit NoRender), NameTag Tweaks, ItemCustomizer, BetterSounds; Tab Editor in BetterTab, Menu Blur in Blur
  - PVP-CHAT `misc/hypixel`: Chat, AutoGG, AutoFriend, Quickplay, AutoTip, LevelHead (user's Hypixel API key), ToggleChat, BedwarsHUD, TeamView (visible teammates only)
  - PVP-QOL `player/qol`: BlockInfo, Snaplook, SmartDisconnect, ScrollableTooltips, InventorySearch, LockSlots, AntiBreakingTools, UnfocusedFPS, MinimalBobbing, BorderlessFullscreen
  - PVP-REPLAY `misc/replay` + `gui/impl/jello/replay`: recorder + viewer MVP
  On completion: merge each branch (main has uncommitted Legit work; agents must not touch ModuleRegistry), register modules in createLegit, build, boot, capture. Merging/committing still needs the user's OK per global CLAUDE.md.
- 2026-12-13 (later): all 7 PvP lanes merged into the WORKING TREE of main (uncommitted, on top of the Legit work; integrated and tested in scratch worktree first, then copied; src identical). 57 new modules registered in `ModuleRegistry.createLegit()` (Legit only, full Jello unchanged). Agent branches `worktree-agent-{a062918b,a056f244,ad53bb4a,a516020a,a95e22ed,a1fb8924,adcbbef6}...` still exist (not merged by git). Integrator fixes: Replay `LocalPlayerReplayMixin` crashed boot (isSpectator is declared on Player in 26.3) -> `PlayerReplayMixin` on Player; new `jello/hud/HudColumn` (registry-drawn boxes that are `HudColumn.Member` stack in the left module column after EventRender2DOffset via SigmaHudPass, wrap to new columns at window bottom; leave the column once moved in the editor). Build green 209 tests; boot with -Dsigma.mixin.audit=true clean; capture `D:\Projects\SigmaRemade-progress\legit\pvp\{hud,clickgui}.png` with 49+Replay enabled.
  Not verified in-game: hit/combat visuals (Hit Color, TNT label, particles, Reach/Combo values), shaders (Motion Blur, Color Saturation), Glint/Clear Glass texture edits, chat hooks on a real server, Hypixel patterns, Replay recording/playback, Quickplay screen, LockSlots/InventorySearch UI. LevelHead API key stored unmasked (InputSetting has no masking).
- 2026-12-13: COMMITTED on main as 313040d (Legit + ItemPhysicsState fix + 57 PvP modules + HudColumn + memory), with the user's OK. Not pushed. Scratch integ worktree removed; agent worktree/branch a516020a removed. Six agent worktrees (`.claude/worktrees/agent-{a062918b,a056f244,ad53bb4a,a95e22ed,a1fb8924,adcbbef6}*`) are app-locked (agents had background work); all clean, content is in 313040d; remove with `git worktree remove` + `git branch -D worktree-agent-*` once unlocked.
- 2026-12-13 later: merged M1 AutoLog, M4 NewChunks, M3 FastPlace, M2 movement, W1 Waypoints, M5 RearView settings + 5 render modules, M7 misc (6 of 7). Disabler hidden (2c13d4d, user). User's own session committed Jello Legit (313040d, incl. the ItemPhysicsState move out of mixin.visuals). W2 Baritone chains/routines/countdown merged 62653d0. Clean build green, mixcheck 0, mixin-package stray check clean. Nothing run in game since.
- Lesson: also check for non-mixin classes inside mixin packages (crashes at runtime; mixcheck.py doesn't cover it).
- 2026-12-13: LevelHead key masked (6dab32f). W2 chain triggers merged 94e44b0; also gates chain UI to ClientMode.JELLO (was leaking into Legit). Clean build + mixcheck 0.
- 2026-12-13: merged M6 notifications (aaa3586), W2 map polish (dd7f02e), F3 presets (185f951). Clean build + mixcheck 0. F3 now on unified Spotlight search (on top of 6bd648d). Release-remove list grows: ProfileDevHarness, maps harness mode.
- 2026-12-13 (night): merged F3 one Spotlight search (4527572). Then, with the user's "Yes" to merge all ten ready hand-ins: F3 rounder Spotlight 33241c1, M3 Beacons c41310d, W2 frame times b26e646, M7 player model f95c2c6, C2 Jello Multiplayer + main-menu sliders button + Jello Settings 3542eb3, M5 container search + ChestContents f2abc88, M6 StatsTracker + Stats dashboard 2722ba4 (conflicts in CommandManager/GuiManager: kept both), M4 Danger Radar/Target card/Durability halo/spawn-proofing 1643de6, M1 Look Info/Mini Inventory/Scoreboard + Titles restyle 4374207 (ModuleRegistry conflict: kept both). ModuleRegistryTest Jello count shared+29 (80ccfbe). Main @80ccfbe: clean build after each merge, mixcheck 0, stray scan clean, compileTestJava ok. Tests not run (user: build only). Nothing run in game on the merged main.
- Same time: user approved W1 committing the timeline scrubber on claude/lane-w1-e9c23d and F2 committing the compat perf change on claude/lane-f2-perf (branch commits only; not merged). Waiting on their shas.
- Per-merge check script: scratchpad verify.sh <sha> (checkout in verify-main, clean build, mixcheck, stray scan). Pass a sha, not HEAD.
- 2026-12-13 (night, later): user "Both and Yes to all": merged W1 timeline scrubber 8c5d427 and F2 compat speed-ups 47e8f72. Clean build + mixcheck 0 + stray scan clean after each. Main @47e8f72. F3 asked to hide the crosshair while Spotlight is open (branch commit, hand-in pending). Capture sweep of the merged features on 47e8f72 running (Sonnet helper, verify-main worktree, output D:\Projects\SigmaRemade-progress\integrator\merged-47e8f72\).
- 2026-12-13 night: capture sweep of merged main 47e8f72 done (all 9 harnesses PASS; shots + contact sheets in D:\Projects\SigmaRemade-progress\integrator\merged-47e8f72\, sheets\). Runs shared verify-main/run, so modules enabled by one harness leaked into later shots, and the fresh ux.json showed the Welcome tour over M4's shots; re-ran M4 clean (m4-hud-clean) after resetting run/sigma5 (backup run/sigma5.bak). Lesson: reset run/sigma5 between harness runs, set tourSeen true.
- Issues found (window was Minecraft's default 854x480): C2 Jello Settings overflows its card; C2 Multiplayer title overlaps "Last Played"; M6 Stats doesn't fit (title cut, numbers collide); M4 Durability halo leftmost ring clipped; M1 Look Info + M5 Chest Contents cards both top-centre and overlap; M1 Mini Inventory mid-screen covers break-ring %/item name; W1 "You at" pill collides with label under death card; M4 dark square particles in target-card shot (maybe vanilla smoke). Not routed yet (awaiting user).
- 2026-12-13 night: user "Yes, commit": merged F3 crosshair-under-Spotlight d531892 + integrator doc-comment tidy 993b478 (clean build, mixcheck 0, stray scan clean). Small-window fixes dispatched (branch commits, hand-ins pending): C2 Jello Settings + Multiplayer; M6 Stats; M4 Durability halo clip + target-card particles check; M1 Mini Inventory + Look Info skips its card when Chest Contents shows one (M5 not dispatched; M1 owns the fix); W1 timeline pill vs label + Death row ghost text.
- 2026-12-15: Jello Atlas built (lane atlas-map, branch claude/j6-atlas-map-074d7f, not on main): package `jello/atlas` (data: per-chunk terrain store in `sigma5/atlas/<world>`, tiles, poster renderer, route planner, snapshots, `AtlasPartyFeed` + demo feed; `ui/`: all 8 boards). No UI 5 gate: the Atlas is the map for every player (old Maps classes kept, unused). Main's style system and widget kit are merged into the branch (8c6ba663): style values come from `ui/Style` (UI 6 tokens, so the Jello 5 / Jello 6 switch restyles it); switches, sliders, segmented controls, most pill buttons and both text fields are `ui6.widgets`, hosted through `Paint.kit` with a `Ui6Context` whose units are board pixels. Hooks: `SigmaMod` init, `GuiManager.replaceVanillaScreen` (MapsHolder), Hub "Maps" tile, `CaptureRunner` `atlas` command (`ui/AtlasDev`), scenario `tests/visual/scenarios/atlas.txt`. Map-specific shapes (round map buttons, labels, chips, the Y slider, context menu) are still its own (`ui/Paint`, `ui/Widgets`). atlas-hud's panel button is the integrator's to add after both merge. Terrain is only known where the player has been since the Atlas was installed.

## Jello 6 network-client (2026-12-15, branch claude/j6-network-client-8436d9)
- In-game Jello Network built to the boards; see docs/jello6/NETWORK_CLIENT.md. Mock: -Djello.network.mock=true; shots in SigmaRemade-progress/jello6/build/network-client/.
- main @e40d44da merged in (9cfc4de0): UI 6 HUD port, Atlas, MiniMap 2, compass, world markers. Toast buttons work over chat; toasts stack above 5.1 notifications (both checked in game).
- P4 done: `network/NetworkPartyFeed` is the Atlas's `AtlasPartyFeed` and the HUD's `PartySource` (pings, shared pins, faces). One in-world marker per party member: atlas-hud's pill; `PlayerTags` draws none for them and hides the vanilla tag.
- Positions from worlds without a server address are never matched to another world (`NetworkClient.sameWorld`), so one player's singleplayer position can't show in yours.
- Run against a real local Network server (Postgres, stub Mojang, two scripted players): stored-token sign-in, friends, presence, invite + accept, party panel, live position, pings and shared pins both ways, messages both ways, and cosmetics and emotes both ways (the others drawn on client-made stand-ins, `net puppets`). Test hook `-Djello.network.world=<address>` makes singleplayer count as that server. Not run: real Mojang sign-in, two game clients, a real Minecraft server. P4 is on main (c5768330); NETWORK_PLAN.md has no P5.
- HUD rule from the user: keep the original 5.1 layout, don't move existing elements for new ones. Network toasts stack bottom right; the party panel flows in the left column.

## Jello Atlas HUD (branch claude/j6-atlas-hud-091f41, 2026-12-15, not merged)
- `jello/atlas/hud/`: MiniMap 2, compass strip, in-world markers, look card, party markers (demo with env `SIGMA_ATLASHUD_DEMO=1`), options card. It draws for the MiniMap, Compass, Beacons and Waypoints modules for every player; their old draw handlers are unsubscribed, not deleted.
- All style comes from Ui6Theme / tokens (`HudStyle`), dark glass follows "Glass Tinted". The options card is a `Ui6Screen` with the widget kit. Shots in both styles, with real clicks on the card: `tests/visual/scenarios/atlas-hud.txt`. The compass slides under the status pill while it shows (`StatusPill.shownBox()`).
- Layout rule (user, 2026-12-15): "keep the original layout but with the new hud elements". MiniMap 2 takes the old minimap's left column slot (`MiniMap.onPlace`, 150 Sigma units, coordinates off by default so nothing below moves), the compass strip the old 600 wide compass rect; nothing else moves. The look card sits right of the crosshair and is a HUD editor element (`atlas.look-card`). Don't take a HUD arrangement from the mockups. Layout check: `tests/visual/scenarios/atlas-hud-layout.txt`.
- Size: the in-game HUD is in window pixels like the 5.1 HUD around it (a board pixel is 1.5 window px at any window size and GUI scale, `HudPainter.boardScale()`), checked at 1080p and 4K (Auto, GUI 4). The options card is a screen and still fits the window. HUD text goes through `HudPainter.text` so it stays sharp at any scale.
- The Atlas map's minimap button (above "locate", `MapPane.controls`) opens the options card. main is merged in (dabcb258).

## Jello 6 ui6-port (2026-12-15, branch claude/j6-ui6-port-8dbdb6)
- P1-P5 ported (HUD, HUD elements, HUD editor, ClickGUI, in-game screens and overlays); plan and status in docs/jello6/PORT_UI6.md. Widgets in gui/base/elements and jello/buttons draw through gui/ui6/GuiUx: use it there, not RenderUtil. `ux/UxRender` draws on UI 6 too, so screens written against it follow the style.
- P6 ported (2026-12-16): main menu, changelog, alt manager, Multiplayer, Jello Settings, loading/switch/placeholder screens, in place through GuiUx. UI 6 shaders are now preloaded in `SigmaPipelines.preloadForStartup` (the loading screen draws before the resource reload ends). Scene `ui6port-p6.txt` + `tests/visual/fixtures/status_server.py`.
- P7 ported (2026-12-16): Baritone hub/goto/mine/settings and their card kit, Schematics, Stats, Quickplay, Screenshots, Skins, Credits, Snake, Bird, in place through GuiUx. Scene `ui6port-p7.txt` (capture `fixture shots|schematics|skins`). `HudUx.convex` fills faint colours row by row (the triangle fan tinted its seams twice).
- Item icons on the ported screens use vanilla block lighting, darker than 5.1's flat lighting, until engine commit 233d56de (`Ui6Canvas.item(..., count, flat)`) is merged; then `GuiUx.item` passes `flat = !six()`.
- P8 (vanilla additions, world labels) waits for the integrator's go. Emote wheel slices are still generated images until the engine has a flat-ended arc.
## Jello 6 welcome tour (branch claude/j6-welcome-a1ac63, 2026-12-15, not merged)
- `jello/welcome/`: "Welcome to Jello 6" on UI 6 in both styles (boards: welcome/boards-png). Steps Look, setup, HUD, Network, Replay, Shortcuts, Done; the old 5.x four-page tour is deleted (`ux/tour/EmptyState` stays).
- Opens by itself over the main menu once: `UxStore.welcomeSeen`, with `welcomeInstall` fresh|update decided on the first start. Again from Jello settings, About, "Show welcome again". Never in automated runs (`welcome start` in a capture lets it).
- Choices are written on Done (look is live). Skip keeps everything; on a first run with no replay prefs it saves buffer off. Join writes the launcher's network.json (`NetworkConfig.join`).
- Setup: Jello Remade reads the same `sigma5/` as 5.1. The import step shows only when a fresh game folder finds a 5.1 setup in `.minecraft` (or `-Djello.welcome.setupDir`); alts are never read.
- Shots: `tests/visual/scenarios/welcome.txt` (every step), `welcome-flow.txt` (clicks through to the real settings).
## Jello 6 Spotlight (branch claude/j6-spotlight-1c9739, 2026-12-15, not merged)
- The Spotlight is a UI 6 screen (`gui/impl/jello/ux/spotlight/ui6/`), the old `ingame/SpotlightScreen` stays unused (kept only for the old-versus-new capture). Look unchanged by the user's decision: the mockups give content only; round corners in both styles. It draws in window pixels like the old screen (not `Ui6Scale`): without that it was twice the size at 4K.
- Default key is a tap of Left Alt (`gui/impl/jello/AltTap`); holding Alt stays free for InventoryPreview's Memory key. Existing Spotlight binds keep their key.
- New kinds read cached Atlas, Network and Studio data only. Shots: `tests/visual/scenarios/spotlight.txt` (needs `-Djello.network.mock=true`), `spotlight-compare.txt`, `spotlight-4k.txt`; output in SigmaRemade-progress/jello6/build/spotlight/.
- P8 ported (2026-12-16): Jello's widgets on vanilla screens (`gui/ui6/vanilla`) and the world labels (`gui/ui6/world/WorldLabels`, posted as `EventRenderWorldLabels` from the HUD). The old soft shadow's end fade is back (`HudLook.edge`). Scenes `ui6port-p8.txt`, `ui6port-p8b.txt` (Legit).
- Row 48 geometry (2026-12-16): all module world drawing is on `ui6.gfx.Ui6World`; `render/worldrender/WorldShapes` adds back-face culling and transformed boxes. Scenes `ui6port-world.txt`, `-ore`, `-legit` (stand-ins: PortCommands `esp`).
## ViaFabricPlus client gaps (branch claude/strange-lichterman-2f63db, 2026-12-17, not merged)
- Jello Multiplayer has its own Jello Portal while ViaFabricPlus is present (`multiplayer/VersionPicker`): picking calls `ViaCompat.setTargetVersion`; a server's pin in ViaFabricPlus still wins on connect.
- `server-rules.json` revision 3: `versionMods` per server (PvP Legacy: banned). Generator outside the repo (`SigmaRemade-progress/jello6/network/server-rules/build/make_json.py`) writes it too.
- Jello Legit + ViaFabricPlus loaded: joining a server that bans it waits for a card ("Join anyway" holds per host until restart), checked at `ConnectScreen.startConnecting`, transfers skipped. Jello mode is not warned.
- Jello Legit: `ViaGates.legit()` turns off the fixes that carry a module's movement change through ViaFabricPlus (A1, A2, A5, A7 jump, omni); A7's diagonal stays.
