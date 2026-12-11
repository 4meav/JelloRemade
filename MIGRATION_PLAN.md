# SigmaRemade: Migration Plan
## Sigma Jello 5.1 (MCP 1.16.4) → Fabric client mod on Minecraft 26.3

Plan v1 · 2026-12-11 · Evidence: `docs/research/01–07` (each section below cites them).

---

## 0. Summary

- **What gets ported.** Only Sigma's own code: 682 files under `com/mentalfrostbyte` at upstream `origin/main` `f07acc6b`.
  - The 3,406 vanilla files, 448 OptiFine files, Forge stubs and bundled libraries are **not** ported.
  - Fabric API plus about 40 mixins replace them.
- **Target: Minecraft 26.3, not 26.4.**
  - Official Baritone (v1.20.0), ViaFabricPlus (5.1.4) and Meteor (our feature reference) all stop at 26.3 today.
  - Sodium, Iris, Lithium, ImmediatelyFast and Mod Menu all have 26.3 builds.
  - 26.4 is a fast-follow once official Baritone ships it. All version churn stays inside two packages (`compat/` and `pathing/`).
- **Looks identical to the old client.**
  - The GUI and HUD code (~20k lines) is ported almost verbatim. Only the drawing boundary changes: a compat layer re-implements the 1.16 GL calls the GUI used, on Mojang's render API.
  - Same java.awt font rasterization, same assets, same pixel units.
  - Enforced by screenshot diffs against the old client.
- **Feature goal: Meteor parity, in Sigma's UI.**
  - Port Sigma's modules by tier.
  - Fill the Meteor gaps (18 P0 parity modules plus systems).
  - Add a Baritone hub with its own screens.
  - Waypoints with one-click **Goto that just works**, using bundled Baritone.
- **How it gets built.**
  - 3 phases, about 10.5 hours of wall-clock time.
  - Up to **15 parallel lanes** (Claude sessions), each owning its own files.
  - A short foundation phase freezes the shared contracts, so lanes never edit the same file.

---

## 1. Decisions

| # | Decision | Why / evidence |
|---|---|---|
| D1 | **Target MC 26.3.** fabric.mod.json: `"minecraft": "~26.3"`. | Baritone 1.20.0 is 26.3-only. Baritone's 26.4 PR #5199 was opened 2026-12-11. ViaFabricPlus has no 26.4 release. (07 §C.1, 06 §7) |
| D2 | **Toolchain:**<ul><li>Java **25**</li><li>Gradle **9.8.2** wrapper</li><li>Loom plugin `net.fabricmc.fabric-loom` **1.19-SNAPSHOT** (the non-remapping plugin)</li><li>Fabric Loader **0.20.1**</li><li>Fabric API **0.169.0+26.3**</li></ul>Build setup: **no `mappings` line**; use `implementation`, not `modImplementation`. Mixin `compatibilityLevel` is `JAVA_25`. The class tweaker starts with `classTweaker v1 official`. | 26.x ships unobfuscated (Mojang names); Yarn and Intermediary ended at 1.21.11. These are the template values for branch 26.3, verified on maven.fabricmc.net on 2026-12-11. (06 §2–3) |
| D3 | **Port base: upstream `origin/main` `f07acc6b` (2025-07-31).** Export it read-only to `D:\Projects\SigmaRebase-upstream`. | <ul><li>The local checkout is 724 commits behind.</li><li>The `cleanup` branch strips modules.</li><li>The local-only music player is not carried over.</li></ul>(05 §7) |
| D4 | **Mod id `sigma`. Ported classes keep their old fully-qualified names** (`com.mentalfrostbyte.jello.*`). New code goes in new sub-packages. | Keeps diffs against the old code readable, and keeps config keys stable. |
| D5 | **GUI and HUD port verbatim on a compat drawing layer:** `compat.gl.GL11`, `RenderSystem116`, `Tessellator116`, `SigmaFrame`, plus custom pipelines and shaders. Only the GPU boundary is replaced. | The only option that preserves the draw order, float coordinates, 1-px scissor and quirks. (04 §6.1–6.2) |
| D6 | **Fonts: keep Slick's java.awt glyph rasterization.** Ship pre-baked atlases if JDK 25 output differs from JDK 17. Do **not** use vanilla TTF providers. | Vanilla uses a different rasterizer and advances, and has no glow fonts. (04 §6.3) |
| D7 | **No raw GL anywhere.** Everything goes through Mojang's render API. It must work on both the OpenGL and Vulkan backends. | 26.2 added Vulkan and 26.4 makes it the default. (06 §4) |
| D8 | **Event bus: keep the `team.sdhq.eventBus` API and annotations; replace the internals.** <ul><li>Per-event copy-on-write listener arrays</li><li>MethodHandle/Lambda invokers</li><li>Keyed by (instance, method)</li><li>Exceptions are logged with the owner's name</li></ul>**Old semantics are kept:** a cancel does *not* stop later listeners, and packet-receive fires on the netty thread. | 89 classes subscribe to `EventMotion` and 87 to `EventReceivePacket`. The old bus was not thread-safe. (01 §1) |
| D9 | **Hooks are mixins.**<ul><li>MixinExtras only (bundled with Loader 0.20.1); no `@Overwrite`.</li><li>**One mixin config per lane**, all pre-declared in fabric.mod.json.</li><li>Sodium, Lithium and Indigo compat goes in a plugin-gated `sigma.compat.mixins.json`.</li></ul> | Coexistence with other mods (06 §10). Avoids merge conflicts. |
| D10 | **Baritone is bundled:**<ul><li>Official `baritone-api-fabric-1.20.0.jar`, vendored into `libs/` with SHA-256 checked against `checksums.txt`.</li><li>`compileOnly` + `include`.</li><li>Every Baritone import is isolated in `jello.pathing.baritone`.</li><li>fabric.mod.json: `suggests: baritone`, `conflicts: baritone-meteor`.</li></ul>A user-installed Baritone wins over the bundled one. | One-click Goto must work with zero setup. LGPL-3.0 is satisfied by an unmodified, replaceable nested jar plus license text and a source link in releases. (07 §C.2, §D.2, §C.5) |
| D11 | **Multi-version: drop ViaMCP.** Optional ViaFabricPlus, never bundled. | GPL-3.0; ViaFabricPlus already does the legacy fixes. (05 §4, 06 §7) |
| D12 | **Accounts:** RaphiMC **MinecraftAuth 5.0.2** (`include`), using device-code and browser flows. The session swap replaces `Minecraft.user` plus the profile keys and user API services. | The old OAuth flow bound the RCON port and discarded refresh tokens. (05 §2, 06 §9) |
| D13 | **Commands:**<ul><li>Keep the `.` prefix.</li><li>Intercept it in `ClientSendMessageEvents` *before signing*.</li><li>Parse it with our own Brigadier dispatcher.</li><li>Suggestions via a `CommandSuggestions` mixin.</li></ul>No top-level `/` client commands. | Avoids collisions with server `/tp`, `/damage` and the like. (03 §Commands) |
| D14 | **Config compatibility:**<ul><li>Keep reading and writing `<gameDir>/sigma5/`.</li><li>Match modules and settings by exact display name.</li><li>Alts: import metadata only; Microsoft alts are marked "re-login".</li><li>Keybinds are stored by **key name** and migrated from the old GLFW ints.</li></ul> | 26.3 moved input from GLFW to SDL, so old int keycodes are invalid. (05 §1, 06 §6) |
| D15 | **Discord RPC:** discord-ipc (MIT, `include`) with our own app id. **Music player is P2:** local files only, no youtube-dl or JavaFX. | 05 §2/§4. |
| D16 | **Licensing hygiene:**<ul><li>Never copy code from Meteor, Wurst, LiquidBounce or ViaFabricPlus (all GPL-3.0). Architecture reference only.</li><li>OptiFine source is dropped (no redistribution).</li><li>Sigma's own code and assets come from a decompiled commercial client. That's fine for personal use; think twice before public redistribution.</li></ul> | 06 §8, 07 §C.5. |

