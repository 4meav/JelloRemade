# Compat porting rules (lane F2 / B)

How to port 1.16 GUI, HUD and render code onto the compat GL layer (`com.mentalfrostbyte.compat.gl`). Owner: lane F2, then lane B.

## Renames when porting old GUI/HUD/render code
| 1.16 | 26.3 port |
|---|---|
| `org.lwjgl.opengl.GL11` (also `import static ...GL11.*`) | `com.mentalfrostbyte.compat.gl.GL11` (same names, same constants; `GL_CLAMP_TO_EDGE`, `GL_BGR(A)` added) |
| `com.mojang.blaze3d.systems.RenderSystem` | `com.mentalfrostbyte.compat.gl.RenderSystem116` (same method names, 1.16 GlStateManager cache semantics) |
| `GlStateManager.SourceFactor` / `DestFactor` | `RenderSystem116.SourceFactor` / `DestFactor` |
| `Tessellator` / `BufferBuilder` / `DefaultVertexFormats.X` | `Tessellator116` / `Tessellator116.Builder` / `Tessellator116.X` (`begin(GL mode, format)`, `pos/color/tex/endVertex`, `draw()`) |
| `GuiManager.scaleFactor` | `SigmaFrame.scaleFactor` (GuiManager may keep a field but must not own the value) |
| `mc.getMainWindow().getFramebufferHeight()` | `Minecraft.getInstance().getWindow().getHeight()` (fb px); window px = `getScreenWidth/Height()` or `SigmaFrame.getWindowWidth/Height()` |
| `Client.getInstance().guiManager.getGuiBlur()` inside RenderUtil2 | `RenderUtil2.guiBlurSetting` (BooleanSupplier) - GuiManager installs its getter on startup |

## Minecraft 26.4.1
The layer works the same on 26.4.1; what changed underneath (render pass layouts, `GuiPipeline` in the GUI element
states, `TextureHandle`, `DynamicTextures`, slot widgets) is in `docs/PORTING_GUIDE.md`, section "Minecraft 26.4.1".
Inside the layer: every render pass names its layout (masks and the GUI are `COLOR_ONLY`, world passes with depth
`COLOR_DEPTH`), `SigmaGuiElement` and `Ui6Element` carry a `GuiPipeline` (`GuiPipelines.of`), and
`FramebufferReadback` copies with a fenced task. Check both backends: Vulkan is the default, OpenGL the fallback.

## Drawing must happen inside a frame
Every compat draw call must run between `SigmaFrame.begin(graphicsExtractor, hudContext)` and `SigmaFrame.end()`.
- Screens: in `extractRenderState(GuiGraphicsExtractor g, ...)` wrap the old `draw()` body; `hudContext=false` (1.16 CustomGuiScreen: alpha test ALWAYS).
- HUD: the Render2D hook wraps the Sigma HUD pass with `hudContext=true` (alpha test GREATER 0.1, like 1.16 after the vanilla HUD).
- Nesting is allowed (inner begin/end only flushes). Draws outside a frame are dropped with a one-time warning.
- Coordinates are Sigma units (1 unit = `scaleFactor` framebuffer px), independent of MC's GUI scale, exactly like 1.16.

## World mode (EventRender3D)
- `SigmaFrame.addWorldPassListener(Runnable)`: runs every frame at the 1.16 `EventRender3D` point (end of the main level pass, before the hand), inside a world frame. Lane A registers `EventRender3D` dispatch here. Skipped without level/player and while `Client.dontRenderHand` is set.
- Initial state as 1.16 around the event: modelview = camera rotation only, projection = level projection (bobbing included), depth test off, no depth write, blend off, flat shading (as 1.16 left them), texture 0 bound. Draw camera-relative (`pos - camera.position()`).
- `glGetFloatv(GL_MODELVIEW/PROJECTION_MATRIX)` and `glGetIntegerv(GL_VIEWPORT)` return the world matrices in GL conventions (projection z in [-1,1], not reverse Z), so 1.16 `worldToScreen` code works unchanged.
- Depth test compares with the level depth (`glDepthFunc` 515/519 etc.); depth is never written. Lines are expanded on the CPU (`glLineWidth` in fb px); points are squares/discs; smoothing as in the GUI (below).
- No-ops in world mode: lighting, color material, point smooth size, polygon offset, normals, light model, lightmap/multitexture.
- Slick `TextureImpl` keeps 1.16 `lastBind` caching: call `TextureImpl.unbind()` after other GL texture use, as the 1.16 modules do, or Slick text draws untextured.
- Stencil (1 bit, as Sigma uses it) is emulated with a mask texture: `method11476()` -> draws -> `method11477(...)` -> draws tested EQUAL/NOTEQUAL -> `method11478()`. `glClear(GL_STENCIL_BUFFER_BIT)` clears it. Stencil writes during color draws are not emulated.
- `RenderUtil.useEntityOutlineMask(Class2329)` (R4): the mask is the silhouettes vanilla drew into its entity outline target this frame (glowing entities, e.g. via `setGlowingTag` or client glow), instead of a drawn mask. Close with `method11478()`.
- Boxes: `render3DColoredBox`/`renderWireframeBox` take a `BoundingBox` or a camera-relative `AABB`.

