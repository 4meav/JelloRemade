# Lane M7 (world & misc automation): needs from other lanes

Prep drafts in `prep/m7/src/main/java/...` mirror their final `src/` paths. They type-check with `javac` against
`main@59424fc`, with two scratch stubs:
- `RenderUtil.render3DColoredBox` (see B below)
- `Module.addLegacyName` (CR-1, approved, F1 is adding it)

At contracts-v1 they replace F3's stub files with the same class names.

## Drafted (P0 / day one)

| File (= F3 stub) | Display name (legacy name) | What changed vs upstream |
|---|---|---|
| `misc/AutoReconnect` | AutoReconnect | <ul><li>Remembers the last server on every `ConnectScreen.startConnecting`, so failed connects are retried too.</li><li>New `Delay` setting (default 5 s; 0 = old instant reconnect).</li><li>Countdown runs on Fabric screen events.</li><li>Static hooks for C2's button.</li></ul> |
| `world/FastBreak` | SpeedMine (FastBreak) | <ul><li>Reset bug fixed: progress goes to 1.0 at `Break at` (0.7) and is never zeroed.</li><li>New `No delay` setting.</li><li>Gated to survival instead of refusing enable (upstream NPE'd with no world).</li></ul> |
| `world/Nuker` | Nuker | <ul><li>Breaks through `MultiPlayerGameMode` (sequence numbers).</li><li>Radius is `Range` (upstream: `Range/2`), clamped to `blockInteractionRange`.</li><li>New: `Shape` Sphere/Cube/Flatten; `Filter` + `Blocks` block list (was unused); `Max per tick` caps creative and One hit.</li><li>Targets are taken top-down, then nearest.</li><li>Survival actually finishes non-instant blocks now (see `MinecraftMixin`).</li></ul> |
| `world/Timer` | Timer | <ul><li>Default is 2.0 (upstream 0.1 = slow motion); a saved 0.1 is migrated to 2.0 on load.</li><li>Goes through `GameTimer`.</li></ul> |
| `misc/ChatCleaner` | BetterChat (ChatCleaner) | <ul><li>Same spam lists, now on Fabric `ClientReceiveMessageEvents.ALLOW_CHAT/ALLOW_GAME` (main thread, decorated text).</li><li>Action-bar messages are never hidden.</li><li>New `Spam filter` toggle.</li></ul> |
| `misc/PacketDumper` | PacketLogger (Packet dumper) | <ul><li>The file opens on enable and closes on disable (upstream truncated it on every launch and never closed it).</li><li>Record and bundle aware; synchronized (netty + main threads).</li><li>New `Outgoing` / `Incoming` / `Filter` settings.</li></ul> |
| `misc/FakeForge` | ServerSpoof (FakeForge) | <ul><li>Spoofs only the `BrandPayload` sent to the server, not `ClientBrandRetriever` (crash reports and F3 stay honest).</li><li>A blank setting falls back to the real brand.</li></ul> |

Meteor display names with the old names as legacy names (CR-1), so `sigma5/` configs and keybinds still load (D14).

## Drafted (P1)
| File | Notes |
|---|---|
| `world/AntiVanish` | <ul><li>Rewritten: `UPDATE_LATENCY` for a UUID with no `PlayerInfo` → "A player is vanished !".</li><li>Checked on the client thread (upstream read the player map on Netty).</li><li>"no longer Vanished" when the player reappears.</li><li>Resets on world change.</li></ul> |
| `misc/NickNameDetector` | Each player reported once per world (upstream: every tick). TODO(merge): `botManager.isBot` once D wires BotManager into `Client`. |
| `world/StashFinder` (new) | <ul><li>Fabric `ClientChunkEvents.CHUNK_LOAD`, counting storage block entities against a `Storage blocks` list.</li><li>A chunk at or above `Minimum` becomes a STASH waypoint (`WaypointIcons.STASH`) plus a notification.</li><li>No duplicate if a STASH waypoint is already in that chunk.</li><li>Verify in runClient that block entities are present at CHUNK_LOAD.</li></ul> |
| `misc/Notifier` (new) | <ul><li>Visual range, totem pops, join/leave.</li><li>The notification title is the player name, because C7 merges equal titles.</li></ul> |
| `world/InfinityMiner` (new) | <ul><li>`PathingService.mine(blocks, 0)`, polled every second.</li><li>`When full`: Go home (goTo the enable position) / Disable / Keep mining.</li><li>Restarts up to 3 times; stops on world change.</li><li>Refused with the service's reason without Baritone.</li></ul> |

Not drafted yet: Excavator (waits for CR-2, plus a two-corner selection UX), DiscordPresence (waits for D's RPC manager), and all P2.

## Events (contract C1, lane A fires them)
- `EventUpdate`: FastBreak, Timer. It must fire at `LocalPlayer.tick` HEAD, which is after `Minecraft.continueAttack` in the same client tick. FastBreak relies on that order.
- `EventMotion` (pre): Nuker writes yaw and pitch, and they must reach the move packet.
- `EventRender3D`: Nuker target box.
- `EventSendPacket` / `EventReceivePacket`: PacketDumper. Bundles are handled either way, whether A fires one event per bundle or one per sub-packet.
- `EventKeyPress(0, false, pos)`: **fired by** Nuker, synthetic, as upstream, so M3's AutoTool can switch tools.

Fabric API used directly (registered once, gated on `isEnabled()`):
- `ScreenEvents.AFTER_INIT` / `afterTick(screen)` / `remove(screen)`
- `ClientPlayConnectionEvents.JOIN`
- `ClientLifecycleEvents.CLIENT_STOPPING`
- `ClientReceiveMessageEvents.ALLOW_CHAT` / `ALLOW_GAME`

## Facades and managers
| Call | Owner | Status on main |
|---|---|---|
| `Client.getModule(Class)`, `Client.file` | F1/A | present |
| `MinecraftUtil.addChatMessage(String)` | D | works |
| `GameTimer.setSpeed/reset` + A's `DeltaTracker.Timer` mixin | D + A | facade present; **mixin needed for Timer to do anything** |
| `RotationService.getRotationsToVector(Vec3) → Rotation` | D | `TODO(D)`: **Nuker throws until D fills it** |
| `RenderUtil.applyAlpha(int, float)` | B | present |
| `RenderUtil.render3DColoredBox(AABB cameraRelative, int argb)`, depth test off, inside `EventRender3D` | B | **missing.** On B's day-one list with the verbatim `BoundingBox` signature; AABB camera-relative overload requested from F2. If only `BoundingBox` arrives, Nuker adapts at move-in. |
| `ClientColors.MID_GREY` | B | present |
| `NotificationManager.send(title, msg[, ms])` | M6 | present (AntiVanish, StashFinder, Notifier, InfinityMiner) |
| Discord RPC manager | D (P1) | not yet (DiscordPresence) |

## Pathing / waypoints (C5 / C6, W1)
- **StashFinder (P1):**
  - Each hit becomes `WaypointStore.current().add(Waypoint.create(name, pos, dim, color, icon, Waypoint.Type.STASH))` plus a notification.
  - Goto is `PathingService.get().goTo(waypoint, GotoOptions.defaults(name))`, from the Maps screen (W2) or `.waypoint goto`.
  - Needs a STASH icon key in `WaypointIcons` (W1/W2).
- **InfinityMiner (P1):**
  - `PathingService.get().mine(blocks, 0)`, polled with `status()` / `addListener`.
  - When the inventory is full, `goTo` a "home" waypoint (or the start position), then resume.
  - `stop()` on disable.
- **Excavator (P1):** needs `clearArea`. See CR-2.

## Mixins (`sigma.misc.mixins.json`)
- **In `src/` now** (compile against MC only, build green): `DisconnectedScreenAccessor` (`parent`, `details`) and `MultiPlayerGameModeAccessor` (`destroyProgress`, `destroyDelay`, `destroyBlockPos`). Methods are prefixed `sigmaMisc$` so they can't clash with other lanes' accessors.
- **In prep** (they call module classes):
  - `ConnectScreenMixin`: HEAD of static `startConnecting`.
  - `ClientHandshakePacketListenerImplMixin`: `@ModifyArg` on `new BrandPayload(String)` in `handleLoginFinished`.
  - `MinecraftMixin`: `@WrapOperation` on `stopDestroyBlock()` in `continueAttack`, skipped while Nuker holds a break.
  - Other lanes wrapping `Minecraft.continueAttack` chain fine.
- **P1:** a `ChatComponent.addMessage` mixin for timestamps, "(x2)" stacking and coordinate links.

## Contract change requests
- **CR-1 (C2 module API, F1 → A): legacy display names.** APPROVED (integrator, 2026-12-11); F1 is adding it before the freeze.
  - What:
    - `protected void addLegacyName(String)` and `public List<String> getLegacyNames()` on `Module`.
    - `ModuleManager.load` and `getModuleByName` fall back to legacy names.
    - So does `KeyManager.load`'s module lookup.
  - Why: the plan renames modules (FastBreak→SpeedMine, Packet dumper→PacketLogger, FakeForge→ServerSpoof, ChatCleaner→BetterChat; other lanes: AutoSprint→Sprint, InvMove→GUIMove, ChestESP→StorageESP, AutoTools→AutoTool...). With exact-name matching (D14), a rename drops the user's config and keybind.
  - M7 drafts already call `addLegacyName(...)`.
- **CR-2 (C5, W1):** accepted as CR-W1-3; F3 adds `clearArea` to C5.
  - What: `boolean clearArea(BlockPos corner1, BlockPos corner2)`, backed by Baritone `BuilderProcess.clearArea`. `Unavailable` returns false.
  - Why: Excavator (P1). `mine()` can't express "dig out this box".

## Coordination
- **C2:** AutoReconnect split confirmed by C2 (`mixin.menus.DisconnectedScreenMixin`: button in `init`, label and `active` refreshed in `tick()`). Fabric's `afterTick` fires at the `screen.tick()` call site, so C2's override can't stop M7's countdown. C2 uses a stand-in, plus its own temporary `ConnectScreenMixin`, until AutoReconnect is on main; then C2 switches to M7's hooks and deletes that mixin. Tell C2 when it lands.
  - C2 adds the button to `DisconnectedScreen`.
  - It calls `AutoReconnect.showReconnectButton()`, `canReconnect()`, `getReconnectButtonLabel()` and `reconnect(DisconnectedScreen)`.
  - M7 owns the capture, the countdown and the accessors.
- **M3:** FastPlace becomes part of FastUse (M3).
  - Proposal: M3 implements the "Reduce Delay" behaviour (`Minecraft.rightClickDelay`) in FastUse.
  - The `world/FastPlace` stub goes to M3, which can keep it as a thin alias, or drop it once CR-1 can map "FastPlace" → FastUse.
- **Ownership (confirmed by the integrator; F3 is updating `docs/MODULE_OWNERSHIP.md`):** these `world/`/`misc/` stubs go to other lanes:
  - AntiCactus, DebugSpeed, Unstuck → M2
  - Weather → M5
  - AntiLevitation, PortalGui, FastPlace → M3 (M3 folds FastPlace's "Reduce Delay" into FastUse and takes the stub)
  - NewChunks → M4

  M7 keeps AutoReconnect, FastBreak, Nuker, Timer, ChatCleaner, PacketDumper, FakeForge, AntiVanish, NickNameDetector, PacketEssentials, CakeEater, Murderer, GamePlay (+ modes), NoteblockPlayer, Disabler (+ P2 modes).
- **New P1 stubs:** F3 is adding StashFinder, Notifier, InfinityMiner, Excavator and DiscordPresence to its stub hand-in. Any still missing at contracts-v1 go to the integrator as a list, and D adds the registry lines. M7 never edits `ModuleRegistry`.

## Next (P1 order after day one)
1. P1 drafts above: runClient check (StashFinder's CHUNK_LOAD timing)
2. Excavator (CR-2)
3. DiscordPresence (D's RPC)
4. BetterChat P1 extensions

P2: PacketEssentials (safe subset only), CakeEater, Murderer (PlayerFaceRenderer, no HTTP), GamePlay modes (minus Mineplex), NoteblockPlayer, Disabler (minus TP, Miniblox Desync, VerusTest).
