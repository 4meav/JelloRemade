# Jello UI 6: the UI engine

Jello UI 6 is the new UI foundation for the 26.3 client: **vector shapes, text and glass drawn at the framebuffer's own
resolution, laid out in logical units that follow Minecraft's GUI scale**. It sits next to the old Jello UI (the 1.16 port on the
GL-compat layer); nothing of the old UI was changed except two lines that hide its watermark and coordinates while the UI 6 HUD
proof is on.

Package: `com.mentalfrostbyte.jello.ui6`. Design tokens, one file per style:
`src/main/resources/assets/sigma/ui6/tokens.json` (Jello 6) and `tokens-jello5.json` (Jello 5), section 8.
Shaders: `assets/sigma/shaders/core/ui6*.{vsh,fsh}`, `shaders/include/ui6_*.glsl`.

## 1. Status

| Piece | State |
|---|---|
| Scale model (`Ui6Scale`) | Done. Keeps the old Jello size on GUI scale Auto, follows an explicit GUI scale, `-Dsigma.ui6.scale` override, logical pointer position. |
| SDF primitives (`Ui6Canvas`): rounded rect with border, circle, ring, line, arc, ring sector, rounded triangle, dashed polyline, gradient, soft shadow, rounded image and texture | Done. Drawn at physical resolution through 26.3 render pipelines. |
| Text (`Ui6Font`) | Done. The bundled TTFs, rasterised per physical pixel size into atlas pages, kerning, ellipsis fitting, wrapping. No MSDF. |
| Backdrop blur and glass (`Ui6Backdrop`, `Canvas.glass`) | Done. Dual Kawase on the world, or on everything drawn so far in a screen (one layer per frame). |
| Layout (`Ui6Node`) | Done. Row/column, gap, padding, align, justify, fixed/fill/fit. |
| Springs (`Ui6Anim`) | Done. Keyed springs on any float, length or colour, on the existing `Spring`. |
| Tokens, runtime accent (`Ui6Tokens`, `Ui6Theme`) | Done. Accent eases to any colour, derived hover/pressed/soft, accent from artwork. |
| Input and hit-testing (`Ui6Input`) | Done. Hover, press, click, double and right click, drag, wheel, clip, keyboard focus, text entry, Escape routing. |
| Widget kit (`ui6.widgets`) | Done. See section 16. |
| World-space canvas (`Ui6World`): lines, boxes, shapes, textured billboards, mask pass | Done. See section 5.6. Shadow and Box Outline ESP draw with it. |
| Styles: Jello 5 / Jello 6, switchable live | Done. See section 8. |

The HUD proof, the sample screen, the switch and the widget gallery have been run in the game and checked with Minecraft's own
screenshots (`tests/visual/scenarios/ui6-*.txt`).

## 2. What it fixes

- **GUI scale ignored.** The old HUD and screens draw in raw window pixels, so they are tiny on 4K and do not respond to the GUI
  scale. UI 6 lays out in logical units and multiplies by one scale factor.
- **Soft fonts.** The old fonts are rasterised at one size and stretched. UI 6 rasterises glyphs at the final pixel size.
- **"Glass Tinted" does nothing visible.** The old UI has no real backdrop. UI 6 has a blurred copy of the world and a glass
  primitive built on it; `Ui6Theme.glassTinted()` is the style the option should select (see 8.2).
- **Soft shapes.** Rounded rectangles were textures or polygon fans. UI 6 shapes are signed distance fields, exact at any size.

## 3. Architecture

```
 screen / HUD element                         (your code, in logical units)
        |  new Ui6Canvas(graphics)
        v
 Ui6Canvas  -- transform / opacity / clip stack, primitives, text, glass
        |  quads with packed shape parameters (Sigma GUI vertex format)
        v
 Ui6Element (GuiElementRenderState)  --> GuiRenderState (vanilla draws it after extraction)
        |
        v
 core/ui6.vsh + ui6_{shape,shadow,image,text,glass}.fsh            (one pipeline each)

 world pass end --> Ui6Backdrop.capture(): main target --> Kawase down x N --> up x (N-1) --> half-res blurred texture
                                                                             ^ sampled by ui6_glass.fsh
```

| Package | Contents |
|---|---|
| `ui6` | `Ui6` (init), `Ui6Scale`, `Ui6Color`, `Ui6Tokens`, `Ui6Theme`, `GlassStyle`, `ShadowStyle` |
| `ui6.gfx` | `Ui6Canvas` (the painter), `Ui6Pipelines`, `Ui6Element`, `Ui6Texture`, `Ui6Backdrop`, `Ui6Gc` |
| `ui6.text` | `Ui6Font` |
| `ui6.layout` | `Ui6Node`, `Ui6Rect` |
| `ui6.anim` | `Ui6Anim` |
| `ui6.input` | `Ui6Input` |
| `ui6.widgets` | the widget kit (section 16) |
| `ui6.hud` | `Ui6Hud` (the proof element) |
| `ui6.dev` | `Ui6SampleScreen`, `Ui6GalleryScreen`, `Ui6Dev` (F9 / F10) |

Entry point: `Ui6.init()` (called from `SigmaMod.onInitializeClient`). It registers the HUD elements and one world-pass listener.
The world backdrop uses the existing `SigmaFrame` world-pass hooks, the HUD uses Fabric's `HudElementRegistry`, the dev keys
go through `DevKeys`. One mixin, `mixin/gui/GuiRendererUi6Mixin`, takes the GUI's blur step over when a screen asked for a
glass layer (5.5).

## 4. The scale model

- **Logical unit** (what you write in code): 1 unit is 1 pixel of a 1920 x 1080 window at **GUI scale 2**. That is the size the
  old Jello UI was designed in (1.16 sized its own layout from GUI scale 2), so old pixel constants carry over 1:1.
- **Physical pixel** (what the GPU draws): `Ui6Scale.get()` physical pixels per logical unit.
- `Ui6Scale.get()`, in order:
  1. the override, if set: `Ui6Scale.setOverride(x)` or `-Dsigma.ui6.scale=1.25`;
  2. GUI scale setting **Auto**: `pixelRatio x autoUiScale(windowW, windowH)`, which keeps the old Jello size (below);
  3. an explicit GUI scale: `guiScale / 2.0`.

| Window | GUI scale setting | Unit | Meaning |
|---|---|---|---|
| 1920 x 1080 | Auto (vanilla picks 4) | 1.0 | the old Jello size |
| 2560 x 1440 | Auto | 1.25 | |
| 2880 x 1800 | Auto | 1.5 | |
| 3840 x 2160 | Auto (vanilla picks 9) | 2.0 | **same size on screen as 1080p, four times the pixels** |
| 1440 x 900 window on a Retina display (2880 x 1800 px) | Auto | 2.0 | stays 1.0x of the window, times the pixel ratio 2 |
| 1920 x 1080 | 2 | 1.0 | explicit: the reference |
| 3840 x 2160 | 4 | 2.0 | explicit: the same size as 1080p at 2 |
| 1920 x 1080 / 2560 x 1440 | 3 | 1.5 | explicit: follows the setting |

