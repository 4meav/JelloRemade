# Contract change requests

Append requests here (lane, contract, what, why, proposed signature). The contract owner implements; the integrator merges before the next checkpoint. See MIGRATION_PLAN.md section 4.5.

## Corrections recorded by the integrator (2026-12-11)
- Old waypoints live at `jello/maps/<local|server>/waypoints.json`, not `sigma5/waypoints.json` (F3).
- 26.3 inventory clicks go through `ContainerInput` + `MultiPlayerGameMode.handleContainerInput`; research docs 02/05 still say `handleInventoryMouseClick` (F3).
- C5/C6 follow W2's proposal (F3 @399e6ba): `PathingService` adds `backendName`, `unavailableReason`, `goToBlock`, `forceStop`, `recentGoals`, `settings()`; `WaypointStore` is an interface, plus `WaypointIcons`.
- Ownership: `jello/gui/impl/others/ChatUtil.java` moved from C2 to F4/C1 (widget TextField needs it).
- `NotificationManager`: F3's facade (extends `managers.data.Manager`) won over F1's placeholder; M6 owns it after the freeze.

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
