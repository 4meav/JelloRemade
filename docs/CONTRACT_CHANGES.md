# Contract change requests

Append requests here (lane, contract, what, why, proposed signature). The contract owner implements; the integrator merges before the next checkpoint. See MIGRATION_PLAN.md section 4.5.

## Corrections recorded by the integrator (2026-12-11)
- Old waypoints live at `jello/maps/<local|server>/waypoints.json`, not `sigma5/waypoints.json` (F3).
- 26.3 inventory clicks go through `ContainerInput` + `MultiPlayerGameMode.handleContainerInput`; research docs 02/05 still say `handleInventoryMouseClick` (F3).
- C5/C6 follow W2's proposal (F3 @399e6ba): `PathingService` adds `backendName`, `unavailableReason`, `goToBlock`, `forceStop`, `recentGoals`, `settings()`; `WaypointStore` is an interface, plus `WaypointIcons`.
- Ownership: `jello/gui/impl/others/ChatUtil.java` moved from C2 to F4/C1 (widget TextField needs it).
- `NotificationManager`: F3's facade (extends `managers.data.Manager`) won over F1's placeholder; M6 owns it after the freeze.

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