---

## 2. Scope

**In (day one, P0):**
- Jello and Classic modes, with mode select.
- Jello and Classic main menus, ClickGUIs, TabGUIs, ActiveMods and notifications, all pixel-faithful.
- Keybinds, profiles, friends and commands.
- The P0 module set (§6, module lanes).
- The 18 Meteor P0 parity modules: Freecam, FreeLook, Zoom, Nametags, ESP, StorageESP, Fullbright, NoRender, BetterTooltips, Waypoints, AutoEat, AutoReplenish, AutoTool, AutoTotem, ElytraFly, Sprint, AutoWalk (smart), AutoReconnect.
- The HUD editor.
- Waypoints v2 with one-click Goto.
- Baritone hub and screens.
- Config migration from `sigma5/`.

**P1 (same day if lanes finish, else day 2):** everything tagged P1 in docs 02, 03 and 07, for example:
- XRay with Sodium compat
- Search/BlockESP, Trajectories, Tracers
- InventoryTweaks, KillAura extensions
- Alt manager polish, Discord presence, BetterChat, StashFinder, Excavator/InfinityMiner

**P2 (backlog):**
- Server- and anticheat-specific modes. Of the 102 combat/movement/player/item modes, 63 are P2.
- Disabler modes, GamePlay helpers.
- Music player and visualizer, RearView, minigames, NoteblockPlayer.
- The 26.4 bump.

**Excluded as abusive (never ported):**
- `ServerCrasher`, `Spammer`, `Jargon`, `StaffRepealer`, `PortalGodMode`.
- Meteor `Spam`, `MessageAura`, and BookBot's *Random* mode.

**Dropped as dead or pointless on 26.x:**
- Modules: `Auto32k`, `FastBow`, `Regen`, `InfiniteAura`, `KillAuraOG`, `FakeLag`, `ChatFilter`, `FPSBooster`, `GameIdler`.
- Disabler modes: `TP`, `MinibloxDesync`, `VerusTest`.
- Commands: `.insult`, `.killpotion`, `.highdpi`.
- The 1.8 / Via-only branches inside modules.

Doc 02 §6.4, doc 03 and doc 04 list upstream bugs that must **not** be copied. Each lane reads its section. Examples:
- FastBreak resets break progress every tick.
- NewChunks uses chunk coordinates as block coordinates.
- Timer defaults to 0.1.
- `isFriend` checks the enemies list.
- `slotChangeTracker` is never created.

---

## 3. Target architecture

### 3.1 Repository layout (SigmaRemade)

```
settings.gradle.kts, build.gradle.kts, gradle.properties, gradle/wrapper/      [F1, frozen]
libs/baritone-api-fabric-1.20.0.jar (+ .sha256)                                [W1]
src/main/resources/
  fabric.mod.json                                                              [F1, frozen]
  sigma.<lane>.mixins.json  (one per lane, pre-created empty)                  [each lane owns its own]
  sigma.classtweaker  (sections per lane, see §4.4)                            [append in own section only]
  assets/sigma/**  (Sigma textures, sounds, fonts/atlases, shaders)            [F2 → B]
src/main/java/com/mentalfrostbyte/
  SigmaMod.java                        ClientModInitializer → Client.getInstance().start()   [F1]
  Client.java                                                                  [F1, frozen]
  compat/gl/**, compat/pipeline/**     GL 1.x state machine + pipelines        [F2 → B]
  mixin/<lane>/**                      one package per lane                    [each lane]
  jello/event/**                       46 events (+ new ones via A)            [F1 → A]
  jello/module/{Module,ModuleWithModuleSettings,ModuleCategory,...}.java       [F1, frozen]
  jello/module/settings/**             incl. new Block/Item/EntityType/Keybind list settings [F1, frozen]
  jello/module/impl/<category>/**      modules                                 [M1–M7, see §6]
  jello/managers/**                    managers                                [D, except where §6 says otherwise]
  jello/util/game/render/**, util/client/render/**   RenderUtil, RenderUtil2, BlurEngine, ...   [F2 → B]
  jello/util/** (non-render)           MovementUtil, BlockUtil, InvManagerUtil, Rotation*, ...  [F3 → D]
  jello/gui/base/**, gui/combined/**   framework + widget library              [F4 → C1]
  jello/gui/impl/jello/**              Jello screens                           [C1/C2/W2, see §6]
  jello/gui/impl/classic/**            Classic UI                              [C2]
  jello/command/**                     commands                                [D]
  jello/pathing/**                     PathingService, BaritonePathing, FallbackPathing   [contract F3, impl W1]
  jello/waypoint/**                    Waypoint, WaypointStore, PortalPlanner  [contract F3, impl W1]
  jello/hud/**                         HUD element registry + editor           [contract F3, impl M6]
  team/sdhq/eventBus/**                event bus (new internals)               [F1, frozen]
org/newdawn/slick/**                   CPU parts verbatim; GPU boundary rewritten [F2 → B]
docs/research/**                       evidence (read-only)
docs/CONTRACT_CHANGES.md               change-request queue (§4.5)
docs/PORTING_GUIDE.md                  1.16 MCP → 26.3 cheat sheet             [F3]
tests/visual/**                        references, gallery, comparator         [V]
```

### 3.2 Runtime flow

1. **Startup.**
   - `SigmaMod.onInitializeClient` runs first.
   - Then `Client.start()` builds the managers, the same as the old order.
   - `ClientMode` is chosen on the first-run `SwitchScreen`.
   - `ModuleManager.register(mode)` runs after that. Guard against a null `moduleManager`; seven old hooks assumed it existed (01 §Risks).
2. **Game events.** Mixins fire the same `jello.event` classes at the same semantic points (01 §2 and §5). Fabric API events are bridged where they are equivalent, for example tick, join and disconnect.
3. **Rendering passes:**
   - **HUD:** `HudElementRegistry` last → `SigmaFrame` (watermark → `EventRender2DOffset` → notifications).
   - **Screens:** one `SigmaScreenHost extends Screen` hosts Sigma's component tree. It replaces the old parallel screen stack, and input arrives through Screen callbacks.
   - **World:** `EventRender3D` is bridged at the end of the main level pass, before the hand. Depth test is off by default, as in 1.16.
   - **Blur:** the `blur116` passes run after world and hand, before the GUI. The HQ blur runs before the hand. (04 §6.4, §6.7–6.8)

### 3.3 Frozen contracts (built in Phase 0, tag `contracts-v1`)

