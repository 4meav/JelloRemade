# Contract change requests

Append requests here (lane, contract, what, why, proposed signature). The contract owner implements; the integrator merges before the next checkpoint. See MIGRATION_PLAN.md section 4.5.

## Corrections recorded by the integrator (2026-12-11)
- Old waypoints live at `jello/maps/<local|server>/waypoints.json`, not `sigma5/waypoints.json` (F3).
- 26.3 inventory clicks go through `ContainerInput` + `MultiPlayerGameMode.handleContainerInput`; research docs 02/05 still say `handleInventoryMouseClick` (F3).
- C5/C6 follow W2's proposal (F3 @399e6ba): `PathingService` adds `backendName`, `unavailableReason`, `goToBlock`, `forceStop`, `recentGoals`, `settings()`; `WaypointStore` is an interface, plus `WaypointIcons`.
- Ownership: `jello/gui/impl/others/ChatUtil.java` moved from C2 to F4/C1 (widget TextField needs it).
- `NotificationManager`: F3's facade (extends `managers.data.Manager`) won over F1's placeholder; M6 owns it after the freeze.

## M7 requests (2026-12-11)
- **CR-1, C2 module API (F1 → A): legacy display names.** Approved and implemented before contracts-v1. `Module.addLegacyName(String)` / `getLegacyNames()`; `ModuleManager.load`, `getModuleByName` and `KeyManager.load` fall back to legacy names. Why: renamed modules (FastBreak→SpeedMine, Packet dumper→PacketLogger, FakeForge→ServerSpoof, ChatCleaner→BetterChat, and other lanes' renames) would otherwise drop the user's config and keybind under exact-name matching (D14).
- **CR-2, C5 `PathingService` (W1):** `clearArea(BlockPos corner1, BlockPos corner2)` (Baritone `BuilderProcess.clearArea`) for Excavator. Accepted as CR-W1-3, in C5 at contracts-v1.

## W2-1: C5/C6 surface the Baritone and waypoint screens need (W2 → F3 drafts, W1 implements) — DONE (adopted by F3; accessor `PathingService.get()` / `WaypointStore.current()`; helpers moved to W2)
- **Who:** lane W2 (Baritone & waypoint screens).
- **What:** the exact interfaces W2 codes against are in `prep/w2/proposed-contract/` on branch `claude/lane-w2-8d2a69` (copy in the shared notes folder, `W2-contract-proposal/`). They keep the plan's C5/C6 sketch and add:
  - `PathingService`: `backendName()`, `unavailableReason()`, `goToBlock(Block, GotoOptions)`, `forceStop()`, `recentGoals()`, `settings() → PathingSettings` (nullable), `removeListener`.
  - `PathStatus` record: state (incl. GUIDING), process, goal text, goalPos/dim, etaTicks, segmentTicks, distance, progress, pathLength/pathIndex, leg/legs, message, startedAtMs; `PathStatus.IDLE`.
  - `GotoOptions` record (precision EXACT/NEAR/XZ_ONLY, nearRadius, walkOnly, elytra, label); `GotoHandle{accepted, failureReason, cancel}`; `PathListener(previous, current)`.
  - `PathingSettings` (NEW): Baritone settings wrapped as `Entry{name, group, kind, description, value, defaultValue, set, setFromString, valueAsString, reset, range}` + `save()`, `resetToSigmaDefaults()`, 9 topic groups.
  - `WaypointStore`: `reorder(List<UUID>)`, `contextName()`, `currentDimension()`, `removeListener`. `Waypoint` record unchanged, plus `with*` helpers. `WaypointIcons` key constants.
- **Why:** D10 keeps every `baritone.*` import inside `jello.pathing.baritone`, so the Settings screen needs a wrapper; the Hub needs ETA/progress/segment fields in one snapshot; the Maps list is drag-reorderable and shows the server/world name.
- **Also requested (ownership, not a contract):** the old Maps-only helpers move from F4/C1 to W2: `gui/impl/jello/ingame/options/{WaypointList,Waypoint}.java`, `ingame/buttons/Waypoint.java`, `ingame/panels/others/{BadgeSelect,Class774,Waypoint}.java`, `gui/base/elements/impl/maps/{MapFrame,Zoom}.java`, `gui/base/interfaces/{Class9514,Class9693}.java`. Only MapsScreen/MapPanel/WaypointPanel use them (upstream grep). Waypoint2 and Chunk stay with F4 (W1's manager uses them).
- **Accessor:** W2 reaches the service through one private helper; please name the accessor (e.g. `Client.getInstance().pathing` / `.waypoints`, or `PathingService.get()`).

## W2-2: register the Baritone Hub as a Jello screen (W2 → F4, GuiManager)
- **Who:** lane W2. **Contract:** GuiManager's Jello screen registry (F4).
- **What:** two lines in `GuiManager.registerJello()`, next to MapsHolder:
  `replacementScreens.put(BaritoneHubHolder.class, "com.mentalfrostbyte.jello.gui.impl.jello.baritone.hub.BaritoneHubScreen");`
  `screenToScreenName.put(BaritoneHubHolder.class, "Baritone Hub");`
  The holder is `com.mentalfrostbyte.jello.gui.impl.jello.baritone.BaritoneHubHolder` (W2-owned, on branch `claude/lane-w2-8d2a69`).
- **Why:** `registerReplacement` entries are wiped when `syncScreenSet` re-runs `registerJello()` (it clears the map), so W2 cannot register from its own code. With the entry, the Keybind Manager can bind "Baritone Hub" and Spotlight can open it. Until then the Hub opens from Maps ("Hub ›").

## W2-3: default key for the Baritone Hub (W2 → F1/A, KeyManager)
- **Who:** lane W2. **Contract:** KeyManager defaults (F1/A).
- **What:** on a fresh config, also bind `key.keyboard.b` → screen "Baritone Hub" (next to Right Shift → Click GUI). Needs W2-2.
- **Why:** the Phase 1 card is mouse-only after one key. B is not a default vanilla binding as far as W2 knows (narrator is Ctrl+B); please check it against 26.3 Options before taking it.

## W2-4: dev-only W2 harness (W2, approved by the integrator 2026-12-11) — TODO(release-remove) at the Phase 2 freeze
- **What:** one line in `fabric.mod.json` → `{ "config": "sigma.w2dev.mixins.json", "environment": "client" }`, plus W2-owned `mixin/w2dev/**` (a `Minecraft.tick` TAIL hook and `W2DevHarness`).
- **Why:** desktop clicks are unsafe with several lanes' clients open, so the harness plays the Phase 1 card with real `MouseHandler` events and saves PNGs to `progress\w2\`.
- **Inert unless** the env var `SIGMA_W2_TEST` is set. Its worlds are `run/saves/w2dev-*` and the next run deletes them.
- **Remove:** the `fabric.mod.json` line, `sigma.w2dev.mixins.json` and `src/main/java/com/mentalfrostbyte/mixin/w2dev/`.

## M4 (world render), 2026-12-11
Full detail of R1-R5 is in the shared note `M4-render-needs.md`. R1-R4 landed (main @b53d8e4); M4 calls `RenderUtil`
directly and the temporary `PendingRender` is deleted. R5 (`drawItem`) is still open.
- **C3, lane B. R1:** world mode for `EventRender3D`, so ported GL 1.x module bodies draw in the level (day one).
- **C3, lane B. R2:** `RenderUtil.renderWireframeBox(BoundingBox, int)` (width 2.8), `renderWireframeBox(BoundingBox, float, int)`, `render3DColoredBox(BoundingBox, int)`, verbatim (day one).
- **C3, lane B. R3:** `RenderUtil.method11477(Class2329)` verbatim (F2's deferred list), with world-mode stencil emulation for `method11476/7/8`. `Class2329` is M4's (`module/impl/render/jello/esp/util/Class2329`, field15940 = EQUAL, field15941 = NOTEQUAL, `glFunc()` gives 514/517). It lands on main with M4's first hand-in, so B can compile against it.
- **C3, lane B. R4, new member:** `RenderUtil.useEntityOutlineMask(Class2329)`, called in place of `method11476()` + `method11477(..)`. It tests against the vanilla entity outline target (silhouettes of glowing entities after the main pass) and ends with `method11478()`. M4 makes the chosen players glow with its own `mixin.worldrender.EntityRendererMixin`. Used by Jello "Shadow" ESP.
- **C3, lane B. R5 (P1):** `RenderUtil.drawItem(ItemStack, int, int, int, int)` inside a world-mode billboard (Nametags). Batching for thousands of world boxes (BlockESP, LightOverlay).
- **Hooks, lane A:**
  - `EventRender3D` bridge at the end of the main level pass. Every M4 module needs it.
  - `EventRenderBlocks` fired per face from `ModelBlockRenderer.shouldRenderFace` (private on 26.3), plus the plugin-gated Sodium equivalent (face culling and Sodium's occlusion culling) for XRay.
  - `EventRenderNameTag` for every entity that has a name tag (Nametags cancels it for players and owned mobs).
  - `EventRender2DCustom` (2D ESP).
  - XRay itself flips `Minecraft.smartCull` and calls `levelExtractor.allChanged()`; no hook is needed for that.
- **Settings:** BlockESP's "Blocks" is now a `BlockListSetting` (upstream: `BooleanListSetting`). The saved JSON is the same list of block ids, so old configs load. The ClickGUI needs a `BLOCK_LIST` editor (F4/C1); XRay uses one too.
- **CR-M4-1 (hooks, lane A): move the `EventRenderBlocks` hook to `Block.shouldRenderFace(BlockState, BlockState, Direction)`.** With Fabric API, Indigo's `AltModelBlockRendererImpl` builds chunk sections. It calls that static method directly and never reaches the current HEAD hook on `ModelBlockRenderer.shouldRenderFace`, so the event fired 0 times across chunk rebuilds in the M4 self-test. Vanilla's `ModelBlockRenderer.shouldRenderFace` also ends in `Block.shouldRenderFace` (after its `!cull` early return), so one HEAD hook there covers both renderers. Drop the old hook; keeping both would fire twice per face. Verified locally with a temporary mixin (not committed): about 33.4M faces hidden, ores and block entities kept. Code is in the shared note `M4-xray-hook.md`. XRay stays `@InDevelopment` until this lands. The Sodium equivalent is still open.
- **CR-M4-2 (render-compat, lane B): honour `GL_CULL_FACE` in world mode, on at the start of every world frame.**
  - **Problem.** During `EventRender3D`, 1.16 had back-face culling on: vanilla's resting state is cull back, front CCW, and nothing on that path turns it off when it isn't raining. World mode ignores `GL_CULL_FACE`; only the GUI path culls (`GlState.emitTriangle` → `backFacing`). `RenderUtil.render3DColoredBox` lists every face twice, once per winding (48 vertices). So a 1.16 box shows four layers where 1.16 showed two.
  - **Measured** against Lane V's old-client references (jello-esp, 1280x720 s2), ChestESP "Box" fill at α 0.14 on the chest front:
    - 1.16: effective α 0.256. Two layers would give 0.260.
    - Port: 0.446. Four layers would give 0.453.
  - **Ask:**
    - In `GlState.beginWorldFrame`, set `cullFace = true`.
    - In world mode, drop back-facing filled primitives (triangles, quads, strips, fans, polygons) while it is on. Use GL's window-space test: front = CCW with y up, i.e. after projection and the viewport.
    - Never cull lines or points, including the quads `GlWorld.line` makes for wide lines.
    - `glDisable(GL_CULL_FACE)` turns culling off as in 1.16, and `RenderSystem116` already tracks it.
  - **Also affected,** since they use the same boxes: Search, Projectiles' hit box, StorageESP and Box Outline, and the new M4 boxes (HoleESP, VoidESP, LightOverlay, TunnelESP, ItemESP, LogoutSpots, BlockSelection, BreakIndicators). Their fills get lighter, matching the 1.16 ChestESP fill they were styled after. M4 re-verifies after it lands; no M4 code change is needed.
- **CR-M4-3 (registry + a note for lane W2), 2026-12-13: the Jello HUD elements (`docs/HUD_ELEMENTS.md`).**
  - **ModuleRegistry** (frozen; changed for the integrator's task):
    - The JELLO block gets three modules after AntiCrash, from `gui.jello.hud.`: DangerRadar, TargetCard and
      DurabilityHalo.
    - `createLegit` gets the two Legit-safe ones after TabGUI: TargetCard and DurabilityHalo. DangerRadar is left out
      because it shows mobs and players through walls.
    - All three are off by default, so the HUD's static shots are unchanged. Lane V's capture filter keeps the ClickGUI
      and TabGUI rows to the 1.16 ones.
    - `ModuleRegistryTest`'s Jello count goes from `shared + 21` to `shared + 24`. M4 did not edit the test, since it is
      frozen.
  - **HUD.**
    - Each module registers its own C8 element in its constructor. The ids are `jello.danger-radar`,
      `jello.target-card` and `jello.durability-halo`.
    - Sizes are design units times `JelloHud.scale()`, which returns 1 today. **F2's Jello UI scale plugs in there**
      (one method).
  - **For W2 (chain triggers).** No chain code was changed.
    - `DangerRadar.currentThreats()` returns this tick's threats, most urgent first. It is empty while Danger Radar is
      off.
    - `DangerRadar.currentThreat(ThreatType)` returns the most urgent threat of one type.
    - A `Threat` has:
      - `type()`: MOB, CREEPER, PLAYER, PROJECTILE, LAVA, DROP or LOW_HEALTH;
      - `urgency()`, from 0 to 1 (0.85 and up is urgent);
      - `urgent()`, which is true for a fusing creeper or a projectile on its way (drawn red);
      - `distance()`, `position()` (null for LOW_HEALTH) and `name()`.
    - Suggested trigger: `ChainTrigger.Kind.DANGER` with the threat type as its amount. It would fire when
      `currentThreat(type)` becomes non-null (or urgent), like the other edge-triggered kinds.
    - The scan runs on the client thread and is updated on `EventUpdate`.
- **CR-M4-4 (registry), 2026-12-13: the spawn-proofing view (`docs/HUD_ELEMENTS.md`).**
  - **ModuleRegistry** (frozen; changed for the integrator's task): `gui.jello.hud.SpawnProofing` goes after
    DurabilityHalo in the JELLO block and in `createLegit`. It is Legit-safe (it reads the client's blocks and light and
    sends nothing) and off by default.
  - `ModuleRegistryTest`'s Jello count goes from `shared + 24` (CR-M4-3) to `shared + 25`. M4 did not edit the test.
  - **New mixin, in M4's own config** (`sigma.worldrender.mixins.json`): `LevelExtractorSectionDirtyMixin`, at the head
    of the private `LevelExtractor.setSectionDirty(int, int, int, boolean)`. It only forwards the section to
    `SpawnProofing.markDirty`, which does nothing while the view is off. No event or render-compat change.
- **Note for lane M6 (no contract change), 2026-12-13: M4's Jello HUD elements read `HudLayoutStore`.** `JelloHudElement`
  calls `HudLayoutStore.get(this).resolveX/resolveY` with `HudState.width/height`, as the HUD pass does. It uses this to
  move its drawing back on screen when a layout made in a larger window would hang off a smaller one. That is the
  durability halo bug from the integrator's 854x480 pass. It only reads M6's classes, edits none, and is the one place
  M4 uses M6-internal API. Clamping in `SigmaHudPass` itself would fix every element and make this unnecessary.

## Lane M3 (player & inventory modules), 2026-12-11
Details: `prep/m3/NEEDS.md` on branch `claude/lane-m3-4d42d0`.
- **CR-M3-2: `EventStopUseItem` semantics (C1; owner A). Confirmation only, no signature change.** It must fire from
  `MultiPlayerGameMode.releaseUsingItem` (vanilla `Minecraft.handleKeybinds` calls that when use is not held), and
  cancelling it must keep the item in use. AutoEat eats via `gameMode.useItem` without holding the use key (holding the key
  would auto-click blocks) and cancels this event while it eats.
- **CR-M3-3: FastPlace into FastUse (registry; decided by the integrator 2026-12-11; no registry change).** FastUse
  (class `player/FastEat`, legacy name "FastEat") gains FastPlace's "Reduce Delay". Old FastPlace configs do not map 1:1:
  its enabled state and keybind would also turn on fast eating. So FastUse does not take the legacy name "FastPlace", and
  `world/FastPlace` stays registered as an `@InDevelopment` stub (now M3's). Update 2026-12-13: FastPlace is ported;
  FastEat's "Fast Place" calls `FastPlace.placeFaster`, which changes the delay once per tick when both are on.
- **CR-M3-4: tests that build modules must bootstrap Minecraft (test harness; owner F3/A).** `ItemListSetting` (and the
  block/entity variants) read `BuiltInRegistries` in a module's constructor, so `ModuleRegistryTest` throws
  `ExceptionInInitializerError` ("Not bootstrapped") for the first module with registry-list defaults (M3: AutoEat's
  "Blacklist"). Fix, verified locally (all 5 registry tests run, about 0.1 s):
  `@BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }` in
  `ModuleRegistryTest` (and `ModuleManagerConfigTest` if it builds real modules). Alternative: lazy
  `Supplier<List<T>>` defaults in `RegistryListSetting`.
  **Landed on main @7968ae1** (bootstrap in @BeforeAll; everyStubIsInDevelopment replaced by modeNamesAreUnique).
  Also, `everyStubIsInDevelopment` fails as soon as a lane lands a real module. It needs a Phase 1 shape, e.g. assert
  `@InDevelopment` only on classes still listed as stubs, or drop it.

## CR-W1-1: Baritone dependency (W1 → integrator, build.gradle) — 2026-12-11
- **What:** vendored official `libs/baritone-api-fabric-1.20.0.jar` (unmodified, SHA-256 `49adfc06…cbca6`, LGPL-3.0; see `libs/README.md`), as `compileOnly` + `include` (jar-in-jar) + `localRuntime` (dev runs), a SHA-256 check before `compileJava`, and the license texts in the release jar's `META-INF/licenses/`.
- **Why:** MIGRATION_PLAN D10 and the W1 card: one-click Goto must work with zero setup.
- **Tested** on lane-w1 with `gradlew build` (Loom 1.19.7): the nested jar is byte-identical, `-PnoBaritone` drops it from `runtimeClasspath`, and a wrong hash fails the build. `include files(...)` does **not** work in Loom 1.19 ("not a module component"), hence the `flatDir` repository.
- **Patch** (`git apply`-able copy in the shared notes folder: `W1-baritone-build.patch`):

```diff
diff --git a/build.gradle b/build.gradle
index aa722bb..c671866 100644
--- a/build.gradle
+++ b/build.gradle
@@ -9,8 +9,25 @@ base {
 
 repositories {
 	// Mod/library mavens are added here by the integrator when a lane requests a dependency.
+	// W1: vendored jars in libs/ (Baritone). Resolved as module components so Loom can nest them.
+	flatDir { dirs 'libs' }
 }
 
+// W1: vendored Baritone, checked against libs/*.sha256 before compiling.
+def baritoneJar = file('libs/baritone-api-fabric-1.20.0.jar')
+def baritoneSha = file('libs/baritone-api-fabric-1.20.0.jar.sha256')
+def verifyVendoredLibs = tasks.register('verifyVendoredLibs') {
+	inputs.files(baritoneJar, baritoneSha)
+	doLast {
+		def expected = baritoneSha.text.trim().split(/\s+/)[0].toLowerCase()
+		def actual = java.security.MessageDigest.getInstance('SHA-256').digest(baritoneJar.bytes).encodeHex().toString()
+		if (actual != expected) {
+			throw new GradleException("SHA-256 mismatch for ${baritoneJar.name}: expected ${expected}, got ${actual}")
+		}
+	}
+}
+tasks.named('compileJava') { dependsOn verifyVendoredLibs }
+
 loom {
 	accessWidenerPath = file("src/main/resources/sigma.classtweaker")
 }
@@ -21,6 +38,14 @@ dependencies {
 	implementation "net.fabricmc:fabric-loader:${project.loader_version}"
 	implementation "net.fabricmc.fabric-api:fabric-api:${project.fabric_api_version}"
 
+	// W1: vendored official Baritone (LGPL-3.0, unmodified). API compile-time only; nested as jar-in-jar.
+	// A user-installed `baritone` jar in mods/ wins over the nested one (Fabric Loader root-mod priority).
+	compileOnly ':baritone-api-fabric:1.20.0'
+	include ':baritone-api-fabric:1.20.0'
+	if (!project.hasProperty('noBaritone')) {
+		localRuntime ':baritone-api-fabric:1.20.0'   // dev runClient only; `-PnoBaritone` tests the fallback
+	}
+
 	testImplementation platform("org.junit:junit-bom:5.11.4")
 	testImplementation "org.junit.jupiter:junit-jupiter"
 	testRuntimeOnly "org.junit.platform:junit-platform-launcher"
@@ -46,6 +71,11 @@ java {
 	targetCompatibility = JavaVersion.VERSION_25
 }
 
+// W1: LGPL-3.0 notice for the nested Baritone jar (research 07 §C.5.1).
+jar {
+	from('libs/licenses') { into 'META-INF/licenses' }
+}
+
 test {
 	useJUnitPlatform()
 }
```

## CR-W1-2: C5/C6 interfaces — superseded (2026-12-11)
W1's own C5/C6 drafts are withdrawn: main @e144912 ships F3's version (W2's shape). W1 implements that. The remaining gaps are CR-W1-3.

## CR-W1-3: additive `PathingService` defaults (W1 → F3 now, W1 after the freeze) — 2026-12-11
- **What:** five `default` methods. They need no change to `Unavailable` or to any implementation, and they break no caller:
```java
/** Runs a Baritone console command without its prefix, e.g. "goto 100 64 200" (D's `.b`). Output goes to chat. */
default boolean executeCommand(String command) { return false; }
/** Completions for a partial console command (no prefix), for `.b` suggestions. */
default List<String> tabComplete(String partialCommand) { return List.of(); }
/** Pause held per owner: pathing stays paused while any owner holds one (KillAura "pause pathing" vs the Hub button). */
default void pause(Object owner) { this.pause(); }
default void resume(Object owner) { this.resume(); }
/** Clears every block between the corners, inclusive (M7 Excavator; Baritone BuilderProcess.clearArea). */
default boolean clearArea(BlockPos corner1, BlockPos corner2) { return false; }
```
- **Why:**
  - Plan §6 D card: "`.b <baritone command>` through PathingService". There's no command entry point today, and D can't import `baritone.*`.
  - With a single-owner `pause()`, a module's `resume()` silently undoes the user's Hub pause.
  - Excavator is "Baritone-only" (07 §C.4), and only `clearArea` does it.
- **Not requested** (W1 works around them inside its own files):
  - `Waypoint.createdAt` and `linkedId` (portal pairs) live as extra JSON fields in W1's store file.
  - AutoWalk "Smart" can use `goTo(pos ahead, XZ_ONLY)`.
## CR-W1-4: `PathingService.currentPath()` (W1 → UX route overlay), and CR-SCHEM-1 implemented — 2026-12-11
- **What:** three more additive `default` methods on C5, plus the `jello.pathing.BuildSpec` interface. They need no change to `Unavailable` and break no caller.
  - CR-W1-4, asked for in docs/ux-patches/README.md:
```java
/** Remaining planned path nodes, in order from the player (current segment, then the next one if planned); empty when none or in guide mode. */
default List<BlockPos> currentPath() { return List.of(); }
```
  - CR-SCHEM-1, exactly as SCHEM proposed: `BuildSpec { BlockPos min(); Vec3i size(); @Nullable BlockState desiredAt(int x, int y, int z); }`, `default boolean buildSchematic(String name, BuildSpec spec, boolean clearAir)` and `default boolean isBuilding()`.
- **W1's implementation:**
  - `buildSchematic` replaces any running goto or process.
  - `status()` reports PATHING "Building <name>" while it runs.
  - Pause, resume and stop go through the existing per-owner pause and `stop()`.
  - Mapping, as SCHEM's `ViewSchematic`: `inSchematic = desiredAt != null && (clearAir || !air)`; otherwise the current state is kept.
- **Checked in game:** survival, 64 cobblestone, a 3×1×3 pad. Baritone placed the blocks, `isBuilding()` stayed true while it ran, and the status showed the build.
- **For SCHEM:** delete `jello/schematic/baritone` and call `PathingService.get().buildSchematic(...)` once this is on main. Done (lane D, 2026-12-11): `SchematicBuilder` calls `buildSchematic`/`isBuilding`, pauses with `pause(this)`/`resume(this)` and stops with `stop()`; `PlacementView` implements `BuildSpec`; the package and `BuilderBackend` are deleted.
- **For UX:** `RouteOverlay.install(() -> PathingService.get().currentPath())`. W1 adds that line once main's RouteOverlay is in W1's tree. An empty list means unknown, so RouteOverlay falls back to the straight line.

## Lane M1 (combat), 2026-12-11
- **CR-M1-1 (lane A, pick hook).** In 26.3 the crosshair pick is `Minecraft.pick(float)` → `LocalPlayer.raycastHitResult(float, Entity)` → private static `LocalPlayer.pick(Entity, double, double, float)`. GameRenderer no longer does it. While `RotationService.isPickOverride()` is set, that pick should use `RotationService.getYaw()/getPitch()` for the view vector. That covers both the `Entity.pick` block ray and `Entity.getViewVector` for the entity ray and the `AttackRange` path. The override should be cleared, through `RotationService.resetToPlayer` or `setPickOverride(false)`, right after `Minecraft.tick`'s `pick(1.0F)` and before `handleKeybinds`, which is upstream's order. KillAura sets the override every tick it has a target and Raytrace is on, then re-picks through `MinecraftInvoker.sigmaCombat$pick(1.0F)` (in `mixin.combat`, owned by M1). Its tick-aligned attack in `EventPlace` reads `mc.hitResult` from that pick.
- **CR-M1-2 (lane A, EventReceivePacket).** Please fire the event on the connection read path, before the packet reaches its listener, and not inside the `ClientPacketListener.handle*` methods. DelayAntiKB holds velocity and explosion packets and later replays them on the main thread with `packet.handle(connection)`. A hook inside the handlers would catch the replay and queue it again. `setPacket` has to be honored too: BasicAntiKB rebuilds the record packets with scaled motion.
- **CR-M1-3 (lane A, info: what M1 relies on).**
  - `EventRayTraceResult` comes as a hover call before `gameMode.attack`, then an unhover call after. KillAura fires the same pair itself around its own attacks (`AttackRunnable.attackEntity`), so Criticals, WTap and AutoWeapon react to aura hits; upstream's aura went through `clickMouse`.
  - `EventPlace` is the tick-aligned window in `handleKeybinds`, before the attack and use loops.
  - Setting `EventUseItem.useItem` presses use for that tick.
  - `EventStopUseItem` cancel keeps the item in use.
  - `EventMotion` setters (yaw, pitch, y, onGround, moving) apply to the move packet.
  - `EventKeepSprint.greater=false` keeps sprint and speed after a hit.
- **CR-M1-4 (lane D, BotManager / AntiBotBase).**
  - `BotManager.tick` body, as upstream: for every player in the level, if `antiBot.isBot(p)` and `p` is not in `bots`, add it; otherwise, if `antiBot.isNotBot(p)`, remove it.
  - Please drop the `AntiBotBase` TODO that restores `EventBus.register(this)` in the constructor. M1's AntiBot now registers the active strategy and unregisters it on mode change and disable. Self-registration would bring back upstream's leak of one listener per mode switch.
- **CR-M1-5 (lane D, registry).** NewAura is folded into KillAura. KillAura gets a new "Keep sprint" setting, and NewAura's "1.9" click mode is KillAura's "Cooldown". Please remove NewAura from `ModuleRegistry` and delete its stub. Until then the stub stays `@InDevelopment`.
- **CR-M1-6 (lane B, render).** AuraESP is ported verbatim onto compat GL11 inside `EventRender3D`, so it needs the world mode M4 requested (`M4-render-needs.md` R1). It adds `GL_TRIANGLE_STRIP` with per-vertex colour (`glShadeModel` SMOOTH/FLAT through `RenderSystem116.shadeModel`). `GL_POLYGON_OFFSET_FILL` may be a no-op.

## M5 (camera & visuals), 2026-12-11
- **CR-M5-1, WITHDRAWN 2026-12-11 (parity decision: 1.16 modules keep their name, row and default state).** AntiBlind, NoHurtCam, LowFire and NoServerInfo stay registered and work as their own modules; NoRender combines its options with them (`NoRender.syncHooks`). Lane D: nothing to do. CameraNoClip and ShulkerInfo are back to their 1.16 names ("CameraTweaks"/"BetterTooltips" are legacy names). The original request, kept for the record: **CR-M5-1, registry (lane D).** Remove `AntiBlind`, `NoHurtCam`, `LowFire` and `NoServerInfo` from `ModuleRegistry.create` and delete their stub files (`module/impl/render/{AntiBlind,NoHurtCam,LowFire,NoServerInfo}.java`; nothing else references them). In the same change, add to `NoRender`'s constructor `for (String name : MERGED) this.addLegacyName(name);`. The constant and the merge logic are already there. `ModuleRegistryTest.legacyNamesAreUnambiguous` rejects those legacy names while the old modules are registered, so they can't land separately. No Module/ModuleManager change is needed: `NoRender.initialize(JsonObject)` merges an old entry (AntiBlind → Blindness + Nausea, NoHurtCam → Hurt camera, LowFire → Fire overlay "Low", NoServerInfo → Boss bar + Scoreboard; any old one enabled turns NoRender on), and ModuleManager already skips legacy entries when a config has a "NoRender" entry.
- **Hooks, lane A.** M5 needs these fired; the modules keep `@InDevelopment` (or the feature is inert) until they are:
  - `EventReplaceText` from the font renderer (NameProtect, Streaming), `EventGetLocationSkin` from the skin lookup, where cancel means the default skin (Streaming), and `EventRenderCapeLayer` (Cape, P1).
  - `EventMouse` on scroll, with cancel skipping vanilla's scroll handling (hotbar), even with no screen open (Zoom's scroll, BetterTooltips' panel selection).
  - `EventRenderShulker` after a vanilla `AbstractContainerScreen` renders, inside `SigmaFrame.begin(graphics, false)` / `end()` (BetterTooltips' Jello panel draws with the compat RenderUtil).
  - `EventUpdate` and `EventLoadWorld`. Freecam and FreeLook turn off on world change; EventUpdate re-installs the camera if a config load enabled them before a world existed.
  - Not needed: `EventHandAnimation` (OldHitting hooks the hand renderer directly), `EventRenderFire` (NoRender sets the overlay alpha), `EventGetFovModifier` (Zoom hooks `Camera.calculateFov`).
- **C3, lane B (P1).** BetterTooltips' 3D panel over dropped shulker boxes needs `render3DColoredBox`/`renderWireframeBox` (same as M4's R2) and a world-space billboard for `method16676`. Blur (P1) reuses the Jello blur pass once it draws.
- **Ownership note.** `jello/visuals/**` (camera/zoom/tooltip/hand helpers, the dev self-test) and `mixin/visuals/**` are M5's. Weather (`module/impl/world`), OldHitting (`module/impl/player`) and ShulkerInfo/BetterTooltips (`module/impl/gui/jello`) are M5's per MODULE_OWNERSHIP.md, whatever their folder.
- **CR-M1-7 (M2 and lane A, keep sprint).** Nothing fires `EventKeepSprint`, so KillAura's "Keep sprint" has no effect. `mixin.movement.PlayerKeepSprintMixin` (M2) skips the post-hit slowdown and sprint stop only when `AutoSprint.keepSprint()` is set. Proposed: once per `causeExtraKnockback` for the local player, the mixin posts `EventKeepSprint(true)`, and it skips both calls when `greater` comes back false or AutoSprint asks for it. That is upstream's single event, which both AutoSprint and KillAura listened to.
- **CR-M1-8 (info for every lane that sends movement packets).** A 26.3 server accepts one position packet per client tick. `ServerGamePacketListenerImpl.handleMovePlayer` disconnects with "Invalid move player packet" on a second position packet, and only `handleClientTickEnd` (the client's `ServerboundClientTickEndPacket`, sent at the end of `Minecraft.tick`) clears the flag. Rotation-only and status-only packets don't count. Upstream's back-to-back crit offsets got the player kicked on the integrated server. M1's Packet criticals now spread them over ticks (see the `PacketCriticals` javadoc). Any module that sends extra `Pos`/`PosRot` packets in a tick, or replays several at once (NoFall, Blink, AntiVoid, VClip-style teleports), needs the same care.
## M6 (HUD & notifications), 2026-12-11

### CR-M6-1: C8 `SigmaHudElement` / `HudRegistry` (additive, non-breaking)
- **Why:** the HUD editor needs a label, a default inset, a default layer and a preview for hidden elements. Modules re-register on a CLASSIC/JELLO switch.
- **Doc fixes:**
  - `Size` is in Sigma units (window pixels, `SigmaFrame.getWindowWidth/Height`), not GUI-scaled pixels.
  - Elements are drawn by M6's HUD pass (`sigma:hud` Fabric HUD element) after `EventRender2DOffset`, not from `EventRender2D`.
- **Proposed defaults:**
  ```java
  default String displayName() { return id(); }
  default int defaultOffsetX() { return 10; }
  default int defaultOffsetY() { return 10; }
  default int defaultLayer() { return 0; }
  default void renderPreview(float partialTicks) { render(partialTicks); } // editor, when hidden or not in game
  default boolean hideInDebug() { return false; }
  ```
- **`HudRegistry.register`:** a duplicate id replaces the old element (keeping its slot) instead of throwing.

- **Status:** approved by the integrator and implemented by M6 (C8 owner after contracts-v1) at d9692ba: `SigmaHudElement` defaults as above, `HudRegistry.register` replaces in place (`LinkedHashMap.put` keeps the slot).

### CR-M6-2: C1 `EventRenderGUI` carries the graphics
- **Why:** Jello ActiveMods pushes the scoreboard sidebar down by its list height (1.16 `GL11.glTranslatef` around `renderScoreboard`). In 26.3 that is a pose translate on the extractor.
- **Proposed:**
  ```java
  public EventRenderGUI(boolean pre, GuiGraphicsExtractor graphics)
  public GuiGraphicsExtractor getGraphics()
  ```
- **Lane A** fires pre/post by wrapping `VanillaHudElements.SCOREBOARD` via `HudElementRegistry.replaceElement`.

### CR-M6-3: ownership
- `jello/util/client/render/classicgui/**` (`CategoryDrawPart`, `CategoryDrawPartBackground`) moves from B to M6. Only classic TabGUI uses it; ports are drafted in `prep/m6`.
- The watermark half of 1.16 `GuiManager.renderWatermark` is drawn by M6's HUD pass (`jello/hud/Watermark`). F4's notes list it as not yet ported.

### CR-M6-4: C3 (lane B) `RenderUtil.drawEntityOnScreen`
- **Why:** InfoHUD draws the player model. 1.16 used a private helper in InfoHUD (upstream lines 134-184).
- **Proposed:** `public static void drawEntityOnScreen(int posX, int posY, int scale, LivingEntity entity)`. It is the 26.3 GUI entity render (picture-in-picture entity state):
  - Arguments are in Sigma units; the feet are at (posX, posY) and `scale` is pixels per block.
  - The entity keeps its live yaw, pitch and head yaw: identity camera orientation, no mouse follow.
  - No shadow, full-bright light (15728880).
  - M6 keeps the call site; B owns the bridge into the render pipeline.

### CR-M6-5: C8 `SigmaHudElement.defaultShown()` (M6 owns C8; additive)
- **Why:** M6's new P1 elements (Potion Timers, Player Radar) must start hidden, so the default HUD stays the 1.16 one. Users show them in the HUD editor (right-click).
- **Change:** `default boolean defaultShown() { return true; }`. `HudLayout.defaultsOf` uses it, so a reset also restores the hidden state. Existing elements need no change.

### CR-M6-6: shared `TimerUtil` and `Counter` read `SigmaClock.millis()` (capture-mode behaviour only)
- They used `System.currentTimeMillis()`. `SigmaClock` is the wall clock in play, so nothing changes there; in capture mode it is lane V's virtual clock, as the old-client rig patched both classes to `CaptureClock`. Why: notification toasts (and every other Sigma stopwatch) animated on wall time while the capture stepped virtual time, so a toast's slide-in depended on frame speed (world/notify at 720p was caught 12 px short of its 1.16 position). Touches F3's facades `util/system/math/counter/{TimerUtil,Counter}` only; a separate commit, so it can be dropped.

### CR-M6-7: ModuleRegistry registers the ServerInfo HUD module (Jello)

- **What:** one line in `ModuleRegistry.create` (JELLO block, after InfoHUD): `new ...gui.jello.ServerInfoHUD()`.
  `ModuleRegistryTest`'s Jello count goes from `shared + 20` to `shared + 21` (approved by the integrator; if W1's
  Breadcrumbs lands in the same batch, the integrator fixes the count at merge).
- **Why:** the user's feature batch asks for ping/TPS as its own module, off by default.
- **Effect:** none on anything else. The module is off by default, so the HUD's static shots are unchanged.

### CR-M6-8: one notification system (NotificationManager.post with a kind)

- **API (M6):** `NotificationManager.post(Notice)`; `Notice.of(NoticeKind, title, detail)` with priority, toast icon, pill
  look, chat line, `pillShowsItself`, `onClick`. Kinds: MODULE, PATHING, BARITONE, CHAIN, TOTEM, RANGE, PLAYERS,
  GENERAL. `send(...)` keeps working and routes as GENERAL. Routes and "in chat" switches per kind, plus Do Not
  Disturb, are Notifier's settings. The same event within 1 s collapses: ×N on the toast, dropped on the pill.
  Toasts: at most 3, newest at the bottom; with chat open, hover pauses and a click runs `onClick`.
- **Call sites changed in other lanes' files (no visual change):**
  - UX `ux/pill/StatusPill.pollModules`: module toggles go through `post` (kind MODULE, route Pill by default,
    the same popup as before). Nothing else in the pill changed.
  - UX `ux/pill/PillEvents`: totem pops and deaths go through `post` (kind TOTEM); quiet while TotemPopNotify is
    on, so each pop shows once. The `pillTotems` switch still gates it.
  - W2 `chain/ChainRunner`: "finished", "ended early", "stopped" and the Notify step go through `post`
    (kind CHAIN, toast by default; a click opens the chain screen). The countdown and live chain stay on the pill.
  - W1 `pathing/impl/PathingNotifier`: its one send goes through `post` (kind PATHING, BARITONE for Baritone's
    messages; a click opens the Hub). Arrival and goto failure are marked `pillShowsItself`, because the pill's
    own result shows them. PathingNotifier is named in the task brief; the pathing service is untouched.
- **Defaults:** module toggles and pathing on the pill (unchanged); chains, totem pops, visual range, joins/leaves,
  Baritone messages and everything else as toasts. Chat off everywhere; VisualRange and TotemPopNotify "Chat" now
  default off. A single toast looks and moves exactly as in 1.16.

### CR-M6-9: session stats (StatsTracker) and the Stats dashboard

- **New (M6):** `jello/stats/` (`StatsTracker`, `StatCounters`, `ServerStats`, `StatsPalette`) and
  `jello/gui/impl/jello/stats/` (`StatsScreen`, `StatsHolder`), command `.stats [session|today|all]`.
  Files: `sigma5/stats/<server or world key>.json` (all time, today, 30 days of history) and `_settings.json`.
- **Counting:** client events only, on tick and event hooks (Fabric tick, join/leave, client block break,
  attack/use-block callbacks; `EventReceivePacket` for your totem pop, item pickup and death message). No per-frame work.
  Reads `PathingService.status()` and `ChainRunner.isRunning()` for the Baritone numbers; changes neither.
- **Call sites in shared files (one or two lines each):**
  - `GuiManager.registerJello`: `StatsHolder` → `StatsScreen`, name "Stats" (bindable like Replays).
  - `CommandManager`: registers `Stats`; "stats" added to `LEGIT_COMMANDS` (tracking is client-side).
  - ClickGUI `configs/ConfigScreen` (the "more" popover): a "Stats" link beside "+".
  - Spotlight: an "open:stats" action through `PaletteIndex.registerAction` (no UX file changed).
  - `NotificationManager.init` starts the tracker; toasts now also draw (and take clicks) on menu screens when no
    world is loaded, so the end-of-session card shows where you land after leaving.
- **Defaults:** the end-of-session card is off (switch "Summary on leave" on the dashboard). `Playtime` is unchanged.

### CR-M6-10: HUD element size in the HUD editor, a central bounds check, "Reset to Jello defaults" (2026-12-13)
- **HudLayout** (M6-internal) gains `scale`, 0.5 to 2.0, with 1 as the default. `hud.json` writes `"scale"` only when
  it is not 1. Entries without it load at 100 %, so existing layouts do not change. The old 5-argument constructor
  still builds a 100 % layout.
- **Resizing does not move an element.** For an element that was never moved, `hud.json` saves only `{"scale": ...}`
  (`HudLayoutStore.setScale/scaleOf`), and the element keeps its default place.
  - A module in the left-column stack keeps its slot. It grows from its top-left, and the modules below it move down
    by the extra height (`ModuleHudElement.track` adds it to the `EventRender2DOffset` that `SigmaHudPass` is
    calling).
  - TabGUI now advances the stack with `addOffset` (the same 99 + height + 10) so that extra height is kept.
  - Registry column members (`HudColumn`) keep their slot at their scaled size.
- **`resolveX`/`resolveY` now use the scaled size and clamp the box inside the window.** This is the central bounds
  check M4 asked for (see the M4 note above). M4's `JelloHudElement` shift is now always 0. M4 can drop it, but nothing
  breaks if it stays.
- **SigmaHudPass** scales registry elements about their top-left after translating. Because the anchor maths uses the
  scaled size, a top-right element grows toward the middle of the screen.
- **ModuleHudElement** (the modules that draw themselves):
  - `pushPlacement` now scales too.
  - New methods `scale()`, `screenX/screenY/screenLen`, `defaultX/defaultY` and `scalable()`.
  - Code that works in screen coordinates (blur, scissor, colour sampling) should map through
    `screenX/screenY/screenLen`. `shiftX/shiftY` stay as they were.
- **Edits outside M6's own HUD files:**
  - `render/tweaks/HudBox.push` (Scoreboard and BossBar tweaks) applies the editor scale.
  - `KeyStrokes` and `TabGUI` blur through `screenX/screenLen`. TabGUI's stack update is relative (see above).
  - M6's own `InventoryElement` blur uses the scaled size.
- **Lane W2 (MiniMap): no edit.** `sigma.minimap` is fixed-size in the editor (`ModuleHudElement.FIXED_SIZE`) because
  its square clip uses `shiftX/shiftY`. To make it resizable, switch `beginClip` to `screenX/screenY/screenLen` and
  remove the id from the set.
- **Modules with their own size setting:**
  - Scoreboard (Tweaks) and BossBar (Tweaks) `Scale`, and M4's Jello HUD scale, stay the element's base size.
  - The editor % multiplies that base and is shown relative to it. Example: Scoreboard Scale 1.5 at 120 % in the
    editor draws at 1.8.
  - Neither setting is rewritten, so there is no double scaling and no fight between the two.
  - Rear View (`Size`) and Boss Bar Stack (`Scale`) are not HUD-editor elements. They keep only their own setting,
    and the editor never scales them.
- **HudEditorScreen:**
  - The mouse wheel over an element changes its size in 10 % steps (5 % with Shift).
  - A handle on the selected element's free corner (the one away from its anchor) can be dragged to resize.
  - A white label shows the % while scaling.
  - Middle-click / R also resets the size.
  - The hint line lists the new controls and wraps onto two lines in small windows.
  - A "Reset to Jello defaults" button opens a Jello confirm (Cancel / Reset, Enter / Esc) that calls
    `HudLayoutStore.resetAll()`. The Text element keeps its text.
- **Dev:** `SIGMA_HUD_CAPTURE_MODE=resize` captures the new editor features.

## Lane M2 (movement)
CR-M2-1 (legacy names) is done (`Module.addLegacyName`, @a4d2ab1). CR-M2-2 to CR-M2-5 went to lane A by message:
- **CR-M2-2 (A):** a packet send that skips `EventSendPacket`, for Blink, NoFall "Cancel" and AntiVoid replays. M2 uses `module/impl/movement/util/NoEventSend.send(Packet)` (plain send for now) and switches when A names the call.
- **CR-M2-3 (A):** the `EventMoveInput` hook writes `forward/strafe/jumping/sneaking` back into `ClientInput` (`keyPresses` and `moveVector`), so Fly, ElytraFly and BoatFly can clear sneak without the crouch pose or a dismount.
- **CR-M2-4 (A):** cancelling `EventSlowDown` also lifts the item-use sprint block (`LocalPlayer.isSlowDueToUsingItem` in the sprint checks); otherwise NoSlow still drops sprint.
- **CR-M2-5 (A):** document the thread `EventBlockCollision` fires on. Jesus only reads state, so either thread works.
- **CR-M2-6 (A, events):** `EventJump` fires for every living entity and carries none. Proposed: fire it for the local player only, as `EventStep` and `EventMoveFlying` do. SlowHop, HighJump and CorrectMovement change the jump of whoever jumps.
- **CR-M2-7 (D, C4 MovementUtil):** add the overloads the facade's own Javadoc promises once F1's events landed: `setMotion(EventMove, double)`, `setMotion(EventMove, double, float, float, float)`, `silentStrafe(EventMoveInput, float)` (upstream bodies; `setMotion` also writes the player's horizontal delta movement). Until then M2 calls its own `module/impl/movement/util/MoveEvents` with the same behaviour and switches back afterwards.
- **CR-M2-8 (A, EventMove hook):** reproduce upstream's motion aliasing. Upstream passed the motion object itself as the move vector, so event setters changed both the move and the motion, while a listener calling `setMotion` replaced the motion field (the move kept the old object). Hook rule: build the event from the delta movement `v0`; after dispatch, call `move(type, event.getVector())`; then `setDeltaMovement(event.getVector())` **only if** `getDeltaMovement() == v0` (identity: no listener replaced it). If a listener did replace it, keep the listener's. Strafe, Phase (FullBlock, Vanilla), BlockFly and the speed modes' `onDisable`-style pushes depend on this.
- **Runtime dependency, not a signature change (D):** every M2 module calls `MovementUtil` (`getSmartSpeed`, `isMoving`, `getYaw`, `getJumpBoost`, `lowHopSpeed`, `moveInDirection`) and some call `BlockUtil.isAboveBounds` and `InvManagerUtil.getSlotWithMaxItemCount`. These still throw `TODO(D)`, so no M2 module can be enabled before D fills those bodies.
## Lane C2 requests (2026-12-11)
- **Build (integrator): add MinecraftAuth for the alt manager (P1).** `net.raphimc:MinecraftAuth:5.0.2` (LGPL-3.0, used as an unmodified library), bundled with `include`, plus its runtime dependencies `net.lenni0451.commons:httpclient:1.9.2` and `net.lenni0451.commons:gson:1.9.2` (gson itself comes with Minecraft). Repositories: Maven Central and `https://maven.lenni0451.net/everything`. Why: Microsoft no longer accepts the password login upstream used (OpenAuth), so alts use the device-code flow ("Device code" / "Web login"). Only `managers/util/account/microsoft/MicrosoftLogin.java` imports it; the stub there fails with a message until the dependency lands (the real adapter is drafted in commit 512f3b6).
- **C11 (lane A): `SessionAccess.swap(net.minecraft.client.User)`.** C2 calls it on the render thread (`Minecraft.executeBlocking`) from `AccountManager.login`, after building the `User` off-thread. Any FQCN works; C2 swaps the `swapSession` stub in `AccountManager` when it is on main.
- **Ownership (F4 notes left these to C2):** `jello/gui/base/elements/impl/FloatingBubble.java` (needs `MainMenuScreen`), `jello/gui/base/elements/impl/altmanager/**` (Account, AccountUI, Ban, Head, Info; `UIClientPlayerEntity` is dropped), and `jello/managers/util/account/**` (Account, Ban, BanListener, MicrosoftLogin, sorting) with `AccountManager`.
- **Dependency, not a change:** the Classic ClickGUI screens (`ClassicClickGui`, `CategoryHolder`, `ModuleSettingGroup`, `panel/*`, `buttons/Class4345`) wait in `prep/c2/` until C1's `gui/impl/classic/clickgui/buttons/Textbox.java` is on main.
- **Agreed with M7:** the DisconnectedScreen "Reconnect" button calls `AutoReconnect.showReconnectButton()`, `canReconnect()`, `getReconnectButtonLabel()` and `reconnect(DisconnectedScreen)` once M7's module is on main. C2 then deletes its temporary `mixin.menus.ConnectScreenMixin` in the same commit, so only M7's `mixin.misc.ConnectScreenMixin` records the server.
- **CR-C2-1 (settings, C1's editor; additive): `SettingType.REGISTRY_LIST`.** For a `RegistryListSetting` over a registry that is not blocks, items or entity types (SoundBlocker's sound events, PacketCanceller's packet types). `SettingPanel` handles it in the existing `BLOCK_LIST`/`ITEM_LIST`/`ENTITY_TYPE_LIST` case: the same `RegistryPicker` with search, rows named by id path and no icon. Two lines (the enum value, one `case` label), in C2's protect commit.
- **CR-C2-2 (lane A, `Module`/`Setting`; behaviour fix): fire setting observers after a config load.** *Done (lane A): see "Lane A" below.*
  - **Problem.** `Module.initialize(JsonObject)` applies each option with `Setting.loadCurrentValueFromJSONObject`, which assigns `currentValue` directly; `notifyObservers()` runs only from `setCurrentValue`. Profile switches go through the same path. So anything derived from a setting in an observer is stale after every launch and profile switch:
    - module caches (C2's SoundBlocker and PacketCanceller lost their block lists on the second launch; they now re-check the list identity as a workaround);
    - the ClickGUI widgets bound with `setting.addObserver(...)` in `SettingPanel` (editors keep showing the old value if the panel is open during a profile load).
  - **Ask.**
    - In `Module.initialize`, call `setting.notifyObservers()` for every setting it loaded, after all options are applied (so an observer that reads several settings sees the final values) and before the `onEnable()` call.
    - Do the same wherever else a config or profile is applied to settings without `setCurrentValue`.
    - Do not route loads through `setCurrentValue`: a setting whose value did not change should still notify once, so caches built in a constructor (before the load) are refreshed.
  - **Who checks.** Observers must tolerate being called with an unchanged value (C2's protect modules no longer depend on observers at all). Any lane whose observer has side effects (sounds, network) should check.

### Lane M2 status (2026-12-11, after main @f43a49e)
- Landed: CR-M2-2 (`PacketSender.sendNoEventPacket`), CR-M2-3 (MoveInput write-back), CR-M2-6 (`EventJump` local player only), CR-M2-7 (`MovementUtil` EventMove overloads). CR-M2-8 needs no change: the EventMove hook already writes the vector back only when `delta == getDeltaMovement()`. M2's stand-ins (`MoveEvents`, `NoEventSend`) are deleted.
- **CR-M2-9 (A, events):** `EventMoveFlying` (CorrectMovement), `EventMoveRideable` (EntitySpeed) and `EventRenderFire` (Phase) are never fired.
- ~~Still throwing TODO(D)~~: resolved on main @6abbe60, except `BlockUtil.rayTrace(yaw, pitch, range, EventMotion)`, which M2 does not call.
- **26.x protocol note, all lanes (no contract change):** the server accepts one position packet per client tick and disconnects on a second one (`invalid_player_movement`, `ServerGamePacketListenerImpl.receivedPositionThisTick`; only `ServerboundClientTickEndPacket` clears it). A module that sends its own `ServerboundMovePlayerPacket.Pos`/`PosRot` next to the normal one must follow each with `ServerboundClientTickEndPacket.INSTANCE`, and anything that holds packets (Blink) must hold the tick ends too. M2 fixed Blink, NCPLongJump (High), VClip, VClipPhase, VanillaLegitNoFall and BasicClickTP. Outside M2: `combat/criticals/PacketCriticals` sends extra positions the same way.
- **Event bus note, all lanes (no contract change):** `EventBus.register` reads `getDeclaredMethods()` only, so `@EventTarget` methods inherited from a superclass never fire. NoFall "Water Bucket" (extends AutoMLG) declares its listeners again; no other module inherits listeners today.
- **ViaFabricPlus (docs/VIA_ADAPTATIONS.md, M2), no contract change.** The rules are in `movement/util/MovementVersions`, unit-tested by `MovementVersionsTest`; modules pass `ViaCompat.targetVersion()`.
  - Checked with the real ViaFabricPlus 5.1.4 (`-PwithVia`, `SIGMA_M2_TEST_ONLY=Via`). `ViaCompat.setTargetVersion(V1_8)` in singleplayer makes `targetVersion()` report 1.8 while the connection stays native. All 9 checks pass (the 4 Sprint checks are above). The first 5: the target reports 1.8; ElytraFly and BoatFly turn themselves off; VanillaFly touches the ground by packet and keeps hovering; the target goes back to native.
  - **Harness limit, for lane VIA:** with an old target in singleplayer, the first key change crashes the game. ViaFabricPlus' `LocalPlayer.sendChanges` redirect sends the input packet through a Via connection that singleplayer lacks: NPE in `PacketWrapper.scheduleSendToServer`. So FastLadder's 1.8 branch (it needs jump held) is unit-tested only. The target is saved in `run/config/viafabricplus/settings.json`, so put it back if a run dies mid-way.
  - Done:
    - FastLadder: on 1.8, jump alone does not climb (upstream's check).
    - VanillaFly kick bypass: on 1.8, upstream's ground touch by packet.
    - VanillaPhase: 0.0625 inset on 1.8.
    - ElytraFly and BoatFly: enabling either in a world on a server older than 1.9 shows a notice and turns it off. BoatFly also stays idle after a switch to an older server.
    - BlockFly "NoSwing" on ≤26.2: sends a punch packet, which Via turns into the swing packet those servers expect.
    - Blink: the Javadoc lists the packets ViaFabricPlus sends past it (A4).
    - Sprint "Omni" on ≤1.21.4: `mixin.movement.LocalPlayerOmniSprintMixin`, gated by `MovementVersions.omniStartsSprint`.
      - Why: wrapping `aiStep`'s `hasForwardImpulse()` call would not help. On ≤1.21.4 that call only feeds the double-tap branch, and ViaFabricPlus' `canStartSprinting` redirect in `aiStep` returns false, which skips that branch.
      - What blocks omni: ViaFabricPlus' `canStartSprinting` replacement (`v1_21_9/movement/MixinLocalPlayer`) also requires its own `isWalking1_21_4()` (forward input ≥ 0.8). So the mixin starts the sprint itself, just before `super.aiStep()`, under vanilla's other start conditions.
      - Priority 900, so lane A's A1 stop at the same call runs after it.
      - Checked with the real ViaFabricPlus at target 1.21.4: without Omni, no sideways sprint; with Omni, it starts and holds. With the mixin unregistered, the start check fails.
  - Not needed in M2:
    - VanillaStep raises the `STEP_HEIGHT` attribute, which ViaFabricPlus' ≤1.20.5 `collide` replacement reads through `maxUpStep()`.
    - The Cubecraft, Cubecraft2, VClip and Hypixel stubs have no behaviour to branch.
    - A1, A5 and A7 are lane A's.
  - Left:
    - BlockFly and AutoMLG "FakeInv" on ≤1.11.1 would need a `ViaCompat.sendOpenInventory()` (lane VIA).
    - Jesus' bounce values on ≤1.15.2 are unchecked; that needs a real old server.
- **1.16 names (parity decision), integrator line needed in a frozen test.** AutoSprint and InvMove show their 1.16 names and rows again; "Sprint" and "GUIMove" are now their config aliases (`addLegacyName`). 1.16's settings come first, in 1.16 order (AutoSprint: NoJumpDelay, then Omni and Keep Sprint; InvMove: AACP, Hypixel, then Sigma GUIs and Sneak). Tested by `managers/M2ParityNamesTest`; `ProfileTest` now uses AutoSprint as the current name and Sprint as the legacy one. AntiLevitation (was NoStatusEffects) is not M2's; lane M7 restored it.
  - `ModuleRegistryTest.legacyNamesAreUnambiguous` (frozen for M2) still looks up "Sprint" and fails. Its lines 78–79 need:
    ```java
    Module sprint = ModuleRegistry.create(ClientMode.JELLO).stream().filter(m -> m.getName().equals("AutoSprint")).findFirst().orElseThrow();
    assertEquals(List.of("Sprint"), sprint.getLegacyNames());
    ```
- **Harness, 55/55 twice in a row (no contract change).** Phase NoClip and NoFall Cancel had been failing because both are `@InDevelopment` on purpose, so the harness's enable did nothing and it measured vanilla. With the marks lifted they still can't work on 26.x:
  - Phase NoClip: the server sends back every move into a block (`isEntityCollidingWithAnythingNew`). The client got 0.17 into the wall; the server stayed at the face.
  - NoFall Cancel: 26.x `Entity.checkFallDamage` adds the move's own drop before its on-ground check, so the one grounded landing packet still takes the whole fall (17 damage from 20 blocks).
  - Those checks now assert that the locked modes can't be turned on. (2026-12-13: Phase itself now turns on; only its NoClip and Miniblox modes stay locked.) Every scenario reset teleports on the integrated server with absolute values (zero velocity, no fall distance), then waits until the player is centred, still and on the ground. The BlockFly tower starts from its own reset.
## Lane SCHEM (schematic builder & printer), 2026-12-11
### CR-SCHEM-1: C5 `PathingService` schematic build (SCHEM → W1), additive defaults like CR-W1-3
- **Why:** "Build with Baritone" hands the active placement to Baritone's `IBuilderProcess`. Until C5 has a build call, SCHEM reaches Baritone the way W1 does: it calls `BaritoneProbe.check()`, then loads its own isolated `jello/schematic/baritone` package by name. That package holds `BaritoneBuilderFactory` and `BaritoneSchematicBuilder` (`build(name, ISchematic, origin)`, `pause`/`resume`/`isPaused`, `cancelEverything`). With this CR, W1 owns the only `baritone.*` builder code and SCHEM deletes that package.
- **Proposed** (`jello.pathing`; the spec is an interface so pathing does not depend on `jello.schematic`; SCHEM's `PlacementView` adapts to it):
```java
/** A world-aligned box of wanted states (mirror/rotation already applied). Read from Baritone's thread: must be immutable. */
public interface BuildSpec {
    BlockPos min();                       // minimum world corner
    Vec3i size();                         // box size
    /** Wanted state at a world position, or null to leave the cell alone (outside the layers, structure void). */
    @Nullable BlockState desiredAt(int x, int y, int z);
}
/** Builds the spec; air cells are dug out only when clearAir. Replaces any running build. False when unavailable. */
default boolean buildSchematic(String name, BuildSpec spec, boolean clearAir) { return false; }
/** True while a build runs, paused included. Pause, resume and stop use the existing pause(owner)/resume(owner)/stop(). */
default boolean isBuilding() { return false; }
```
- **No `buildProgress()` needed:** Baritone reports no progress. SCHEM scans the world itself (`schematic.ProgressTracker`, 40k cells/tick) for the progress strip and the material list.
- **Mapping in W1's backend:** `IBuilderProcess.build(name, new ISchematic{...}, spec.min())`:
  - `inSchematic` = `desiredAt != null && (clearAir || !air)`.
  - `desiredState` = `desiredAt` or `current`.
  - `isBuilding` = `getBuilderProcess().isActive()`.
  - SCHEM's `BaritoneSchematicBuilder.ViewSchematic` was the reference (deleted; W1's `BaritonePathing.SpecSchematic` replaces it).

### SCHEM integrator lines (frozen files; applied only temporarily for the harness, reverted)
- `ModuleRegistry` (shared list, after `InfinityMiner`): `modules.add(new com.mentalfrostbyte.jello.module.impl.world.Printer());`
- `GuiManager.registerJello()` and its import:
```java
import com.mentalfrostbyte.jello.gui.impl.jello.schematic.SchematicsHolder;
replacementScreens.put(SchematicsHolder.class, JELLO + "schematic.SchematicsScreen");
screenToScreenName.put(SchematicsHolder.class, "Schematics");
```
- No `fabric.mod.json` change. The dev harness `jello/schematic/dev/SchemDevHarness` (TODO(release-remove)) is installed from the Printer constructor through Fabric `ClientTickEvents`, with no mixin, and only when `SIGMA_SCHEM_TEST` is set in a development launch.

### SCHEM → D: `.schematic` command (alias `.schem`)
Every call goes through `SchematicManager.get()` (`files()`, `refresh()`, `select(file, origin)`, `active()`, `activeView()`, `changed()`, `deselect()`, `progress()`), `SchematicBuilder.get()` and the Printer module.
- `.schematic` → opens `new SchematicsScreen()` (or the holder).
- `.schematic list [filter]` → `refresh()` and print `files()`.
- `.schematic load <file>` → `select(relative, null)`. Suggestions come from `files()` relative paths.
- `.schematic origin here|look|<x> <y> <z>` → `active().setOrigin(...)`, then `changed()`.
- `.schematic rotate 0|90|180|270` → `setRotation`.
- `.schematic mirror none|lr|fb` → `setMirror`.
- `.schematic layers <from> [to] | all` → `setLayers(from-1, to-1 | Placement.ALL)`, 1-based for the user.
- `.schematic build|pause|resume|stop` → `SchematicBuilder.get().start(activeView(), false)` / `pause()` / `resume()` / `stop()`.
- `.schematic print` → toggles `Printer`.
- `.schematic info` → name, size, `progress()`.
- `.schematic hide` → `deselect()`.

## Lane A (2026-12-11)
- **CR-A-1 (Module API, additive): `Module.getSuffix()`.** `public String getSuffix() { return null; }`, overridden by a module to show text after its name in ActiveMods: Jello draws it right-aligned after the name at half alpha; Classic appends it after the Mode/Type suffix. Read every frame on the render thread. Why: the builders (HighwayBuilder, Tunneler) show their stats there. Jello's sort order stays by name width, so the list doesn't reshuffle while a suffix changes. Touches `Module` (frozen) and both `ActiveMods` (M6): a separate commit, so it can be dropped.
- **CR-M4-1 (A, done):** `EventRenderBlocks` moved from `ModelBlockRenderer.shouldRenderFace` to HEAD of the static `Block.shouldRenderFace`, which Fabric API's Indigo also reaches; the old hook is removed so a face fires once. Sodium has its own hook in `sigma.compat.mixins.json`.
- **`BreakHold` (new hook, no contract change):** `jello.hooks.BreakHold.add(BooleanSupplier)`; while any holder is true, `Minecraft.continueAttack` skips its `stopDestroyBlock()` (the "attack key up" abort), so a module can mine through `gameMode.startDestroyBlock`/`continueDestroyBlock` with real block-prediction sequence numbers. M7's Nuker-only wrap (`mixin.misc.MinecraftMixin`) still works; Nuker can switch to a holder and drop it.
- **CR-C2-2 (A, done): setting observers run once per load.** Every load (startup, `.config`, profile switch; all go through `ModuleManager.load`) runs each setting's observers exactly once after the module's entry is applied, also when the value did not change and also for modules missing from the profile (defaults). Sub-settings of a group run before the group; a mode's settings run with its `ModuleWithModuleSettings`.
  - API (Module, additive): `resetModuleState(boolean notify)` (the no-arg form notifies; `load` resets quietly), `notifySettingObservers()`, `areSettingObserversNotified()`.
  - **Ordering:** observers run before `enabled` is set from the config (the module is still disabled from the reset), then `onEnable()` runs. So observers guarded by `isEnabled()` (apply, reload chunks, `setup()`, Cape's `onEnable()`) skip at load and `onEnable()` does that work, as before; at startup without a world nothing enable-only runs early. An observer must tolerate an unchanged value and a repeat call.
  - Checked in a world with the 16 observer modules enabled: reloading the current state, switching to an empty profile and back each notified all 688 settings exactly once and kept the enabled set. Tests: `SettingObserversOnLoadTest`.

## CR-W1-5: Breadcrumbs trail and "Go back" (W1, 2026-12-11)
- `module/impl/render/Breadcrumbs` (lane M4's upstream port) is replaced in place: same class and name, now in World and off by default. It keeps the "Fade Out" and "Color" settings and adds "Trail length". It draws `jello.waypoint.trail.BreadcrumbTrail` in-world through `UxRender.onWorldPass`/`worldStrip`. ModuleRegistry, the profiles and M4's WorldRenderSelfTest are unchanged.
- Lane UX's `UxMapFrame.draw` gets one line before `RouteOverlay.drawOnMap`: `Breadcrumbs.drawOnMap(this.view, ox, oy, a);`. The integrator approved this; UX has no live session.
- New API for W2's screens: `AutoWaypoints.latestDeath()` and `AutoWaypoints.goBack(Waypoint)`. The death screen gets a "Go back" button (Fabric ScreenEvents, no mixin).

## CR-M5-3: RearView to M5, `compat.gl.TextureQuads` (M5, 2026-12-12; accepted by the integrator)
- **Ownership:** RearView (`module/impl/gui/jello/RearView.java`) moves from M6 to M5; MODULE_OWNERSHIP notes it on the row.
- **New file in lane B's package, no change to lane B's files:** `compat/gl/TextureQuads.drawRenderTarget(GpuTextureView view, float x, float y, float width, float height, boolean linear[, boolean mirror])` draws a render target's colour texture scaled into a rectangle of the Sigma 2D frame (Sigma units, opaque, current scissor; nearest or linear sampling; `mirror` flips it left to right). It uses GlState's package-private `emitExternalQuad`, which is why it lives in `compat.gl`. RearView is its only user.
- **New visuals mixins (M5's config):** `RearViewGameRendererMixin` and `LevelRendererAccessor` (the rear camera's level pass), `ItemEntityRendererMixin` and `ItemEntityRenderStateMixin` (ItemPhysics), `PlayerTabOverlayMixin` (BetterTab).

## Lane D (F3): module presets on profiles, 2026-12-13
Built on `ProfileManager`; nothing changes for a user who sets none of it (one profile: no switcher, no palette entries, no profile rows in the Keybind Manager; untouched `.profile` files are written exactly as before).
- **KeyManager (additive):** bind type `"profile"` in `config.json` (`{"type":"profile","target":<profile name>,"keyName",...}`); older clients skip unknown types. `BindType.PROFILE`; `Bound` gains a fourth component `profile` (the 3-argument constructor stays); `bindProfile`, `unbindProfile`, `renameProfile`, `getKeybindForProfile`. Profile targets match case-insensitively (`KeyManager.ProfileTarget`). Chord keys (`ctrl+`) work as for any bind. A `switch` over `BindType` needs the new case (only `MacroCommand` had one; updated).
- **Profile JSON (additive, optional):** `"servers": [...]` (rules: host, `*.host` wildcards, `host:port`, `singleplayer`; see `ProfileRules`) and `"modulesOnly": true` (load toggles modules, keeps current settings; `ModuleManager.withEnabledFrom`). Written only when set.
- **ProfileManager (additive):** `switchTo(profile|name, reason)` = `loadConfig` plus a "Profile: name" toast (keybind, ClickGUI switcher, Spotlight, auto-switch; the old profiles popover and `.config load` stay silent, as in 1.16); `renameConfig` (moves the key and the config's `"profile"`), `duplicateConfig` (own settings, no server rules), `findForServer`, `saveConfigFile`, `current()`.
- **Auto-switch:** `ProfileAutoSwitch` (Fabric `ClientPlayConnectionEvents`), Jello flavours only, never touches `ClientMode`. Join: best-matching profile; leave: back to the profile from before the join (also after a manual switch on the server); the join's toast waits until the loading screen is gone.
- **UI (other lanes' files, by the integrator's task):** `ClickGuiScreen` gets `profileSwitcher` (new `clickgui/ProfileSwitcher`, drawn with `UxRender` shapes: a rounded pill with a rotating chevron, a popover that springs open from the pill's corner, rows with hover, a check on the current profile and its key in grey; it reads the profiles live and is added or removed only when the second profile comes or goes; top right, 10 from the edge, and below the watermark's and the status pill's boxes when the window is too narrow for both, read from `HudLayoutStore`/`StatusPill.size()` without changing them); `ProfileGroup` rows: Rename/Copy/Delete, a grey line with the key, server rules and "Modules only", rename through `renameConfig`; Keybind Manager (`KeyboardScreen.method13328`, `ModsPanel`, `Class6984.forProfile`) lists profiles as targets; `PaletteIndex` adds "Profile: name" actions (entries only).
- **`.config` / `.profile`:** adds `rename`, `copy`, `bind`, `server <name> [add|remove <address|here>]`, `modulesonly`, with tab completion. Fix: `save` over an existing profile updates it in place (it removed it first, switching away when it was current).
- **C2's stale-editor note (CR-C2-2 problem list):** checked in game, a profile switch with KillAura's settings open updates the editors (lane A's observer fix covers it); no further change.

## Lane D (F3): one search, the Spotlight, 2026-12-13
The 1.16 Spotlight (modules only, no key) and the newer Command Palette (` key) are one screen now: `ingame/SpotlightScreen` (GuiManager's built-in `SpotlightHolder` → `SpotlightScreen` entry, unchanged), drawn in the 1.16 look (the 675x60 bar at 25% height, then a results card in the same style with a kind icon per row, a header per kind and a right-aligned hint: key bind, ON/OFF or value). `ux/spotlight/CommandPalette` is deleted; `PaletteIndex`, `Fuzzy` and `PaletteItem` stay as the engine, with the ranking in the new `SpotlightSearch` (pure, unit-tested).
- **Bind name (KeyManager):** the screen target is `"Spotlight"` (`SPOTLIGHT_SCREEN`, default ` = `DEFAULT_SPOTLIGHT_KEY`, which replaces "Command Palette" in the default screen keys). `"Command Palette"` (`COMMAND_PALETTE_SCREEN`) is its old second name: `load` folds such a bind into the Spotlight's (Ctrl+Space still moves to ` first; an explicitly unbound palette leaves the Spotlight unbound); it stays a separate bind only when the same config also binds the Spotlight to a different key, so both keys open it (`canonicalScreen`, used by `press`). A pre-palette config that binds "Spotlight" to another key also gets ` as that second bind. `DEFAULT_COMMAND_PALETTE_KEY` stays as a deprecated alias.
- **PaletteItem (breaking for item builders, all in tree updated):** `run` and `Action.run` take the new `SpotlightHost` (`closeQuietly`, `startBind`, `setQuery`, `rebuild`) instead of `CommandPalette`; lambdas that call those methods compile unchanged (W2's `Chains` needed no edit). New optional fields: `description` (matched last, contiguous at a word start, ranked below any title/alt match), `path` (drawn before the title with chevrons: "KillAura › Range"), `visible`, `module`, `setting`, and for settings `active` (+40 while the module is on) and `parentKey` (half the module's recent bonus), so "range" lists the Range of the module in use first.
- **PaletteIndex:** modules and settings are indexed once per module manager and reused on every open (state read live); settings include sub-option children and each mode's settings (searchable while that mode is selected); Tab toggles boolean settings; a setting's Return calls the new `openSetting(module, setting)`. Profile switches from the search toast "Spotlight" (was "Command Palette").
- **Other lanes' files (by the task):** `UxStore` (lane UX) keeps `recents` (most recent first, max 20) next to the pins in `ux.json`; `SettingPanel` (ClickGUI) gains `focusSetting(setting)` (scrolls the setting's row to the middle on a spring, then two short accent pulses behind it) and `isFocusing()`; `SpotlightDialog` keeps the 1.16 bar drawing but no longer searches or handles Return (`ghost` is set by the screen); `UxRuntime` no longer registers a "Command Palette" screen; `WelcomeTour` reads the "Spotlight" key; `UxScenarios`' spotlight scenario covers the new screen (TODO(release-remove) harness).

## Lane D (F3): ClickGUI sliders no longer change settings on open, 2026-12-13
`gui/base/elements/impl/button/types/SliderButton.updatePanelDimensions` read the knob's whole-pixel x back every frame and fired the slider's handler, so opening a module's settings rounded its number values to the pixel and saved them (KillAura Range 4.0 → 4.02). The knob's position now becomes the value only while it is dragged (a press on the knob or the track starts a drag, release ends it); layout and resizing never call `onPress` or `setCurrentValue`.
- **New public statics:** `Slider.knobX(percent, width, knobWidth)` / `Slider.knobPercent(knobX, width, knobWidth)` (the knob math `method13140` and `SliderButton` use), `SliderButton.valueAfterFrame(value, knobX, width, knobWidth, dragging)` (the frame rule) and `SettingPanel.sliderValue(numberSetting, percent)` (the step rounding that SettingPanel's slider handler and observer share). Tested in `SettingSliderTest`.
- **Checked, already correct (write only while pressed):** the Classic ClickGUI `Slider`, `VolumeSlider`, `ColorPickerSlider`; `JelloPortalSlider` is a vanilla slider. No other widget edits a `NumberSetting`, and the Jello slider has no keyboard input.
- Values already drifted in a user's config stay as saved; nothing rewrites them.

## Lane D (F3): a rounder, more fluid Spotlight, 2026-12-13
By the user's request the Spotlight leaves the exact 1.16 bar for a rounder, macOS-like look and motion (layout unchanged: the 675x60 bar at a quarter of the height, the card 8 under it).
- **Look:** the bar and the results card have radius 22 (`SpotlightDialog.RADIUS`) and the same frosted white, 0xFEFEFE at 0.97 (`SpotlightDialog.SURFACE` / `SURFACE_ALPHA`). The selection highlight has radius 12 and stays 8 from the card's sides, and the rows clip 6 inside the card's top and bottom, so nothing pokes out of the round corners. The 1.16 image shadows (9 and 30) hug a square rectangle and would show in round corners; two soft `UxRender.shadow` passes that follow the radius replace them under both pieces (spread 12 and 44, drawn before either body). The Alt+Return menu keeps radius 12.
- **Motion:** opening fades in and scales from 0.96 to 1 about the bar's centre (180 ms, cubic ease-out). A dismiss (Esc, a click outside, the Spotlight's own key, Ctrl+Space) plays that back and then closes. Results that open another screen still close at once (`closeQuietly`). The card's height eases (180 ms) as rows change, the highlight slides between rows (90 ms), and "Show N more" reveals: the rows after the group slide down while the new rows fade in, clipped to the gap. Fixed-time tweens on one animation clock; the Spotlight's per-frame code allocates nothing (the draw helpers' internal scratch arrays are as in all UI).
- **`RenderUtil.drawRoundedRect(x, y, w, h, radius, int color)`: unchanged.** Checked: the compat draws its corner points as smooth discs (a 1 px coverage ramp, about 170 segments at radius 22, no point-size limit), clipped by scissors in framebuffer pixels, so it is smooth at rest at radius 22 and 12 at any GUI scale. The Spotlight no longer uses it, because a GL point's size ignores the modelview: under the open scale its corners would not shrink with the body. The bar and card draw with `UxRender.round` (one anti-aliased polygon that follows the matrix).
- **`SpotlightDialog`** no longer draws the shadows (the screen draws them under the bar and the card together); `draw`'s alpha now fades its body, icon and ghost too.
- **Harness:** `SpotlightScreen.devTimeScale` slows the Spotlight's animations for screenshots (TODO(release-remove)); the spotlight scenario captures a frame mid-open and mid-"Show N more".
## Lane W2: map and module frame times, 2026-12-13
Measured with JFR before changing anything. Visuals and behaviour stay the same. All changes are additive or internal.
- **W1 `waypoint/impl/MapTiles` (internal plus additive):**
  - `revision()` now changes only when a chunk's image really changed (a new tile, or different bytes). Resampling the same pixels no longer bumps it. This matters because `refresh()` runs every frame while the map is pressed.
  - The changes are logged: `changesSince(int since, long[] out)` returns the changed chunk keys, or -1 when a whole image is needed (log overrun, before a reset, or `out` too small).
  - New: `tile(dim, key)`, `collect(dim, centre, size, byte[][])` and a static `assemble(byte[][], size, ByteBuffer)`. `image()` is built from these and its output is unchanged (`MapTilesTest` passes).
  - Sampling is allocation-free: a mutable position, and the colour/shade arithmetic is bit-identical to `new Color(...)` and `RenderUtil2.blendColor`. Sets use fastutil.
  - The ring loop visits only each ring's border, in the same order.
- **W1 `WaypointsManager` (additive):** `getMapChangesSince`, `getMapChunk` and `collectMapWindow`, forwarding to the above.
- **`W2Services` (additive):** `mapChangesSince`, `mapChunk` and `mapWindow`.
- **M4 `NewChunks`:** boxes outside the view are skipped using a conservative frustum test (new `worldrender/ViewCull`, which reads the world-pass matrices through `glGetFloatv`). Such boxes draw no pixel. When every box in range is skipped, the GL state a drawn box leaves is set anyway.
- **M4 `worldrender/BlockEntityTracker.loaded()`:** skips chunks with no block entities and copies entry by entry (no `addAll` temporary array). The result is the same list.
- **M4 `TunnelESP` scan (same results):**
  - An open block whose floor is not a wall is passed over with one lookup instead of four run tests.
  - The run tests use one mutable position (no `BlockPos.relative` garbage).
  - No new chunk is started after 2 ms of scanning in a tick (the first chunk always runs).
- **UX `UxMapFrame` / `MapTexture` (W2-owned since the map polish):**
  - Chunks sampled while the map is open are patched in with `glTexSubImage2D`, 16x16 each, up to 32 per frame (new `MapTexture.uploadRegion`). Before, the whole image was refetched and re-uploaded every 10 frames.
  - At the margin's edge the next image is assembled on a worker and swapped in when ready.
  - Image buffers are reused.
  - The image is still fetched on the spot whenever the one on the GPU would not cover the view.
- **Harness only (TODO(release-remove)):**
  - `mixin/w2dev/W2Perf` adds frame timing, a stall watchdog and JFR. A `runTick` HEAD hook in `MinecraftW2DevMixin` drives it.
  - `SIGMA_W2_TEST=perf` scenarios are in `W2DevHarness`.
  - It is inert unless `SIGMA_W2_TEST=perf`.
## CR-M7-1: Info HUD player model redesign, `GuiBridge.drawEntityState` with an alpha (M7, 2026-12-13)
- **Bridge (lane B's `compat.gl`, additive):** `GuiBridge.drawEntityState(x, y, scale, state, boxHeight, extraRotation, float alpha)`. At alpha 1 it is the existing call (the old overload now delegates to it). Below 1 it submits a `compat.gl.GuiEntityAlphaPip.State`. That new picture-in-picture renderer draws the model as vanilla's `GuiEntityRenderer` does, then blits it with a premultiplied colour of that alpha. Nothing else in the package changed.
- **Bridge queries (lane B's `GL11`, additive):** `glGetInteger` answers the GL14 enums `GL_BLEND_SRC_RGB`, `GL_BLEND_DST_RGB`, `GL_BLEND_SRC_ALPHA` and `GL_BLEND_DST_ALPHA` (new constants in `GL11`). This lets a HUD element save the separate blend factors and restore them after drawing.
- **Mixins (`sigma.misc`):**
  - `PictureInPictureRendererAccessor` (`textureView`) lets the renderer blit its own texture.
  - `GameRendererPlayerModelMixin` registers the renderer at the point where `render.GameRendererMixin` registers `GuiItemPip`.
- **Info HUD (M6's module, by the integrator's task):**
  - The name and the four settings are unchanged, and so is the `sigma.infohud` block (the coordinates).
  - The player model is a new HUD element, `sigma.infohud.player` ("Player Model", 384 x 440, bottom left), described in `InfoHudPlayerModel`'s javadoc.
  - Its default HUD look differs from 1.16, so lane V's jello-world static shots (Info HUD is a default module there) change.
## Lane C2: Jello Multiplayer screen and Jello Settings, 2026-12-13
- **GuiManager (lane C1's file, two small additions):** `registerJello` maps vanilla's `JoinMultiplayerScreen` to `gui.impl.jello.multiplayer.JelloMultiplayerScreen` (display name "Jello Multiplayer"). `replacementFactory` returns null for `JoinMultiplayerScreen` while `JelloUiPrefs.customMultiplayer()` is off, so vanilla's list shows. Classic mode registers nothing new and keeps vanilla's list.
- **Effects on the Via lane:**
  - The Jello Multiplayer screen has no Jello Portal version slider, and no ViaFabricPlus per-server pin in its Edit dialog. A ViaFabricPlus user gets both back by turning "Jello Multiplayer" off in Jello Settings (vanilla's list then shows with the portal).
  - `ViaDevCheck` flows that open `JoinMultiplayerScreen` in Jello mode and expect `mc.gui.screen() instanceof JoinMultiplayerScreen` now get the Sigma host, unless the switch is off. Not changed here (Via lane's file).
- **Config (C2 keys):**
  - `sigma5/config.json` gains `"jelloUi": {"customMultiplayer": bool, "multiplayerSort": int}` (`JelloUiPrefs`).
  - New file `sigma5/server-history.json`: per server, the time played, when it was last left, and the last position and dimension. Recorded from this version on by `ServerHistory`, which is installed from `AccountManager.init` and uses Fabric `ClientPlayConnectionEvents`, `END_CLIENT_TICK` and `CLIENT_STOPPING`. A server with no record shows none of these fields.
- **Read-only use of other lanes' APIs (no edits):**
  - `ProfileManager.current().findForServer(ip)`, for the "Profile · X" chip and the "On join" line.
  - `FriendManager.isFriend`, for the green rings on friends' heads.
  - `KeyManager.getKeybindFor(SPOTLIGHT_SCREEN)` and `PaletteIndex.keyLabel`, for the Spotlight key row.
  - `UxStore.pillTotems/pillToggles` and their setters, for the status pill rows.
  - The `GuiManager` blur getters and setters, and `isVanillaTitleScreen/setVanillaTitleScreen`.
  - `UxRender` shapes.
- **Main menu (C2):**
  - The Jello main menu row has a sixth round button, "Jello Settings" (new icon `assets/sigma/gui/jello/icons/settings.png`, sliders, drawn in the style of the other icons). The row starts at `width/2 - 366` instead of `- 305`, so it stays centred.
  - The jello-menus `mainmenu` reference shot from 1.16 no longer matches (intentional).
- **DevShot:** new screen names `jsettings` (plus `jsettings-interface`, `-notifications`, `-about`) and `multiplayer-edit` (the Edit dialog on the selected server). `multiplayer` now shows the Jello Multiplayer screen in Jello mode.
## CR-M5-4: ContainerSearch (M5, 2026-12-13; the integrator's task)
- **ModuleRegistry (frozen; one line in each of two lists):** `module.impl.gui.ContainerSearch` goes at the end of the shared list, so it is in every mode and `ModuleRegistryTest`'s per-mode differences stay as they are, and into `createLegit` after BetterTab. Classic and No Addons get the module but no bar: the bar and the world outline check `ClientMode`.
- **CommandManager (one line):** `register(new command.impl.Find())`, giving `.find <item>`, `.find goto <n>` and `.find clear`.
- **New visuals mixin (M5's config):** `ContainerSearchScreenMixin` on `AbstractContainerScreen` (`init`/`keyPressed`/`mouseClicked` HEAD and `extractSlots` TAIL). It runs next to lane PVP-QOL's `pvpqol.AbstractContainerScreenMixin` and changes nothing in it. When Legit's InventorySearch is on, ContainerSearch's bar hides, so its box stays the only one.
- **Read-only use of lane PREVIEW:** `Previews.isShulker`/`shulkerSlots` (search inside shulker boxes), `ContainerWatcher.containerSlots`, and `EnderChestCache.currentKey`/`current` (the per-server file key, and the ender chest line in `.find`). Nothing in `preview/` changes.
- **New file:** `sigma5/containers/<key>.json`, one per server or world (`{"key","containers":[{"dimension","pos","otherHalf"?,"title","seenAt","items":[<ItemStack codec>]}]}`).
- **Pathing:** "Go here" uses only `PathingService.get().goTo(pos, dimension, GotoOptions.defaults(title))`.

## CR-M5-5: ChestContents, nearby chest contents (M5, 2026-12-13; the integrator's task)
- **ModuleRegistry (frozen; one line in each of two lists, next to ContainerSearch):** `module.impl.gui.ChestContents`, off by default, in the shared list and in `createLegit`.
- **Shared container memory:** ContainerSearch's `ContainerCache` now records while either module is on (`ContainerCache.recording()`). Its Fabric hooks (use-block, client tick, disconnect) moved into `ContainerCache.install()`, called by both modules. Entries gain `size` (slot count; older files default to 27).
- **HUD element:** `sigma:chest_contents` after the vanilla crosshair (Fabric `HudElementRegistry`). It is drawn with lane UX's `UxRender` shapes and fonts, read-only; nothing in `ux/` changes.
- **Read-only use of lane PREVIEW:** `EnderChestCache.current()` for the ender chest card, and `GuiItems.item` for item icons.
## CR-M5-6: Screenshots manager and uploader (M5, 2026-12-13; the integrator's task)
- **GuiManager (frozen; two lines in `registerJello`, after Stats):** `gui.impl.jello.screenshots.ScreenshotsHolder` maps to `ScreenshotsScreen`, screen name "Screenshots". It can be bound in the Keybind Manager and is unbound by default (it is not in `KeyManager`'s default screen keys). The holder pauses the game.
- **New, M5-owned:** `jello.screenshots.*` holds `ShotLibrary` (lists `<gameDir>/screenshots`; favourites, worlds and uploads are kept in `sigma5/screenshots.json`), `Thumbnails`, `Uploader`, `ImageHost`, `ZeroXZeroHost`, `ShotActions` and `Screenshots` (the ways in and the toast).
- **New mixins, in M5's own `sigma.visuals.mixins.json`:**
  - `ScreenshotMixin`: `@ModifyArg` on F2's `Screenshot.grab(Minecraft, boolean)` wraps the save callback. Vanilla's chat line still shows. The panorama and other grabs are untouched.
  - `ScreenshotsInstallMixin`: `Minecraft.tick` HEAD, once. It registers the Spotlight actions and the pause-menu button.
- **Read-only use of other lanes:**
  - M6's toast: `NotificationManager.post` with `NoticeKind.GENERAL` and `onClick`. The toast's word hit test reads `NotificationManager.HEIGHT/PADDING` and `Notification.drawn*`; nothing in M6's files changes.
  - Spotlight: `PaletteIndex.registerAction` (UX).
- **Pause menu:** a vanilla "Screenshots" button at the top left of `PauseScreen`, added through Fabric `ScreenEvents.AFTER_INIT` (Jello and Legit only; F3+Esc shows none). The Jello main menu is not changed, to keep the 1.16 look.
- **Network:** uploads go only to the current `ImageHost`, 0x0.st by default, and only when the user asks. While a dev self-test runs, `Uploader` refuses any host that is not on this machine.
## CR-M1-9: round-2 HUD elements (M1, 2026-12-13)
Four new modules in `module/impl/gui/info`, all off by default, in the GUI category, drawn with `UxRender` from M6's HUD registry (C8). Every element springs in and out and draws a sample while the HUD editor is open, so it can be placed.
- **`LookInfo` ("Look Info")**: its toggles "Block info" (with "Entities") and "Break ring". Elements `sigma.look.blockinfo` (TOP_CENTER) and `sigma.look.breakring` (CENTER, round the crosshair). The break ring reads lane misc's `MultiPlayerGameModeAccessor` (read only, no change).
- **`MiniInventory` ("Mini Inventory")**: "Only while sneaking". Element `sigma.inventory.mini` (BOTTOM_CENTER). M6's hidden `sigma.inventory` element is unchanged.
- **`ScoreboardRestyle` ("Scoreboard Restyle")**: "Keep server colours" (on) and "Scale" (the HUD editor has no scale handle). Element `sigma.scoreboard.restyle` (MIDDLE_RIGHT).
- **`TitlesRestyle` ("Titles Restyle")**: "Size", "Position" (Centre/High/Low, until moved in the editor) and "Keep server colours" (on). Element `sigma.titles.restyle` (CENTER). The action bar stays vanilla.
- **ModuleRegistry (frozen):** the four modules are added at the end of the JELLO block and after TabGUI in `createLegit`. `ModuleRegistryTest` (M2-frozen, not edited here) needs its Jello count raised from `shared + 21` to `shared + 25`. Classic and NOADDONS are unchanged.
- **New mixins, in M1's own `sigma.combat.mixins.json` (no other lane's mixin is edited):** `mixin.combat.HudRestyleMixin` cancels at the HEAD of `Hud.displayScoreboardSidebar` and of `Hud.extractTitle`, only while the matching restyle is on (`gui.info.InfoHooks`). The sidebar is skipped inside `displayScoreboardSidebar`, so core `HudMixin`'s `EventRenderGUI` pre/post still fires, NoRender's skip still wins, and pvptweaks' ScoreboardTweaks wrap draws nothing. `mixin.combat.HudTitleAccessor` reads the title, the subtitle and the fade times.
- **Jello UI scale:** `gui.info.InfoStyle.scale()` returns 1 until lane F2's setting lands. It is the one place to hook it.
- **Overlap to decide (not changed here):** Jello Legit still has PVP-QOL's `BlockInfo` and PVP-TWEAKS' `Scoreboard`/`Titles` tweaks next to these. They coexist: with a restyle on, the tweak's wrap has nothing to draw.
## CR-W1-6: Timeline scrubber on Jello Maps (W1, 2026-12-13)
- New: `jello.waypoint.timeline.*` (TimelineRecorder, TimelineEvent, TimelineFile) records to `sigma5/timeline/<world>/<dimension>.jsonl`, plus `sigma5/timeline/off.txt` (servers switched off) and `sigma5/timeline/offered`. New module `module.impl.world.Timeline` (World, off by default; Keep hours 1–72, Mini-map trail, Trail minutes), registered in both ModuleRegistry lists.
- New UI: `gui.impl.jello.ux.maps.timeline.TimelineScrubber`.
- **W2 / UX, `UxMapFrame` hooks (5 lines):**
  - a `timeline` field;
  - `this.timeline.mouse(...)` at the end of updatePanelDimensions;
  - `if (this.timeline.click(lx, ly)) return true;` before the button hit test in onClick;
  - `this.timeline.contains(x, y) ||` at the head of overlayAt;
  - `this.timeline.drawOnMap(view, ox, oy, a)` before RouteOverlay.drawOnMap, and `this.timeline.drawBar(xA, yA, widthA, heightA, a)` after drawMenu.

  The bar sits at the bottom, above the coordinates box and left of the zoom/recenter column. Keep that space free, or move the hooks with your perf work.
- **MiniMap:** one line at the head of drawInside: `TimelineScrubber.drawOnMiniMap(this.projection)`. It draws nothing unless the Timeline module's "Mini-map trail" is on.
- Reads M5's `ContainerMemory.get` for container contents when the timeline didn't save them, and W2's `ChainRunner.get().isRunning()/name()` once a second.

## Lane D (F3): no crosshair while the Spotlight is open, 2026-12-13
The crosshair showed through the frosted Spotlight card as a faint "+". While a `SpotlightScreen` is on screen the HUD's crosshair element is skipped; it is back on the frame the dismiss fade ends (the HUD draws before the screen, and that frame the Spotlight draws nothing and closes).
- **Hook:** Fabric's `HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, …)`, wrapped once when the first Spotlight is built (`SpotlightScreen.installCrosshairHook`). No mixin and no edit outside the Spotlight. Because the whole element is skipped, the Crosshair module's custom crosshair (`PvpHudMixin`, inside `extractCrosshair`) and the attack indicator hide with it. Elements attached around the crosshair (`render_2d_custom`, `chest_contents`, `container_memory`) are separate layers and still draw.
- **`SpotlightScreen.hidesCrosshair()`** (public static) says whether the Spotlight is hiding it, for anyone else who checks the crosshair.

## CR-W1-7: timeline pill placement; Beacons HUD hidden under screens (W1, 2026-12-13)
- **Timeline (W1 files only):** the ghost's "You at HH:MM · Go here" chip no longer sits on the open event card or on a waypoint pin and its name label. `TimelineScrubber.placeGhostChip` tries above, below, right, left (then farther above or below) and picks the first clear spot. It mirrors UxMapFrame's pin and label geometry (a pin about 32 px above the point, a LIGHT14 label 18 px tall starting 5 px below it), so tell W1 if pin or label sizes change. When every spot would sit under the open card (the ghost is behind it), the chip is hidden instead of tucked behind the card.
- **M3, `Beacons.onRender2D`:** `BeaconHud.draw` is skipped while a screen other than chat is open. The vanilla HUD keeps drawing under screens, so a beam's edge-arrow chip ("‹ Death 13:52 · 301 m") showed faintly through Jello Maps' see-through waypoint list, behind the Death row's red icon. With chat open it still draws.
## CR-M1-10: Look Info and Chest Contents share top-centre; Mini Inventory at small windows (M1, 2026-12-13)
- **Cross-lane edit (M5):** `containersearch.ChestCard.showingCard()` (new, public static, read-only): true while the
  card of the looked-at container shows this frame (card projected, ChestContents on, no screen open). Nothing else in
  M5's code changed. M1's Block info (Look Info) checks it and, when the looked-at block is that container, fades its own
  card out quickly (Chest Contents' card already names the container); entities and other blocks are unchanged.
- **Mini Inventory default place (M1's own code):** above the hotbar now clears the held item's name (59 GUI px above
  the bottom + 4 px; at 1920 x 1080, GUI scale 4, that is 10 px higher than before, same size and look). When that would
  reach the Break ring's area under the crosshair (854 x 480 at GUI scale 2), the grid goes beside the hotbar on the
  right (past the offhand slot for left-handed players), shrunk to fit (0.9 at 854 x 480), and hides below 0.7. A place
  the user chose in the HUD editor keeps full size. `BreakRing.HALF_HEIGHT` became package-visible for this.

## Lane D (F3): "Sigma Jello" becomes just "Jello" in everything a player sees, 2026-12-13
By the user's request ("We are now only Jello client"). Player-visible text and images only; internal names are unchanged on purpose: packages, classes, the mod id `sigma`, the `sigma` assets namespace, the `sigma5` config folder, logger and thread names, GL debug labels, shader uniform names, system properties and env vars. The Classic (old Sigma) UI is left alone (not offered on the switch screen), and so is Watermark's Classic branch. The 1.16 screenshot gate changes wherever the watermark, the loading/switch logo or the menu text shows; the user wants that.
- **Watermark** (lane M6's `hud/Watermark` draws it; the file is unchanged): `gui/sigma/jello_watermark.png` and `_2x.png` are redrawn as just "Jello". Same Helvetica Neue Light (the bundled TTF, eroded to the 1.16 stroke weight), size, letter spacing, baseline, 0.48 white and soft shadow as the old "Sigma" word, fitted against it; the small "Jello" line under it is gone. Same canvas (170x104 and 340x208).
- **Loading and switch screens** (lane C2): the "SIGMA PROD" wordmark becomes the Jello logo. New `gui/jello/logo_wide.png` (910x156, `logo_large@2x` fitted into the old box); `LoadingScreen.init` loads it instead of `gui/sigma/logo.png` (still in the jar, now unused). `SwitchScreen` draws the same field, unchanged. **Reverted 2026-12-14 at the user's request:** the loading and switch screens show the original "SIGMA PROD" wordmark again (`gui/sigma/logo.png`); `logo_wide.png` stays in the jar, unused.
- **Switch screen thumbnails** (C2, Jello Legit): `gui/loading/jello.png` and `legit.png` showed the old "Sigma / Jello" watermark in their corner; that corner (inside the 1 px frame) is repainted with the plain gradient beside it and the new watermark at the same scale. Every pixel outside that corner is unchanged.
- **Menus** (C1/C2): main menu "Jello for Sigma 5.1.0b16 - 26.3" → "Jello 5.1.0b16 - 26.3" and "© Sigma Prod" → "© Jello" (`JelloMainMenu`); changelog and Jello Options "You're currently using Sigma …" → "… Jello …" (`ChangelogScreen`, `JelloOptionsGroup`; its "Jello for Sigma" title is now "Jello", centred on its own width); pause button "Jello for Sigma Options" → "Jello Options" (`JelloOptionsButton`); Jello Settings footer, About row ("Jello") and Credits ("The people behind Jello") (`JelloSettingsScreen`); No Addons corner "No Addons - SIGMA" → "- JELLO" (`NoAddonHolder`); `PlaceholderScreen`'s default title.
- **Chat and command feedback** (lane D, M3): `CommandManager.CHAT_PREFIX` is `[Jello]`; the three hard-coded prefixes in `OreSim`, `SlimeChunks`, `StructureLocator` too. Macro errors (`GameMacroExecutor`, `MacroStep`), the Spotlight's "Jello command" (`PaletteIndex`).
- **Pathing, chains, Baritone** (W1/W2): `BaritoneProbe` messages, `WaypointRouter` ("Jello remembers it"), chain step text and result (`ChainScreen`, `ChainRunner`), "Reset to Jello defaults" (`BaritoneSettingsScreen`).
- **Replays, schematics** (Jello Legit, SCHEM): "not a readable Jello replay" (`ReplaysScreen`, `ReplayFile`); "newer than Jello supports" (`LitematicParser`, `SpongeParser`).
- **Modules** (M2, M7, FARM): ElytraFly's and AutoFarm's mode "Sigma" is now "Jello" (both are index 0 and the default, so a saved "Sigma" loads as "Jello": `ModeSetting` falls back to the default for an unknown value); `M2DevCheck` and `FarmDevCheck` follow. DiscordPresence details "Jello" and its description; InvMove's "Sigma GUIs" description says "Jello screens" (the setting's name is its config key, so it stays: see the hand-in).
- **Integrator files:** `fabric.mod.json` "name" is "Jello", the description "Jello utility client, ported to Fabric." (as asked). The startup log line is "Jello {} loaded" (`SigmaMod`). There are no lang files, keybind categories or window-title overrides to rename.

## Lane D (F3): the last player-visible "Sigma" in settings, profiles and AutoL lines, 2026-12-13
- **Shared settings code** (`module/Module`, `module/data/ModuleWithModuleSettings`): new `Module.addLegacySettingName(old, current)`, the setting-level twin of `addLegacyName`. A config or profile option saved under the old name loads into the renamed setting; an entry under the current name wins if both are present. Both loaders (a module's `options` and a mode's `sub-options`) look names up through `Module.getSettingForSavedName`. Saving always writes the current name.
- **InvMove** (M2): the setting "Sigma GUIs" is now "Jello GUIs", with "Sigma GUIs" as its legacy setting name, so saved values carry over. `M2ParityNamesTest` expects "Jello GUIs" (the line at "1.16 names (parity decision)" above still says "Sigma GUIs"; that is history).
- **Bundled profiles** (`assets/sigma/profiles`, 7 of 8): Spammer's unused message "Use Sigma Client, it's free ! %r" is deleted. Spammer is not registered, so nothing reads its entry; no replacement line is needed. Old LibreCraft's Spammer message ("/ping") never mentioned Sigma and is unchanged. Intave, Old Hypixel and Old Minemenclub picked GamePlay's AutoL Mode "Sigmeme" and now pick "Basic". All eight still parse.
- **GamePlay** (M7): AutoL mode "Sigmeme" is removed, along with its list (Sigma ads, puns and Sigma community plugs) and the Jello-only BlockFly line. A saved "Sigmeme" loads as "Basic", the default (`ModeSetting` falls back for an unknown value). The Miniblox list loses its 8 Sigma Rebase lines (developer credits, GitHub link, plugs) and keeps the other 18. The Cubecraft rewrite of "sigma" to full-width "ＳＩＧＭＡ" is gone; only the Sigma lines needed it. "Penshen" is unchanged.

## Lane F2: bundled performance mods and Jello Settings › Performance, 2026-12-13
- **build.gradle (frozen contract file):**
  - `vendoredJars` gains `lithium-fabric-0.26.6+mc26.3.jar`, `ferritecore-9.0.0-fabric.jar` and `ImmediatelyFast-Fabric-1.17.1+26.3.jar` (each with a `.sha256`; `verifyVendoredLibs` checks them).
  - Sodium, Lithium, FerriteCore and ImmediatelyFast are `include`d (jar-in-jar, unmodified). Sodium stays `compileOnly` for the `@Pseudo` compat hook. The release jar now nests them under `META-INF/jars/`.
  - New property `-PwithPerfMods[=all|id,id]` adds them to `runClient` (`localRuntime`). Without it, dev runs load none of them, as before; `-PwithSodium` still adds Sodium alone.
  - The existing `jar { from('libs/licenses') }` ships the new licence files and `BUNDLED-MODS.md` in `META-INF/licenses/`.
- **fabric.mod.json (frozen contract file):**
  - New `"custom": {"lithium:options": {"mixin.entity.collisions.movement": false}}`. Lithium reads it at launch and leaves `Entity.collideBoundingBox` alone, so E15 `EventBlockCollision` (`core/BlockCollisionsMixin`) keeps firing for the player's moves. Jesus, AntiCactus and the Phase modes depend on it. Any lane adding Lithium-sensitive hooks: check them with `-PwithPerfMods=lithium`.
  - A third `client` entrypoint, `jello.gui.impl.jello.settings.PerformanceMods`: notes which bundled mods Jello turned off at launch and the launch time (JVM start to the first screen after the loading overlay), via `ClientTickEvents.END_CLIENT_TICK`.
- **Load order and replacement:** a copy of any of the four in `mods/` loads instead of the nested one (root mods win in Fabric Loader). Nested mods cannot be unloaded from inside the game; real on/off is left for the Jello Launcher (`-Dfabric.debug.disableModIds`).
- **Config files Jello may write (only when the player unticks a mod):** `config/lithium.properties` (every top-level `mixin.*` group false), `config/ferritecore.mixin.properties` (every option false), `config/immediatelyfast.json` (the 8 regular features false). The previous values are kept in the new `sigma5/performance-mods.json` and put back when the mod is ticked again. Sodium has no off switch and shows "Always on".
- **Jello Settings (C2's screen):** new category "Performance" between Notifications and About (M3's Visuals goes after it; the integrator merges). Row kinds `STATS` and `MOD` added; a category can keep a footer free (`Category.footer`) for the restart bar. "Restart now" asks, then closes the game (`Minecraft.stop()`), since the game cannot start itself again.
- **DevShot:** new name `jsettings-performance`; `jsettings-about` is now category index 4.
- **Effects on other lanes:** with the mods loaded, ImmediatelyFast batches HUD and GUI drawing and Sodium replaces terrain rendering. Lane F2's parity run (Click GUI, Jello Settings, main menu, Spotlight, blur) is reported in the F2 hand-in.
## CR-M1-11: four small HUD items (M1, 2026-12-13)
- **Registry (frozen contract):** `ModuleRegistry` registers `gui.info.Speedometer`, `DayCounter`, `Direction` and
  `ToggleSneak` in the Jello list (after Titles Restyle) and in the Jello Legit list (after Titles Restyle, in "HUD and
  GUI"). All category Gui, off by default. `ModuleRegistryTest`'s Jello count goes from `shared + 29` to `shared + 33`
  (the brief asked M1 to make that edit; nothing else in the test changed).
- **HUD ids** (saved in `hud.json`): `sigma.speedometer` (BOTTOM_CENTER, above the held item's name; above Mini
  Inventory when that sits over the hotbar), `sigma.daycounter` and `sigma.direction` (left module column, `HudColumn.Member`),
  `sigma.togglesneak` (BOTTOM_LEFT, 10 px in). All move and resize in the HUD editor; hidden while F3 is open.
- **Toggle Sneak** holds the sneak key the way ToggleSprint holds sprint (`MovementKeys.setDown`, no packets). It lets go
  while riding, flying or in a liquid, ignores taps while a screen is open, turns off on world change or death, and
  leaves the key alone when Minecraft's own "Sneak: Toggle" option is on.
- **M1's own code:** `MiniInventory.heightAboveHotbar()` (package-private) tells the Speedometer how much room the grid
  takes above the hotbar.
## Lane M7: Jello cosmetics and emotes (Wardrobe, emote wheel), 2026-12-13
New package `jello/cosmetics` (lane M7) with its own client entrypoint and file `sigma5/cosmetics.json`. Nothing is worn and the wheel is empty on a fresh client, so nothing changes for a player until they equip something. Jello mode only. Shared files touched:
- **Visuals (M5), Cape path:** `VisualsHooks.wardrobeCapeTexture` (new, nullable). `mixin/visuals/AbstractClientPlayerMixin` uses it when `capeTexture` is null, so the Cape module still wins while it is on and is otherwise unchanged. The Wardrobe's capes are 256x128 textures generated in code (vanilla's 64x32 cape layout at 4x, elytra corner included), registered as `sigma:dynamic/cosmetics/cape_<id>`. `VisualsHooks.resetAll()` does not clear the new field (it follows the Wardrobe, not a module).
- **KeyManager (C2/core):** `KeyManager.pressInterceptor` (new, a `BiPredicate<String, Boolean>`, key name and Ctrl). `dispatchPress(key, ctrl)` asks it first and skips the binds when it returns true. The emote wheel sets it: while the wheel has emotes, a press of the wheel key (B, the Baritone Hub's default) is held back. A tap under 200 ms replays `dispatchPress(key)`, so the Baritone Hub still opens on a tap; a hold opens the wheel. With an empty wheel, or the wheel key rebound, nothing is intercepted.
- **Menus (C1/C2):** `JelloMainMenu` gets a "Wardrobe" text link after "Switch" (x 296, same font and colour). A seventh round button does not fit at 854 px. `JelloOptionsButton` (pause menu, Jello only) splits the 204-wide "Jello Options" row into "Jello Options" (100) and "Wardrobe" (100), 4 px apart. Spotlight: action `open:wardrobe` "Wardrobe" (via `PaletteIndex.registerAction`).
- **Integrator files:** `fabric.mod.json` adds the client entrypoint `com.mentalfrostbyte.jello.cosmetics.CosmeticsClient`. New `assets/sigma/lang/en_us.json` (the first lang file: "key.category.sigma.jello" "Jello" and "key.sigma.emote_wheel" "Emote wheel", for Controls). The vanilla key mapping "Emote wheel" (B) is in a new "Jello" key category.
- **M7's own mixins** (`sigma.misc.mixins.json`): `HumanoidModelEmoteMixin` (setupAnim TAIL; poses only the local player's state and the Wardrobe preview's, matched by entity id or a Fabric render-state tag), `CameraEmoteMixin` (alignWithEntity TAIL; only while the camera swings in or out of an emote; skipped while `VisualsHooks.camera` is set (Freecam/FreeLook) and for RearView's camera), `KeyboardHandlerEmoteMixin` (keyPress HEAD; reads only, stops a playing emote). Render layer added to every `AvatarRenderer` through Fabric's `LivingEntityRenderLayerRegistrationCallback`; it draws only for the local player and the preview. The pet draws in `LevelRenderEvents.COLLECT_SUBMITS`.
## Lane M3: Jello Settings "Visuals" page, OptiFine-style options, 2026-12-13
The integrator's task, from the approved mockup (Jello Settings: Visuals). New M3 code is in `jello/optivisuals/` and `mixin/player/visuals/` (M3's own `sigma.player.mixins.json`; no `fabric.mod.json` change, no new entrypoint). Options are kept in `config.json` under `"visuals"`, all as vanilla has them by default (extras off, every animation on).
- **Cross-lane edit (C2), `JelloSettingsScreen`:** a "Visuals" category after Notifications (F2's Performance goes before it; the integrator resolves that merge) whose content is drawn and clicked by the new `settings/VisualsPage` instead of rows. `Category.page` (new, nullable) is checked in `layout`, `draw` and `onClick`; nothing else in the screen changed. New public `categoryIndex(String)`.
- **Cross-lane edit (V), `DevShot`:** new `jsettings-visuals`; `jsettings-about` now looks up "About" by name instead of index 3, which pointed at Visuals once it was added.
- **Native options (mixins in M3's config):**
  - Natural textures and Better grass: a Fabric API model plugin (`PreparableModelLoadingPlugin`, registered from a `ModelManager` constructor TAIL hook so it is in before the first resource load) wraps grass, mycelium and podzol and every model using a "natural" texture; the wrapper's `emitQuads` pushes a per-thread `QuadTransform`. Indigo and Sodium 0.9 both call it. Natural textures reads `optifine/natural.properties` from the top resource pack, else a built-in list.
  - Dynamic lights: `@ModifyReturnValue` on `LightCoordsUtil.getLightCoords(BrightnessGetter, BlockAndLightGetter, BlockState, BlockPos)` (chunk meshes, fluids, block entities, smooth lighting) and on `EntityRenderer.getBlockLightLevel`; nearby sections are rebuilt through `LevelExtractor.setSectionDirty` when a source moves to another block. Sodium's own light pipeline is not hooked, so with `-PwithSodium` only entities are lit.
  - Clear water: `@ModifyExpressionValue` on the tint in `FluidRenderer.tesselate` (lower alpha, water only) and `WaterFogEnvironment.setupFog` TAIL (fog 2.5x further).
  - Animated textures: `SpriteContents.createAnimationState` RETURN tags each state with its chip; `SpriteContents.AnimationState.tick` HEAD skips it while off. `ParticleEngine.createParticle` HEAD (next to pvpvisuals' ParticleChanger hook, both only ever cancel) and `ParticleEngine.add` HEAD (block-break crumbs); `BaseSpawner.clientTick` HEAD.
- **Needs a mod (not shipped; the rows say "Needs <mod>", or "Using <mod>" when the player installed it):** Connected textures and Emissive textures (Continuity, ETF), Custom item textures (CIT Resewn Continuation), Random mob textures (ETF), Custom sky (Nuit + Nuit Interop), Custom colours (Polytone, which its licence forbids bundling). The step-1 hand-in has versions, sizes and licences.
- **Bundled mods, `build.gradle` (integrator's file; integrator-approved, downloads user-approved):** a separate, commented "M3" block in `dependencies` nests Continuity 3.0.1+26.3, Entity Texture Features 7.2.9 and Nuit + Nuit Interop 1.0.0+mc26.3 (`compileOnly` + `include` + `localRuntime`, `-PnoVisualsMods` runs without them), and the four jars join `vendoredJars` for the SHA-256 check. Jars, `.sha256`, licence texts and sources are in `libs/` (see `libs/README.md`). F2's Sodium/Lithium/FerriteCore/ImmediatelyFast block is separate; the integrator merges the two.
- **Visuals rows driven by mods:** Connected textures (Continuity; a switch now, not Off/Fast/Fancy, since Continuity has no levels), Random mob textures (ETF), Emissive textures (Continuity and ETF), Custom sky (Nuit). Each reads and writes the mod's own config, so its own screens agree. On the first start with a bundled copy, its features are turned off once (parity); a copy the player installed keeps its config. CIT Resewn (player-installed) is driven by reflection on its public config; Polytone shows "Using Polytone" only. Otherwise these rows say "Needs CIT Resewn / install it yourself" and "Needs Polytone / install it yourself".
- **With Sodium 0.9.4 (`-PwithSodium`), checked in-game:** Continuity, ETF, Nuit and Nuit Interop load with no mixin errors; Continuity also lists its two options in Sodium's video settings (same config, so they agree with the page). Connected textures, Natural textures, Better grass and Dynamic lights work unchanged (Sodium meshes through FRAPI and its light cache calls vanilla `LightCoordsUtil.getLightCoords`, which M3 hooks). Clear water needed one more hook: `visuals.SodiumFluidVisualsMixin` (`@Pseudo`, skipped without Sodium) wraps `ColorARGB.toABGR` in Sodium's `DefaultFluidRenderer.updateQuad`.
## CR-M6-11: the Jello Click GUI fits small windows; Text element's default place (M6, 2026-12-13; the integrator's task)

- **Click GUI (C1's files, `ClickGuiScreen`, `PanelGroup`).** A window smaller than the 1.16 grid of 200x320 panels
  (right edge 860, bottom 680; Minecraft's default 854x480 cut the second row off under its title bars) now gets a
  compact grid: the panels are laid out again, centred with a 12 px margin and 10 px gaps, at most 200x320 and shorter
  to fit (223 px at 854x480: the title bar and about five module rows, the rest scrolling inside the panel as before).
  Four columns while a panel can stay 150 wide, else two. `ClickGuiScreen.layoutCompactGrid` sets
  `PanelGroup.compactSlot` each frame; a panel with a slot sits in it and cannot be dragged, and keeps saving its own
  (dragged) place, which it takes back once the window is large enough again. Windows that hold the 1.16 grid
  (1280x720 and up) have no slot: same sizes, positions and dragging as before, pixel for pixel. The settings popup
  grows from the compact panel the same way.
- **`TextElement` (M6)** defaults to the middle of the right edge instead of 150 px above the hotbar centre, where it
  covered M1's Speedometer at 854x480 (Armor, Saturation, Cooldowns and the Speedometer crowd that spot). Saved
  `hud.json` layouts keep where the user put it.
- `HudCapture` gains `SIGMA_HUD_CAPTURE_MODE=clickgui` (dev only).

## Lane F2: merge of main c0ead9d (M1, M7, M3) into the performance-mods branch, 2026-12-13
- **fabric.mod.json:** the `client` entrypoints keep M7's `jello.cosmetics.CosmeticsClient` and add F2's `jello.gui.impl.jello.settings.PerformanceMods` after it. The `custom."lithium:options"` block is unchanged. M3 and M7 added no other keys there.
- **build.gradle** (merged by git; checked):
  - `vendoredJars` has both lists: F2's Lithium, FerriteCore and ImmediatelyFast, and M3's Continuity, ETF, Nuit and Nuit Interop.
  - Both dependency blocks are present, with both switches: `-PwithPerfMods` (F2's four are off in dev runs unless asked for) and `-PnoVisualsMods` (M3's four are on in dev runs unless turned off).
  - A normal `./gradlew build` nests all eight under `META-INF/jars/`, each byte-identical to `libs/`, and their licences under `META-INF/licenses/`.
- **libs/README.md:** both sections kept, F2's "Bundled performance mods", then M3's "OptiFine-style visuals mods".
- **JelloSettingsScreen:**
  - The category order is Screens, Interface, Notifications, Performance, Visuals, About.
  - `Category` keeps both `footer` (F2's restart bar) and `page` (M3's `VisualsPage`), and M3's `categoryIndex(String)` is kept.
  - M3's page now gets `!alertOpen()` (no hover while either the vanilla-menu or the restart alert is open) in place of `!vanillaMenuAlert.isHovered()`.
- **DevShot:**
  - `jsettings-visuals` and M3's lookup of About by name are kept.
  - `jsettings-performance` (and `-off`/`-on`) now finds its page with `categoryIndex("Performance")` too, so no index is hard-coded.
- **libs/licenses/BUNDLED-MODS.md** says it lists the four performance mods and points to the visuals mods' licences beside it.
- **Checked after the merge:**
  - `./gradlew build -x test` passes.
  - The Performance and Visuals pages were shot at 1920x1080 and 854x480 with all eight mods loaded; all six categories fit the sidebar at 854x480.
  - With `-PwithPerfMods` and M3's mods, the M2 in-world check (Jesus, AntiCactus, Phase) passes 4/4, and Lithium still force-disables its movement collision mixin.
  - No mixin errors. The only mixin line is a WARN: ETF's optional Iris mixin cannot load `net.irisshaders.iris.layer.OuterWrappedRenderType`, because Iris is not installed. It is not new with F2's mods: it was absent from F2's pre-merge runs with all four performance mods.

## G1: bundled mods as separate jars (build.gradle)
- **What:** `include` is gone for Baritone, Sodium, Lithium, FerriteCore, ImmediatelyFast, Continuity, Entity Texture Features, Nuit and Nuit Interop (`compileOnly` and the dev `localRuntime` flags are unchanged). New task `bundledMods` (run by `assemble`/`build`, after `verifyVendoredLibs`) copies the unmodified jars to `build/libs/mods/` with `bundled-mods.json`; the manifest is also in the Jello jar at `META-INF/jello/bundled-mods.json`. MinecraftAuth and the lenni0451 libraries stay nested.
- **Jello side:** new `jello.hooks.BundledMods` (is the loaded copy one Jello ships: manifest file name, or nested in Jello for older builds) used by `VisualsMods` (first-start defaults) and `PerformanceMods` ("your copy"); `SodiumFluidVisualsMixin` moved into `mixin.compat.sodium` so `CompatMixinPlugin` skips it without Sodium; the "Baritone isn't loaded" reason text. Format and launcher notes: `..\SigmaRemade-progress\launcher\G1.md`.

## J6 icons: Jello window icon and title (2026-12-17; the integrator's task, user-approved mockup)
- **fabric.mod.json (frozen contract file):** one line, `{ "config": "sigma.j6icons.mixins.json", "environment": "client" }`, after `sigma.j6hud`.
- **New, icons-owned:** `sigma.j6icons.mixins.json`, `mixin/j6icons/**` (`WindowIconMixin` wraps `IconSet.getStandardIcons` inside `Window.setIcon` and passes Jello's PNGs; `MinecraftTitleMixin` turns `Minecraft.createTitle`'s "Minecraft* 26.3" into "Jello 6", keeping vanilla's " - Singleplayer" and similar), `jello/icons/JelloWindow`, and `assets/sigma/icons/window/icon_{16,20,24,32,40,48,64,128,256}.png`. If the PNGs are missing, the window keeps Minecraft's icon.
- **Windows:** SDL builds one icon from the 256 px image for both the title bar and the taskbar, which Windows shrinks to specks. After vanilla's `setIcon`, `WindowIconMixin` also sends the window its small (16 px) and big (32 px) icons at the display's scale (`WM_SETICON`, through the JNA the game already ships), so the pixel J shows there.
- **Remove:** the `fabric.mod.json` line, the mixin config, `mixin/j6icons/`, `jello/icons/` and `assets/sigma/icons/window/`.

## CR-LIBS-1: the add-on jars come from their authors' releases, not from the repository (build.gradle; 2026-12-17, the integrator's task)
- **Why:** the user doesn't want Jello to carry other authors' files. Releases already hold only Jello's own (the launcher downloads the add-ons from Modrinth or GitHub), but `libs/` still tracked ten third-party jars (about 21 MB) that the build compiles against and copies to `build/libs/mods/`.
- **Request, `build.gradle` (frozen):**
  - The `flatDir { dirs 'libs' }` repository goes. Two repositories come in, each with `exclusiveContent` so only its own group is looked up there:
    - Modrinth's Maven, `https://api.modrinth.com/maven`, for group `maven.modrinth`.
    - An Ivy repository on `https://github.com/cabaletta/baritone/releases/download` (pattern `v[revision]/[module]-[revision].[ext]`, artifact-only metadata) for group `cabaletta`.
  - `vendoredJars` and `verifyVendoredLibs` are replaced by an `addons` map (mod id: coordinate + file name) and the `verifyAddonJars` task. `verifyAddonJars` resolves each add-on alone (a detached, non-transitive configuration) and checks it against the **unchanged** `libs/<file>.sha256` pin before `compileJava` and `bundledMods` run. ViaFabricPlus is fetched and checked only with `-PwithVia`.
  - Every `compileOnly`/`localRuntime` notation and `bundledModsFiles` use the same coordinates (`addonDep(id)`). The dev flags (`-PnoBaritone`, `-PwithPerfMods`, `-PwithSodium`, `-PwithVia`, `-PnoVisualsMods`) and `bundledModList` are unchanged.
- **Coordinates** (each names one exact upload; sizes match `libs/README.md`, checked by HEAD request before anything was fetched):

  | Mod id | Coordinate | Resolves to | Bytes |
  |---|---|---|---|
  | baritone | `cabaletta:baritone-api-fabric:1.20.0` | `github.com/cabaletta/baritone/releases/download/v1.20.0/baritone-api-fabric-1.20.0.jar` | 4,821,430 |
  | sodium | `maven.modrinth:AANobbMI:WpLMZKBh` | `cdn.modrinth.com/data/AANobbMI/versions/WpLMZKBh/sodium-fabric-0.9.4%2Bmc26.3.jar` | 1,918,734 |
  | lithium | `maven.modrinth:gvQqBUqZ:W9og9eYF` | `…/gvQqBUqZ/versions/W9og9eYF/lithium-fabric-0.26.6%2Bmc26.3.jar` | 924,614 |
  | ferritecore | `maven.modrinth:uXXizFIs:d5ddUdiB` | `…/uXXizFIs/versions/d5ddUdiB/ferritecore-9.0.0-fabric.jar` | 72,677 |
  | immediatelyfast | `maven.modrinth:5ZwdcRci:3MP9UR23` | `…/5ZwdcRci/versions/3MP9UR23/ImmediatelyFast-Fabric-1.17.1%2B26.3.jar` | 99,586 |
  | continuity | `maven.modrinth:1IjD5062:Jt2sCWTQ` | `…/1IjD5062/versions/Jt2sCWTQ/continuity-3.0.1%2B26.3.jar` | 1,002,033 |
  | entity_texture_features | `maven.modrinth:BVzZfTc1:vkh5x5qi` | `…/BVzZfTc1/versions/vkh5x5qi/entity_texture_features-7.2.9-26.3-fabric.jar` | 808,641 |
  | nuit | `maven.modrinth:YBz7DOs8:HWRWbb4u` | `…/YBz7DOs8/versions/HWRWbb4u/nuit-fabric-1.0.0%2Bmc26.3.jar` | 797,705 |
  | nuit_interop | `maven.modrinth:HpdHOPOp:Dda2CG1t` | `…/HpdHOPOp/versions/Dda2CG1t/nuit-interop-fabric-1.0.0%2Bmc26.3.jar` | 771,911 |
  | viafabricplus (dev) | `maven.modrinth:rIC2XJV4:SEqOLZ4C` | `…/rIC2XJV4/versions/SEqOLZ4C/ViaFabricPlus-5.1.4.jar` | 10,420,655 |

  Modrinth's Maven answers `maven.modrinth:<project id>:<version id>` with a redirect to the same `cdn.modrinth.com` address that `make-release.ps1` writes into `compatible-mods.json`, so the build, the release check and the launcher all take the same file.
- **Other files (not frozen):** `libs/*.jar` and `libs/dev/*.jar` deleted; `.gitignore` ignores `/libs/**/*.jar`; `libs/README.md` gains the coordinates table and the new task name. The pins, `libs/licenses/` and `baritone-1.20.0-checksums.txt` stay.
- **`launcher/release/make-release.ps1`:** no change. It reads only `build/libs/mods/bundled-mods.json` and `libs/<file>.sha256`, and both are the same as before.
- **`launcher/release/addon-sources.json`:** no change. Its Modrinth project and version ids are the ones the build now fetches. An optional later step: make it the single list both use (the build would read it instead of `addons`). The shared pins already catch any drift, because a release fails when the two disagree.
- **`bundled-mods.json`:** unchanged. Every field comes from the jar's bytes plus `bundledModList`, and the bytes are the pinned ones.
- **Tested:** with JDK 25.0.5.1+2 and the ten jars deleted from the checkout (downloads user-approved, 2026-12-17). `./gradlew build -x test` passes, with the configuration cache stored and reused. `build/libs/mods/` (nine jars + `bundled-mods.json`) is byte-identical to a baseline `bundledMods` run from the committed jars, and so is `META-INF/jello/bundled-mods.json` in the Jello jar. `-PwithVia verifyAddonJars` fetches and checks ViaFabricPlus. After the first fetch, `--offline` builds work. A wrong pin fails `verifyAddonJars` ("SHA-256 mismatch for YBz7DOs8-HWRWbb4u.jar (pin nuit-fabric-1.0.0+mc26.3.jar.sha256)"). None of the Modrinth POMs declares dependencies.
- **Still other authors' files after this (not in scope):** MinecraftAuth 5.0.2 and lenni0451 `httpclient`/`gson` 1.9.2 are still nested in the Jello jar (`include`, from Maven Central), so the release jar does carry them. `gradle/wrapper/gradle-wrapper.jar` (Gradle, Apache-2.0) is tracked, as in every Gradle project. `libs/licenses/` holds the add-ons' licence texts, which the Jello jar ships in `META-INF/licenses/`. `baritone-1.20.0-checksums.txt` is Baritone's release `checksums.txt` (SHA-1 hashes only).
- **Git history (the user's decision; nothing is rewritten here):** deleting the jars now leaves them in every earlier commit. Five commits on `origin/main` touch them (`c0869ca5`, `039ed372`, `54612f93`, `0786db8c`, `0f1c2781`). All four public tags (`client-`/`launcher-v6.0.0-beta.1` and `-beta.1.1`) have them in their trees, so GitHub's "Source code" zip/tar.gz on those releases contain them. Options:
  1. **Keep history.** The jars leave the current tree only; old commits, the four tags and their source archives keep them. They were committed under licences that allow redistribution (LGPL-3.0, MIT, PolyForm Shield 1.0.0, with the licence texts). No disruption.
  2. **Rewrite history** with `git filter-repo --invert-paths --path-glob 'libs/*.jar' --path-glob 'libs/dev/*.jar'`, then force-push `main` and re-point and force-push the four tags. Every commit from `c0869ca5` on gets a new SHA. Every worktree, lane branch and clone must be re-cloned or rebased, and SHAs quoted in docs and notes go stale. GitHub keeps old commits reachable by SHA (and in forks and `refs/pull/*`) until GitHub Support purges them ("Removing sensitive data from a repository").
  3. **One fresh commit:** force-push an orphan commit of the current tree as `main` and re-create the tags. Simplest, but drops all public history; same caveat about old SHAs until GitHub purges them.
  4. **Delete and re-create the GitHub repository** from (2) or (3). This is the only way that doesn't need GitHub Support to make the old objects unreachable. It loses stars, issues and release pages, so the releases must be uploaded again under the same tag names the launcher reads.

## CR-VIA-1: ViaFabricPlus becomes a compatible add-on, off by default (build.gradle; 2026-12-17, the user's request via the integrator)
- **Why:** the user asked to "add Via mods to the compatible mods". ViaFabricPlus 5.1.4 (`maven.modrinth:rIC2XJV4:SEqOLZ4C`, pinned since CR-LIBS-1) is the only jar needed. It nests ViaVersion 5.12.3, ViaBackwards 5.12.3, ViaAprilFools 4.2.4, ViaLegacy 3.1.1-SNAPSHOT and their libraries (`provides: viaversion, viabackwards`), and depends only on Fabric API modules, Minecraft 26.3 and Java 25. No other Via jar is added.
- **Request, `build.gradle` (frozen):**
  - In `addons`, `viafabricplus.file` becomes `ViaFabricPlus-5.1.4.jar`; its pin moved from `libs/dev/` to `libs/ViaFabricPlus-5.1.4.jar.sha256` (same hash, `43e23213…`), where `make-release.ps1` looks for it.
  - `verifyAddonJars` now checks it on every build (no longer only with `-PwithVia`). Dev `runClient` still loads it only with `-PwithVia`.
  - `bundledModList` gains `viafabricplus` (category `multiplayer`, `GPL-3.0-or-later`, licence file `GPL-3.0.txt`, which is byte-identical to the jar's own `LICENSE_viafabricplus` apart from a final newline, `defaultOn: false`). `bundledMods` writes an entry's `defaultOn` when it has one, else `true` as before.
- **`bundled-mods.json`:** one new entry at the end. The nine others are unchanged, byte for byte; `build/libs/mods/` gains `ViaFabricPlus-5.1.4.jar` (10,420,655 B).
- **Launcher (not frozen):**
  - `launcher/release/addon-sources.json` gains `"viafabricplus": { "modrinth": ["rIC2XJV4", "SEqOLZ4C"] }`, which `make-release.ps1` turns into `https://cdn.modrinth.com/data/rIC2XJV4/versions/SEqOLZ4C/ViaFabricPlus-5.1.4.jar`.
  - `jello-core/src/mods.rs` `BUILTIN_MODS` gains ViaFabricPlus ("Join servers on other Minecraft versions", tile `#21618c` from its icon) with `default_on: false`, so `make-release.ps1` gives it the `viafabricplus` switch. The `shots_mods` test lists it.
  - Its icon comes from the jar or Modrinth like the others.
  - `screens/mods.rs` `managed()` now also hides a player's own `viafabricplus` jar from "Your mods", as it does for Sodium and the rest.
- **Off by default, because:**
  1. It changes how the game talks to every server.
  2. Some servers ban it by name: Jello's own `server-rules.json` notes "Multi-version mods (ViaFabric) are banned by name" for one server.
  3. It was never loaded before, so no profile changes behaviour.
  4. It is the largest add-on (10 MB, as much as the other nine together).
- **Client:** no change needed. `compat/via/ViaCompat` already detects it with `FabricLoader.isModLoaded("viafabricplus")` and falls back to the native version without it. Gaps (reported, not built):
  - Jello Multiplayer has no version slider; only vanilla's multiplayer screen gets the Jello Portal (`JelloPortal.shouldShow`).
  - Nothing says "Needs ViaFabricPlus" when it is off.
  - `ServerRules` ignores the protocol version and never reads that server's "ViaFabric banned" note, so Legit mode doesn't warn.
  - Movement modules' older-version adaptations (`ViaGates`, `MovementVersions`) don't look at Legit mode.
  - **Follow-up (CR-VIA-1 gaps, branch `claude/strange-lichterman-2f63db`, no frozen file changed):** Jello Multiplayer has its own Jello Portal while ViaFabricPlus is present (`multiplayer/VersionPicker`); `server-rules.json` revision 3 adds `versionMods` (PvP Legacy bans it), and Jello Legit warns before joining such a server with ViaFabricPlus loaded (`network.ViaJoinWarning`, `mixin.via.ConnectScreenViaMixin`); in Jello Legit the movement fixes in `ViaGates` stand down. Still open: nothing says "Needs ViaFabricPlus" when it is off. See `docs/VIA_ADAPTATIONS.md` (C1/C2 and lane A).
- **Release notes:** `launcher/release/notes/client-next.md` is a draft for the next client release, with ViaFabricPlus in "Compatible add-ons" (licence and source link at commit `a6b1bf58`, the jar's `vfp:implVersion`).
- **Tested:**
  - `./gradlew build -x test` passes.
  - `bundled-mods.json` differs from the CR-LIBS-1 baseline only by the new entry; the copy in the Jello jar matches.
  - `cargo test -p jello-core` and `cargo test -p jello-launcher` pass.
  - `make-release.ps1`'s switch and address parsing, run on the new files, gives `viafabricplus` and the address above.

## CR-LIBS-2, launcher half: MinecraftAuth and the lenni0451 libraries go on the game's classpath (launcher only, nothing frozen; 2026-12-17, branch claude/wonderful-hermann-0a5e11)
- **What it delivers:** the launcher side of the CR-LIBS-2 proposal (branch `claude/dreamy-grothendieck-02c235`). Merge it first or together with that branch. The first client release without the nested jars sets `launcher_min` to the launcher release that has this.
- **`compatible-mods.json`** (still `jello-addons/1`): an optional `libraries` array of `{name, url, sha256, size, license, page}`.
  - `AddonList.libraries` defaults to empty, so older lists read as before, and older launchers ignore the array.
  - `allowed_library_url` accepts exactly `https://repo1.maven.org/maven2/` plus the Maven path of `name`, nothing else. The loopback test server of `JELLO_UPDATE_API` uses its own `/maven2/`.
  - `name` must be a plain `group:artifact:version`: letters, digits, `.`, `_` and `-`, with no part starting or ending with `.` and no `..` (`jello_game::library_path`). A bad entry makes the whole list unreadable, the same as a bad add-on.
- **Play** (`UpdateState::start_client`, which now also takes the shared `game/libraries` folder):
  - The libraries that are missing or differ are fetched with the existing SHA-256-checked download, straight into `game/libraries/<maven path>`.
  - The release's list goes into `<mods>/.jello-libraries.json` (`jello_game::LIBRARY_RECORD`), written after the client files are in place.
  - A library that can't be fetched is left out the way an add-on is ("Playing without MinecraftAuth: repo1.maven.org didn't answer. Jello tries again next time."), and the game starts without Microsoft login.
  - When the add-on list can't be read, the record stays as it was.
  - A `JELLO_DEV_JAR` run skips Play's client update, so it only has the libraries a release already recorded in that mods folder.
- **`jello-game` `assemble`** (`prepare` and `Prepared::load`):
  - The recorded libraries that are on disk go on the classpath, before the game jar.
  - If the game's version JSON already has a library with the same group and artifact, the game's version is kept.
  - Fabric Loader loads them as plain classpath libraries (they are not in the mod list).
- **`make-release.ps1`:**
  - It builds `libraries` from `launcher/release/library-sources.json` (name, size, licence, page), using pins `libs/<artifact>-<version>.jar.sha256`: `MinecraftAuth-5.0.2`, `httpclient-1.9.2`, `gson-1.9.2`, with the SHA-256s of CR-LIBS-2's pins table.
  - The release fails unless each Maven Central address gives exactly those bytes and that size, with no redirect (the launcher follows none to Maven Central).
  - `-SkipAddonCheck` skips these checks too.
- **Tested:**
  - `cargo test -p jello-game -p jello-launcher` passes (29 + 41). The new tests cover the URL rule, list parsing, a whole Play on the sample source, and the classpath from the record.
  - `make-release.ps1 -SkipAddonCheck` writes the `libraries` array shown in the proposal.
  - **End to end:** a sandbox Jello home (copy of the game files) and a loopback fake client release with the client jar built from `claude/dreamy-grothendieck-02c235` (no `META-INF/jars/`). The libraries were served from the Gradle cache's jars, the same bytes as the pins, under `/maven2/`. The launcher was run with `--autoplay` and an offline name.
    - Play fetched the jar and the three libraries and wrote the record. The game started with "Jello 6.0.0 loaded".
    - The alt manager's device-code DevShot showed a real Microsoft device code instead of "Microsoft login is not installed" (`SigmaRemade-progress/libs-2/launcher-devicecode.png`).
  - **Maven Central (user-approved, 2026-12-17):** `make-release.ps1` without `-SkipAddonCheck`, on an empty add-on list, downloaded the three `repo1.maven.org` addresses. Each gave exactly the pinned SHA-256 and size with no redirect, and the release check passed.
## CR-LIBS-2: MinecraftAuth and the lenni0451 libraries leave the Jello jar (build.gradle; 2026-12-17, the integrator's task)
- **Why:** this follows CR-LIBS-1. The release jar still nests `net.raphimc:MinecraftAuth:5.0.2` (LGPL-3.0) and `net.lenni0451.commons:httpclient` / `gson` `1.9.2` (MIT) under `META-INF/jars/`. Loom also rewrites each nested jar by adding a generated `fabric.mod.json`, so the copies Jello ships aren't even the authors' bytes. MinecraftAuth, for example, is 175,855 bytes on Maven Central and 178,595 bytes nested.
- **How hard the dependency was, from reading the code (not run on the old build):**
  - Only `MicrosoftLogin` imported MinecraftAuth, and startup never touches it, so Jello boots without the jars.
  - The first Microsoft action, however, threw `NoClassDefFoundError`. That is an Error, not the `AccountLoginException` every caller catches.
  - "Device code" / "Web login" would kill the login thread and leave the dialog waiting forever.
  - Double-clicking a saved Microsoft alt would kill the alt-login thread with its spinner stuck.
  - Offline alts and the launcher's own session were not affected.
- **Request, `build.gradle` (frozen):**
  - Replace `implementation` plus the three `include` lines with:
    ```groovy
    compileOnly 'net.raphimc:MinecraftAuth:5.0.2'
    if (!project.hasProperty('noMicrosoftLogin')) {
        localRuntime 'net.raphimc:MinecraftAuth:5.0.2'   // dev runClient only; `-PnoMicrosoftLogin` runs without it
    }
    ```
    `mavenCentral()` stays. The flag follows the `-PnoBaritone` pattern.
  - Reword the G1 comment ("still nested").
  - Result: the jar has no `META-INF/jars/` and the built `fabric.mod.json` has no `"jars"`. The jar shrinks from 20,859,085 to 20,600,964 bytes. The only class in it that names `net/raphimc` or `net/lenni0451` is `MinecraftAuthBackend`.
- **Jello side (lane C2's files, done on the branch):**
  - `MicrosoftLogin` keeps its API but no longer imports MinecraftAuth.
    - `isAvailable()` looks for one class from each jar, without loading it.
    - Without the jars, `deviceCodeLogin` and `refresh` throw `AccountLoginException(MicrosoftLogin.UNAVAILABLE)`: "Microsoft login is not installed. Start Jello from the Jello launcher to use Microsoft alts."
    - A `LinkageError` from a broken or wrong-version jar becomes the same message.
  - New package-private `MinecraftAuthBackend` holds all the MinecraftAuth code. The JVM loads it only after that check passes.
  - `AltManagerScreen.loginToAccount`: when a saved Microsoft alt fails for that reason, an alert says why. Before, it showed only the grey cross.
  - A failed login never changes an alt's `msaSession`, so saved alts work again once the jars are there.
  - New test `MicrosoftLoginWithoutLibrariesTest`: a class loader hides `net.raphimc` and `net.lenni0451`.
  - The `libs/README.md` rows are updated.
- **Getting the jars to players: proposal for the launcher lane, not built on the branch:**
  1. **Release.**
     - `compatible-mods.json` gets an optional `libraries` array. Each entry is `{ "name": "net.raphimc:MinecraftAuth:5.0.2", "url": "https://repo1.maven.org/maven2/net/raphimc/MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar", "sha256": "…", "size": 175855, "license": "LGPL-3.0-only", "page": "https://github.com/RaphiMC/MinecraftAuth" }`.
     - The schema stays `jello-addons/1`. serde ignores unknown fields, so an older launcher reads the list and simply installs no libraries.
     - `make-release.ps1` builds the array from a source list next to `addon-sources.json`. Exactly as for add-ons, it refuses the release unless each address gives the bytes pinned in `libs/<artifact>-<version>.jar.sha256`.
  2. **Launcher, `jello-launcher/src/updater.rs`.**
     - `AddonList` gets `libraries` (empty by default).
     - A new `allowed_library_url` accepts only `https://repo1.maven.org/maven2/` and requires the path to be the Maven path of `name`, so the list can't write outside the libraries folder.
     - Play fetches each jar with the existing SHA-256-checked download into the shared `game/libraries/<maven path>`, where Mojang's and Fabric's libraries already are. It records the profile's list next to the client record in the mods folder.
  3. **`jello-game/src/install.rs`.**
     - `InstallSpec` gets the recorded library paths, and `assemble()` appends them to `classpath`. `Prepared::load` reads the same record, so a quick start keeps them.
     - Fabric Loader treats a classpath jar that is neither the game nor a mod as a game library visible to mods. That is how Mojang's Gson and Guava reach mods, and dev `runClient` loads MinecraftAuth the same way (plain classpath, not nested).
     - Still to test once: a game started by the launcher.
  4. **Order.** The launcher change ships first. The first client release without the nested jars sets `launcher_min` to that launcher, so an older launcher keeps the previous client instead of installing one without Microsoft login.
  - **Not the mods folder or `-Dfabric.addMods`:** these are plain Java libraries with no `fabric.mod.json`. Fabric loads them as mods only when Loom wraps them, which is what `include` did.
- **Without the Jello launcher** (Prism, MultiMC, the vanilla launcher with a Fabric profile):
  - Jello starts, and everything except Microsoft login works.
  - "Device code", "Web login" and double-clicking a Microsoft alt show the message above.
  - Offline alts and the session the player's own launcher signed in with are unaffected.
  - Ways to close the gap later, if wanted:
    - **(a)** The player adds the three jars to their launcher's classpath (in Prism or MultiMC, a custom library component). This works with this branch as it is, but isn't friendly.
    - **(b)** Jello downloads the jars itself the first time the player presses "Device code": Maven Central, the same pins, into the game folder, then loads the backend in its own class loader. This is a runtime download, not redistribution. It needs a small class-loader shim and a line telling the player what is being fetched.
    - **(c)** Replace MinecraftAuth with Jello's own device-code flow: Microsoft device code, then Xbox Live, XSTS and Minecraft services, about 200 lines on `java.net.http` and Minecraft's Gson.
      - Gains: no third-party library anywhere, and it works in every launcher.
      - Costs: writing and keeping auth code, and reading MinecraftAuth's saved `msaSession` JSON once so existing alts keep working.
  - Recommendation: the launcher route now, and (c) if Microsoft login outside the Jello launcher matters.
- **Pins:** computed from the jars Gradle fetched from Maven Central (`mavenCentral()`, checked by Gradle against Central's `.sha1`). The `repo1.maven.org` addresses were not fetched here.

  | Coordinate | Address | Bytes | SHA-256 | SHA-1 | Licence |
  |---|---|---|---|---|---|
  | `net.raphimc:MinecraftAuth:5.0.2` | `https://repo1.maven.org/maven2/net/raphimc/MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar` | 175,855 | `5bb0bb27c423dbe627f637dc5e3db54abd929137d39546b5e3fed762c2dab6a8` | `ad5f5f55c37178e13fdc67a6fac37287e353d0fb` | LGPL-3.0 |
  | `net.lenni0451.commons:httpclient:1.9.2` | `https://repo1.maven.org/maven2/net/lenni0451/commons/httpclient/1.9.2/httpclient-1.9.2.jar` | 103,371 | `d8b2a49a536d9e9294e39292827f9978f304438081d7726bc5395d2dae8a0e5c` | `6222a51fecb7197cecd09216b5a95765df504065` | MIT |
  | `net.lenni0451.commons:gson:1.9.2` | `https://repo1.maven.org/maven2/net/lenni0451/commons/gson/1.9.2/gson-1.9.2.jar` | 16,973 | `62e171daa022de3929ba4898f290dfe1a98e482b9f719db34e1da57970f84617` | `63d22a3ffda0e280ef30e48ff52bde3700e675f2` | MIT |

  MinecraftAuth's POM also lists `com.google.code.gson:gson:2.14.0`. Minecraft supplies Gson, as it did when the jars were nested.
- **Tested** with JDK 25.0.5.1+2, offline from the Gradle cache (nothing downloaded):
  - `./gradlew build -x test` passes, and `unzip -l build/libs/sigma-6.0.0.jar` lists no `META-INF/jars/`.
  - `./gradlew test`: the 4 new tests pass. 2 `SpotlightSearchTest` tests fail with `main`'s `build.gradle` too.
  - `runClient -PnoMicrosoftLogin`: "Jello 6.0.0 loaded" with no class errors.
    - The `altmanager-devicecode` DevShot shows "Login failed: Microsoft login is not installed…".
    - Double-clicking a saved Microsoft alt shows the new alert, and its `msaSession` in `alts.json` is byte-for-byte unchanged.
  - Control run without the flag: the same alt reaches MinecraftAuth and fails as an ordinary bad session ("Microsoft session expired…"), with no alert.
  - Shots are in `..\SigmaRemade-progress\libs-2\`.

## CR-J5HUD-1: the Jello 5 HUD lane's own mixin config (fabric.mod.json; 2026-12-17, the user's request via the integrator)
- **Change:** one line in `fabric.mod.json`, `{ "config": "sigma.j5hud.mixins.json", "environment": "client" }`, after `sigma.j6icons`.
- **Why:** the user asked for the in-game HUD, the ClickGUI with its music player and the music spectrum to keep their Jello 5 look in Jello and Jello Legit, whichever style is chosen. `GuiHudStyleMixin` wraps two HUD calls inside `Gui.extractRenderState` in `JelloUi.jello5(...)`: `Hud.extractRenderState`, and `Hud.extractDeferredSubtitles`, which carries Fabric's last HUD layer (so the Sigma HUD pass) and which 26.3 runs after the screen. The screen drawn between them keeps the chosen style. Two `@WrapOperation`s (MixinExtras), no `@Overwrite`.
- **Nothing else frozen is touched:** `ModuleRegistry` (not frozen) loses the 29 Legit-only GUI modules from its Jello block; `ModuleRegistryTest`'s Jello count drops by 29.
- **Amended 2026-12-17 (no frozen file changes):** with a container screen or the inventory open, 26.3 draws `Hud.extractDeferredSubtitles` from `Screen.extractBackground` (also the pause screen and the loading overlay), outside the wrapped call, so the HUD took the Jello 6 style. `GuiHudStyleMixin` became `HudStyleMixin`: two `@WrapMethod`s on `Hud.extractRenderState` and `Hud.extractDeferredSubtitles` themselves, which cover every caller. Only `sigma.j5hud.mixins.json` changes. The Jello 6 HUD style itself was removed at the user's request (`HudLook` keeps one value per key).

## CR-VIA-2: ViaFabric, ViaVersion and ViaBackwards become a compatible add-on, off by default (build.gradle; 2026-12-17, the user's request via the integrator)
- **Why:** the user asked "make it support ViaFabric". Jello's Via features (Jello Portal, per-server pins, Legit's ban warning, the movement version rules) only knew ViaFabricPlus.
- **build.gradle:** `addons` gains `viafabric` (`maven.modrinth:YlKdE5VK:wNLPnJK1`, `ViaFabric-0.4.22+203-26.x.jar`), `viaversion` (`maven.modrinth:P1OZGk5p:XHMZp9nz`, `ViaVersion-5.13.2.jar`) and `viabackwards` (`maven.modrinth:NpvuJQoq:nNseUa6j`, `ViaBackwards-5.13.2.jar`), pinned in `libs/<file>.sha256` (Modrinth's SHA-512 matched first). `bundledModList` gains the three, `defaultOn: false`; `viaversion` and `viabackwards` have `requires: ['viafabric']`, so `make-release.ps1` puts them under the launcher's `viafabric` switch. `-PwithViaFabric` adds the three to `runClient`.
  - ViaVersion ships because ViaFabric nests 5.13.1-SNAPSHOT and ViaBackwards 5.13.2 disables itself on anything older ("VIABACKWARDS WILL NOW DISABLE", seen in the first dev run). Fabric loads the newest copy.
  - `verifyViaSet` (run by `bundledMods`, so by `build`, and by `runClient -PwithViaFabric`) reads ViaBackwards' `MINIMUM_VV_VERSION` and the ViaVersion that ViaFabric nests, and fails the build when the newest ViaVersion shipped is older than that minimum. Updating one of the three alone breaks the build, not the player's game.
- **Launcher:** `BUILTIN_MODS` gains "ViaFabric" ("Join other versions, with ViaBackwards", off). `EXCLUSIVE_MODS` pairs it with ViaFabricPlus (each mod's `breaks` names the other): turning one on turns the other off, in `ProfileStore::set_builtin_mod` and on the Mods screen. `managed()` hides `viaversion` and `viabackwards` jars from "Your mods". `addon-sources.json` gains the three Modrinth addresses.
- **Client:** `compat/via/ViaFabricBackend` talks to ViaFabric by reflection (names in its Javadoc): version list (what the installed translators reach), the global choice (written to ViaFabric's own config and saved), pins in a server's address (`example.com._v1_12_2.viafabric`), and the connected server's version from ViaVersion's connection. `ViaCompat.isLoaded()` covers both mods; `ViaCompat.modName()` names the one installed in the UI and messages. New `ViaCompat.emulatedVersion()`: the target under ViaFabricPlus, native under ViaFabric, which only translates packets; the mixins that work around ViaFabricPlus' movement emulation (A1, A2, A5, A7, Sprint Omni) read it, so they stay off under ViaFabric. Module rules about the server's version still read `targetVersion()`.
- **Checked:** a dev run with `-PwithViaFabric` (scenario `via-fabric`): ViaBackwards loads, the Jello Portal lists Auto-detect, 26.4.1 down to the oldest version ViaBackwards reaches, picking a version writes `enable-client-side: true` and its protocol to `config/ViaFabric/viafabric.yml`, and "Old Survival" (pinned to 1.12.2 in its address) shows "Version: 1.12.2 (set for this server in ViaFabric)". Not checked: joining a real server on another version (the capture runs have no network).

## Jello 6.0 beta 5 (approved 2026-12-17)

The user approved the beta 5 roadmap (`SigmaRemade-progress/jello6/beta5/ROADMAP.md`) with these answers: Minecraft 26.4.1 becomes the main version and 26.3 profiles keep working; port first, features merge onto it; launcher and client both 6.0.0-beta.5; Studio, Orbit and Spotify stay inside the client with on/off switches (no separate jars); launcher languages de, es, fr, pt-BR, pl, ru, zh-Hans (Simplified Chinese), ja; the client gets language support and a language choice in Jello Settings; Mac ships unsigned (ad-hoc signed, no notarization); every other planner recommendation stands.

Approved contract changes, made on the lane branch that needs them and checked at merge:

- **CR-B5-MC (lane b5-port):** `gradle.properties` `minecraft_version` 26.4.1 and `fabric_api_version` 0.169.5+26.4.1; whatever `build.gradle` and `fabric.mod.json` need for 26.4.1 (version ranges, add-on versions). Mixin and render changes per `beta5/mc264/PLAN.md`.
- **CR-B5-MC addendum (lane b5-port, 2026-12-17):** `build.gradle` gets the `mixcheck` task (`tools/mc264/mixcheck.py`), and `check` depends on it, so a missing mixin target fails `./gradlew build`; `-PskipMixcheck` skips it on purpose. Baritone, ViaFabricPlus, the ViaFabric set and Continuity have no 26.4.1 build: their 26.3 jars stay pinned as compile-time APIs only and do not run or ship until a 26.4.1 build is pinned.
- **CR-B5-MIX (every lane):** one `mixins` line in `fabric.mod.json` per beta 5 lane config, named `sigma.b5<lane>.mixins.json` (`b5hud`, `b5screens`, `b5chat`, `b5render`, `b5qol`, `b5world`, `b5combat`, `b5ai`, `b5orbit`, `b5lang`, `b5splash`, `b5spotify`, `b5atlas`), added only when the lane has mixins.
- **CR-B5-RULES:** `server-rules.json` revision 4. New groups, numbered here so lanes don't clash: **G21 Bots and auto walking** and **G22 Auto mining** (lane b5-ai-experience, per `beta5/ai/PLAN.md`), **G23 Inventory input helpers** (lane b5-modules-b, Quick Move; the modules plan called it G21). Lanes add their own Legit modules to existing groups; the integrator merges the revision.
- **CR-B5-AI:** `pathing/PathingService.java`, `PathStatus.java`, `PathingSettings.java`: javadoc only (no signature or enum change), per `beta5/ai/PLAN.md` section 8.
- **Shared stubs (this commit):** `jello/i18n/JelloText.java` (text lookup; every new player-visible string goes through it) and `jello/features/BuiltInFeature.java` (Studio, Orbit, Spotify switches). Lane b5-settings owns both and keeps their signatures.
- **ModuleRegistry:** marked blocks `B5-HUD` ... `B5-COMBAT` in the Jello block and in `createLegit()`; each module lane writes only between its own markers. `ModuleRegistryTest` counts stay the integrator's.

## CR-B5-KEY: a singleplayer world key is its save folder (lane b5-mapstore, MS8; Q6 answered yes, 2026-12-17)
- **What:** `WaypointsManager.getWorldKey()` returns `"local/<save folder>"` in singleplayer instead of `"local/<world name>"`. Servers keep `"server/<ip>"`. The work is in `waypoint/impl/WorldKeys.local(...)`.
- **Why:** two singleplayer worlds with the same name (Minecraft names the second folder "New World (1)") shared one map, one waypoint list and one timeline. Renaming a world lost all three.
- **Move:** for most worlds the folder and the name are the same, and nothing changes. The first time a world whose folder differs from its name is opened, its Atlas maps (`sigma5/atlas/`), waypoints (`sigma5/waypoints/`) and timeline (`sigma5/timeline/`) move from the name's key to the folder's key. This happens only when no other save has that name and nothing is kept under the folder's key yet. Otherwise they stay with the world whose folder has that name.
- **For other lanes:** anything that keeps data per `getWorldKey()` follows automatically. To be moved too, add its place to `WorldKeys.places(...)`. `WorldKeys.safe(key)` is the folder-name form that the Atlas and the timeline use.
- **Not changed (owners may want to follow):**
  - `SchematicManager.worldKey()` still uses the world name.
  - Studio's `InstantReplay` still records the world name, so `EditorScreen.waypointsOf` looks up `"local/<name>"`.
  - `TimelineRecorder`'s `off.txt` ("recording off for this world") lists keys, so a renamed world's "off" switch is not carried over.
### CR-B5-SPLASH-TEXT (lane b5-splash, 2026-12-17): ViaBackwards joins newer servers, not older ones (build.gradle, text only)

The integrator's brief for lane b5-splash asked to check what ViaBackwards does and correct the docs. On a client, ViaVersion is what joins older servers and ViaBackwards what joins newer ones (ViaFabric's README: with ViaVersion "your client can connect to older versions"; adding ViaBackwards, "your client can connect to newer versions"). The dev run agrees: ViaFabric lists 26.4.1 only with ViaBackwards. `build.gradle` changes in text only: the comment above `viafabric` and the `viabackwards` description in `bundledModList` ("Lets ViaFabric join newer servers (26.4)"); no dependency, version or behaviour changes. Also corrected: `libs/README.md` and the `ViaFabricBackend` javadoc. Left for the launcher lane: the comment above `viafabric` in `launcher/crates/jello-core/src/mods.rs` (lane b5-l-versions edits the next line).

## CR-B5-AI-FACADE: the built-in engine behind `JelloAi` (lane b5-ai-engine, AI-4, 2026-12-18; on main in 6475685e)
- **What:** `ai/api/JelloAi.java` gets `static void installBuiltIn(@Nullable JelloAi engine)`. It stores the engine in `IdleJelloAi.builtIn`, next to `installed`. `get()` returns the installed engine first, then the built-in one, then `IDLE`. `install(null)` now goes back to the built-in engine instead of `IDLE`. No method was renamed or removed, and every other `JelloAi` method is unchanged.
- **Why:** Jello AI's own engine (`JelloAiStartup`, run from `WaypointsManager.init()`) must be what `get()` returns in a normal game. The dev harness's fakes still go in front with `install(engine)` and come back off with `install(null)`. Before this, taking a fake off left the facade idle until a restart.
- **For other lanes:** nothing to change. Code that calls `JelloAi.get()` reaches the real engine from start-up on (with no world it is there, but `available()` is false), and gets `IDLE` only before start-up. Only test and dev code calls `install`.
## CR-B5-ELYTRA-3: Fly there's take-off choice, preview in world, and how a flight ended (lane b5-elytra, 2026-12-18; the user said yes via the integrator)
- **Contract:** `ai/api/ElytraFlight.java`, additive. Every new method has a default, so `IDLE` and any other implementation are unchanged.
- **What:**
  - `enum TakeOff { FROM_HERE, HIGH_SPOT_FIRST }`: Go to's "Take off" choice (board r2-g4).
  - `@Nullable BlockPos takeOffSpot(pos, dim)`: where HIGH_SPOT_FIRST walks to before taking off. It is a higher spot within about 32 blocks, with room to jump and a clear climb towards the place. Null when where the player stands is as good. Kept per place for a second.
  - `FlightEstimate estimate(pos, yKnown, dim, TakeOff)`: the numbers for a take-off from that spot.
  - `boolean preview(pos, yKnown, dim, label, TakeOff)`, `previewing()` and `cancelPreview()`: "Preview in world" draws the flight's sky ribbon without taking off, whatever Show path says. A flight starting, a world change or a dimension change ends it.
  - `record Ending(long flight, Outcome {LANDED, STOPPED, FAILED}, String message, double distanceLeft)`, `@Nullable Ending lastEnding()` and `long flightNumber()`: how the last flight ended, cleared when `flyTo` starts one. A job that runs a flight reads its result here once `flying()` goes false. The flight number lets it tell its own flight's ending from the one before, and `distanceLeft` lets it say "Stopped 40 m short" (b5-ai-engine's asks).
- **Why:** the user approved the Fly there card with the take-off choice, Preview in world and Add to queue. `flyTo` still takes off where the player is. Jello AI does the walk to the take-off spot, and a queued flight has to be a Jello AI job.
- **Still to agree (b5-elytra with b5-ai-engine):** a flight as a `JobSpec`, so that Add to queue, the H-key-style preview keys (Enter / Shift Enter / Esc) and the history work for flights. That job does the walk for HIGH_SPOT_FIRST, then calls `flyTo` and finishes on `lastEnding()`.

## CR-B5-AI-FLY: a flight as a Jello AI job, `JobSpec.Fly` (lane b5-ai-engine with b5-elytra, 2026-12-18; approved via the integrator)
- **Contract:** `ai/api/JobSpec.java`, which is sealed, gets a new variant: `record Fly(BlockPos pos, ResourceKey<Level> dimension, boolean yKnown, String label, ElytraFlight.TakeOff takeOff)`. Its activity is WALK. Nothing else in `ai/api` changes, and this builds on CR-B5-ELYTRA-3.
- **What the engine does with it:**
  - With HIGH_SPOT_FIRST, it walks to `ElytraFlight.takeOffSpot` first. If that walk fails, it takes off where the player is.
  - Then it calls `flyTo`, runs while `flying()`, and ends on `lastEnding()`. LANDED counts as done. STOPPED (the player took over) counts as stopped, and the queue waits. FAILED counts as failed, with the autopilot's line. If the autopilot gives no ending (none is on main yet), coming down within 48 blocks (across) of the place counts as done; farther away, it fails with "Came down N blocks short".
  - Once it has taken off, Jello AI's safety rules stand down (only death and a dimension change still count), and Pause is refused. `.ai stop` also stops the flight.
  - `preview(Fly)` hands the drawing to `ElytraFlight.preview`. Jello AI previews only the walk to a take-off spot; otherwise `previewRoute()` is READY with no path. `cancelPreview()` also cancels the flight's preview.
  - A Fly is refused in another dimension, when `ElytraFlight.ready()` is false (with its reason), and under guide-only rules.
- **Switches over `JobSpec`:** this commit adds Fly cases to the exhaustive switches in JelloAiEngine, AiChat and b5-ai-ux's AiWords. It also adds them to the `default` switches where a Fly has its own words: AiQueueScreen `goal`, AiTripStrip `place`, AiGoToScreen `afterWords`. Owners may reword. The new words are "Flying to {0}", "Fly to {0}", "Landed at {0}" and "from a high spot", plus the phase chip "Flying" while the autopilot flies. The icon is `minecraft:elytra`.
- **Left to b5-elytra:** `flyTo(…, HIGH_SPOT_FIRST)` (or Go to's Fly there) starts `new JobSpec.Fly(…)` through `JelloAi.get().start` or `enqueue`.
## CR-B5-AI-FACADE: the built-in engine behind `JelloAi` (lane b5-ai-engine, AI-4, 2026-12-18; on main in 6475685e)
- **What:** `ai/api/JelloAi.java` gets `static void installBuiltIn(@Nullable JelloAi engine)`. It stores the engine in `IdleJelloAi.builtIn`, next to `installed`. `get()` returns the installed engine first, then the built-in one, then `IDLE`. `install(null)` now goes back to the built-in engine instead of `IDLE`. No method was renamed or removed, and every other `JelloAi` method is unchanged.
- **Why:** Jello AI's own engine (`JelloAiStartup`, run from `WaypointsManager.init()`) must be what `get()` returns in a normal game. The dev harness's fakes still go in front with `install(engine)` and come back off with `install(null)`. Before this, taking a fake off left the facade idle until a restart.
- **For other lanes:** nothing to change. Code that calls `JelloAi.get()` reaches the real engine from start-up on (with no world it is there, but `available()` is false), and gets `IDLE` only before start-up. Only test and dev code calls `install`.
- **Agreed with b5-ai-engine, in their commit:** `JobSpec.Fly(BlockPos pos, ResourceKey<Level> dimension, boolean yKnown, String label, ElytraFlight.TakeOff takeOff)`, activity WALK, with every switch case. Its job walks to `takeOffSpot` for HIGH_SPOT_FIRST, calls `flyTo` and finishes on `lastEnding()`. `JelloAi.preview` of a Fly hands the drawing to `ElytraFlight.preview`, so Add to queue, Enter / Shift Enter / Esc and the history work for flights as they do for walks.

## CR-B5-ELYTRA-4: a flight Jello AI starts ends with one message (lane b5-elytra, 2026-12-18; the integrator's decision)
- **Contract:** `ai/api/ElytraFlight.java`, additive. `default StartResult flyTo(BlockPos pos, boolean yKnown, ResourceKey<Level> dim, String label, boolean quietEnding)` calls the plain `flyTo`, so `IDLE` and any other implementation are unchanged.
- **What:** with `quietEnding`, Elytra Autopilot doesn't send its notification and chat line for how that flight ended: landed, the player took over, the elytra didn't open, or there was no place to land. `lastEnding()` still has the ending and its message. The start line and the notes on the way are unchanged. Flights started from the module itself (its panel, `.fly`) speak as before.
- **Why:** with both the autopilot and b5-ai-ux's toast reporting, the player heard the ending of a flight Jello AI started twice. For those flights the toast is the only message. Jello AI's Fly job passes `true`.

## CR-B5-ELYTRA-5: a flight stopped mid-air lands first (lane b5-elytra, 2026-12-18; the user's choice)
- **Contract:** `ai/api/ElytraFlight.java` and `ai/api/FlightView.java`. `stop()` keeps its signature with a new meaning, and `FlightView.Note` gains `STOPPED` (additive: the one switch over it outside the lane, `AiTripStrip.noteWords`, has a `default`).
- **What:** `stop()` (Jello AI's Stop, `.ai stop`, the module switch, `.fly stop`) still lets go at once on the ground, while taking off, or in water. Mid-air the autopilot keeps steering instead: it lands at the nearest safe spot, the same landing as at a trip's end, and preferring land within 128 blocks over water, then lets go. Until then:
  - `flying()` stays true;
  - the view's note is `STOPPED`;
  - `lastEnding()` already has the STOPPED ending ("Autopilot off"), so the job or toast reading it is unchanged.

  Sneaking still hands the player the controls at once. A quiet flight (`flyTo(..., true)`) says nothing extra. A new `flyTo` during that landing sets a new course.
- **Why:** b5-ai-engine found that after Stop mid-air nobody steered. The player glided into water and was under water when their run ended. The user picked "Land safely, then stop".
## CR-B5-AI-TUNNEL-LENGTH: `JobSpec.Mine` gets a tunnel length (lane b5-ai-engine, 2026-12-18)
- **What:** `JobSpec.Mine` gets a 13th component at the end, `int length`. It is the TUNNEL pattern's length in blocks; 0 means "until stopped", which is how every tunnel dug before. The record keeps a 12-argument constructor that passes 0, so no existing `new JobSpec.Mine(…)` call changes. Other patterns ignore it.
- **Why:** `.ai tunnel height width length` takes the length again (the user said yes to idea 3). Before, the third number was read but not used.
- **For other lanes:** nothing to change. Code that copies a Mine with the 12-argument constructor drops the length: a copied tunnel then digs until stopped. AiChat's "then" copy keeps it. Owners of other copies (Tell Jello's `then`, the Mine screen) may pass `m.length()` when they want it.

## CR-B5-AI-FARM: farming as a Jello AI job, `JobSpec.Farm` (lane b5-ai-engine, 2026-12-18; the user asked for "Auto farm" in Jello AI, via the integrator; screens wait on b5-ai-ux's mock-ups)
- **Contract:** `ai/api/JobSpec.java` and `ai/api/Permission.java`, additive.
  - `record Farm(BlockPos corner1, BlockPos corner2, List<Crop> crops, boolean store, @Nullable BlockPos chest, boolean boneMeal, boolean keep, String label)`, activity FARM. An empty `crops` farms every crop. `store` puts the harvest in `chest` when the bag is full, or in the nearest chest or barrel in the box when `chest` is null; without `store` the job ends on a full bag. `keep` waits for regrowth and goes round again; otherwise it ends after one round. `Farm.around(centre, radius, …)` is "around me": `radius` blocks each way across, and `min(radius, AROUND_HEIGHT)` (4) up and down. Helpers: `farms(crop)`, `sizeX/Y/Z()`, `volume()`. Boxes go up to 129 across and 32 high ("That farm is too big").
  - `enum Crop { WHEAT, CARROTS, POTATOES, BEETROOT, NETHER_WART, SUGAR_CANE, MELON, PUMPKIN, COCOA, SWEET_BERRIES }`.
  - `Permission.Activity.FARM`. The engine checks it as it checks Mining: `ServerLocks.aiVerdict("JelloAiFarm")`. **b5-ai-ux:** the "Auto farming" server-rules group should use that name, or tell b5-ai-engine the one it uses.
- **What the job does:** clean room, with no code from Baritone or any other mod.
  - It harvests only crops that are fully grown and plants the same crop back from the bag, then picks up the drops. Fully grown means:
    - wheat, carrots, potatoes and beetroot at their last age, on farmland;
    - nether wart at age 3;
    - cocoa at age 2 (planted back on the same log face);
    - sweet berries at age 3, picked with a click (the bush stays);
    - sugar cane three tall, cut above the bottom block;
    - melons and pumpkins with a stem attached.
  - Walks are walk-only. They never drop onto farmland and never jump across gaps, so nothing is trampled. A crop is broken only while the crosshair is on it and it is still grown.
  - Jello Legit: only crops the player has seen, human-speed turns, and seeds, bone meal and tools from the hotbar.
  - Bone meal (off by default) is used on crops, cocoa, berries and stems that are still growing.
  - The usual safety stops apply. The job ends with "Harvested N, replanted M", plus "No seeds left for some crops", "Inventory full" or "The chest is full" when that is why it ended.
  - While keep farming waits for regrowth, the status phase is PLANNING with the message "Waiting for crops to grow": the card's waiting words, as for "Waiting for the landing". Hand-in 18 added this.
- **Planner:** `PlanOptions` gets a 17th component at the end, `@Nullable LongPredicate soft`: blocks a walk must never drop onto. `withSoft` sets it and turns parkour off. The record keeps the 16-argument constructor, which passes null, so no existing call changes.
- **Switches over `JobSpec`:** this commit adds Farm cases to the exhaustive switches in JelloAiEngine, AiChat and b5-ai-ux's AiWords, whose owners may reword them. The new words are:
  - "Farming {0}" and "Farm {0}";
  - the detail "{0} × {1} · keeps farming / once round";
  - "Farmed {0}";
  - the icon `minecraft:wheat`.
- **Commands and Spotlight:**
  - `.ai farm [radius | x y z x y z | sel] [crops…] [keep] [bonemeal] [nochest]`. "Around you" is 16 blocks when no size is given.
  - The Spotlight answers "farm", "auto farm" and "harvest" with "Farm … around you" and "Keep farming …", added in b5-ai-ux's AiSpotlight.
  - No screen yet: b5-ai-ux mocks those up first.
- **Live farm data (hand-in 18, first sha), additive:** for the Farm boards f03 to f05.
  - `AiStatus` gets a 21st component at the end, `@Nullable Farming farming`. It is set while a Farm job runs and kept in its DONE status, else null. The record keeps the 20-argument constructor, which passes null, so no existing call changes.
  - `record AiStatus.Farming(Stage stage, int harvested, int replanted, int ripeFound, int replantsLeft, @Nullable Crop crop, int round, double waitTicks, @Nullable Crop waitCrop, @Nullable BlockPos chest, double chestDistance, Map<Crop, Integer> byCrop, @Nullable Crop seedsOut, int skipped)`:
    - `stage` is HARVESTING, REPLANTING, STORING or WAITING. Picking up drops and bone meal count as HARVESTING.
    - `harvested`, `replanted`: so far in this job. `ripeFound`: grown crops found this round. `replantsLeft`: spots harvested and not planted back yet.
    - `crop`: the one it is on now, or null. `round`: 1-based. Keep farming counts up when a wait ends with something grown.
    - `waitTicks`, `waitCrop`: about how long until the soonest crop in the box is grown, and which crop, from the last look. It is -1 and null when nothing is growing. It is a guess from the stages left, the farmland under and around, and the normal random tick speed (`FarmCrops.ticksToGrown`), so the UI should round it ("about 4 min").
    - `chest`, `chestDistance`: while STORING, the chest it is taking the harvest to and the blocks to it; else null and -1.
    - `byCrop`: crops harvested so far, by crop ("52 carrots · 28 wheat · …"). The DONE status keeps the last `Farming`, so the toast and history can read it there.
    - `seedsOut`: the crop it has no seeds left to plant back, while it asks what to do about that. It stays null until the second sha's no-seeds stop.
    - `skipped`: crops and spots it gave up on this round, because it couldn't reach them or (Jello Legit) couldn't get the crosshair on them.
  - `JelloAi.route()` for a Farm job: `toBreak` holds the grown crops next in line (the one in hand first, then the nearest), and `toPlace` holds the spots waiting to be planted back, up to 32 each. Between walks the route's state is NONE, with only these marks.
  - `FarmCrops.plantOf(state)` and `FarmCrops.ticksToGrown(at, pos)` are public.
- **Setup scan, no seeds and Skip them (hand-in 18, second sha), additive:**
  - `ai/farm/FarmScan`, a public record for the setup screen (f02):
    - `FarmScan.of(corner1, corner2)` looks at a box, and `FarmScan.around(centre, radius)` at the box `Farm.around` would farm. Both run on the calling thread, in the world the player is in.
    - It returns `counts` (ripe and growing for each crop found, as `Counts(ripe, growing)`), `farmland`, `chests` (chests and barrels, nearest to the player first), `waitTicks` and `waitCrop` (the soonest crop to grow, -1 and null when none).
    - Helpers: `nearestChest()`, `ripe()`, `growing()`.
    - In Jello Legit it counts only crops and chests the player has seen, as the job does. Farmland always counts.
    - Cost: one block read per block. "Around me" (33 × 9 × 33) is about 10,000 reads. The biggest box (129 × 32 × 129) is about 530,000, tens of milliseconds. Run it when the screen opens or the box changes, not every frame.
  - `AiChoice` gets `TAKE_FROM_CHEST`, `LEAVE_BARE` and `SKIP_THEM`. `AiStatus.SafetyStop.Reason` gets `NO_SEEDS`.
  - **No seeds (f05):** when a round ends and a harvested spot has no seed to plant it with (hotbar only in Jello Legit), the job pauses with a NO_SEEDS safety stop.
    - `Farming.seedsOut` names the crop, and the stop's `detail` is null.
    - Choices: Take from chest, then Leave bare, then Stop. Take from chest is offered only when the farm has a chest (the one chosen, else the nearest found) and that crop's seeds haven't already come back empty from it.
    - Take from chest walks to the chest and takes every stack of that seed. The stage reads REPLANTING, with `chest` set. Then it plants them.
    - Leave bare skips that crop's spots for the rest of the job. The job then ends as before, with "No seeds left for some crops" in the summary.
  - **Stuck (f05):** a walk to a crop that fails the retry ladder now stops the job on the stuck choice instead of skipping the crop quietly.
    - Choices: Skip them, Try again, Stop.
    - Skip them gives up that crop and, until the next round, skips every crop it can't reach without asking.
    - A work walk's goal widens only to 4 blocks (eyes to the crop), inside the 4.5 reach. Before, it widened to 7 and 11 blocks, walked there, and then couldn't reach the crop.
  - **Words in the shared word files** (b5-ai-ux may reword them; keys added to en.json):
    - The exhaustive switches in AiWords, AiHudWords and AiRouteCard gain cases for the new choices and reason:
      - "Take from chest", "Leave bare" and "Skip them";
      - the Hub's rows, with sub-lines;
      - "No seeds left";
      - the toast's "Jello AI paused the farm: no seeds left to plant back.".
    - The asking toast offers Leave bare on B (AiToasts takes B) next to the suggested answer on R and Stop on X.
  - The walks to the chest, to store or to take seeds, now also never drop onto farmland, like the farm's other walks.
- **The farm picks (2026-12-19; the user: "5 farm ideas go with your picks"), additive:**
  - `PathingService.farm(range)` runs Jello AI's farm when Baritone isn't installed: keep farming every crop `range` blocks around the player (16 when 0 or less, at most 64). `EngineRouter.Work` gets `FARM`. The signature is unchanged. It follows the server's rules for farming.
  - Keep farming with a chosen chest (`Farm.chest` set and `store` on) stores the harvest at the end of every round, not only when the bag is full. With no chosen chest, only a full bag stores, as before. One stack of each seed stays in the bag.
    - A round's end store that fails or moves nothing doesn't end the job. The stage reads STORING, as for a full bag.
  - In Jello Legit, seeds count from the whole bag, not just the hotbar. It stands still, opens the inventory and swaps them into the hotbar. NO_SEEDS now means none anywhere in the bag. Bone meal stays hotbar only.
  - Keep farming chooses Skip them by itself after 30 s stuck. The stuck toast and its choices still show until then.
  - **A nearly full bag (2026-12-19):** planting back comes before the trip to the chest. The bag counts as full when none of the crops left fits in: a crop fits when its drops go onto stacks that are there or into free slots. It goes to the chest earlier when one slot or less is free and the trip empties two or more.
  - **Water beside farmland:** climbing out of water can trample the field, so a farm's walks go round channels when there is a way, and crops on this side of one come first. Where there is no way round, it climbs out without jumping.
  - **Sweet berry bushes:** a prick doesn't stop a farm ("Pause when I take damage" still stops it for any other damage, and low health stops it as always). Beside anything that hurts on touch, every job walks the middle of the block and doesn't sprint.
    - `AiListener.autoAnswered(jobId, choice, why)` is new, with an empty default. AiToasts shows a short toast for it: "Skipped crops it can't reach".
## CR-B5-AI-SCREENS: Jello AI never stops for a screen or a lost focus (lane b5-ai-engine, 2026-12-19; the user: "whether its unfocusing the game or escaping menu, it shouldnt pause")
- **No facade change.** `ai/api` is as it was; everything here is in the engine and in four mixins (`sigma.b5ai.mixins.json`).
- **Singleplayer keeps ticking** while a job is planning or running, with any screen up (the game menu, the map, Jello AI's screens, chat, the inventory) and with the window out of focus. Pause on Lost Focus doesn't open the game menu then either.
  - Vanilla pausing stays as it is with no job, a job the player paused, a safety stop, a question, and a guide line (the player walks it). Loading overlays still pause.
  - Stuck counts as running only when the job answers by itself soon (keep farming).
- **The work goes on behind the screen:** walking, digging, placing, eating, inventory swaps and chest trips. The player's screen stays up: a job's chest opens, is used and closes without showing its own. With no screen up, the chest shows as before.
  - A container the player has open (a chest, a server's menu) comes first: a chest trip waits until it is closed. Jello Legit waits with everything until then, as a person would.
  - Closing the chest a job is using opens it again, up to 3 times.
- **"You moved: paused" needs a key meant for the player.** Keys typed in a screen, keys that fly the Freecam camera, and keys still held when the screen closes don't count.
- **Two older faults went with it:** the game's own code dropped a block break of Jello AI's after one tick (the block still broke, but the server saw start, abort, stop), and food in the main inventory was never swapped to the hand.
## CR-B5-AI-FREECAM: Freecam flies while Jello AI walks (lane b5-ai-engine, 2026-12-19; the user: "freecam doesn't work with Jello AI")
- **No facade change.** `KeyboardInputMixin` and `LocalPlayerFreecamMixin` ask `MoveKeys.share()` who gets the movement keys.
  - While Jello AI walks, the key mappings are its walk and keep moving the player. The keys the player really holds fly the camera.
  - Freecam alone is as before: the key mappings fly the camera and the player stands still. Baritone's path is as before too.
- Flying the camera never counts as "You moved". Nor does a key still held when Freecam ends, until it is let go. The mouse already turned only the camera.
## CR-B5-AI-MOBS: Jello AI goes around mobs, and hits back when it must (lane b5-ai-engine, 2026-12-19; the user: "take evasive manevours around mobs or kill them to avoid interruption")
- **`AiSettings`, additive:** `goAroundMobs()` / `setGoAroundMobs(boolean)` and `fightMobs()` / `setFightMobs(boolean)`, both on by default. **b5-ai-ux:** two rows under Settings › Safety › Mobs.
- **Default changed:** `hostiles()` is now `KEEP_GOING`. A settings file from before these settings holds the old default, so its `PAUSE` is read as `KEEP_GOING` once; a `PAUSE` chosen since stays.
- **Going around:** plans leave a mob about 4 blocks of room and a creeper more, and change when a mob comes into the way. Only mobs the player can see, or that hit them, count. In Jello and Jello Legit.
- **Fighting:** only a mob that hits the player or stands in the only way, within vanilla's reach, with the hotbar weapon that kills it soonest. Jello AI steps back between swings and turns to the next mob that is on the player. Then the job carries on to the same place.
  - It walks up to a mob only when that mob shot the player from within 16 blocks while the job stands still (digging, farming), for at most 12 s. A walk just walks on.
  - Never players, pets, villagers or creepers. Neutral and named mobs only after they hit the player. Wardens, bosses, ravagers, iron golems and creakings are only avoided.
  - Never in Jello Legit, and never where the server's rules ban combat automation: new name `JelloAiFight` in server-rules.json group G19. There Jello AI walks away from a mob that hits it.
- **Creepers:** backed away from within 4.5 blocks in sight, before they swell, and again if they follow.
- **Safety:** damage from mobs (hits, arrows, their poison) no longer pauses the job; the low-health stop stays. With a mob within 8 blocks it first gets 20 blocks away ("Low health: getting away first"), then stops. Where the mobs stand in the only way out, it hits back instead. While getting away only moving, running out of air and dying end it; the rest waits a few seconds.
- **Status messages:** "Going around a mob", "Fighting: {mob}", "Getting away: {mob}". The phase stays RUNNING or PLANNING.
## CR-B5-AI-RECHECK: an area job looks at its area again before it says done (lane b5-ai-engine, 2026-12-19; the user: "Yes, re-check")
- A second after its last block, an area job looks at every block it broke. What the server put back is dug again, up to 3 times. When more than 8 came back and no fewer than the time before, it ends there: the area is protected.
- **The staircase is cleared.** The block on each kept stair was never dug, so the stairs were blocked. The look at the end digs those too.
- **One block is broken at most 3 times in half a minute** (gravel and sand excepted: they slide in again). Then the job goes on past it, plans around it, and gives what it skipped a try at the end. After 5 such blocks, with more than half of what was dug back again, it ends: the area is protected. Before, it broke the first block for ever. Walks, tunnels and mining have the same limit for one block.
- **The end says what is left.** With blocks left in the area (put back, unbreakable, or given up), `JobRecord.reason()` is "{0} blocks left" / "1 block left". The done title is then "{area} dug" instead of "{area} cleared", with the reason on the line under it (`AiWords.shortReason` covers areas too). The staircase an area job leaves doesn't count as left.
- `Mining.gained` of an area job counts each block once, however often it was dug; `Mining.broken` counts every break.
- Mining, tunnel and branch jobs are as before.
## CR-B5-AI-BOATS: Jello AI crosses water by boat (lane b5-ai-engine, 2026-12-19; the user: "allow Jello AI to use boats")
- With a boat or raft in the inventory (Jello Legit: in the hotbar), a plan crosses open water by boat where that is quicker than swimming it, getting in and out included: from about 35 blocks of open water on. It puts the boat on the water, gets in, steers with the player's own keys, gets out at the bank, breaks the boat and picks it up.
- Open water is three blocks wide or more, at the surface, with air above. Where a boat doesn't fit, it goes around or swims. Boats with a chest are never used. It breaks only a boat it placed itself: one that wasn't there before it clicked. Where another boat floats in the way, it puts its own beside that one, or swims.
- If the boat can't be placed, breaks or gets stuck, it says "The boat didn't work, swimming instead" and swims the rest of that trip.
- **`ai/api`, additive:** `AiSettings.useBoats()`/`setUseBoats` (on by default, saved as `useBoats`) and `RouteDetail.Move.BOAT` for route steps by boat. The message during a crossing is "Crossing by boat".
- Jello Legit steers with taps at a person's pace.
- "The boat didn't work, swimming instead" stays for its 3 seconds: the new plan no longer puts "Planned 51 m" over it.
- **"Keep out of water" takes a boat too** (the user, 2026-12-20: "Yes"). Such a trip picks the way with the least swimming, then the quickest: it doesn't swim to reach the boat when it can walk to a lower bank, and a pond too short for a boat to be quicker is crossed by boat all the same. It swims only where no dry way and no boat gets it across, as before.
- If the boat fails on such a trip it says "The boat didn't work, looking for a way round", swims to the nearest bank when it is in the water, and goes round. With no way round it is stuck: "The boat didn't work and there is no way round the water". Retry tries a boat again. With "Use a boat" off nothing changed. `JobSpec.GoTo.avoidWater` is the same field; only its comment says this now.
## CR-B5-AI-KEEP-AWAY: after a low-health stop, Jello AI keeps away from mobs (lane b5-ai-engine, 2026-12-19; the user: "Yes, keep away")
- The job stays stopped and the player stands still. When a dangerous mob comes within 8 blocks, or one hits the player, Jello AI gets about 20 blocks away from it; from a mob that shoots, as soon as it is in sight within 16 blocks, and about 32 away, walking only (it breaks and places nothing, and doesn't fight), then stands still again.
- **The player takes over** with any movement key, N, Stop, an answer on the stop's card, or another job. Then it's over until the next low-health stop. Death, a dimension change and leaving the world end it too.
- **Server rules:** only where walking is allowed. Where G21 bans bots and auto walking it never moves the player after the stop, in either mode, "Start anyway" or not. Jello Legit does the same as Jello mode, with its own turning and no shortcuts.
- **What it says:** while it walks, `AiStatus.message()` and `SafetyStop.detail()` are "Low health, keeping away: {mob}". The phase stays `SAFETY_STOP` and the reason `LOW_HEALTH`. No change in `ai/api`.
## CR-B5-AI-DEATH: a death ends the job, whatever it is doing (lane b5-ai-engine, 2026-12-19; the integrator)
- **Any job ends when the player dies** ("You died"): a paused, stuck or safety-stopped one too, not only one that works. The queue stays and starts nothing. Where players respawn at once the player may never be seen dead; a new player entity in the same dimension counts as a death then.
- **No job starts while the player is dead.** `start` and `enqueue` refuse with "Respawn first". The dead player stops ticking after a second, and Jello AI with it, so such a job sat on Planning. "Go back" on the death screen waits for the respawn itself, as before.
## CR-B5-AI-QUEUE: a Go to that doesn't get there holds the queue and asks (lane b5-ai-engine, 2026-12-20; the user: "Use your picks")
- With jobs queued behind it, a Go to (a place or a block) that doesn't get there is **STUCK** instead of FAILED, in the existing stuck state: the reason is in `AiStatus.stuck()`, and the choices are Try again, Next job and Stop (Allow breaking first on a Walk only trip). Guide me isn't offered there. A Go to that is stuck anyway gets Next job too.
- **New in `ai/api`, additive:** `AiChoice.NEXT_JOB`: ends the Go to as FAILED with its reason and starts the next queued job. `skipToNext()` does the same there. Stop ends it and starts nothing; the queue stays, as with any stuck job.
- With nothing queued it fails at once, as before. Other jobs that fail still let the queue go on.
- The pathing service's goto ends with the reason at once, and the job stays to ask.
- No new texts: "Next job" and its sub-line are the key's (`ai.key.next`, `ai.key.next_sub`). On a toast it is the J key.

## CR-B5-AI-FARM-BAG: a full bag on a farm with many crops, and spots left bare (lane b5-ai-engine, 2026-12-20; the user: "Use your picks")
- A stack of a seed stays in the bag only while a spot is bare for it or a crop of that kind is still to cut. If a chest trip would leave fewer than three free slots, only seeds for bare spots stay.
- Before a farm ends on a full bag or a full chest it looks once more and plants back what it had given up on.
- A crop or spot hidden behind something is tried from up to four places before it is left: over the top of a plant in front, and from another side when a wall or the like is in the way. Cocoa is planted from in front of its log.
- A drop that lies where no walk gets to (berries among the bushes) no longer keeps a farm going for ever.
- Out of a channel onto farmland it never jumps, on level steps too: a jump came down hard enough to trample.
- The end line counts spots that had seeds and stayed bare: "Harvested 164, replanted 139 · 1 spot left bare" (`ai.farm.leftBare`, `ai.farm.leftBare_one`).

## CR-B5-AI-HEIGHT: a walk that stops above or below the place hasn't arrived (lane b5-ai-engine, 2026-12-20; the user: "Yes")
- With no way to the place's height a Go to ends **FAILED**, not DONE, with the reason "No way down: stopped {0} blocks above" or "No way up: stopped {0} blocks below" (and one for 1 block). So the history and the Hub say Failed with that line, with jobs queued behind it the player is asked first (CR-B5-AI-QUEUE), and nothing that waits for an arrival takes it for one.
- Beside the place still counts as there: at its height, or one block off as the ground goes. So does a Go to without a height ("x z", Column).
- The pathing service's goto fails at once with the same line. Before, it went on to its own "any height" retry and said "Arrived".
- No change in `ai/api`: it is `JobRecord.outcome()` and `reason()`.
## CR-B5-AI-ASK: Jello Legit asks once on every server that isn't on Jello's list (lane b5-ai-engine, 2026-12-19; board 15 and f07: "Elsewhere: asks once")
- `JelloAi.permission()` gave `ALLOWED` there, so Jello Legit started without asking. It is `ASK` now until the player answers: allowed, or "Guide only" (walks `GUIDE_ONLY`, mining and farming `OFF`). `Permission.server()` is the server's host, `why()` null.
- Singleplayer and LAN don't ask. Jello mode is as before.
- A job starts with no message: what the job before said ("Low health: getting away first") is gone.
## CR-B5-SCRIPT-1: `ScriptModules`, the script engine behind "Build a module" (lane b5-script, 2026-12-18; the user's "Include it in beta 5")
- **Contract:** new `com.mentalfrostbyte.jello.script.ScriptModules`. Get it with `ScriptModules.get()`. Plain Java, no Minecraft types, client thread only. A bad script never throws; it comes back as `Problem`s (1-based line and column, one plain message).
- **Methods:**
  - `check(source)` → `Check`: problems, id ("auto_apple"), name, category, the hooks and actions used, `Setting`s, the When/If/Do/Setting `Block` summary (plain English, in source order, with a depth), and `Safety` checks (PASS, FLAG or FAIL, each with a reason).
  - `test(source, scenarios)` → `TestRun`: each `Result` is a plain-English outcome ("Ate a golden apple · health 5 → 9") plus pass or fail against the scenario's expectation. It runs in the sandbox; nothing in the game is read or changed.
  - `defaultScenarios(source)` → boundary cases built from the conditions, each with what should happen.
  - `install(source)` saves `modules/<id>.jello` and adds the module, off. The same id replaces the installed one in place.
  - `remove(id)`, `installed()`, and `setEnabled(id, on)` for "Switch on".
  - `catalogue()` → the language reference, the categories and every hook, as data and as one `text()`. The writer's prompt is built from it.
- **Language:**
  - Lines: `module "Name" in Category`; `setting x = slider(d, min, max)`, `toggle(b)` or `choice(...)`; `on <event> { }`; `every N ticks { }`; `let`; `if c: stop`; `if c { } else if c { } else { }`.
  - Expressions: arithmetic, comparisons, `and`, `or`, `not`, text with `+`.
  - It has no loops, and its only calls are the catalogue's functions.
- **Limits:**
  - 5000 steps per run;
  - 2 ms per module per tick;
  - rate-limited actions, and `chat.send` at most once every 3 s.
- **For now:** only `catalogue()` is real. The other methods answer "The script engine isn't ready yet" until the engine lands, so b5-tell-jello can build the screen against this.
- **Engine:** every method is real since `098a85dd`; "isn't ready yet" is gone. Without a running game, `install` answers "Script modules can only be installed while Jello is running".
- **Addition (2026-12-18, for the card's chips):** `Block` gains a fifth component, `List<Value> values`, with a nested `Block.Value(String text, @Nullable String setting, int start, int end)`.
  - Each value is a chip inside `text`: `text.substring(start, end)` equals `Value.text` (end exclusive, no quotes).
  - `setting` is the setting's id when the value is a setting's value, so a slider can move the chip. It is null for a value written in the script.
  - Values are numbers, items, keys, module names, text a condition looks for, and settings' values. Messages a script shows or sends are not values.
  - Example: the IF row "Health is below 6 and no menu is open" has one value, ("6", "below", 16, 17). The SETTING row "Health below 6 · 3 hearts" has ("6", "below", 13, 14); the hearts stay as words.
  - Code that reads `Block` keeps working. `Block(kind, text, line, depth)` stays as a constructor and gives no values, so a stand-in facade in tests still compiles (asked by b5-tell-jello).
- **Addition (2026-12-18, so the stage splits IF rows in any language):** `Block` gains a sixth component, `List<Span> conditions`, with a nested `Block.Span(int start, int end)`.
  - For an IF row, it gives where each condition that must hold sits in `text`, in order. The row joins them with "and" in the player's language.
  - Split a row on these spans, never on its words. The spans come from the script's own `and`, `or` and `not`. "a or b" is one condition and "not (a or b)" is two; an "and" inside quoted text never splits.
  - The first span starts at 0, including any "Otherwise, if" or "Then only if" before it. The last ends at the end of `text`. A row with one condition has one span. Other kinds of row have none.
  - Example: Auto Apple's IF row "Health is below 6 and no menu is open" has the spans (0, 17) and (22, 37).
  - The 4- and 5-argument constructors stay, and give no spans.
- **Addition (2026-12-19, for board mb02's "Not allowed on MCC Island"):** `Check` gains a tenth component, `@Nullable Blocked blocked`. It is null when the module can run here, or when the player is on no server.
  - `Blocked(String server, String ban, String reason, String elsewhere, List<Integer> rows)`, all in the player's language.
  - `server` is for the title ("MCC Island"). `ban` is one line with no full stop ("MCC Island's rules ban automatic chat"). `reason` is the card's text. `elsewhere` is "It can run where automatic chat is allowed."
  - `rows` are indexes into `blocks()`: the DO rows that do what the rules ban, for the lock on their pills.
  - A blocked script can still be installed; `setEnabled(id, true)` answers false on that server. The "server" `Safety` check still fails with one line, as before.
  - The 9-argument constructor stays, and gives null.

## CR-B5-FOLDER: Jello's data folder is `jello/` (lane b5-modules-a, 2026-12-19; the user's "Change folder name to jello")
- Doc only: the comment in `ai/api/AiSettings.java` names `jello/ai/settings.json`. Nothing in `ai/api` changes. `sigma5/` in the entries above is `jello/` now; code finds the folder with `JelloFolder.dir()`.

## CR-B5-AI-FARM-GUIDE: where bots are banned, a farm in Jello Legit only marks what to do (lane b5-ai-engine, 2026-12-19; board f07: "marks the ripe crops and the row to take, and you harvest")
- `permission(FARM)` is GUIDE_ONLY in Jello Legit where the rules ban farming or the player answered Guide only; it was OFF. Jello mode is unchanged: it warns and asks first. Mining and areas stay OFF in Jello Legit there.
- `start` and `enqueue` answer GUIDING for a `JobSpec.Farm` there, and the job runs in phase GUIDING. It never moves or turns the player, presses a key, clicks or swaps items, and nothing else Jello AI does for a running job (eating, mobs, safety stops) happens either.
- The route: `toBreak` is the ripe crops, the row to take first; `toPlace` the spots the player cut and hasn't planted back; `path` runs along the row from the end nearer to the player. They change as the player works. In Jello Legit only crops the player has seen are marked.
- `AiStatus.Farming` counts what the player cut and planted back. A trampled crop isn't counted. No supplies, no loot in the history.
- It ends when nothing ripe is left and everything cut is planted back, or goes on to the next round with keep farming. While part of the farm isn't loaded it stays open, and for half a minute when the farm has crops the player hasn't seen.
- "Seen" got stricter for every Jello Legit job: a place that is built over while its chunk is loaded no longer counts as seen from the sky.
- Auto Farm's path (`PathingService.farm`) still refuses there: it would walk the player.

## CR-B5-DATA-JAR: only English inside the client jar; the jar names its release (lane online-data client, 2026-12-21; the user's "Download the language packs ... we don't need to package them")
- **build.gradle (frozen):** the `jar` task leaves out `assets/sigma/i18n/<tag>.json` for every language but `en.json`. The files stay in the repository as the source of the Jello data's language packs; `status/` stays in the jar. Development runs and tests read the resources folder, so they still have every language.
- A new task `jelloReleaseFile` writes `META-INF/jello/release.txt` with the release version, from `-PjelloRelease=6.0.0-beta.6` (default: `version`, `6.0.0`). The client checks the data's `app_min`/`client_min` against it when no Jello launcher recorded the version next to the jar (`.jello-client.json`). Release builds should pass `-PjelloRelease`.

## CR-B5-AI-GOAL: overnight goals, `JobSpec.Goal` (lane b5-ai-engine, 2026-12-22; the user: "mine 128 diamonds and put in the chest and log off when done, it should realize and figure out what to do", boards G1 and G2 approved; "Don't worry about including this in jello legit")
- **Contract:** `ai/api/JobSpec.java` and `ai/api/AiStatus.java`, additive.
  - `record Goal(String item, int count, @Nullable Place chest, Away away, String label)`, activity MINE. `GOAL_ITEMS` lists the items it can plan for: diamond, emerald, redstone, lapis, coal, raw and smelted iron, gold and copper, cobblestone and logs.
  - `record Away(WhenDone whenDone, boolean recover, boolean leaveForPlayers, boolean stuckLogOff, @Nullable LocalTime stopBy)`, `enum WhenDone { LOG_OFF, GO_HOME, STAY }`, `Away.DEFAULTS`, `withWhenDone`, `withStopBy`. `PLAYER_RANGE` is 32 blocks.
  - `AiStatus` gets a last component `@Nullable GoalRun goal`. The constructors without it stay and pass null. `StepKind.GOAL` ("Step 10 of 12").
  - `GoalRun(item, have, wanted, steps, current, log, whenDone, stopByMs, leavingInMs, deaths)`, `GoalStep(label, state DONE/NOW/NEXT, detail, icon)` and `GoalLog(atMs, kind STEP/PROBLEM/DEATH/NOTE, text)`. The log keeps the last 200 lines. After the goal ends, DONE keeps its last `GoalRun`, so the Hub still shows the night.
- **What the job does:** clean room. Before each step it reads the bag and works the plan out again (`GoalPlan`), so what the bag covers is skipped and what was lost is made again:
  - wood → crafting table and wooden pickaxe → cobblestone → stone pickaxe and furnace → coal → food (hunts cows, pigs, sheep, chickens and rabbits, cooks the meat) → iron → iron pickaxe and torches → 3 diamonds and a diamond pickaxe (for 8 or more diamonds) → the item → smelting → the chest → log off, go home or stay.
  - It crafts in the inventory grid and on a crafting table it places and picks up again, and smelts in a furnace it places and picks up. The server makes every result; nothing is assumed.
  - Mining steps are ordinary Mine jobs: the nearest known blocks, or a branch mine at the item's Y; a full bag goes to the goal's chest. A failing step tries the other way, then walks out 160 blocks, then gives up: logs off with `stuckLogOff`, else ends.
  - Nothing waits for an answer: a safety stop answers itself after 5 s (lava: seal and go; low health: waits to heal up to 90 s; a worn pickaxe, no food or a full bag: the plan is worked out again). Stuck answers Try again, and after two in a row the step tries another way.
  - A death (with `recover`): it respawns, walks back and picks up what it dropped for up to 90 s, then carries on.
  - Another player within 32 blocks or hurting it, or the stop-by time, starts a 10 s log-off countdown; Pause during it cancels the log off and the goal ends where it is.
  - Log off is at the next frame (`JelloAiEngine.frame()`, from `JelloAiStartup`'s `EventRunLoop`), as the pause screen does it.
  - Every step and problem goes in the night's log, which is also written to `jello/ai/nights/<yyyy-MM-dd HH-mm>.txt`.
  - Jello Legit refuses goals ("Goals run in Jello, not in Jello Legit").
- **Mining:** a Mine job whose tools can't mine any target block for its drop now fails at once with "Its tools can't mine {0}: it needs a better pickaxe", instead of breaking them for nothing. `ToolPicker.pickaxeTier` is public.
- **Tell Jello:** a `goal` tool (item, count, chest, when_done, stop_by). The system prompt says to call it once for a result that needs steps the player didn't list. The card is board G1: the steps worked out from the bag, an estimate, "While you're away" choices, Run overnight and Add to queue. "Edit steps" from the board isn't built: there is no step editor.
- **Switches over `JobSpec`:** Goal cases in JelloAiEngine, AiChat and AiWords ("{0} overnight", "Get {0}", "Got {0}", the item as icon). The Hub shows board G2 while a goal runs: its steps in the middle and "The night so far" on the right.

## CR-B5-AI-AGENT: goals planned and driven by Tell Jello's model (lane b5-ai-engine, 2026-12-22; the user: "It should be using an AI agent to plan ... adaptable to anything ... able to complete anything", "Build it, your picks", and "enable and disable modules, interact and read GUI and entities, also chests and storage things, and be able to do everything a minecraft player can do")
- **Contract:** `ai/api/JobSpec.java`, additive. `Goal` gets a last component `@Nullable String task`, the goal in the player's words. The 5-argument constructor stays (task null), `withAway(Away)` is new. `item` may be empty with a task, and then `count` is 0.
- **The agent (`GoalAgent`, `GoalAgentPrompt`, `GoalSight`, `GoalActs`, `AgentSteps`):** with a task and Tell Jello ready, the model plans and drives the goal. Each decision is one stateless call through `TellJello.call`, so it uses the same key, provider, model and session spending cap. The prompt is the game state as text (where, health and food, armour, hand, bag, open screen, what is near, saved places, modules on, server, the plan) plus the last 40 lines of what happened. The answer is an optional `plan` and exactly one action, each with a why.
  - Actions that run as jobs: mine, go_to (xyz or a saved place), explore, craft (a recipe the model gives, in the bag's grid or on a table), smelt, attack (mobs only, never players), use_portal, chest_put, chest_take, use_block, use_entity, place_block, break_block, use_item, wait.
  - Answers at once: look_around, find_blocks, read_screen (slots, cursor, villager offers), click_slot (pickup, quick_move, throw, swap, clone, trade), close_screen, modules, set_module, hold, drop. finish and give_up end the goal as Away says.
  - Safety stays in code as for every goal: lava, health, creepers, eating, players near, death recovery, the stop-by time and the 10 s log-off countdown. The agent hears of each.
  - At most 200 calls a goal. Three bad answers in a row, or Tell Jello becoming unavailable: the built-in plan (`GoalPlan`) takes over for an item it knows, otherwise the goal gives up as Away says. Eight failed actions in a row give up too.
  - Modules the agent switches go back to how they were when the goal ends. A module the server's rules lock stays off. No chat.
- **Engine:** a dimension change no longer cancels a goal the agent drives. The job carries on in the new dimension and the agent hears where it is; the safety senses start again there. `McSenses.dimension()` is new. `invalid()` lets a Goal with a task through when the agent is ready, and refuses it otherwise with "This goal needs Tell Jello's model to plan it".
- **Workbench:** ingredients can be item tags (`#minecraft:planks`), and recipes can come from outside its book (`Workbench.recipe`), for the agent's craft.
- **Tell Jello:** the `goal` tool takes a required `task`; `item` (any item id) and `count` are optional. The system prompt says to use goal for anything that takes steps the player didn't list.
- **Development runs only:** with no saved key, Tell Jello reads `JELLO_DEV_ANTHROPIC_KEY` from the environment (`FabricLoader.isDevelopmentEnvironment()`; never a shipped client). `tests/visual/new-client-run.sh` with `CAPTURE_ONLINE=1` keeps the network on, loads the repository's git-ignored `.env` and turns Tell Jello on with Haiku. `.env` is in `.gitignore`.
- **UI (boards G3 to G5, approved):** the Tell Jello goal card asks the model for the whole plan when it opens (`GoalAgent.preview`): Planning with Run overnight off while it thinks, then its steps, its estimate, "planned by" the model and the "It may" chips. The goal that runs starts from that plan and counts that call. The Hub shows the current step's detail, "Next: ...", a Planner row (model, calls, cost) in place of Torches, and each log line can carry the model's reason in grey.
- **Contract (additive, `ai/api/AiStatus.java`):** `GoalRun` gets a last component `@Nullable Planner planner` (the old constructor passes null); `record Planner(String model, int calls, double dollars, boolean costKnown, boolean thinking)`; `GoalLog` gets a last component `@Nullable String why` (the 3-argument constructor stays).

## CR-B5-AI-BUILD: the build card, the engine for schematics, chests that are known (lane b5-ai-engine, 2026-12-23; boards P1 to P8 approved: "Yes approved")
- **Contract, `ai/api/AiStatus.java`, additive:** a last component `@Nullable Building building`; the constructors without it stay and pass null. `record Building(Stage stage, @Nullable String item, int inBag, int toPlace, int layer, int layers, long placed, long total, @Nullable BlockPos next, List<Missing> missing)`, `enum Stage { CLEARING, PLACING, FETCHING, TIDYING }`, `record Missing(String item, int count)`. `inBag` is -1 in creative.
- **Contract, `pathing/PathingService.java`, additive default methods:** `buildEngine()`, `setBuildEngine(BuildEngine)`, `canBuildWith(BuildEngine)`, `buildEngineName()`, and `enum BuildEngine { AUTO, JELLO, BARITONE }`. Saved as `buildEngine` in `jello/pathing.json`. AUTO is what digging uses. A Baritone that was picked and is gone falls back to Jello AI. `SchematicBuilder.backendName()` is the build engine's name.
- **Out of blocks:** a build stopped for NO_MATERIALS goes on by itself once the bag has more of what was missing. The Pause key says Go on then (`AiHudWords.wantsBlocks`).
- **Known chests:** `schematic/build/KnownStock` counts what the containers in `ContainerCache` within 256 blocks hold. The build fetches from them, the Schematics screen names them, and the goal agent's state says what they hold.
- **Clear area:** corners are picked in the world (`ai/render/AiAreaPick`), and `ai/jobs/AreaLook` counts what is really in the box.
- **Tell Jello:** the plan's step for the loaded schematic is always written by Jello ("Build “name”", where and how many blocks). A `stop_by` without a digit in it counts as no time.

## CR-B5-AI-BUCKET: long drops with a water bucket (lane b5-ai-engine, 2026-12-23; the user: "Build those three")
- **Contract, `ai/api/AiSettings.java`, additive:** `landWithBucket()` / `setLandWithBucket(boolean)`, on by default. Saved as before in Jello AI's settings file. Its row on Settings waits for board Q7.
- **When:** routes may drop up to 64 blocks onto ground with a water bucket in the bag, never in the Nether, never in Jello Legit. `ai/exec/BucketFall` pours just before landing and scoops the water up again.

## CR-B5-ELYTRA-NETHER: flying under the Nether's roof (lane b5-ai-engine, 2026-12-23; the user: "Build those three")
- **Contract, `ai/api/ElytraSettings.java`, additive:** `Nether.INSIDE_TOO`. The default stays `ABOVE_ROOF_ONLY`. The Elytra Autopilot module's Nether choice has "Inside too"; its row on Jello AI's own Settings screen waits for board Q7.
- **How:** `CavePilot` flies a way that `CaveRoute` finds through the loaded blocks (a part of the search each tick), checks every move ahead against rock and lava, and lands on level ground away from lava. It walks to an open place first when there is no room to take off.
- **Contract, `ai/api/ElytraFlight.java`, additive default method:** `roomToTakeOff(BlockPos, ResourceKey<Level>)`. While it is false, the fly job walks toward the place and takes off as soon as there is room.
- **Without progress for 45 seconds** it lands, and Jello AI goes the rest of the way on foot.

## CR-B5-AI-FILL: fill, walls, shell and replace for a box (lane b5-ai-engine, 2026-12-23; the user: "Build those three")
- **Contract, `ai/api/JobSpec.java`, additive:** `record Fill(BlockPos corner1, BlockPos corner2, Shape shape, String block, List<String> replace, boolean swap, boolean clearInside, boolean chests, String label)`, `enum Shape { FILL, WALLS, SHELL, REPLACE }`. At most 100,000 blocks.
- **How:** `BuildJob` builds a `BuildPlan`: the placed schematic, or a `FillPlan`, settled once from the blocks there when the job begins. Containers and what can't be broken stay. Replace takes out one block at a time, and the new one keeps its facing where it has one.
- **Chat:** `.ai fill|walls|shell <block> [x y z x y z | sel] [swap] [empty] [nochest]` and `.ai replace <blocks> with <block> ...`. Tell Jello and the goal agent have a `fill_box` tool. Tell Jello's is not `strict`: Claude refuses a request whose strict tools have more than 24 optional parameters in all.
- **Walls and shells** go up from outside, so that the player isn't shut in, unless there is no getting there.
- **Screens:** the Area screen's modes, the block picker and the wheel in the world wait for boards Q1 to Q6.

## CR-B5-AI-CHESTS: right tools, chests for materials, Tell Jello without a model (lane b5-ai-engine, 2026-12-23; the user: "Sometimes it uses a hand instead of a pickaxe to mine so fix that. Also allow materials from chests or storing materials in chests", "implement an NLP variant to AI")
- **Contract, `ai/api/AiStatus.java`, additive:** `SafetyStop.Reason.NO_TOOL`. A job that has no usable tool for what it breaks takes the tool back in hand, fetches one from a chest it knows, or stops with this. It no longer digs on by hand.
- **Contract, `ai/api/JobSpec.java`:** `Stash` gets `boolean take, List<String> items, int count` (no items: everything a job doesn't need; count 0: every one). `Stash(place, label)` stays.
- **Chest memory:** what the containers the player or Jello AI opens hold is recorded for Jello AI (`ContainerCache`, on this computer) even with ContainerSearch off, unless "Remember containers" is off. Goals, builds and digs only go to chests whose contents were seen. An explicit "take" also opens the nearest one that wasn't.
- **Chat:** `.ai put` and `.ai take` with a count and an item. Tell Jello's `stash` tool has `action`, `items` and `count`, one kind of item a call when there is a count.
- **Tell Jello:** `TellProvider.BUILT_IN`, "Built in · no model": `PlainReader` turns clear English instructions into the same jobs by rules. Nothing is sent and nothing is paid. What it can't read makes no job, and it says which part. Build a module and goals that take planning need a model. The default provider is as before.
- **Built-in plan:** the goal's own item is put away by name (blocks, food and tools were kept in the bag), a delivery is counted when the chest closes, and the plan ends after the chest or home instead of repeating that step.
- **Known blocks:** a pass looks at the chunk sections around the player's height first. Of a block with more than 4,096 near by (stone), only the deepest were known before.
- **Junk:** `MineRules.junk` is dropped only as far as the job itself picked it up (a goal: since the goal began). As many of each item as the bag held then stay, for an area that keeps nothing too. A goal whose full bag has nothing of its own to drop ends and says so. The goal agent's `drop` follows the same rule for items on the junk list.
- **Safety stops:** an unplanned fall no longer stops a job: it lands, plans again and goes on. A low-health stop eats while too hungry to heal and goes on by itself two hearts over the line (at least 70 % health), for every job; not in Jello Legit, and not once the player has moved. Stairs taken at a run count as one planned drop.
- **Known blocks:** what a pass found is forgotten once unused for 3 seconds or from more than 4 chunks away, and "No more known" is only said after a new look. A mine job picks up what its ores dropped. Explore looks up to 64 chunks out for something new.

## CR-PLUGIN-STORE: the plugin store (2026-12-24; the user: "Create a plugin store")
- **New package** `plugin.store`: `PluginStore` (`view`, `refresh`, `reload`, `install`, `update`, `remove`), `StoreView`, `StoreEntry`, `StoreListing`. The screen waits for boards R1 and R2.
- **Jello data:** new part kind `plugins` (`plugins.json`, `jello-plugins/1`), built and checked by `make-release.ps1 -Data`. The client fetches it at start. The launcher ignores it.
- **`JelloData`, additive:** `PLUGINS`, `refresh(Runnable)`, `offline()`.
- **`PluginManager`:** `checkCompatible` is public; `pluginsFolder()` follows `-Dfabric.modsFolder`.
- **Mods folder:** the store's record is `.jello-plugins.json`; waiting updates are `.jello-store-*.new`. Only jars in that record with the same SHA-256 are ever replaced or removed.
- **Loaded jars:** swapped by `StoreSwap`, a small Java process started as the game closes.
- **Commands:** `.plugins store|install|update|remove`, also in Jello Legit.

## CR-B5-AI-REPORT: the overnight report (2026-12-24; the user: "Also add the overnight report")
- **`AiListener`:** `died(jobId, at)` and `answered(jobId, choice)`, both default methods.
- **`JelloAi.history()`** is kept between starts, per world: `JelloAiEngine.clearHistory()` and `historyFrom(older)`; restored records get new ids. `JelloAiEngine.origin()`, `bag()` and `chatLine()` are public.
- **New package** `ai.report` with `AiReports` as its only entry point, wired in `JelloAiStartup`. When the game closes, the order is `closing()`, engine `shutdown()`, `close()`. The screens wait for boards R11 and R12.
- **New verb** `.ai report`. **New files:** `jello/ai/reports/`, `jello/ai/report.json`.
- **Discord:** off by default. The webhook's address is only in `TokenVault`, under `Jello/ai-report/discord`; coordinates, server and names are left out unless switched on.

## CR-B5-AI-DESIGN: build from a description (2026-12-24; the user: "build from description")
- **Contract, `ai/api/JobSpec.java`, additive:** `record Design(Action action, String label)`, `enum Action { NEW, CHANGE, BUILD }`. Never a running job: `start` and `enqueue` hand it to `ai.design.Designer`, which shows a preview, or starts a `Build`.
- **Contract, `ai/design/Designer.java` and `DesignView.java`, new:** `view()`, `design`, `change`, `build`, `discard`, `cancel` for the screen (board R3).
- **How:** a model answers in a small JSON building language (`DesignParser`, strict; at most 48 x 48 x 48 and 20,000 blocks), with one repair round. Without a model Jello draws a cabin, house, tower, wall, bridge, pen or platform (`BuiltInDesigns`). The result is a normal file in `schematics/designs/`, selected as the placement. Nothing is built until the player says so.
- **Chat:** `.ai design <text>`, `design change <text>`, `design build`, `design discard`. Tell Jello has a strict `design` tool, both parameters required. The game block names the design that is up.
- **`SchematicManager`, additive:** `placement(String)`, `remove(Placement)`. `schematic/format/SpongeWriter` is shared with map art.

## CR-B5-AI-STORAGE: a storage room that sorts itself, and things kept on you (2026-12-24; the user: "Add storage manager.")
- **Contract, `ai/api/JobSpec.java`, additive:** `record Sort(String label)` and `record Restock(List<Keep> keep, boolean putAway)` with `record Keep(String item, int count)`. An empty list means the world's own keep list.
- **For the screen, `ai/storage/Storage`** (boards R7 to R9): `view()` (`StorageView`), `preview()` (`StoragePreview`), the setters (they return what is wrong, or null), `sort()` and `restock(putAway)`. Client thread only.
- **The room:** one box per world and dimension, saved in `jello/ai/storage/<world>.json` with its rules, the containers left out, and the keep list. Chests (double ones as one), barrels and shulker boxes; never trapped chests, hoppers, furnaces or ender chests.
- **Where things go:** a rule of the player's, then a sign or item frame on the container, then what it mostly holds, then groups (`StorageGroups`).
- **Safety:** nothing is dropped. The player's own things stay in the bag. Counts are checked before and after. A sort that is stopped says what is still in the bag, and the next sort puts that away. A container that is gone or won't open is left out and named.
- **Restock first:** opt-in, off by default. Mine, Area, Farm, Fill, Build, Goal and Explore fetch what is missing from known chests before they start (`JelloAiEngine.begin` is split into `begin` and `run` for it).
- **Jello Legit:** sorting and restocking are refused.
- **Chat:** `.ai sort [plan]`, `.ai storage [set|name|skip|use|rule|forget]`, `.ai keep`, `.ai restock [away|auto on|off]`. Tell Jello and the goal agent have `sort_storage` and `restock`; Tell Jello's `restock` is not `strict`.
- **Chests with a sign or item frame on the front:** `ChestTrip` looks past it to open them, for every job.

## CR-B6-SCHEM-HELPER: swaps, repeat and gathering for schematics (2026-12-24; the user: "schematic helper")
- **Placement:** keeps `swaps` and `repeat` (optional JSON fields, version stays 1). `PlacementView` applies both, so its min/max and counts cover all copies. The schematic file never changes.
- **`SchematicHelper`** is the API for screens and commands: `view`, `blocks`, `needs`, `swap`, `unswap`, `clearSwaps`, `repeat`, `repeatOff`, `gather`.
- **`JobSpec.Build(clearAir, label, gather, change)`:** `gather` gets the materials first (Jello only, refused in Jello Legit); `change` changes the placement instead of building, and `JelloAi.start` does that at once without a job. The old constructor stays.
- **Pathing:** new `PathingService.gatherAndBuild(name)` and `PathingBackend.gatherAndBuild(name)`, both false by default.
- **Tell Jello:** new tool `schematic` (not `strict`); `TellWorld.schematic()` defaults to null.
- **Jobs:** `Job.protects(pos)`: digs never take blocks of the build itself. `Executor` sneaks while it climbs from a block that opens a screen. `Workbench` waits for the whole batch of a craft.
- **Chat:** `.schematic swap <from> <to> [all]|clear`, `.schematic repeat <n> <direction> [gap] ...|off`, `.schematic needs`, `.schematic gather`.

## CR-B5-AI-TRADE: Jello AI trades with villagers (2026-12-24; the user: "villager trading")

- `JobSpec.Trade(buy, item, enchantment, level, count, maxPrice, each, reroll, label)`: `count` 0 sells everything;
  `maxPrice` 0 is no limit, and is for the whole job unless `each`. Runs as `TradeJob`; refused in Jello Legit.
- The job takes the cheapest known villager in stock, then the nearest, else looks at the villagers near. It pays from
  the bag and known chests, trades in whole steps, never goes past the count or the highest price, and reports what
  really arrived.
- `TradeDesk` is the API for a screen: `read`, `offers`, `view`.
- `.ai buy` and `.ai sell`, built-in reader sentences, the Tell Jello tool `trade` (not strict), the goal agent tool `trade`.
- `LibrarianReroll` is the one reroll for AutoLibrarian and the job. At most 200 tries in a job, never a librarian that
  has been traded with; it breaks only that villager's lectern, from where it can put it back, and says so if the
  lectern is left out.
- `TradeMemory.note`, `profession` and `offers` are public.

## CR-B6-DESIGN-SCREEN: the Design a build screen and pictures of schematics (2026-12-24; the user approved the mockups R1 to R13)

- `AiScreens.design(parent)` opens `AiDesignScreen` (board R3). It reads `Designer` each frame and keeps no design itself.
- `Designer`: `said()` is the talk since the last new design, `undo()`, `canUndo()` and `changes()` take changes back (the last 20).
- `SchematicPicture` draws a `PlacementView` with its real blocks in any Jello screen: drag turns it, the wheel zooms. Its faces are
  made off the render thread; past 220,000 faces the top layers are left out and `layersLeftOut()` says how many.
- `AiScreen.alwaysSix()`: a screen that is new in Jello 6 returns true and keeps that look in both UI styles.
- `Ui6WorldShot.flip` turns a rendered target the right way up for the canvas.

## CR-B6-STORAGE-SCREENS: the Storage screen and restocking during a job (2026-12-24; boards R7 to R9)

- `AiScreens.storage(parent)` opens the Storage screen.
- `JobSpec.Sort(label, look)`: `look` only opens containers that were never opened and moves nothing. The one-argument form stays.
- New `StorageSwitch` (RESTOCK_FIRST, RESTOCK_DURING and PUT_AWAY off by default; FRAMES, SIGNS and TIDY on), with `Storage.set/is`.
- New `Storage.setPurpose`, `look`, `stored`, `keepCarried`, `containersAround`.
- `StorageView` gains `switches`, and its `Keep` has `have/stored/inRoom`. `StoragePreview` gains `rows` (with `Reason`) and `ticks`.
- `AiAreaPick.Host.cornersOnly()` (default false) goes back to the screen once both corners are picked.
- `RESTOCK_DURING`: a job that runs out of something on the keep list fetches it from the room (same dimension, at most 200 blocks away)
  and goes on; once per item, never in Jello Legit, never for what the job itself collects.
- Chat: `.ai restock during on|off`, `.ai storage look`. Sorting also tidies inside chests unless switched off.

## CR-B6-STORE-SCREENS: the plugin store's screen (2026-12-24; boards R1 and R2)

- `PluginStoreScreen` opens from the main menu ("Plugins") and from Jello Settings, Plugins.
- `PluginStore` gains `cancel(id)`, `busy(id)`, `refreshing()`, `offline()`, `checkedAt()`, `minecraft()`, `power(id)` and `turn(id, on)`.
  A second `install` or `update` of a plugin already on its way answers `ok = false`. New record `StorePower`.
- `StoreHost` gains the default methods `checkedAt`, `power` and `turn`; `JelloData.checkedAt()` is new.
- `StoreListing` has six more components, all optional in the list: `kind`, `icon`, `featured`, `about`, `changes`, `uses`. The schema stays
  `jello-plugins/1`; older clients ignore them.
- `PluginManager.turn(plugin, on)` is the switch that Settings and the store use.

## CR-B6-TRADE-REPORT-SCREENS: Trade, Reports, their settings and the menu (2026-12-24; boards R10 to R13)

- `JobSpec.Trade` has `sellFirst` and `villager` (the 9-argument constructor stays), with `withSellFirst` and `withVillager`.
  Chat: `.ai buy ... sell first`; off by default.
- `SellFirst` decides what a buy may sell: never tools, armour, enchanted or named items, food, torches, building blocks, diamonds or the keep list.
- `TradeDesk.plan`, `read`, `thing`, `range`, `mostRerolls` and `noReroll` are public for the screen.
- `AiScreens.trade(parent, queue)`, `reports(parent)`, `reports(parent, id)`.
- `ReportSettings`: the away card's switch, keep 20, 50 or 100. `AiReports.awayCard`, `awaySeen`, `preview`; `stage` works only in a capture run.
- `AtlasEntry.way` opens the Atlas with a recorded way drawn.
- Settings: page 8 is Reports, Tell Jello is page 9.
- Harness: `ai open trade [buy|sell] [text]`, `ai open reports`, `ai reports`, `ai place`, `ai webhook` (a made-up address).

## CR-B6-SCHEMATICS-SCREEN: the new Schematics screen and mirrored repeats (2026-12-24; boards R4 to R6)

- `AiSchematicsScreen` replaces `SchematicsScreen`. Open it with `AiScreens.schematics(parent)`; `AiScreens.swap` turns `SchematicsHolder` into it.
  `MapArtScreen.open(back)` returns to `back`.
- `Repeat` has a 7th part, `mirrored` (the 6-argument constructor stays), plus `mirrored(boolean)` and `mirrorAxis()`. Saved as `"mirror": true`, only when on.
- `PlacementView.mirrored(offset)` says whether a copy is mirrored. `boxes()` gives each copy's box in build order.
- `BuildPlan.parts()`: `BuildJob` builds these one after the other. `BuildJob` never breaks the build's own glass to get out.
- `JobSpec.Build` has a 5th part, `only` (older constructors stay). `Build.materials(label)` gets the materials without building.
- `NeedsPlan.Stack` and `Step.from`: what a craft or smelt uses. `NeedsLook`: the Materials tab's lines, steps and time.
- `SchematicHelper`: `parts()`, `swapOwn(own, to)`, `wholeWood(wood)`, `wood(view)`, `wooden(view)`. `SwapFinder`: `woods()`, `fits(from, to)`. `FileIcons.of(file)`.
- Chat: `.schematic repeat <n> <dir> [gap] mirror`.

## CR-B6-HUB: the Jello Hub, one window for Jello's in-game screens (2026-12-24; the user approved the mockups S1 to S8)

- `gui/impl/jello/hub`: `HubPage` (every page and its menu row), `HubContent` (a screen that is a page), `JelloHub` (the window, menu,
  header, `go(page)`, `toggle()`, `available(page)`), `HubHomeScreen`, `HubNews`, `HubUse` (hub.json in Jello's folder).
  Only in a world: on the main menu the same screens open as before.
- J opens and closes it, Y opens Friends (they were the other way round before; `AiKeys.moveOldKeys` swaps them once for who still has both
  old defaults). In an AI card "Next job" is U. Esc goes back from a job's page and closes from any other. Old keys, commands and Spotlight
  entries open the matching page. Spotlight has "Open Jello" and an entry for each page without one of its own.
- Pause menu: one "Jello" button (`JelloButton` with a key: accent fill in Jello 6) in place of Jello Options, Wardrobe, Screenshots and Jello Studio.
- `StudioScreen`, `NetScreen` (`paintPage`, `pageScale`, `inHub`), `AiScreen` (`Board`) and `SigmaScreenHost` draw the hub first and keep its Jello 6 look in both styles.
  Hub pages never pause the game.
- `HubContent.hubZooms()`: Music, Screenshots and Stats have fixed pixel sizes and are drawn `JelloHub.zoom()` times as big past 1080p, through
  `SigmaFrame.scaleFactorOverride`. `SigmaFrame.transform()` is now over the window's own ratio, so UI 6 drawing follows the override.
- `JelloSettingsScreen` in a world: Look, HUD, Keys, Notifications, Performance, Visuals, Music, Servers and proxies, Language, About; the plugins are a page of
  their own. `openCategory(id)`; "Screens" and "Interface" lead to Look and Language. `JelloUi.chosen()` is the saved style while another is pinned.
- `KeyboardHolder` and `CreditsHolder` take an optional way back, used by Esc.
- `ServerRulesScreen`, opened from the hub, is a page of it. `PingsPage.draw` has `titled`. `JelloCard.bare` draws no card.
- `MineRules.WhenDone.LOG_OFF`: leaves the world 10 seconds after a mining job is done.
- `SchematicPicture.own/still/release`: a picture with a target of its own, for the Builds cards.
- Harness: `ai page <HubPage>`, `ui6 oskey <key code>` (through the keyboard handler).
