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

## Drawing must happen inside a frame
Every compat draw call must run between `SigmaFrame.begin(graphicsExtractor, hudContext)` and `SigmaFrame.end()`.
- Screens: in `extractRenderState(GuiGraphicsExtractor g, ...)` wrap the old `draw()` body; `hudContext=false` (1.16 CustomGuiScreen: alpha test ALWAYS).
- HUD: the Render2D hook wraps the Sigma HUD pass with `hudContext=true` (alpha test GREATER 0.1, like 1.16 after the vanilla HUD).
- Nesting is allowed (inner begin/end only flushes). Draws outside a frame are dropped with a one-time warning.
- Coordinates are Sigma units (1 unit = `scaleFactor` framebuffer px), independent of MC's GUI scale, exactly like 1.16.

## Deferred RenderUtil members (return when the owning lane's class is in main; lane B adds them)
`renderWireframeBox`, `render3DColoredBox` (BoundingBox, F3), `method11477(Class2329)` (M4).
Restored: `method11415`/`method11414(CustomGuiScreen)` (replace the inlined TODO(merge) scissors) and `getKeyName(int)` (codes not in `Keys` are named through `KeyManager.migrateGlfwKey`). Dead `drawCircle(boolean,...)` not ported (KillAuraOG has its own copy).
`util/client/render/classicgui/CategoryDrawPart(Background)` removed until TabGUI is in main (they only serve TabGUI).

## Startup reload
Sigma pipelines are compiled into the startup pipeline cache at the end of `GameRenderer.preloadUiShader` (`mixin.render.GameRendererMixin` -> `SigmaPipelines.preloadForStartup`), so Sigma can draw during the first resource reload (the loading screen). A new Sigma pipeline must be added to the list in `preloadForStartup`.

## Stubs (Phase 1 lane B)
- Blur: `RenderUtil2.blur()/setShaderParams/resetShaders` only record `blurActive`/`blurRadius`; `BlurEngine.drawBlur` keeps the region bookkeeping; `endBlur()` draws nothing.
- Stencil (`initStencilBuffer`, `method11476/8`, `configureStencilTest`): state recorded, no masking yet.
- `drawItem/renderItem(ItemStack,...)` (26.3 ItemStack): no-op. `recreateDepthBuffer(RenderTarget)`/`resetDepthBuffer()`: no-op.
- `glReadPixels` returns zeros (warns once): ImageUtil region blur and `getColorFromScreen` look wrong until FramebufferReadback.
- Points (`drawCircle`) are a CPU disc without AA; lines have no AA; `GL_CLAMP` border color not emulated.
- `DefaultClientFont` draws the 1.16 `ascii.png` bitmap font (1.16 width rule, NEAREST); only `ascii.png` glyphs exist (accented/non-Latin chars advance 6 and draw nothing).

## Assets
Code keeps the 1.16 path strings (`com/mentalfrostbyte/gui/resources/...`). `Resources.readInputStream` maps them to
`assets/sigma/gui/<path lowercased, ' '->'-', '@'->'_'>` (`Resources.toAssetPath`). The full old→new map is `docs/asset-map.md`.