| ID | Contract | Owner after freeze | Sketch |
|---|---|---|---|
| C1 | Event bus API + 46 events | A | <ul><li>`EventBus.register/unregister/call`, `@EventTarget`, `@Higher/Highest/Lower/LowestPriority`. Events keep their old names and fields.</li><li>`EventMove`/`EventJump`/`EventStep` expose `get/setX/Y/Z`, because Vec3 is immutable now. A applies them via `setDeltaMovement` / the move argument.</li><li>`EventMotion` keeps pre/post, mutable `x y z yaw pitch onGround`, a post-callback queue, and writes into the move packet and the last-reported fields.</li></ul> |
| C2 | Module and settings API | F1 (frozen) | <ul><li>Old `Module`, `ModuleWithModuleSettings` and the setting types.</li><li>New `BlockListSetting`, `ItemListSetting`, `EntityTypeListSetting`, `KeybindSetting`, `StringListSetting`.</li><li>`@InDevelopment` means the module shows a "WIP" badge and cannot be enabled.</li></ul> |
| C3 | Render compat API | B | <ul><li>Old signatures of `RenderUtil`, `RenderUtil2`, `ResourceRegistry`, `Resources`, the Slick `TrueTypeFont/Texture/Color`, and `compat.gl.GL11/RenderSystem116/Tessellator116`.</li><li>3D helpers (box, outline box, line, tracer, billboard text), callable inside `EventRender3D`.</li><li>`worldToScreen`.</li></ul> |
| C4 | Util and manager facades | D | The old public signatures (with Mojang types) for: <ul><li>MovementUtil, BlockUtil, InvManagerUtil, PlayerUtil, EntityUtil, CombatUtil, ServerUtil, MinecraftUtil</li><li>a single `RotationService` (merging RotationUtil/RotationUtils/RotationHelper/RotationCore)</li><li>`GameTimer.setSpeed(float)`, which replaces 73 writes to `mc.timer.timerSpeed`</li><li>the Friend, Bot, Combat and Key managers</li></ul>Phase 0 bodies throw `TODO(D)`. |
| C5 | `PathingService` | W1 | `isAvailable()`, `goTo(Waypoint/BlockPos+dim, GotoOptions) → GotoHandle`, `mine(blocks, qty)`, `follow(Predicate<Entity>)`, `explore()`, `farm(range)`, `pause/resume/stop()`, `status() → PathStatus{state, goal, etaTicks, distance, segment}`, `addListener(PathListener)`. |
| C6 | Waypoints | W1 | `record Waypoint(UUID id, String name, BlockPos pos, boolean yKnown, ResourceKey<Level> dim, int color, String icon, Type{MANUAL,DEATH,LOGOUT,PORTAL,STASH}, boolean visible)`. `WaypointStore` is per server/world, with listeners and import of the old `jello/maps/<local|server>/waypoints.json` (corrected by F3). |
| C7 | Notifications | M6 | `NotificationManager.send(title, message, icon, durationMs)`. Unchanged from the old API. |
| C8 | HUD elements | M6 | `SigmaHudElement { id, defaultAnchor, size(), render(float pt) }` plus `HudRegistry.register(...)`. Lanes W1, M5 and others register their own elements, and M6's editor lays them out. |
| C9 | Commands | D | The old `Command` base, plus Brigadier builders and `CommandManager.register`. |
| C10 | Screens | C1 | `SigmaScreenHost.open(CustomGuiScreen root)`, the `GuiManager` façade, and the widget library classes (verbatim names). |
| C11 | Session swap | A | `SessionAccess.swap(User user)`, which rebuilds profile keys and the user API, social and reporting services. Used by C2. |

---

## 4. Execution model

### 4.1 Timeline (T0 = kickoff; wall-clock)

| Window | Phase | What happens | Gate |
|---|---|---|---|
| T0 to T+0:15 | Prereqs | Install JDK 25. Export the upstream snapshot. `git init` SigmaRemade. (§13) | `java -version` reports 25 |
| T0 to T+2:30 | **Phase 0: Foundation** | **Wave 1, 5 lanes:**<ul><li>F1 skeleton + core contracts</li><li>F2 render-compat API + assets</li><li>F3 facades, stubs, name map</li><li>F4 GUI framework + screen host</li><li>V old-client reference capture</li></ul>Contract **drafts** are pushed early: events and module API by T+0:45, render signatures by T+1:00, facades and stubs by T+1:30. | `contracts-v1` tag: `gradlew build` green, `runClient` reaches the Sigma mode-select screen, the ClickGUI lists all modules (stubs) |
| T+1:00 | Wave 2 | The 10 remaining lanes (C2, W1, W2, M1–M7) start in **prep mode**: read their docs and the old code, and draft ports against the contract drafts. No commits to shared paths. | none |
| T+2:30 to T+8:30 | **Phase 1: Parallel build** | 15 lanes. F1→A, F2→B, F3→D and F4→C1 continue in the same sessions. Integration checkpoints at **T+4:00, T+5:30, T+7:00, T+8:30**: each lane rebases on `main` and the integrator merges it. | Every checkpoint: `main` builds green and `runClient` reaches the title screen |
| T+8:30 to T+10:30 | **Phase 2: Integrate & ship** | Merge freeze, compat matrix, visual-parity report, config migration test, release jar. | §12 Definition of Done |

### 4.2 Lane overview

| Lane | Name | Phase 0 → Phase 1 | Owns (main paths) |
|---|---|---|---|
| F1 → **A** | Skeleton & core contracts → **Hooks & events** | session 1 | build files, `SigmaMod`, `Client`, event bus, `jello/event/**`, module and settings API, `ModuleManager`, config IO, `mixin/core`, `mixin/compat`, session swap |
| F2 → **B** | Render-compat API → **Render backend** | session 2 | `compat/**`, `org/newdawn/**`, `util/game/render/**`, `util/client/render/**`, `ImageUtil`, `assets/sigma/**`, `mixin/render` |
| F3 → **D** | Facades & stubs → **Managers, utils, commands** | session 3 | `util/**` (non-render), `managers/**` (except GuiManager, AccountManager, MusicManager, NotificationManager, WaypointsManager), `command/**`, `docs/PORTING_GUIDE.md` |
| F4 → **C1** | GUI framework & host → **Jello ClickGUI & settings UI** | session 4 | `gui/base/**`, `gui/combined/**`, `GuiManager` → `SigmaScreenHost`, `gui/impl/jello/ingame/**` (incl. `SpotlightScreen`, `KeyboardScreen`, configs, options; **except** `MapsScreen.java`, `panels/MapPanel.java`, `panels/WaypointPanel.java`), `gui/impl/jello/buttons/**`, `mixin/gui`. (`gui/impl/jello/KeyManager.java` belongs to F1; `gui/impl/jello/viamcp/**` is dropped.) |
| **V** | Visual parity & QA | session 5 | `tests/visual/**`, the capture fork of the old client, capture mode in the new client (`jello/debug/capture/**`) |
| **C2** | Menus, accounts & Classic UI | wave 2 | `gui/impl/jello/mainmenu/**`, `altmanager/**`, loading, changelog, credits, `gui/impl/classic/**`, `gui/impl/others/**`, `AccountManager`, `MusicManager` (P2), `mixin/menus` |
| **W1** | Pathing & waypoints core | wave 2 | `jello/pathing/**`, `jello/waypoint/**`, `WaypointsManager`, the `render/jello/Waypoints` module, `libs/`, `mixin/pathing` |
| **W2** | Baritone & waypoint screens | wave 2 | `gui/impl/jello/baritone/**` (new), `gui/impl/jello/ingame/MapsScreen.java`, `gui/impl/jello/ingame/panels/MapPanel.java`, `gui/impl/jello/ingame/panels/WaypointPanel.java` |
| **M1** | Combat modules | wave 2 | `module/impl/combat/**`, `mixin/combat` |
| **M2** | Movement modules | wave 2 | `module/impl/movement/**`, plus player movement modules (§6), `mixin/movement` |
| **M3** | Player & inventory modules | wave 2 | `module/impl/item/**`, the player inventory modules (§6), `mixin/player` |
| **M4** | World-render modules | wave 2 | ESP family, Nametags, Search, XRay, Tracers, Breadcrumbs, Projectiles, NewChunks, `mixin/worldrender` |
| **M5** | Camera & visuals modules | wave 2 | Freecam, FreeLook, Zoom, NoRender, Fullbright and the rest (§6), `mixin/visuals` |
| **M6** | HUD & notifications | wave 2 | `module/impl/gui/**`, `jello/hud/**` (editor), `NotificationManager`, `mixin/hud` |
| **M7** | World & misc automation | wave 2 | `module/impl/world/**` and `module/impl/misc/**` (except the excluded ones), `mixin/misc` |
| *Integrator* | This session | — | `main` branch, merges, `docs/CONTRACT_CHANGES.md`, `.claude/memory/latest.md` |

