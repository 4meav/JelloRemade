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
