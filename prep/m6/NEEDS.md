# M6 (HUD & notifications): needs from other lanes

State: branch `claude/lane-m6-71d503`, main merged at 25908b6, `./gradlew build` green. A scratch compile of every draft
under `prep/m6/src` against main leaves 3 errors, all listed below as other lanes' work (`drawEntityOnScreen` x1,
`EventRenderGUI.getGraphics()` x2).

## How the HUD draws (so the asks below make sense)

`SigmaHudPass` is one Fabric `HudElementRegistry.addLast(sigma:hud)` element. Each frame it runs:
`SigmaFrame.begin(graphics, true)` -> watermark -> `EventRender2DOffset` (yOffset starts at 99, the left column
stacks) -> C8 registry elements in layer order -> notifications -> `SigmaFrame.end()`.

- The 1.16 modules keep drawing from their 1.16 events, so they stay pixel-identical when not moved. Each one reports
  its rectangle through `ModuleHudElement.track(...)`. When the user moves an element, the module wraps its drawing in
  `pushPlacement()/popPlacement()` (a translate) and stops consuming the left-column yOffset. Screen-space calls
  (blur, colour sampling) add `shiftX/shiftY`.
- Layouts are saved per element id in `sigma5/hud.json` (anchor, inward offsets, layer, shown). An element the user
  never moved has no entry and draws at its 1.16 place.
- The editor (`hud/editor/HudEditorScreen`) is a F4 `Screen` in `SigmaScreenHost`, so the live HUD draws underneath it.
  It supports drag with snapping (window edges, centre lines, other elements' edges), drop to the nearest anchor,
  right-click to hide, middle-click/R to reset, arrows to nudge and PgUp/PgDn for layer. Every change saves at once.

## Events (lane A fires; C1 classes)

| Event | Who fires it, where | M6 users |
|---|---|---|
| `EventRender2DOffset` | **M6's own HUD pass** (no ask) | ActiveMods, TabGUI, Coords, Compass, InfoHUD, KeyStrokes, NotificationManager |
| `EventRenderGUI(pre)` **+ GuiGraphicsExtractor** | A: wrap `VanillaHudElements.SCOREBOARD` with `HudElementRegistry.replaceElement`, firing pre and post around it | ActiveMods pushes the sidebar down by its list height (`graphics.pose().translate`). **CR-M6-2** |
| `EventRenderChat` | A: chat HUD offset (1.16 `NewChatGui` hook) | InfoHUD (lifts chat above the armour/player panel) |
| `EventRender2D` / `EventRender3D` | A | Jello TabGUI (HQ blur bookkeeping, colour sampling) |
| `EventKeyPress` | A, with 26.3 SDL key codes (`InputConstants.KEY_UP=82` etc.); `isPressed()` = repeat | TabGUI (jello, classic), KeyStrokes |
| `EventUpdate` | A | NotificationManager tick, classic TabGUI, Coords |

## Compat / render (lane B unless noted)

- **HQ blur**: `BlurEngine.drawBlur(x, y, w, h)` + `endBlur()` at R=35 (TabGUI, KeyStrokes). They record state only today.
- **Readback**: `RenderUtil.getColorFromScreen` (`glReadPixels`, zeros today). TabGUI picks its text colour from it.
- **`RenderUtil.drawEntityOnScreen(int x, int y, int scale, LivingEntity)`**: new, for InfoHUD's player model
  (1.16 InfoHUD's private helper: live rotations, no camera rotation, no shadow, full-bright). **CR-M6-4**
- **`RenderUtil.renderItem(ItemStack, x, y, w, h)`**: no-op today. InfoHUD armour and the P1 armour/inventory elements need it.
- Already on main and used as-is: `drawFilledArc`, scissor, `renderCategoryBox`, shadow 9-slice, fonts,
  `getKeyName` (F2 a870e0c).
- The glow font (`JelloLightFont18_1`) is a dark smear (F2 handover). TabGUI's selected entry uses it, so lane V's
  TabGUI capture will show it.

## Mixins (mine, `com.mentalfrostbyte.mixin.hud`, `sigma.hud.mixins.json`)

- `KeyMappingAccessor` (`KeyMapping.key`): in `src/`, builds.
- `DebugScreenOverlayMixin` (draft): records the right-column line count from `extractLines(...)`, so ActiveMods
  starts below F3 text as 1.16 did.
- Optional, P1: none. The HUD pass is a Fabric HUD element and needs no `Gui` mixin.

## Client / managers

- `Client.notificationManager`: F3 facade. M6 keeps `init()` and `isRenderingNotification()` and adds `render()`
  (called by the HUD pass) plus the `EventUpdate` tick.
- `Client.musicManager`: on main now (InfoHUD's music-playing check). Resolved.
- `Client.guiManager`: not needed. Drafts use F4's `GuiManager.get().getGuiBlur()/getHqIngameBlur()`.
- `SigmaHudPass.init()` and `HudLayoutStore.load()` must run once at client init. I'll add the call in `Client`
  (F1 file) at the merge, or F1 adds it. **Ask: who?**

## Contract change requests (appended to docs/CONTRACT_CHANGES.md)

- **CR-M6-1 (C8, additive)**: doc fixes (units are Sigma units = window px, not GUI-scaled; elements draw from M6's HUD
  pass after `EventRender2DOffset`, not from `EventRender2D`). Defaults: `displayName()` (= id),
  `defaultOffsetX()/defaultOffsetY()` (10), `defaultLayer()` (0), `renderPreview(float)` (= render), `hideInDebug()`
  (false). `HudRegistry.register` replaces a duplicate id (module re-init on a CLASSIC/JELLO switch) instead of throwing.
- **CR-M6-2 (C1)**: `EventRenderGUI` carries the `GuiGraphicsExtractor` (`getGraphics()`). Lane A fires it around the
  SCOREBOARD HUD element.
- **CR-M6-3 (ownership)**: `jello/util/client/render/classicgui/**` (`CategoryDrawPart`, `CategoryDrawPartBackground`)
  moves from B to M6: only classic TabGUI uses it. The watermark half of 1.16 `GuiManager.renderWatermark` (F4 notes
  list it as "not yet ported") is drawn by M6's HUD pass (`hud/Watermark`).
- **CR-M6-4 (B / C3)**: `RenderUtil.drawEntityOnScreen(int, int, int, LivingEntity)`.

## Open questions

1. Watermark: M6's HUD pass (drafted) or F4's GuiManager? I assume M6.
2. Classic TabGUI/ActiveMods are not movable in the editor (fixed 1.16 positions). OK for Phase 1?
3. Who adds `SigmaHudPass.init()` to `Client` init (see above)?
4. HUD editor entry point: a keybind, a ClickGUI button, or a `.hud` command? I have drafted `HudEditorScreen.open()` only.