**Fewer sessions (10 lanes):** merge M4+M5, M3+M7 and W1+W2, and fold M6 into C2. This costs about 2 extra hours.

### 4.3 Dependency graph

```
F1 (events, module API) ─┬─> A ─────────────┐
F2 (render API) ─────────┼─> B ─────────────┤
F3 (facades, stubs) ─────┼─> D ─────────────┼──> M1..M7 (compile against stubs from T+2:30; real behavior as A/B/D land)
F4 (framework, host) ────┴─> C1 ──> C2, W2, M6 (screens/HUD on the framework)
V (old-client refs) ──────────────────────> gates B, C1, C2, M6 (visual diffs)
W1 (PathingService impl) ─> W2 (screens), M2 AutoWalk smart, M5 Freecam click-to-path, M7 Excavator/InfinityMiner/StashFinder
```

**Critical path:** F1 → contracts-v1 → A (EventMotion/EventMove semantics) → movement and combat modules. The **look** critical path is F2 → B (pipelines, point/line anti-aliasing, blur) → V gallery green.

### 4.4 Ownership & git rules

These are mirrored in `.claude/memory/dev_rules.md`, which every session reads at start.

1. **Every path has exactly one owner lane** (§4.2, §6). Read anything; write only what you own.
2. **Branches.** Each lane works in its own git worktree on branch `lane/<id>` and commits often. **Nothing is ever pushed to a remote.** Only the integrator merges into `main`.
3. **Frozen after `contracts-v1`:**
   - `build.gradle.kts`, `gradle.properties`, `fabric.mod.json`
   - `ModuleManager.java`
   - every event class
   - the `Module` and settings API
   - the `pathing`, `waypoint` and `hud` interfaces
   - `Client.java`

   Changes to these go through §4.5.
4. **Your own mixin config.** Each lane has one, pre-declared in fabric.mod.json. Add accessor and invoker mixins there; don't edit the class tweaker unless you really need class-level widening, and then only inside your lane's comment-delimited section.
5. **Module ownership comes from the registry.** All modules exist as stubs after Phase 0, registered once. A module lane only fills in its own stub files; it never edits `ModuleManager`.
6. **Keep the build green.** Run `gradlew build` before every commit you intend to hand in. An unfinished module stays `@InDevelopment` rather than breaking the build.
7. **New dependencies** come only through the integrator (the build file is frozen).
8. **Renames:**
   - Generated shared-API names (`methodNNNN`, `fieldNNNN` on Module, Setting, managers and utils) are renamed **once** in Phase 0 by F1 and F3, and logged in `docs/RENAMES.md`.
   - GUI generated names stay **verbatim** until the visual gallery is green (04 §6.11).
   - Inside files you own, rename private and local names freely.
9. **Ground truth for APIs** is the 26.3 sources (`gradlew genSources`), the NeoForge 26.3 primer and the Fabric 26.3 blog post.
   - Docs 04 and 06 sometimes cite 26.4.
   - In 26.3 the render API lives in `com.mojang.renderpearl.*`.
   - There is no `GuiPipeline` and no `KeyMappingContext` yet.
   - `extractRenderState` still takes mouse and delta.
   - World drawing may need the `LevelRenderer` `@WrapOperation` shown in the Fabric 26.3 docs.

### 4.5 Contract change requests

- Append a request to `docs/CONTRACT_CHANGES.md`: who, what, why, and the proposed signature.
- Tell the integrator.
- The contract owner (C1–C11 table) implements it on their branch. The integrator merges it ahead of the next checkpoint and other lanes rebase.
- **Until then, work around it locally** inside your own files, for example with a private mixin in your own config.

---

## 5. Phase 0 lane cards (wave 1, T0 to T+2:30)

### F1: Skeleton & core contracts (continues as Lane A)
- **Read:** 06 §3 (build files), 01 §1–2 (event bus, 46 events), 02 §0 (Module API), 05 §1 (config schema).
- **Deliver, in this order, committing at each step:**
  1. **By T+0:30, a Gradle/Loom project for 26.3 (D2).**
     - `fabric.mod.json` declares every lane mixin config (§4.2), plus `suggests` and `conflicts` (D10).
     - Empty `sigma.<lane>.mixins.json` files.
     - A class tweaker with per-lane sections.
     - `SigmaMod` entrypoint.
     - Check: `gradlew runClient` reaches the title screen.
  2. **`team.sdhq.eventBus`** with the D8 internals and old semantics, plus unit tests for priority order, a cancel not stopping later listeners, and concurrent register/call.
  3. **All 46 event classes** ported to Mojang types (C1). Publish as a draft by T+0:45.
  4. **Module, settings, `ModuleCategory`, `@InDevelopment`** and the new list settings (C2). Rename generated names in this API and log them in `docs/RENAMES.md`.
  5. **`ModuleManager`** registering the **complete** module list (F3 creates the stubs) for JELLO and CLASSIC. Fix the double `GamePlay` registration.
  6. **Config IO** compatible with `sigma5/` (D14):
     - match by exact display name
     - `enabled` may be a bool or the string "false"
     - atomic writes
     - the profile save no longer deletes every profile first
  7. **`KeyManager`** (`gui/impl/jello/KeyManager.java`): storage by key name, with migration from GLFW ints.
  8. **`Client` bootstrap** (old order), with null-safe manager access.