## Items, entities and blur
- `RenderUtil.drawItem/renderItem(ItemStack, x, y, w, h)`: the item's GUI model in the box under the current matrix and scissor (no count or bar), at its exact on-screen size (`compat.gl.GuiItemPip`, one picture-in-picture texture per item, redrawn only when the model or placement changes). Flat GUI lighting for every item, block models too, as 1.16's drawItem set it up. Leaves 1.16's state: blend on, alpha func ALWAYS, depth test off, `TextureImpl.unbind()`. In world mode (R5, NameTags billboards) the item's image is drawn on the box in the billboard plane, as 1.16's flattened item (resolution follows its size on screen).
- `RenderUtil.drawEntityOnScreen(x, y, scale, entity)`: feet at (x, y), `scale` units per block, the entity with its own rotations (InfoHUD). Without an entity (main menu, no level): `GuiBridge.drawEntityState(x, y, scale, renderState, boxHeight, extraRotation)`.
- Both are vanilla GUI content: they layer above the Sigma drawing before them and below the Sigma drawing after them that overlaps them, and need a 2D frame.
- Screen blur: `RenderUtil2.blur()` + `setShaderParams(radius)` blur the level (world, world-mode drawing and hand) before the HUD and screens until `resetShaders()`, as 1.16's post shader. Radius as 1.16 (box of 2r+1 texels, horizontal then vertical).
- HQ in-game blur (`GuiManager.getHqIngameBlur()`): report areas with `BlurEngine.drawBlur(x, y, w, h)` (screen units) every frame; `BlurEngine.endBlur()` draws the level blurred at radius 35 (last world pass) under the element, clipped by the current scissor, opaque. Nothing is drawn until an area was reported in an earlier frame.

## Deferred RenderUtil members (return when the owning lane's class is in main; lane B adds them)
None left: `renderWireframeBox`, `render3DColoredBox`, `method11477(Class2329)` are back (plus `method11477(int)`).
Restored: `method11415`/`method11414(CustomGuiScreen)` (replace the inlined TODO(merge) scissors) and `getKeyName(int)` (codes not in `Keys` are named through `KeyManager.migrateGlfwKey`). Dead `drawCircle(boolean,...)` not ported (KillAuraOG has its own copy).
`util/client/render/classicgui/CategoryDrawPart(Background)` removed until TabGUI is in main (they only serve TabGUI).