**Auto** (`Ui6Scale.autoUiScale`): `pixelRatio` is framebuffer pixels over window pixels (the larger axis; 1 on Windows, 2 on
a Retina display). `fit = min(windowW / 1920, windowH / 1080)` in **window** pixels (`getScreenWidth/Height`); start at 1.0
and take each of 1.25, 1.5, 2.0 when `fit >= step x 0.93` (7% slack: a maximised window loses its title and task bars). Never
below 1. This is the same rule as `SigmaFrame.autoUiScale` in the unmerged old-UI scale lane (F2, c66894b7); it is copied, not
shared, so the two can use one helper if that lane merges. Minecraft's own Auto GUI scale (the largest scale leaving at least
320 x 240 units: 4 on 1080p, 9 on 4K) is deliberately **not** followed, since it would make the UI twice the old size at 1080p.

Rules:

- Everything drawn and hit-tested is in logical units. Rectangles are snapped by the rasteriser to the pixel grid only where
  that matters (text origin); shapes are sampled at physical resolution, so a fractional scale (1.25, 1.5) is fine.
- Vertex positions go to the GPU in vanilla's GUI units (`px / (framebuffer / guiScaledWidth)`), which is exact even when the
  window size does not divide the GUI scale.
- A per-user "Jello UI scale" setting should drive the override; see section 13.

## 5. Rendering

### 5.1 How a draw reaches the GPU in 26.3

The GUI is deferred: HUD and screens *extract* into `GuiRenderState`, and the renderer draws later. Custom drawing is a
`GuiElementRenderState` with a `RenderPipeline`. `Ui6Element` is one (the same approach as the compat layer's
`SigmaGuiElement`), submitted with `graphics.guiRenderState.addGuiElement`. Consecutive quads with the same pipeline and texture
become one element; an element's bounds (union of its quads, in GUI units) keep painter's order against other elements.

All UI 6 GUI pipelines share one vertex shader and the Sigma GUI vertex format (position, colour, UV0, UV1, UV2 as shorts, UV3,
LineWidth). That format has no spare per-vertex slots, so each primitive packs its parameters into them:

| Attribute | Shapes | Text | Image | Glass | Shadow |
|---|---|---|---|---|---|
| Colour | fill | text colour | tint | tint colour, card opacity | shadow colour |
| UV0 | local position from centre (px) | atlas u, v | local position | local position | local position |
| UV1 (int16 x 2, 1/8 px) | half size | - | half size | half size | half size |
| UV2 (int16 x 2, 1/16 px) | radius, border width | - | radius | radius, border width | radius, sigma |
| UV3 | border colour (rgb24, a8 as floats) | - | - | backdrop uv | offset from the card (px) |
| LineWidth | edge feather | - | crop fractions | tint strength, border alpha, saturation | spread |

Limits that follow from the packing: a shape's half size is at most 4095 px, its radius and border at most 2047 px.

### 5.2 Primitives (`Ui6Canvas`)

All coordinates and sizes are logical units. The canvas has `push/pop`, `translate`, `scaleAbout`, `opacity`, `clip`.

