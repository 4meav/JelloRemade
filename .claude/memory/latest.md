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
- **Tip:** `b53d8e4` (~03:25). Since `f43a49e`: B world mode R1-R4 `0bd414e`'s ancestor plus integrator glue (CoreHooks → SigmaFrame.addWorldPassListener), M2 `0656857`, M3 `45cd030`, D util bodies `6abbe60`, C2 `0bd414e`, M6 Jello HUD `e1ecfa5`, B drawEntityOnScreen `0e81e8b`, W2 day-one `6b7eb27` (includes the w2dev fabric.mod.json line), A C11 `812bd9c`, C1 pickers `b14cc15`, D commands `b53d8e4`. Build green, 37 tests, game boots clean.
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

## Open user approvals (asked ~03:25)
- Downloads: Sodium `sodium-fabric-0.9.4+mc26.3.jar` (Modrinth, 1.83 MB, for lane A's XRay Sodium path), ViaFabricPlus `ViaFabricPlus-5.1.4.jar` (Modrinth, 9.94 MB, VIA agent runtime test), MinecraftAuth 5.0.2 (Maven Central, 172 KB plus small deps, C2's alt manager).
- W1's uncommitted fixes (shutdown, arrival, map tiles, HUD) are waiting on the user's commit approval in W1's own session.
- Urgent fix routed to A: right shift opens the ClickGUI, then it closes within 100 ms (KeyboardInputMixin).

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
