# Contract change requests

Append requests here (lane, contract, what, why, proposed signature). The contract owner implements; the integrator merges before the next checkpoint. See MIGRATION_PLAN.md section 4.5.

## Corrections recorded by the integrator (2026-12-11)
- Old waypoints live at `jello/maps/<local|server>/waypoints.json`, not `sigma5/waypoints.json` (F3).
- 26.3 inventory clicks go through `ContainerInput` + `MultiPlayerGameMode.handleContainerInput`; research docs 02/05 still say `handleInventoryMouseClick` (F3).
- C5/C6 follow W2's proposal (F3 @399e6ba): `PathingService` adds `backendName`, `unavailableReason`, `goToBlock`, `forceStop`, `recentGoals`, `settings()`; `WaypointStore` is an interface, plus `WaypointIcons`.
- Ownership: `jello/gui/impl/others/ChatUtil.java` moved from C2 to F4/C1 (widget TextField needs it).
- `NotificationManager`: F3's facade (extends `managers.data.Manager`) won over F1's placeholder; M6 owns it after the freeze.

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