| Call | What it draws |
|---|---|
| `roundRect(x, y, w, h, radius, fill[, borderWidth, borderColor])`, `rect` | Rounded box, border drawn inside the edge. Radius is clamped, so a huge radius is a pill. |
| `circle`, `ring` | A circle, a circle outline. |
| `line(x0, y0, x1, y1, width, color)` | Capsule with round caps, any angle. |
| `shadow(x, y, w, h, radius, ShadowStyle)` | Gaussian soft shadow (CSS `box-shadow` semantics: blur/2 = sigma, offset, spread), cut away inside the box so it never shows through a translucent card. |
| `image(Ui6Texture, x, y, w, h, radius, Fit, tint)` | Mipmapped texture clipped to a rounded box; `COVER`, `CONTAIN`, `STRETCH`. |
| `glass(x, y, w, h, radius, GlassStyle)` | Shadow, blurred backdrop, saturation, tint, lit edge. |
| `gradient(x, y, w, h, radius, tl, tr, br, bl)`, `gradientV`, `gradientH` | Rounded box with a colour at each corner. |
| `arc(cx, cy, radius, width, startDeg, sweepDeg, color)` | An arc with round ends, clockwise from 12 o'clock (progress rings, spinners). |
| `sector(cx, cy, inner, outer, startDeg, sweepDeg[, corner], color)` | A filled slice of a ring with flat ends, angles as `arc` (wheel menus, pies). `inner` 0 is a pie; `corner` rounds the corners. |
| `triangle(x0, y0, x1, y1, x2, y2, round, color)` | A triangle with rounded corners (markers, play glyphs). |
| `polyline(float[] xy, width, dash, gap, color)` | A path of round-capped segments, dashed when `dash > 0`. |
| `texture(view, sampler, u0, v0, u1, v1, x, y, w, h, radius, tint)` | Any GPU texture (a player skin, a map tile) clipped to a rounded box. |
| `beginGlassLayer()` | Glass drawn after this call blurs the UI below it too (5.5). |
| `text(font, string, x, y, size, colour[, align])` | A line of text; `y` is the top of the line box. |
| `glow(x, y, w, h, radius, blur, color)` | A soft glow over and around a box: the old `shadowPNG` look behind text and images. |
| `textGlow(font, string, x, y, size, color, blur, align)` | A soft halo in the shape of the letters (the old blurred fonts). Draw it, then the text. |
| `item(stack, x, y, size[, count[, flat]])` | A vanilla item with durability bar (and count) in a logical square. `flat` lights it evenly (Jello 5.1's look; vanilla shades block sides). |
| `entity(entity, x, y, w, h, yaw, pitch)`, `model(renderState, boxHeight, x, y, w, h)` | An entity's model standing in a logical rect. |
| `textWidth`, `lineHeight`, `fit`, `wrap` | Text measurement in this canvas's units. Use these, not `Ui6Font`'s, when the canvas has a density. |

**Density.** `new Ui6Canvas(graphics, density)` makes one canvas unit `density` logical units. The design boards are 1280 x 720,
so a screen with density 1.5 uses the board's pixel values as they are.

How edges are made: the fragment shader evaluates the signed distance of the pixel centre to the rounded box and ramps the
coverage over one framebuffer pixel. At integer logical coordinates and an integer scale an edge falls on the pixel grid and is
crisp. The border is composited over the fill with premultiplied alpha, so fill and border can both be translucent.

Clipping: `clip` is intersected with the current clip. Axis-aligned quads are clipped **exactly** on the CPU (the local
coordinates, atlas and backdrop uv are adjusted with the new corners). Rotated lines cannot be, so they go out as their own
element with a scissor rounded outwards to whole GUI units.

Items and models are vanilla GUI drawing: the canvas submits what it has, draws them with its clip as the scissor, and goes
on, so order is kept. Their rect follows the canvas transforms; they cannot fade (they show from half opacity).

### 5.3 Text

- `Ui6Font.get("body" | "bodyMedium" | "title" | "ui" | "uiRegular")` loads the TTF named in the tokens from
  `assets/sigma/gui/font/` (Helvetica Neue Light for body, Helvetica Neue Medium for titles and controls).
- A size in logical units becomes `round(size x unit)` framebuffer pixels (1 to 200). Java2D rasterises each glyph once at that
  size (grayscale anti-aliasing, fractional metrics, 1 px padding) into a 512 x 512 RGBA page (white, coverage in alpha), shelf
  packed. One set of pages per (font, pixel size); at most 40 sizes alive, least recently used dropped (their pages are freed a
  second later, see `Ui6Gc`).
- Drawing is 1:1: the pen position is snapped to whole pixels, so there is no resampling at rest. While the canvas is scaled
  (a spring animating a scale) glyphs are drawn scaled with bilinear sampling instead, so animations are smooth. Past a
  scale of 1.1 they are rasterised for the scaled size (in quarter steps), so zoomed text (`scaleAbout`) stays sharp.
- Layout is advance widths plus kerning (Java2D layout of each pair). `width`, `lineHeight`, `ascent`, `fit` (ellipsis) are in
  logical units and touch no GPU state, so layout can run anywhere. `y` of `text` is the top of the line box (`ascent + descent`).
- No MSDF: every size a screen asks for is rasterised at its exact pixel size, which the widgets and the boards need. MSDF would
  only pay off for text that is rotated or zoomed continuously (map labels under a smooth zoom); until then quantise such
  sizes to a few steps.
- Not yet: LCD sub-pixel, hinting, right-to-left shaping, emoji.

### 5.4 Images

`Ui6Texture.resource("assets/...png")` or `Ui6Texture.of(label, BufferedImage)`. Uploaded on first use on the render thread as RGBA8
with a CPU-built mip chain, so a large picture drawn small stays smooth. Until the upload has happened (or when it is refused
inside a render pass) the canvas draws a quiet placeholder.

### 5.5 Backdrop blur and glass

- `Ui6Backdrop` copies the main target through a **dual Kawase** chain at the end of the world pass (after the world, before the
  hand and HUD): downsample `N` times (`tokens glass.backdrop.levels`, default 3, so 1/2, 1/4, 1/8), then upsample back to half
  resolution. The glass samples the half-resolution result bilinearly. Five and eight taps per pass, so it costs a handful of
  small full-screen passes, and only while glass was drawn in the last 120 ms.
- `ui6_glass.fsh`: backdrop sample, saturation (`GlassStyle.saturation`), bright backdrops pulled down by up to half (snow, sky and
  sand would otherwise leave light text on a pale card; darker worlds are untouched), mix toward the tint (stronger at the top, like the
  launcher's gradient), a lit ring inside the edge and a thin highlight along the top edge; the shadow is drawn first.
- **Fallbacks:** with no world (title screen), or on the first frame, or if the capture failed, the glass is a frosted tint (the
  tint colour, mostly opaque, with the same border and shadow).
- By default the backdrop is the **world only**. In a screen, `canvas.beginGlassLayer()` asks for a second blur of everything
  drawn before the call, and glass drawn after it samples that: a dialog or a sheet over a list. It uses vanilla's one GUI blur
  per frame (`blurBeforeThisStratum`), so it returns false when something (a vanilla screen background, another layer) already
  took it; glass then falls back to the world blur. One layer per frame, in screens only (the HUD has no strata to blur). Two
  glass cards in the same layer do not blur each other.

### 5.6 World-space canvas (`Ui6World`)

For geometry in the level (ESP boxes, tracers, trails, floor marks, halos), from an `EventRender3D` listener. Text and
panels that label a place stay in screen space on `Ui6Canvas`. One canvas per listener call:

```java
try (Ui6World world = Ui6World.begin()) {
    world.mask(() -> world.box(box, -1));            // the mask pass: nothing shows on screen
    world.clip(Ui6World.Clip.OUTSIDE_MASK);
    world.lineWidth(3).wireBox(box, color);
}
```

- **Coordinates** are camera-relative blocks: world position minus `WorldRender.cameraPos()`.
- **State** holds until changed: `depth(true)` hides behind the world (default: through walls), `additive(true)` for beams
  and glows, `lineWidth(px)` in framebuffer pixels (default 1), `clip(NONE | OUTSIDE_MASK | OUTSIDE_ENTITIES)`.
- **Shapes:** `line`, `wireBox`, `box`, `circle` and `disc` (flat), and `start(mode)` / `vertex(x, y, z, argb)` / `end()` for
  `LINES`, `LINE_STRIP`, `LINE_LOOP`, `TRIANGLES`, `TRIANGLE_STRIP`, `TRIANGLE_FAN`, `QUADS`, with a colour per vertex.
- **Images:** `billboard(texture, x, y, z, width, height, upright, tint)` (upright: turns with yaw only) and
  `image(texture, fourCorners, tint)`, with `Ui6Texture`.
- **Masks:** `mask(shapes)` replaces the mask with the filled shapes and lines `shapes` draws. `OUTSIDE_ENTITIES` uses the
  silhouettes of entities that glow (`EntityGlow`), taken from vanilla's entity outline target.
- Draws run when the canvas is closed, in order with other canvases and with `compat/gl` world draws of the same frame, so
  modules can move over one at a time. Outside a world frame, or if a pipeline failed, nothing is drawn.
- Vertices are transformed on the CPU. Lines are screen-space quads with a 1 px ramp on each side; no joins or caps.
- Five pipelines, public fields of `Ui6Pipelines` (`WORLD`, `WORLD_DEPTH`, `WORLD_ADD`, `WORLD_ADD_DEPTH`, `WORLD_MASK`).

## 6. 26.3 rendering notes and limits that were hit

1. **Deferred GUI.** There is no immediate-mode draw; everything is an element recorded now and drawn after extraction. Texture
   uploads must happen at extraction time (outside a render pass); a write attempted inside one is refused, so a glyph or image that
   would need it is skipped for that frame and retried.
2. **Per-vertex data.** The only vertex format the GUI pipelines were proven with has fixed slots, hence the packing in 5.1.
3. **Texture lifetime.** A view that is closed while an already-recorded element points at it breaks the frame, so every texture
   that is replaced (atlas page, resized backdrop, released image) goes through `Ui6Gc` and is closed about a second later.
4. **Pipelines are not registered at startup.** A mistake in a registered shader fails the whole client at boot. UI 6 pipelines
   compile at the first UI 6 draw inside a try block (`Ui6Pipelines.ready()`); a failure is logged once and UI 6 draws nothing.
   Cost: a one-time hitch of a few ms at the first draw.
5. **No offline GLSL validation in the build.** The shaders were validated by a throwaway harness (shaderc via LWJGL) that inlines the
   includes and compiles each stage. Interface matching between the vertex and fragment shader was reviewed by hand.
6. **Orientation.** Render-target textures have v = 1 at the top of the window; image and atlas textures have row 0 (v = 0) at the top.
7. **No stencil.** Clipping is the CPU quad clip above, not a stencil, so clipping a rounded shape cuts it flat rather than
   following its corners. Round-clipped content (a rounded scroll area) will need a shader mask in M2.

## 7. Layout, springs, input

### 7.1 Layout (`Ui6Node`)

A retained tree of rows and columns: `Ui6Node.row()` / `column()`, `.gap`, `.padding`, `.align` (cross axis: `START`, `CENTER`,
`END`, `STRETCH`), `.justify` (main axis: `START`, `CENTER`, `END`, `SPACE_BETWEEN`), sizes `Size.fixed(n)`, `Size.fit()`,
`Size.fill(weight)`, leaves with `Ui6Node.leaf(w, h)` (a measured text line or image). `layout(x, y, availW, availH)` then read
`x() y() w() h()`. Two passes: preferred sizes bottom-up, arrangement top-down; fill children share what fixed and fit children leave.
The sample screen builds its tree every frame (about 30 nodes), which is cheap; a screen may also keep it between frames.

### 7.2 Springs and animation (`Ui6Anim`)

Reuses `gui.base.animations.Spring` (presets `SNAPPY`, `BOUNCY`, `GENTLE`, `QUICK`; fixed 240 Hz step; clock from `SigmaClock`, so
capture runs get identical motion). `Ui6Anim` is a bag of springs keyed by `(id, slot)`: ask for `value01 / value / length / color`
every frame with the value the property **should** have now. A spring is created already at its target (no animate-in from zero),
retargeting keeps velocity (hover, un-hover, hover never jumps), colours animate per channel. `appear(id, slot, shown, params)`
is the exception that starts at zero, for things that animate in (menus, dialogs, tooltips). The token names the springs
(`Ui6Tokens.spring("quick")`).

### 7.3 Input and hit-testing (`Ui6Input`)

Immediate mode, in the canvas's units. A `Ui6Screen` does the wiring; widgets ask:

| Call | For |
|---|---|
| `widget(id, x, y, w, h, focusable)` | `State(hovered, pressed, clicked, focused, focusVisible, held, rightClicked, doubleClicked, pressedNow)` |
| `block(id, x, y, w, h)` | A surface that swallows the pointer (a dialog's scrim). |
| `pushClip(x, y, w, h)` / `popClip()` | What is outside cannot be hit (scroll areas). |
| `scroll(id, x, y, w, h)`, `scrollSideways` | Wheel steps over this area this frame. |
| `ownDrag(id)`, `takeDrag(id)`, `deltaX/Y()`, `pressX/Y()` | A slider keeps its drag; a scroll area takes a press over once it moves 6 units. |
| `captureText(id)`, `keys()`, `typed()` | Text fields: while captured, the screen turns text input on and keys do not close it. |
| `escapable(id)`, `escaped(id)` | Escape closes the topmost thing that registered (menu, dialog, field) before the screen. |
| `focus(id)`, `clearFocus()` | Tab and Shift+Tab move through focusable widgets; Enter and Space click. |

**Hit-testing.** The widget under the pointer ("hot") is decided at the start of the frame from the rectangles registered during
the previous frame; of those containing the pointer, the **last registered (drawn last, topmost)** wins, so overlapping widgets
never both react. The cost is one frame of latency. Press makes the hot widget active; releasing over it is a click. Pass
**root-space** rectangles, as the widget appears on screen.

## 8. Styles, tokens and the runtime accent

The UI 6 engine draws everything it is asked to draw, whatever the style. A **style** is only a look: a token set.

| Style | File (`assets/sigma/ui6/`) | Look |
|---|---|---|
| `JELLO6` (default) | `tokens.json` | the Jello 6 mockups: Helvetica Neue, large radii, bright blurred glass, blue glow |
| `JELLO5` | `tokens-jello5.json` | Jello 5.1: Helvetica Neue Light/Medium only, `#3B99FD`, square HUD panels, stronger blur, dark flat glass |

The player picks it with **Jello UI style: Jello 5 / Jello 6** on the Jello options screen; it is saved as
`jello6.style` in `jello/config.json` and applies on the next frame.

### 8.1 Style API (`JelloUi`)

| Call | |
|---|---|
| `JelloUi.style()` | `JelloUi.Style.JELLO5` or `JELLO6` |
| `JelloUi.isUi6()` | true when the Jello 6 style is active (only for the rare difference tokens cannot express) |
| `JelloUi.setStyle(style)` | switch and save |
| `JelloUi.addStyleListener(Consumer<Style>)` | called on the render thread after a change, for things built from tokens and kept |
| `JelloUi.glass()` / `isGlassTinted()` | the style's glass, clear or tinted as the player chose |

**Rules for screens and HUD code.** Take every colour, font, size, radius, shadow and glass from the active set. Read it
while drawing: no token value in a `static final` field or cached in a constructor, or it will not follow a switch. For
something that must be built once use `Ui6Tokens.derived("feature.key", () -> ...)` (kept per style) or a style listener.
Need a token that is not there? Ask the ui engine session; it goes into **both** files under the same key (the log warns at
start when the two files' keys differ).

```java
Ui6Palette p = ui.palette();                       // surface, ink, muted, field, ... of the active style
int accent = Ui6Theme.accent();                    // live
float radius = Ui6Tokens.radius("card");
ShadowStyle shadow = Ui6Tokens.shadow("card");
Ui6Font font = Ui6Context.medium();                // or Ui6Font.get("ui"), by token name
Ui6Tokens.TypeStyle title = Ui6Tokens.type("title");
c.glass(x, y, w, h, Ui6Tokens.glassRadius("default"), JelloUi.glass());
float own = Ui6Tokens.number("hud.coords.centerX", 85);   // number / string / color(path, fallback) read any path
```

### 8.2 The token list

Lengths are logical units; colours are `#RRGGBB` or `#RRGGBBAA` (CSS order, alpha last; in code `0xAARRGGBB` ints).

| Group | Keys | Read with |
|---|---|---|
| `color` | accent, accentHover, accentPressed, card, panel, scrim, ink, inkMuted, inkFaint, inkInverse, inkOnAccent, onDark, knob, tooltip, tooltipInk, divider, danger, success, warning, avatar[8], atlas (party, mapVignette, switchOff, portal, pink, teal, yellow, void, skyTop, skyMiddle, skyBottom, stageTop, stageBottom), studio (inkOnAccent, camera, focus, title, plane, path, music) | `Ui6Tokens.color(name)`, `colors(path, ...)`, `Ui6Theme.*` |
| `palette.light / dark / glass` | surface, panel, field, ink, muted, faint, divider, hover, selected, track, raised, danger | `ui.palette()`, `Ui6Palette.light() / dark() / glass()` |
| `radius` | control, card, glass, pill, button, field, surface, menu, row, checkbox, tooltip, badge, keycap, toast, segmented, chip (9999 = pill) | `Ui6Tokens.radius(name)` |
| `spacing` | xs, sm, md, lg, xl, xxl | `spacing(name)` |
| `size` | toggleWidth, toggleHeight, toggleKnob, check, sliderTrack, sliderKnob, sliderRing, chipHeight, menuRow, scrollbar, scrollbarHover, toastWidth, badgeHeight, keycapHeight, focusRing, fieldBorder, avatarRounding, tabLine, tooltipHeight | `size(name)` |
| `shadow` | card, popover, glass, accent, knob, marker (dx, dy, blur, spread, color) | `shadow(name)` |
| `font` | body, bodyMedium, title, ui, uiRegular (family, weight, file) | `Ui6Font.get(name)`, `font(name)` |
| `type` | caption, body, bodyLarge, label, title, headline, display, micro, small, control, button, tab, field (font, size, line) | `type(name)` |
| `glass` | default, tinted, dark, panel, scrim, sheet (tint, tintStrength, saturation, borderWidth, borderAlpha, radius, shadow, dimBright); backdrop.levels | `glass(name)`, `glassRadius(name)` |
| `hud` | watermark (x, y, width, height, alpha); coords (look, format, font, size, color, shadow, shadowBlur, centerX, centerY, maxWidth, glass, padding, height) | `number / string / color` |
| `motion` | spring.snappy / bouncy / gentle / quick (response, damping), ease.*, duration.* | `spring(name)` |

Where the two differ most:

| Token | Jello 6 | Jello 5 |
|---|---|---|
| `color.accent` | `#3D99F6` | `#3B99FD` |
| `font.ui` | Helvetica Neue Medium | Helvetica Neue Light |
| `type.title` / `headline` | 22 / 28 | 25 / 36 |
| `radius` control, button, menu, row, toast | 10, pill, 12, 8, 14 | 8, 8, 5, 0, 0 |
| `glass.default` | white 22%, saturation 1.5, lit 1 px edge, radius 22 | black 6%, square, no edge |
| `glass.dark` | navy 55% | `#242424` 93% |
| `glass.backdrop.levels` | 3 | 4 (the old radius 35 blur) |
| `shadow.accent` | blue glow | none |

The Jello 5 values come from the old renderer: accent from `ColorHelper.field27961`, text `#010101` and `#FEFEFE`, Helvetica
Neue Light with Medium for headers, the square blurred HUD panels and TabGUI wash, radius 10 dialogs and 14 cards, the soft
unoffset shadows, `#242424` 93% notifications.

### 8.3 Runtime accent and glass tint (`Ui6Theme`)

- The accent starts as the style's `color.accent`. `Ui6Theme.setAccent(rgb)` moves it: three channel springs (`GENTLE`), so
  everything that reads `accent()` while drawing eases to the new colour; a style switch leaves such an accent alone.
  `resetAccent` goes back to the style's. `setAccentImmediate`.
- `accentHover()` / `accentPressed()` are the style's tokens, or lighter / darker shades of a caller's own accent;
  `accentSoft()` is a 16% wash; `onAccent()` is white, or ink on a light accent.
- `accentFromImage(BufferedImage)`: dominant hue weighted by saturation squared times brightness over a 48 x 48 sample, then
  pulled into a readable range; a colourless cover gives the style's accent. This is the hook for "accent from the playing
  song's artwork": `Ui6Theme.setAccent(Ui6Theme.accentFromImage(cover))`.
- **Glass Tinted:** `Ui6Theme.glassTinted()` is the `glass.tinted` token with the live accent as the tint;
  `Ui6Theme.glass()` is the clear glass. The player picks with the "Glass Tinted" box on the Jello options screen
  (`JelloUi.isGlassTinted()`); **draw glass surfaces with `JelloUi.glass()`**, which returns the right one.

## 9. How old and new UI coexist

- The old UI keeps drawing through the compat layer exactly as before. UI 6 draws through its own pipelines into the same
  `GuiRenderState`, so both can appear in one frame in the order they are extracted.
- The style switch hides and swaps nothing. A screen moves to UI 6 once, and then looks like whichever style is chosen.
- The UI 6 HUD draws the Jello watermark and coordinates for every player in a Jello mode; `Watermark.draw` (Jello branch)
  and `Coords.onRender2D` skip their drawing (one condition each). `F9` flips it off in a dev launch, to compare with the old
  drawing. The coordinates show only while the Coords module is on, as before.
  Both follow the HUD editor: the watermark is its own element there (`sigma.watermark`, move / resize / hide), and the
  coordinates keep their place in the module stack or wherever the player dragged them (`sigma.coords`). The `hud` tokens
  give each style its look: Jello 5 the old bare text, Jello 6 a glass pill. Everything else in the old HUD keeps drawing
  in the old units until it is migrated (section 12).
- UI 6 screens extend `ui6.widgets.Ui6Screen` (a plain vanilla `Screen`, not a `SigmaScreenHost` holder), which feeds the
  vanilla input callbacks into the widgets (section 16).
- The two scale systems are independent: the old UI keeps `SigmaFrame.scaleFactor`; UI 6 has `Ui6Scale`.
- **A UI 6 HUD element that sits among old ones is sized like them**, in Sigma units (window pixels) whatever the GUI scale:
  draw it with `new Ui6Canvas(graphics, Ui6Hud.density())`, where one canvas unit is one window pixel. In `Ui6Scale`'s units
  the watermark was twice the size of the old TabGUI under it at 4K (Auto and GUI scale 4 alike). The watermark and
  coordinates do this, and so do toasts in game (HUD, chat and other vanilla screens). UI 6 screens, and the toasts over
  them, follow `Ui6Scale`.

## 10. The proof

- **HUD:** watermark (the 2x PNG at 170 x 104, top left, centred when the debug overlay is open) and the coordinates line
  (Helvetica Neue Light 18, centred at x = 85, vertical centre y = 109, 80% white with a soft shadow, comes to full strength and
  size while the player moves and fades back over about a second, shrinks to fit 150 wide), as `Watermark` and `Coords` draw them.
  On in UI 6.
- **Sample screen:** a glass card (tinted with the live accent) over the world with a title, text at 12 / 14 / 18 / 28, a rounded
  cover-fit image, live scale numbers (UI scale, GUI scale, framebuffer, logical size, accent), the primitives (circle, ring,
  pill, line, rounded square) and five buttons with spring hover and press (primary, glass, ghost, *Accent from image*, *Reset*).
  Tab and Enter work. In a world the glass blurs the game; on the title screen there is no world, so it shows a picture behind a
  frosted card.

## 11. Running it (also for 1080p / 4K screenshots)

Dev launch (`gradlew runClient`) or any launch with `-Dsigma.devKeys=true` (`=false` turns them off in a dev launch):

| Key | Action |
|---|---|
| **F9** | override the UI 6 HUD (watermark + coordinates) on or off. `-Dsigma.ui6.hud=true\|false` does it at start. In a world. |
| **F10** | open the sample screen; F10 or Esc closes it. From the world or the title screen. |
| **Shift+F10** | open the widget gallery (every widget, live). |

Scripted capture (no manual play, Minecraft's own screenshot read-back, dev only): `tests/visual/new-client-run.sh
tests/visual/scenarios/ui6-proof.txt <width> <height> <guiScale> <out-dir>` creates a normal overworld (seed 4242), stands at a fixed
spot and writes `hud-old.png` (UI 6 off), `hud-ui6.png` and `sample.png`. The capture runner gained `ui6 hud on|off`, `ui6 sample
open|close`, `ui6 scale <n>` and `world <name> normal [structures] [seed=n] [creative]` for it. `ui6-toggle.txt` clicks the real options row and
shoots the HUD and glass both ways (`ui6 ui 5|6`, `ui6 glass clear|tinted`). `ui6-gallery.txt` shoots the widget gallery and
its overlays and drives it with real input: `ui6 gallery open|dialog|sheet|menu|toast|dark|close`, then `mouse x y` (window
pixels) with `ui6 click [right]|down|up`, `ui6 wheel <n>`, `ui6 type <text>`, `ui6 key <code>` (`InputConstants.KEY_*`). Those
input commands work on any UI 6 screen.

Screenshot recipe, same layout at both sizes (both give the same on-screen size, the 4K one has four times the pixels):

| Shot | Window | Options > Video Settings > GUI Scale | Unit |
|---|---|---|---|
| 1080p | 1920 x 1080 | **Auto** (or 2) | 1.0 |
| 4K | 3840 x 2160 | **Auto** (or 4) | 2.0 |

The scripted run takes the GUI scale as its last-but-one argument; `0` is Auto. Or keep any GUI scale and force
`-Dsigma.ui6.scale=1.0` / `2.0`. Compare the sample card's 720-unit width, the text edges and the coordinates line: at 4K
they must be the same size and visibly sharper.

## 12. Migration plan, screen by screen (HUD first)

Each step is a separate lane that rebuilds one area on UI 6 behind its own flag, keeps the data model untouched (settings,
modules, layouts), and ships when a 1080p / 4K screenshot pair matches the old look. The engine gains what each step needs
(right column) as it goes.

| # | Area (old code) | Notes | Engine work it needs |
|---|---|---|---|
| 0 | Watermark + Coords (proof, done) | Promote to the default once it matches; delete the old branches after a release. | none |
| 1 | HUD pass and **stack reflow**: `SigmaHudPass`, `EventRender2DOffset` users (ActiveMods, Compass, TabGUI, status pill) | The offset stack must work in logical units; give `EventRender2DOffset` a UI 6 view (`yOffset` in units), then migrate each stacked module. | HUD host helpers (clipping to the element, text with glow, `shadowPNG` glow as a primitive) |
| 2 | HUD elements: Armor, Inventory, PotionTimers, PlayerRadar, Text/TextList; M4 elements TargetCard, DangerRadar, DurabilityHalo, SpawnProofing chip; notifications and toasts; debug overlay lines | The M4 family uses discs, arcs, glows and entity heads. | arcs and gradient fills; entity/item drawing bridge (keep the compat bridge, place it by logical rect) |
| 3 | HUD editor (`hud/editor`) | Drag in logical units, snap in logical units, layouts stay `hud.json` fractions. | drag gestures, selection outline |
| 4 | Jello ClickGUI (`gui/impl/jello/ingame`: clickgui, panels, options, buttons, holders) | The largest and most visible: the glass/tinted look lives here (the "Glass Tinted" option). | scroll containers with clip and inertia, text entry, drag, round-cornered clip mask, tooltips |
| 5 | Jello options and in-game screens: options, keyboard, Spotlight, Maps | | text entry, list widgets |
| 6 | Menus: main menu (`mainmenu`), alt manager (`altmanager`), multiplayer, settings | No world behind them: glass uses the frosted fallback over the panorama image, or a captured menu backdrop (M2). | backdrop from a drawn image/panorama, not only the world |
| 7 | UX screens (`ux`), skins, screenshots, stats, replay, schematic, baritone, hypixel, via | Shares widgets with the launcher's screens (Wardrobe, Skins, Screenshots) when tokens are shared. | image grids, 3D viewport placement |
| 8 | Jello Atlas map, Jello Network, Jello Studio (new mockups) | New work built directly on UI 6. Crisp vector pins and text at any zoom. | **MSDF text**, path/polyline strokes, transforms with rotation, clip to rounded rects |
| 9 | Classic UI, mini-games (Bird, Snake) | Last, or keep on the old UI. | none planned |

Done when nothing in the UI path touches `RenderUtil`, Slick fonts or `SigmaFrame.scaleFactor`; then the old drawing path can go.

Rules for a migrating screen: draw only through `Ui6Canvas` (no GL calls); all numbers in logical units; take colours, radii, fonts and
motion from tokens/theme; hit-test with `Ui6Input`; one flag per screen so a regression can be turned off.

## 13. Sharing design tokens with the launcher (proposal; the launcher is not changed)

The Rust launcher's `jello-ui` crate defines the same look in code: `style.rs` (`glass(radius)`, colours), `anim.rs`
(`Ease::SPRING = Bezier(0.34, 1.56, 0.64, 1)`, `OUT = (0.22, 1, 0.36, 1)`, `EASE = (0.25, 0.1, 0.25, 1)`, `Tween`), `blur.wgsl`
(box downsample + Gaussian), logical px on a 1280 x 800 design. Two copies of one look drift. Proposal: **one JSON file that both read.**

- **The file** is `src/main/resources/assets/sigma/ui6/tokens.json` (already written for the client). The client reads it from the
  classpath. The launcher embeds it at build time with `include_str!` of that path (the launcher is in the same repository), parses
  it with `serde_json` into one `Tokens` struct in `jello-ui` (a new `tokens.rs`), and builds `Color`, radii, `Ease`, shadows and
  `style::glass` presets from it. Nothing is downloaded or read at run time, so the two can never disagree about a released build.
- **Contract.** `$schema: "jello-tokens/1"`. Additive changes only inside version 1; readers ignore unknown keys and fall back to
  their own default for a missing one (the client already does). A breaking change bumps the schema number.
- **Units.** Lengths are *logical units*, not pixels: each host maps them to physical pixels with its own scale (client: 1 unit = 1 px at
  1080p / GUI scale 2, times the GUI scale; launcher: its own DPI scale on its 1280 x 800 design). The same `radius.card = 14` is therefore
  the same relative size in both. Colours are `#RRGGBB` / `#RRGGBBAA` in CSS order.
- **Mapping.**

| Tokens | Client (UI 6) | Launcher (`jello-ui`) |
|---|---|---|
| `color.*` | `Ui6Tokens.color`, `Ui6Theme` | `Color::hex` |
| `radius.*`, `spacing.*` | `Ui6Tokens.radius/spacing` | `geom` radii, layout gaps |
| `shadow.*` (dx, dy, blur, spread, colour; **sigma = blur / 2**) | `ShadowStyle` | the shadow in `style.rs` (`dy 10, blur 40, rgba(0,20,40,.28)` = `shadow.glass`) |
| `glass.*` (tint, strength, saturation, border) | `GlassStyle` | `style::glass` (white gradient 0.26 / 0.10 / 0.06, border white 0.32, saturate 1.7) |
| `font.*`, `type.*` | `Ui6Font`, `TypeStyle` | glyphon font ids and sizes |
| `motion.ease.*` | (springs are used instead) | `Ease::Bezier` presets |
| `motion.spring.*` (response, damping) | `Spring.Params` | approximated by a `Tween` duration (about 1.5 x response) until the launcher gets springs |
| `glass.backdrop.levels` | Kawase levels | blur chain depth |

- **Known differences to settle when the launcher adopts it:** the launcher's glass saturation is 1.7 and its border alpha 0.32 against
  the client's 1.5 and 0.5 (the client values were chosen for light glass over bright worlds); pick one set or keep per-host
  overrides under `glass.<name>.launcher`. Font files: the client bundles the Helvetica Neue TTFs; the launcher must
  ship the same files (same licensing as today) for `font.*` to mean the same thing.
- **Steps (later, not now):** (1) `tokens.rs` + a test that parses the shared file and checks every group exists; (2) replace constants in
  `style.rs` and `anim.rs` with reads from `Tokens`; (3) a CI check that formats the file (stable key order) so diffs stay readable.

## 14. Left to do

- Text: MSDF for continuous zoom or rotation, IME pre-edit display (committed text works, composition is not drawn), multi-line
  text editing, rich spans, emoji.
- Shapes: per-corner radii, radial gradients, inner shadow, rounded-corner clip masks (a scroll area clips square).
- Glass: more than one layer per frame, a captured backdrop for menus without a world, depth-aware blur.
- Input: gamepad focus. Scroll areas are vertical only.
- Widgets: no virtualised grid, colour picker or key-bind capture yet; ask for them as screens need them.
- Layout: wrap, aspect ratios, min/max sizes, animated layout.
- Integration: a "Jello UI scale" setting driving `Ui6Scale`, `Ui6Hud` and the toasts registered with `HudRegistry` so the HUD
  editor can place them, `EventRender2DOffset` in logical units.
- Performance: retained element caching for static UI (a settled card could be one cached element), a per-frame element budget.

## 15. File map

| Path | What |
|---|---|
| `ui6/Ui6Scale.java` | scale model, logical pointer |
| `ui6/Ui6Tokens.java`, `assets/sigma/ui6/tokens.json`, `tokens-jello5.json` | tokens of the two styles |
| `ui6/Ui6Theme.java` | accent, derived colours, glass styles |
| `ui6/gfx/Ui6Canvas.java` | painter |
| `ui6/gfx/Ui6Pipelines.java`, `Ui6Element.java`, `shaders/core/ui6*.{vsh,fsh}`, `shaders/include/ui6_*.glsl` | GPU side |
| `ui6/gfx/Ui6Backdrop.java`, `ui6_kawase_*.fsh`, `ui6_glass.fsh` | glass |
| `ui6/gfx/Ui6World.java`, `shaders/core/ui6_world.{vsh,fsh}` | world-space canvas |
| `ui6/gfx/Ui6Texture.java`, `Ui6Gc.java` | images, deferred release |
| `ui6/text/Ui6Font.java` | text |
| `ui6/layout/Ui6Node.java`, `Ui6Rect.java`, `anim/Ui6Anim.java`, `input/Ui6Input.java` | layout, springs, input |
| `ui6/widgets/*` | widget kit |
| `ui6/JelloUi.java` | the style and the glass choice |
| `mixin/gui/GuiRendererUi6Mixin.java` | the glass-over-UI blur |
| `ui6/hud/Ui6Hud.java`, `ui6/dev/*` | proof |
| edits in old code | `SigmaMod` (`Ui6.init()`), `DevKeys` (calls `Ui6Dev.onKey`), `Watermark` and `Coords` (skip while the proof is on) |

## 16. Widget kit (`ui6.widgets`)

Immediate mode: call a widget every frame with the value it should show, and take back the new value. There are no widget
objects to keep, except `Ui6TextModel` (a field's text), `Ui6Toast`, and what `ui.state` keeps for you.

```java
public final class FriendsScreen extends Ui6Screen {
    private final Ui6TextModel search = new Ui6TextModel().keyHint("/");
    private boolean online = true;

    public FriendsScreen() { super(Component.literal("Friends")); }

    @Override protected float density() { return 1.5F; }          // draw in 1280 x 720 board pixels

    @Override protected void draw(Ui6Context ui) {
        ui.dimWorld(0.35F);
        Ui6Widgets.surface(ui, 24, 24, 392, 648, 16);
        Ui6TextField.draw(ui, "search", search, 44, 44, 352, 32, "Search players", Ui6Icon.SEARCH);
        online = Ui6Controls.toggle(ui, "online", online, 44, 88);
        if (Ui6Widgets.button(ui, "add", Ui6Icon.PLUS, "Add friend", 44, 124, 120, 32, Ui6Widgets.ButtonKind.PRIMARY)) { ... }
    }
}
```

- **Ids** are any object, unique on the screen and stable between frames: a string, or a record such as `new RowId(list, uuid)`.
- **Coordinates** are design units (the screen's density), `x, y` the top-left corner.
- **Order** is paint and hit order: later calls are on top. Menus, dialogs, tooltips and toasts go to the top layer by
  themselves.

### 16.1 Screen and context

`Ui6Screen`: implement `draw(Ui6Context)`, optionally `density()`. It draws no background (call `ui.dimWorld(dim)` or fill your
own), does not pause, and closes on Escape unless a menu, dialog or field takes it first.

`Ui6Context` (`ui`): `canvas()`, `width()`, `height()`, `input`, `anim`, `palette()` / `setPalette`, `millis()`, `seconds()`,
`state(id, factory)`, `overlay(draw)`, `menu()`, `tooltip(id, hovered, text)`, `dimWorld(dim)`, `cursor(type)`; fonts `medium()`,
`regular()`, `light()`, `bold()`; `text`, `textMiddle`, `textWidth`, `paragraph`.

`Ui6Palette`: `light()` (default), `dark()`, `glass()` (white ink over glass). Widgets take all colours from it and the accent
from `Ui6Theme`.

### 16.2 Controls

| Call | Notes |
|---|---|
| `Ui6Widgets.button(ui, id, [icon,] label, x, y, w, h, kind)` -> clicked | Pill. `PRIMARY`, `SECONDARY`, `TONAL`, `DANGER`, `GLASS`, `GHOST`. `buttonWidth` fits one to its label. |
| `Ui6Widgets.iconButton(ui, id, icon, x, y, size, kind)` | Rounded square. |
| `badge(ui, label, x, centerY, color)`, `keycap(ui, key, x, centerY)` -> width | |
| `divider(ui, x, y, w)`, `surface(ui, x, y, w, h, radius)` | A palette card with its shadow. |
| `Ui6Controls.toggle / checkbox(ui, id, on, x, y)` -> on | Toggle 34 x 20, box 18. |
| `radio(ui, id, selected, x, y)` -> clicked | |
| `slider(ui, id, value, min, max, x, y, w)`, `verticalSlider(..., h)` -> value | Drag, click, arrow keys. |
| `segmented(ui, id, labels, selected, x, y, w, h)`, `tabs(ui, id, labels, selected, x, y, h)` -> index | |
| `chip(ui, id, label, count, selected, x, y)` -> clicked; `chipWidth(ui, label, count)` | |
| `progress(ui, x, y, w, h, fraction)`, `progressRing(ui, cx, cy, r, width, fraction)`, `spinner(ui, cx, cy, r, width)` | |
| `Ui6Icon.X.draw(canvas, cx, cy, size, color)` | Vector icons (search, close, check, chevrons, arrows, play, pause, user, user plus, block, send, pin, gear, trash ...). |

### 16.3 Text field, menus, tooltips

- `Ui6TextField.draw(ui, id, model, x, y, w, h, placeholder, icon)` -> true when the text changed. `Ui6TextModel`: `text`,
  `setText`, `maxLength`, `accepts(filter)`, `keyHint("/")`, `submitted()` (Enter, this frame), `selectAll`, `selectedText`.
  Caret, selection with mouse and keyboard, word jumps, clipboard.
- `ui.menu().open(x, y, [width,] items)`, `close()`, `isOpen()`. `Ui6MenuItem.of([icon,] label, action)` with `.withHint("P")`,
  `.asDanger()`, `.asChecked(on)`. For a context menu use `state.rightClicked()` and `ui.input.pointerX()/Y()`.
- `Ui6Menu.dropdown(ui, id, options, selected, x, y, w, h)` -> the selected index.
- `ui.tooltip(id, hovered, text)` after the widget it belongs to.

### 16.4 Scrolling and lists

```java
Ui6Scroll scroll = Ui6Scroll.of(ui, "page");
float offset = scroll.begin(ui, "page", x, y, w, h, contentHeight);
// draw the content at y - offset
scroll.end(ui);
```

Wheel, drag with fling, scrollbar; `scrollTo`, `reveal(top, bottom)`, `atBottom()`. Content outside is clipped and not clickable.

`Ui6List.draw(ui, id, x, y, w, h, count, rowHeight, selected, (index, row, state, selected) -> { ... })` -> the clicked row or -1.
Only visible rows are drawn. The list paints hover and selection (`Ui6List.highlight` does the same for your own rows); put
buttons in rows with ids that include the item.

### 16.5 Dialogs, sheets, toasts

- `Ui6Dialog.show(ui, id, open, w, h, content, dismiss)` (centred) and `sheet(ui, id, open, w, content, dismiss)` (from the
  right). **Call every frame**, with `open` false too, so they can animate out. `content` gets the panel's `Ui6Rect` (positions
  are screen positions, so offset by it). Clicking the scrim or Escape runs `dismiss`. The screen behind is blurred (5.5).
- `Ui6Toasts.show(new Ui6Toast(title).kicker(..).body(..).hint(..).icon(..)|art(..).action(label, primary, run).seconds(n).atBottom())`,
  `dismiss(toast)`. One queue for the game: toasts show on the HUD, and on top of any open screen with working buttons (a
  `Ui6Screen` draws them itself; over chat, the inventory or a menu they are drawn after it and take the clicks that land on a
  card). Render thread only. At most 4; hovering stops the clock. The bottom stack starts above Jello's 5.1 notifications
  while any show (same corner). `Ui6Toasts.bottomStackHeight()` (window px from the bottom edge, 0 when no bottom toast
  shows) is for anything else placed in that corner, such as Studio's Saved toast.
- A `Ui6Screen` with a right-hand sidebar overrides `toastInsetRight()` (its own drawing units) to stack the toasts left of it.

### 16.6 Avatars and time

- `Ui6Avatar.head(ui, skinTexture, x, y, size)`, `initials(ui, name, x, y, size)`, `status(ui, x, y, size, color)`,
  `border(ui, x, y, size)` + `stackX(x, size, index)` for overlapping stacks.
- `Ui6Timeline.scrubber(ui, id, position, duration, x, y, w, keys...)` -> the position (drag or click; keys are diamonds),
  `ruler(ui, x, y, w, from, to, label)`, `playhead(canvas, x, top, bottom, color)`, `diamond(canvas, cx, cy, r, color)`.