## Startup reload
Sigma pipelines are compiled into the startup pipeline cache at the end of `GameRenderer.preloadUiShader` (`mixin.render.GameRendererMixin` -> `SigmaPipelines.preloadForStartup`), so Sigma can draw during the first resource reload (the loading screen). A new Sigma pipeline must be added to the list in `preloadForStartup`.
Since 26.4.1 the cache is keyed by pipeline and subpass, so the preload compiles each one for `RenderPassLayouts.COLOR_ONLY.subpass(0)` (vanilla's GUI pass); a pipeline used in another layout (a depth pass) compiles on first use, as every mod pipeline does in 26.4.1.

## Stubs (Phase 1 lane B)
- GUI stencil (`initStencilBuffer` -> mask shapes -> `configureStencilTest` -> draws -> `restorePreviousStencilBuffer`; `method11476/8` outside world mode) is emulated as in world mode, with one framebuffer-sized mask texture per stencil state the frame's draws test against (`compat.gl.GuiMasks`), drawn when the Sigma frame ends. Mask writes honour scissor and alpha test, not textures. Items and entities (picture-in-picture) are not masked.
- GUI back-face culling: 1.16 drew the GUI with `GL_CULL_FACE` on, so triangles and quads that are clockwise on screen are not drawn (as in 1.16; `RenderUtil.method11434` with its vertex order is one). `glDisable(GL_CULL_FACE)` turns it off; it is on again at every 2D frame. Points and lines are never culled.
- Winding for new (non-1.16) shapes: list each triangle or quad counter-clockwise as seen on screen (GUI y points down, so a quad goes top-left, bottom-left, bottom-right, top-right, as Slick and `RenderUtil` quads do), or wrap the draw in `glDisable(GL_CULL_FACE)` / `glEnable(GL_CULL_FACE)`; clockwise triangles are culled and vanish.
- World back-face culling (`EventRender3D`): 1.16 drew it with `GL_CULL_FACE` on as well (back faces, front CCW as seen on screen), so a filled face shows only from its front side. `RenderUtil.render3DColoredBox` lists every face in both windings and shows one layer per face from any side. A single-winding fill in new world code (a flat quad, a plane) vanishes from behind: list it both ways or wrap it in `glDisable(GL_CULL_FACE)` / `glEnable(GL_CULL_FACE)`. It is on again at every world frame; lines, points and items are never culled.
- Per-vertex colors in new code need `glShadeModel(GL_SMOOTH)` (and `GL_FLAT` after, the resting state): GUI and world frames start flat as 1.16 left them, and flat shading gives each line or triangle one vertex's color (the last for lines, triangles and quads), so a fade or gradient draws as one color.
- `recreateDepthBuffer(RenderTarget)`/`resetDepthBuffer()`: no-op.
- `glReadPixels` (GL_RGBA/RGB/BGRA bytes) reads a CPU copy of the last finished frame (world + GUI), refreshed every 4 frames while a Sigma screen is open and for 2 s after any read; it can be a few frames old, and reads before the first copy are zero (`compat.gl.FramebufferReadback`). The GPU copies alternate between two buffers; a read converts only the rows it needs, once per copy, so small reads (`getColorFromScreen`) stay cheap. Alert backdrops (`ImageUtil.method35036`) and `getColorFromScreen` work.
- `GL_POINT_SMOOTH` (GUI): the 1.16 reference's ramp (NVIDIA, measured on the tests/visual circles page): alpha 1 at about r - 1 px, 0 at r for large points, a wider outward ramp for small ones (`GlState.POINT_R`); without blending, solid out to where the ramp ends. `GL_LINE_SMOOTH` (GUI and world) and world-mode smooth points: alpha full at size/2 - 0.5 px, 0 at size/2 + 0.5 px; without blending, solid and 1 px wider. Line ends are not feathered.
- Floating panels (`RenderUtil.method11466/7`: Alerts, alt manager) are drawn by `GuiBridge.drawFloatingPanel` (`core/gui_rounded`, per framebuffer pixel: radius 10 corners and the 1.16 textures' shadow profile) instead of the 36 px `floating_corner`/`floating_border` textures, which were blocky at GUI scale 2+. World mode draws the textures. `GL_CLAMP` border color not emulated.
- `DefaultClientFont` draws the 1.16 `ascii.png` bitmap font (1.16 width rule, NEAREST); only `ascii.png` glyphs exist (accented/non-Latin chars advance 6 and draw nothing).

## Fonts (Slick `TrueTypeFont`: `ResourceRegistry.Jello*Font*`, `RegularFont*`)
- Chars 0-255 are drawn from the 1.16 bitmap atlas when one unit is one framebuffer pixel or less (shrunk text samples it LINEAR), as in 1.16.
- Distance-field glyphs (`compat.gl.DistanceFieldFont`, sharp at any size) are drawn for:
  - chars outside the atlas (U+0100 and up: "…", arrows, ✓, Cyrillic, Greek, CJK, Hangul …); the face's own glyph when it has one, otherwise the JDK's composite Dialog font, which falls back across the system fonts;
  - every char of text drawn magnified (the modelview scale is above 1 by more than 2%: zoom-in animations, `glScalef` around text, HiDPI sizes without a 2x font). Shrunk text keeps the atlas for 1.16 parity (the ClickGUI's 0.9 panels behind a settings group).
  `getWidth` includes the fallback glyphs' advances. The fields of printable ASCII and "…" are computed on a background thread when a font that can draw magnified (size 0) is created; a glyph still takes its atlas cell when first drawn, so the atlas layout does not depend on that thread. Shadow fonts (`*_1`, blurred) advance over chars outside the atlas without drawing them.
- **Tabular digits:** `font.tabular()` (e.g. `ResourceRegistry.JelloLightFont20.tabular()`) is the same font with every digit 0-9 advancing as far as the widest one, centred. Use it for drawing and `getWidth` alike for numbers that change (coordinates, ping, ETA, timers). Helvetica Neue (Jello) digits already share one advance; the SF UI faces' digits do not.

## Assets
Code keeps the 1.16 path strings (`com/mentalfrostbyte/gui/resources/...`). `Resources.readInputStream` maps them to
`assets/sigma/gui/<path lowercased, ' '->'-', '@'->'_'>` (`Resources.toAssetPath`). The full old→new map is `docs/asset-map.md`.