- **Done when:** `contracts-v1` is green, the build passes, and the mode-select screen appears (with F4's host).

### F2: Render-compat API + assets (continues as Lane B)
- **Read:** 04 §3 (primitives), §5 (assets), §6.1–6.6.
- **Deliver:**
  1. **By T+1:00, signatures of the compat classes**, compiling with minimal bodies: `compat.gl.GL11` (every function in 04 §6.2), `RenderSystem116`, `Tessellator116`, `SigmaFrame`, `SigmaGuiElement`.
  2. **A minimal working backend:** `sigma:gui_color` + `sigma:gui_tex` pipelines, the matrix stack, current color, QUADS/TRIANGLE_FAN conversion and shader-side scissor. This is enough for fills, images and text to show up in screens.
  3. **Slick, ported:**
     - The CPU parts verbatim: PNG decode, pow2 padding, `TrueTypeFont` atlas building, glow blur.
     - The GPU boundary goes through compat `TextureImpl` to a `GpuTexture`.
  4. **Render utilities** (`RenderUtil`, `RenderUtil2`, `ResourceRegistry`, `Resources`) with their old signatures, compiled against the shim.
  5. **Asset migration** into `assets/sigma/` (125 files, ~12 MB) following 04 §5, plus the 1.16 `ascii.png` for `DefaultClientFont`.
- **Done when:** a test screen shows a filled rect, an image and Jello-font text.

### F3: Facades, stubs, name map (continues as Lane D)
- **Read:** 02 §5 (shared utilities), 05 §3 (util inventory), 03 and 07 §B (module lists and the gap matrix), 06 §11 (name mapping).
- **Deliver:**
  1. **Util and manager facades (C4).** Keep the old public signatures, translated to Mojang 26.3 types, with bodies that throw `TODO(D)`. Rename shared generated names and log them in `RENAMES.md`.
  2. **Module stubs** for every registered module *and* every new parity module from 07 §B (P0/P1).
     - Each stub has its name, category, description and **all settings declared** (copied from the old code), and is marked `@InDevelopment`.
     - This lets configs load and lets the ClickGUI show the full list from day one.
  3. **Interfaces** for `pathing` (C5), `waypoint` (C6), `hud` (C8), notifications (C7) and commands (C9).
  4. **`docs/PORTING_GUIDE.md`**, a cheat sheet of the common 1.16 MCP → 26.3 Mojang renames and patterns:
     - packets
     - inventory clicks through `MultiPlayerGameMode`
     - attributes for reach and step
     - `ClientInput`
     - `Component` and `Style`
     - `Identifier`
     - `gui.screen()`
     - the key-name system
  5. **(Timeboxed to 60 min, optional) MCP 1.16.4 → Mojang 1.16.4 mapping table** built with mapping-io from Mojang `client.txt`, MCPConfig `joined.tsrg` and `mcp_snapshot-20201028-1.16.3` (06 §11). Remap Sigma's sources into a **read-only** reference tree, `reference/sigma-1.16-mojmap/`. Skip this if it slips; lanes can use Linkie.
- **Done when:** all stubs compile, the registry has the complete list, and the guide is published.

### F4: GUI framework & screen host (continues as Lane C1)
- **Starts:** T+0:15. Codes against F2's signatures from T+1:00.
- **Read:** 04 §1 (framework), §2.1 (widget library), §6.7 (host and input), §7 (generated names).
- **Deliver:**
  1. **`gui/base/**` and `gui/combined/**`** (22 core files and the 4.9k-line widget library), ported **verbatim**: imports go to `compat.gl.*`, plus Mojang API renames only.
  2. **`SigmaScreenHost extends Screen`** replaces the parallel stack in `GuiManager`:
     - input is enqueued from Screen callbacks and drained once per frame
     - the mouse is read raw in window pixels
     - `SigmaClock`
     - navigation via `setRoot`
  3. **A `setScreen` mixin** that swaps `TitleScreen` for the Sigma main menu. Keep a config toggle, so users can keep the vanilla title screen when running with other mods.
  4. **`SwitchScreen`** (mode select) and **`LoadingScreen`**.
- **Done when:** `runClient` shows mode select, then the main-menu placeholder; the ClickGUI host opens on the keybind.

### V: Visual reference capture (stays Lane V)
- **Read:** 04 §6.9, §6.3 (atlas dump).
- **Deliver:**
  1. **A capture fork of the old client,** in a copy of `SigmaRebase-upstream`. Never touch the original checkouts.
     - It builds with Maven on JDK 17.
     - Capture mode: injectable clock, fixed mouse, fixture `sigma5/` data, network off, fixed seeds, a scenario runner, and an atlas/texture dump.
  2. **The primitive-gallery screen**, written only against `RenderUtil`/`RenderUtil2`/`ResourceRegistry`/`Resources`, so **the same source compiles in both clients**.
  3. **References** on Windows at 1920×1080 and 1280×720, GUI scale 2 and 4. Captures cover the gallery plus every scenario in 04 §6.9 item 4 (main menu, ClickGUI open sequence, settings widgets, TabGUI + HQ blur, ActiveMods, notifications, and so on), stored under `tests/visual/reference/<gpu>/`.
  4. **A comparator,** run with `python -I`, using Pillow + numpy:
     - pass when ≥ 99.95% of pixels have Δ ≤ 2 and none has Δ > 16, inside Sigma-owned masks
     - heatmap output
- **Done when:** references and atlas dumps are committed and the comparator runs on a pair of images.

---

## 6. Phase 1 lane cards (T+2:30 to T+8:30)

Every card follows the same rules:
- Tier lists come from the research docs. Day one means **all P0**, then P1 in order.
- Unfinished items stay `@InDevelopment`.
- Report status to the integrator at each checkpoint.

### A: Hooks & events (from F1)
- **Read:** 01 §2–5 (every dispatch site and its modern target), 06 §6 (input, packet and timer changes), 06 §10 (compatibility).
- **Deliver, P0:**
  1. **Mixins for all 58 event-dispatch sites in 34 vanilla files, and the 25 direct-hook rows,** following the target table in 01 §5. Mark anything uncertain "verify" and confirm it against genSources.
  2. **`EventMotion`** in `LocalPlayer.sendPosition`: spoofed values go into the packet and the last-reported fields; post-callbacks; the `horizontalCollision` flag.
  3. **`EventMove`, `EventJump`, `EventStep`, `EventSafeWalk`, `EventBlockCollision`,** working with immutable `Vec3`. Cover multi-axis collision as well (the old hook only handled single-axis).
  4. **Packet send and receive** in `Connection`, plus a `sendNoEvent` bypass.
  5. **`GameTimer`** on `DeltaTracker$Timer`, respecting `TickRateManager`.
  6. **KillAura's raytrace override** in `GameRenderer.pick`.
  7. **NoSlow hooks** and the FakeForge brand.
  8. **Lifecycle hooks:** start, shutdown, endTick, resize.
  9. **`SessionAccess.swap`** (C11).
- **P1:**
  - `sigma.compat.mixins.json`, gated by an `IMixinConfigPlugin`:
    - Sodium: XRay face culling, block-render hooks
    - Indigo
    - Lithium: collision hooks
  - An optional ViaFabricPlus bridge for server-rotation rendering.
- **Tests:** an event-semantics test world with a scripted checklist (01 §2, "semantics consumers rely on").
- **Done when:** every event fires at the documented point, verified by a debug overlay that counts events per tick.

### B: Render backend (from F2)
- **Read:** 04 §6.2–6.5, §6.8.
- **Deliver, P0:**
  1. **The full state machine:** matrices, color, alpha test (emitted per vertex), per-texture sampler state, scissor stack, shade model.
  2. **All pipelines and shaders,** written Vulkan-compatible (`layout(location)`, `#include`):
     - `gui_color`, `gui_tex`
     - `gui_point` (smooth points; calibrate)
     - `gui_line` / `gui_line_smooth` (wide lines as quads)
     - `gui_tri_aa`, `gui_tex_opaque`, `gui_tex_masked` (stencil emulation)
     - `blur116`
  3. **Batching** into `GuiRenderState`, with painter's order preserved and a full-viewport-bounds fallback.
  4. **Screen blur (`blur116`) at the 1.16 frame point,** with the ClickGUI radius animation.
  5. **The HQ in-game blur,** R = 35, region-scissored, one frame of lag.
  6. **`FramebufferReadback`.**
  7. **3D world mode** for `EventRender3D`: through-walls by default, plus box, outline, line, tracer and billboard helpers.
  8. **Item and entity GUI bridges,** using exact-size picture-in-picture rendering.
  9. **The font atlas check against V's dumps:** ship baked atlases if any byte differs.
- **P1:** mask targets for the map and music player, readback-based CPU blurs, Classic `DefaultClientFont`.
- **Done when:** the V gallery passes on the team GPU, under both the OpenGL and Vulkan backends.

### C1: Jello ClickGUI & settings UI (from F4)
- **Read:** 04 §2.2, 03 §GUI, 07 §B.7.
- **Deliver, P0:**
  1. **The Jello ClickGUI,** ported verbatim:
     - category panels, module buttons
     - every setting widget, color picker
     - config popover (profiles), search
  2. **New widgets in the same visual language:** block, item and entity-type pickers with search (C2 settings). Required by StorageESP, Search, XRay, Nuker and others.
  3. **The keyboard bind screen,** with modifiers and mouse buttons.
  4. **Spotlight search.**
  5. **The options screen.**
  6. **The pause-menu Jello button.**
- **Done when:** scenario captures for the ClickGUI pass V's comparator.

### C2: Menus, accounts & Classic UI
- **Read:** 04 §2.2–2.3, §6.6, 05 §2 (AccountManager).
- **Deliver, P0:**
  1. **The Jello main menu:** parallax, buttons, changelog, credits.
  2. **The Classic main menu.**
  3. **The Classic ClickGUI and TabGUI screen parts.** The HUD parts belong to M6.
  4. **The multiplayer integration:** keep the vanilla `JoinMultiplayerScreen` and add Sigma buttons; the old portal and version slider go away.
  5. **The disconnected screen with AutoReconnect.**
- **P1:**
  - The Jello and Classic alt managers on **MinecraftAuth** (device code + browser) and `SessionAccess.swap`.
  - Import of old alts, metadata only.
- **P2:** the music player UI, Snake and Bird.
- **Done when:** the menu and Classic scenario captures pass.

### D: Managers, utils & commands (from F3)
- **Read:** 05 §2–3, 02 §5, 03 §Commands, 07 §A.2 / §B.7.
- **Deliver, P0. Fill in the facade bodies in this order:**
  1. MovementUtil (81 dependents)
  2. BlockUtil
  3. InvManagerUtil, with every click going through `MultiPlayerGameMode` and its sequence/hashed stacks
  4. PlayerUtil
  5. `RotationService` (plus CorrectMovement support)
  6. CombatUtil and ServerUtil
  7. EntityUtil and MinecraftUtil
  8. trackers (`slotChangeTracker` must actually be created)
- **Then:**
  - The Friend manager (and fix `isFriend`), Bot, Combat, Profile and Sound managers.
  - The **command system** (D13) with all P0/P1 old commands, plus new ones: `.waypoint`, `.friend`, `.profile`, `.toggle`, `.bind`, `.settings`, and `.b <baritone command>` through PathingService.
- **P1:** macros (commands bound to keys), the Discord RPC manager.
- **Done when:** no `TODO(D)` is left in P0 utils, and the command test script passes in-game.

### W1: Pathing & waypoints core
- **Read:** 07 §C (all), §D.2 (one-click Goto), 05 §2 (WaypointsManager).
- **Deliver, P0:**
  1. Vendored Baritone with SHA-256 verification, `compileOnly` + `include` (requested from the integrator in Phase 0, D10).
  2. **`BaritonePathing`** (C5) on the Baritone API, with a version check.
  3. **`FallbackPathing`:** compass and guide arrow plus a straight-line auto-walk.
  4. **First-run Baritone defaults.** `chatControl=false` is mandatory. Route Baritone's chat output into notifications.
  5. **Waypoint v2 model and store** (C6):
     - per server and per world
     - dimension-aware
     - death, logout and portal types
     - migration from the old `waypoints.json`, which has no dimension field
  6. **The Goto orchestrator** (§8).
  7. **World rendering of waypoints and the active path,** through B's 3D API.
  8. **HUD elements:** path progress, ETA, distance, guide arrow (C8).
- **P1:**
  - Cross-dimension leg planning through portal waypoints and Baritone's cached portals.
  - Elytra goto on 26.3.
- **Done when:** clicking Goto on a waypoint 2,000 blocks away (including into unloaded chunks) arrives with no setup in a fresh instance, and the fallback works with Baritone removed.

### W2: Baritone & waypoint screens
- **Read:** 07 §D.1 (screen specs), 04 §2.2 (MapsScreen, MapPanel, WaypointPanel), and C1's widget library.
- **Deliver, P0:**
  1. **The Maps / Waypoints screen,** porting Sigma's MapsScreen and extending it:
     - list with search
     - dimension filter
     - add at current position
     - edit color and icon
     - share coordinates
     - big **Goto** and Stop buttons
  2. **The Baritone Hub:** status, goal, ETA, progress, pause/resume/stop.
  3. **Goto:** by coordinates, waypoint, player, block or direction.
  4. **Mine:** block picker plus quantity.
  5. **Baritone Settings,** auto-generated from Baritone's settings: 254 settings, grouped, searchable.
- **P1:** Follow, Explore & Farm, Build (schematic / Litematica / clear area), and the consent and first-run dialogs.
- **Every screen degrades gracefully without Baritone** (07 §D.1).
- **Done when:** a user can create a waypoint, click it, press Goto and watch progress on the Hub, using only mouse clicks.

### M1: Combat
- **Owns:**
  - Aimbot (Basic, Smooth), AntiBot, AntiKnockback / Velocity (Basic, Legit), AutoClicker, AutoLog
  - BowAimbot, Criticals (Packet, NoGround), HitSounds, InteractRange / Reach
  - KillAura (with sorters, AttackRunnable, AuraESP), NewAura (fold its useful parts into KillAura's modes)
  - Teams, WTap
  - New: AutoWeapon
- **Day-one focus:**
  - KillAura (L) on modern attack packets, with cooldown-aware timing.
  - AntiKnockback, AutoClicker, Teams, AntiBot, AutoLog.
- **Read:** 02 §Combat, 07 §B.1.
- **Drops:** FastBow, Regen, InfiniteAura, KillAuraOG, MinisCriticals.

### M2: Movement
- **Owns:** everything in `module/impl/movement/**`:
  - BlockFly/Scaffold, BoatFly, ClickTP, CorrectMovement, ElytraFly, EntitySpeed, FastLadder
  - Fly (Vanilla/Creative), HighJump, Jesus, LongJump, NoSlow, Phase, SafeWalk
  - Speed (Vanilla/Strafe), Spider, Step, Strafe, TargetStrafe, VClip
- **Also these player-category movement modules:** AutoSprint → **Sprint**, AutoWalk (**smart mode** through PathingService), AntiVoid, Blink, InvMove → GUIMove, NoFall + AutoMLG, Parkour, Sneak, Unstuck (P2), AntiCactus, DebugSpeed.
- **Day-one focus:** Sprint, AutoWalk, **ElytraFly** (L), Fly (vanilla), Step, NoFall, SafeWalk, NoSlow, GUIMove, Jesus.
- **P2:** all the server-specific modes (46 movement modes).
- **Read:** 02 §Movement, 07 §B.3.

### M3: Player & inventory
- **Owns:**
  - AutoArmor, AutoGapple, AutoPotion, AutoSoup, AutoTools → **AutoTool**, AutoTotem
  - ChestStealer, InvManager → InventoryTweaks
  - AutoRespawn, FastEat → FastUse, NoViewReset → NoRotate, XCarry, Derp (P2), FlagDetector (P2)
  - AntiLevitation → NoStatusEffects, PortalGui → Portals
- **New:** **AutoEat**, **AutoReplenish**, Offhand, AutoEXP, AutoFish, AntiAFK, ChestSwap, MiddleClickExtra (including "add waypoint" via C6).
- **Day-one focus:** AutoTotem, AutoEat, AutoReplenish, AutoTool, AutoArmor, ChestStealer, AutoRespawn.
- **Read:** 02 §Player / §Item, 07 §B.2.

### M4: World render
- **Owns:**
  - ESP (Jello Shadow/Sims, Classic Box/2D)
  - ChestESP → **StorageESP**
  - NameTags → **Nametags**
  - Tracers, Search → BlockESP, XRay, Breadcrumbs
  - Projectiles → Trajectories
  - NewChunks (P2; fix the coordinate bug)
- **New, P1:** LightOverlay, LogoutSpots (auto-creates LOGOUT waypoints via C6).
- **Day-one focus:** ESP, StorageESP, Nametags, Tracers.
- **XRay** needs A's Sodium-compat hooks.
- **Read:** 03 §Render, 04 §6.8, 07 §B.4.

### M5: Camera & visuals
- **Owns:**
  - Freecam (P0; click-to-path via PathingService is P1)
  - **NoRender**, merging AntiBlind, NoHurtCam, LowFire and NoServerInfo
  - Fullbright (gamma is clamped on 26.x, so use the night-vision or lightmap approach)
  - CameraNoClip → CameraTweaks, ItemPhysics, Weather / TimeChanger, NameProtect + Streaming, Cape, OldHitting (hand animation)
  - ShulkerInfo → **BetterTooltips** (shulker, echest, map and food previews)
- **New:** **FreeLook**, **Zoom**, and, as P1, the Blur module (reusing B's blur) and BetterTab.
- **Day-one focus:** Freecam, FreeLook, Zoom, NoRender, Fullbright, BetterTooltips.
- **Read:** 03 §Render, 07 §B.4.

### M6: HUD & notifications
- **Owns:**
  - Jello: ActiveMods, TabGUI, Coords, InfoHUD, KeyStrokes, Compass, MiniMap, BrainFreeze, DVDSimulator, MusicParticles (P2), RearView (P2)
  - Classic: ActiveMods, TabGUI, SortBySuffix
  - `NotificationManager` and the alerts
  - `jello/hud/**`, the **HUD editor** (drag, snap, anchors)
  - New elements: armor, inventory, potion timers, player radar, plus a text element with placeholders (P1)
- **Day-one focus:** ActiveMods, TabGUI (with HQ blur), Coords, KeyStrokes, InfoHUD, Compass, notifications, the HUD editor.
- **Gate:** V's HUD scenario captures.
- **Read:** 04 §2.4, §6.8, 03 §GUI, 07 §B.7.

### M7: World & misc automation
- **Owns:**
  - **AutoReconnect** (P0)
  - FastBreak → SpeedMine (fix the reset bug), FastPlace → part of FastUse; coordinate with M3, which owns FastUse
  - Nuker (sphere default, filters)
  - Timer (fix the 0.1 default; uses `GameTimer`)
  - AntiVanish, NickNameDetector, PacketDumper → PacketLogger, FakeForge → ServerSpoof, ChatCleaner → **BetterChat**, PacketEssentials (P2)
  - CakeEater, Murderer, GamePlay modes, Disabler (P2 only; minus the dropped modes), NoteblockPlayer (P2)
- **New, P1:** Notifier, DiscordPresence (uses D's RPC), **StashFinder** (hits become STASH waypoints with Goto), and **Excavator / InfinityMiner** (through PathingService).
- **Read:** 03 §World / §Misc, 07 §B.5–B.6.

---

## 7. Phase 2: Integrate & ship (T+8:30 to T+10:30)

| Step | Owner | Check |
|---|---|---|
| Merge freeze; final rebase of all lanes; `main` green | Integrator | `gradlew build` and `runClient` |
| Compatibility matrix (§10) | V + A | Launch, open the ClickGUI, toggle 10 render modules, fly around for 2 min: no crash, no log errors |
| Visual parity report | V | Gallery plus scenario pass rates; failures listed with heatmaps |
| Config migration | D | A captured old `sigma5/` folder loads: modules, settings, keybinds (by name), profiles, waypoints |
| Baritone flows | W1 + W2 | Goto (near and far), Stop, Mine, Settings; fallback with Baritone removed; user-installed Baritone 1.20.0 takes over from the bundled one |
| Release jar | Integrator | `build/libs/sigma-<ver>.jar` with license notices (Baritone LGPL-3.0 text plus source link, MinecraftAuth LGPL-3.0, discord-ipc MIT) |

---

## 8. Baritone + waypoints: one-click Goto

1. **Entry points:**
   - the waypoints list (Maps screen)
   - the minimap: right-click a marker
   - the ClickGUI waypoint row
   - in-world: look at a waypoint beacon and press the Goto key
   - `.waypoint goto <name>`
   - a keybind for "go to the nearest waypoint"
2. **Goal selection:**
   - `GoalNear(pos, 2)` by default. Baritone treats it as x/z-only while the target chunk is unloaded.
   - `GoalXZ` when the Y coordinate is unknown, for example on imported old waypoints that defaulted to Y = 64.
   - Upgrade to a precise goal once within render distance. (07 §D.2)
3. **Cross-dimension:**
   - Convert coordinates ×8 / ÷8 using `Math.floorDiv` (Meteor's conversion is off by one for negative coordinates).
   - If the waypoint is in another dimension, path to the nearest known PORTAL waypoint (or Baritone's cached portal). On the dimension change, continue automatically.
   - If no portal is known, show a notification explaining why.
4. **Lifecycle:**
   - Arrival on `PathEvent.AT_GOAL`: notify, and optionally beep.
   - On `CALC_FAILED` or stuck detection (no progress for N seconds): retry with backoff, up to 3 times, then notify with a reason.
   - Manual movement keys or taking damage pause the goto; the Hub offers Resume.
   - Stop is always one click away, on the Hub and on the HUD element.
5. **Feedback:** the HUD path element (progress, ETA, distance) and the in-world path line, both in Jello style.
6. **Baritone's own settings:** first-run defaults (07 §D.2). The Settings screen exposes everything, with a "Reset to Sigma defaults" button.
7. **No Baritone** (removed, or wrong Minecraft version, since the nested jar is skipped quietly):
   - The Goto button becomes "Guide": compass strip, guide arrow, optional straight-line auto-walk.
   - A one-line notice explains why.

---

## 9. Visual parity method

Full method in 04 §6.9.

- **References:** captured from a capture fork of the old 1.16 client, in a copy of the upstream snapshot.
  - Pinned: Windows, `scaleFactor` 1, 1920×1080 and 1280×720, GUI scale 2 and 4.
  - Captured 3× each to confirm there's zero noise.
- **Main gate:** the shared **primitive gallery**, whose same source file compiles in both clients. It covers:
  - subpixel offsets
  - radii 1–30, point diameters 2–60
  - alpha thresholds
  - scale and rotation
  - nested scissors
  - every font and size, with shadow and glow
  - shadows and panels
  - gradients and arcs
  - masks
  - blur R = 0…20 and 35
- **Scenario captures:** menus, the ClickGUI open sequence at t = 0…450 ms, settings widgets, TabGUI + HQ blur, ActiveMods, KeyStrokes, Compass, Coords, MiniMap, notifications, and the loading overlay.
- **Pass rule:** inside Sigma-owned masks, ≥ 99.95% of pixels have Δ ≤ 2 and no pixel has Δ > 16.
  - Vanilla-owned regions (items, entities, the vanilla HUD and screens) are masked out and checked by eye.
- **Two reference sets:**
  - the team GPU, used for anti-aliasing calibration
  - Mesa llvmpipe, which is deterministic and suitable for CI. Verify llvmpipe supports smooth points.
- **Known non-identical areas** are a product decision (04 §6.6):
  - item and entity art (26.x assets)
  - vanilla screens opened from Sigma menus (26.x look)
  - The plan **accepts 26.x vanilla visuals**. The alternative is shipping 1.16 widget textures as a built-in resource pack, a P2 option.

---

## 10. Test matrix

| Area | How |
|---|---|
| Event semantics | A's debug overlay, plus scripted checks in a test world (01 §2) |
| Modules | Each lane adds rows to `docs/TEST_MATRIX.md`: toggles without an exception, core behavior works in a singleplayer test world, settings persist, keybind works. Packet-level modules are also checked on a **local vanilla 26.3 server** in offline mode. |
| P2 anticheat modes | Compile and toggle-safe only. Servers aren't tested on day one. |
| Visual | V gallery and scenarios (§9) |
| Compat (launch + 2-min soak) | <ul><li>Fabric API only</li><li>+ Sodium `mc26.3-0.9.4` + Iris `1.12.3+26.3` + Lithium `mc26.3-0.26.6` + ImmediatelyFast `1.17.1+26.3`</li><li>+ Mod Menu `21.0.3`</li><li>+ ViaFabricPlus `5.1.4`</li><li>Baritone bundled vs. user-installed 1.20.0</li><li>OpenGL vs. Vulkan backend</li></ul> |
| Automated | <ul><li>JUnit for pure logic: event bus, config migration, waypoint coordinate math (`floorDiv`), setting parsing, command parsing</li><li>Fabric client game tests for scripted screen opens and screenshots, if available in 0.169.0+26.3 (verify)</li></ul> |

---

## 11. Risks

| Risk | Likelihood / impact | Mitigation |
|---|---|---|
| Render API differences between 26.3 and the 26.4-based research notes | High / M | Ground truth is the 26.3 genSources (§4.4 rule 9); churn stays inside `compat/` |
| Anti-aliasing calibration (smooth points, lines, polygons) takes longer than a day | High / M (look only) | Ship the analytic fit on day one; finish LUT calibration on day 2; the gallery report tracks the gap |
| `EventMotion`/`EventMove` semantics are subtly wrong, breaking about 90 modules | M / H | A delivers these first, with scripted tests; module lanes report anomalies through `CONTRACT_CHANGES.md` |
| Merge conflicts across 15 lanes | M / M | Single owner per path, stubs pre-registered, per-lane mixin configs, frozen shared files, 90-minute checkpoints |
| Font bitmaps differ between JDK 17 and 25 | M / M | V dumps the atlases; B ships baked atlases if any byte differs |
| Baritone's API changes in its 26.4 port | M / L | All Baritone code sits behind `PathingService`; only `jello.pathing.baritone` changes |
| Sodium or Lithium replace hooked code paths (XRay, collision events) | H / M | Plugin-gated compat mixins (A, P1); test with and without |
| Unmapped generated names slow porting | M / M | Shared names are renamed in Phase 0; the optional remapped reference tree; Linkie lookups |
| Day-one scope is too large | M / M | P0 first, everywhere; `@InDevelopment` keeps the build shippable; the 10-lane fallback (§4.2) |

---

## 12. Day-one Definition of Done

- [ ] The mod launches on MC 26.3 with Fabric API, with no other mods, and with Sodium + Iris + Lithium + Mod Menu.
- [ ] Mode select, the Jello and Classic main menus, the ClickGUIs, TabGUIs, ActiveMods and notifications pass the visual comparator. Any anti-aliasing calibration gaps are listed.
- [ ] Every P0 module works in singleplayer, and every P1 module either works or is `@InDevelopment`. None crashes on toggle.
- [ ] Waypoints: create, edit and delete; dimension-aware; rendered in the world and on the minimap; **one-click Goto works with bundled Baritone**; the fallback works without it.
- [ ] The Baritone Hub, Goto, Mine and Settings screens work.
- [ ] The HUD editor, commands, friends, profiles and keybinds work. Old `sigma5/` configs migrate.
- [ ] A release jar with license notices is in `build/libs`.

**Day 2+ backlog:**
- P1 leftovers, then P2 modules.
- Anti-aliasing LUT calibration.
- RearView, the music player and the minigames.
- Alt-manager polish.
- The 1.16 widget resource pack (optional).
- The **26.4 bump** when official Baritone ships: re-verify `compat/` and `pathing/`.

---

## 13. Prerequisites & launch checklist

1. **Install JDK 25** (Temurin 25). Only JDK 11, 17 and 21 are installed today. Keep JDK 17 for V's old-client build.
2. **Export the upstream snapshot** with `git archive f07acc6b` into `D:\Projects\SigmaRebase-upstream`. It's read-only, and your `SigmaRebase` checkout is untouched.
3. **`git init`** `D:\Projects\SigmaRemade`, with the initial commit holding `docs/` and this plan. Lanes commit only to local `lane/*` branches, and nothing is pushed.
4. **Launch wave 1** (F1, F2, F3, F4, V) as five sessions, each in its own worktree. **At T+1:00, launch wave 2** (C2, W1, W2, M1–M7). This session stays the integrator.
5. **Optional:** IntelliJ 2025.3+ with the Minecraft Development plugin, for browsing mixin targets.

## Appendix: research index

| Doc | Content |
|---|---|
| `docs/research/01-hooks-and-events.md` | Event bus, 46 events, 58 dispatch sites, non-event hooks, modern mixin targets |
| `docs/research/02-modules-combat-movement-player-item.md` | Module API; 61 modules / 102 modes with difficulty and tiers; shared utilities; module→hook map; upstream bugs |
| `docs/research/03-modules-render-world-misc-gui.md` | Render, world, misc and GUI modules and commands with tiers; required render primitives; bugs |
| `docs/research/04-gui-and-rendering.md` | GUI framework (174 files / 17.5k lines), primitives, fonts, assets, compat-backend design, visual regression |
| `docs/research/05-infrastructure-and-libs.md` | Bootstrap, config schema, managers, utilities, libraries (drop / replace / bundle), unmapped-name counts |
| `docs/research/06-platform-mc26-fabric.md` | 26.x versions, toolchain, rendering timeline, Fabric API events, input/packet changes, account switching, compatibility, MCP→Mojang mapping route |
| `docs/research/07-meteor-parity-and-baritone.md` | Meteor's 169 modules, gap matrix, Baritone API and availability, screen designs, one-click Goto |
