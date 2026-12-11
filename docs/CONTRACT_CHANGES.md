# Contract change requests

Append requests here (lane, contract, what, why, proposed signature). The contract owner implements; the integrator merges before the next checkpoint. See MIGRATION_PLAN.md section 4.5.

## Corrections recorded by the integrator (2026-12-11)
- Old waypoints live at `jello/maps/<local|server>/waypoints.json`, not `sigma5/waypoints.json` (F3).
- 26.3 inventory clicks go through `ContainerInput` + `MultiPlayerGameMode.handleContainerInput`; research docs 02/05 still say `handleInventoryMouseClick` (F3).
- C5/C6 follow W2's proposal (F3 @399e6ba): `PathingService` adds `backendName`, `unavailableReason`, `goToBlock`, `forceStop`, `recentGoals`, `settings()`; `WaypointStore` is an interface, plus `WaypointIcons`.
- Ownership: `jello/gui/impl/others/ChatUtil.java` moved from C2 to F4/C1 (widget TextField needs it).
- `NotificationManager`: F3's facade (extends `managers.data.Manager`) won over F1's placeholder; M6 owns it after the freeze.

## Lane M3 (player & inventory modules), 2026-12-11
Details: `prep/m3/NEEDS.md` on branch `claude/lane-m3-4d42d0`.
- **CR-M3-2: `EventStopUseItem` semantics (C1; owner A). Confirmation only, no signature change.** It must fire from
  `MultiPlayerGameMode.releaseUsingItem` (vanilla `Minecraft.handleKeybinds` calls that when use is not held), and
  cancelling it must keep the item in use. AutoEat eats via `gameMode.useItem` without holding the use key (holding the key
  would auto-click blocks) and cancels this event while it eats.
- **CR-M3-3: FastPlace into FastUse (registry; decided by the integrator 2026-12-11; no registry change).** FastUse
  (class `player/FastEat`, legacy name "FastEat") gains FastPlace's "Reduce Delay". Old FastPlace configs do not map 1:1:
  its enabled state and keybind would also turn on fast eating. So FastUse does not take the legacy name "FastPlace", and
  `world/FastPlace` stays registered as an `@InDevelopment` stub (now M3's).
- **CR-M3-4: tests that build modules must bootstrap Minecraft (test harness; owner F3/A).** `ItemListSetting` (and the
  block/entity variants) read `BuiltInRegistries` in a module's constructor, so `ModuleRegistryTest` throws
  `ExceptionInInitializerError` ("Not bootstrapped") for the first module with registry-list defaults (M3: AutoEat's
  "Blacklist"). Fix, verified locally (all 5 registry tests run, about 0.1 s):
  `@BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }` in
  `ModuleRegistryTest` (and `ModuleManagerConfigTest` if it builds real modules). Alternative: lazy
  `Supplier<List<T>>` defaults in `RegistryListSetting`.
  Also, `everyStubIsInDevelopment` fails as soon as a lane lands a real module. It needs a Phase 1 shape, e.g. assert
  `@InDevelopment` only on classes still listed as stubs, or drop it.
