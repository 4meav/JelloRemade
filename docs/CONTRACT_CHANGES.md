# Contract change requests

Append requests here (lane, contract, what, why, proposed signature). The contract owner implements; the integrator merges before the next checkpoint. See MIGRATION_PLAN.md section 4.5.

## Corrections recorded by the integrator (2026-12-11)
- Old waypoints live at `jello/maps/<local|server>/waypoints.json`, not `sigma5/waypoints.json` (F3).
- 26.3 inventory clicks go through `ContainerInput` + `MultiPlayerGameMode.handleContainerInput`; research docs 02/05 still say `handleInventoryMouseClick` (F3).
- C5/C6 follow W2's proposal (F3 @399e6ba): `PathingService` adds `backendName`, `unavailableReason`, `goToBlock`, `forceStop`, `recentGoals`, `settings()`; `WaypointStore` is an interface, plus `WaypointIcons`.
- Ownership: `jello/gui/impl/others/ChatUtil.java` moved from C2 to F4/C1 (widget TextField needs it).
- `NotificationManager`: F3's facade (extends `managers.data.Manager`) won over F1's placeholder; M6 owns it after the freeze.

## M4 (world render), 2026-12-11
Full detail of R1-R5 is in the shared note `M4-render-needs.md`. Until B's members land, M4 calls a temporary
no-op `module/impl/render/worldrender/PendingRender` with the same signatures and swaps to `RenderUtil` after.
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
