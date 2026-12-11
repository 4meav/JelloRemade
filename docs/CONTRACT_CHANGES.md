# Contract change requests

Append requests here (lane, contract, what, why, proposed signature). The contract owner implements; the integrator merges before the next checkpoint. See MIGRATION_PLAN.md section 4.5.

## Corrections recorded by the integrator (2026-12-11)
- Old waypoints live at `jello/maps/<local|server>/waypoints.json`, not `sigma5/waypoints.json` (F3).
- 26.3 inventory clicks go through `ContainerInput` + `MultiPlayerGameMode.handleContainerInput`; research docs 02/05 still say `handleInventoryMouseClick` (F3).
- C5/C6 follow W2's proposal (F3 @399e6ba): `PathingService` adds `backendName`, `unavailableReason`, `goToBlock`, `forceStop`, `recentGoals`, `settings()`; `WaypointStore` is an interface, plus `WaypointIcons`.
- Ownership: `jello/gui/impl/others/ChatUtil.java` moved from C2 to F4/C1 (widget TextField needs it).
- `NotificationManager`: F3's facade (extends `managers.data.Manager`) won over F1's placeholder; M6 owns it after the freeze.

## W2-1: C5/C6 surface the Baritone and waypoint screens need (W2 → F3 drafts, W1 implements)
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
