Source: upstream origin/main f07acc6b

# 04 — GUI and rendering subsystem (Sigma 5 "Jello") → Minecraft 26.x Fabric

Paths are relative to `src/main/java/com/mentalfrostbyte/jello/` unless they start with `net/minecraft/`. "Line" counts are `wc -l` values. "Call sites" are external `Class.method(` uses, excluding the defining file.

Scope totals:

| Area | Files | Lines |
|---|---|---|
| `gui/` (whole tree) | 174 | 17,509 |
| — framework core (`combined/*.java`, `base/` minus `elements/impl` except `critical`) | 22 | 1,418 |
| — widget library `base/elements/impl/**` (excl. `critical`) | 42 | 4,919 |
| — `combined/impl` + `combined/holders` | 3 | 309 |
| — `impl/jello/**` | 77 | 8,267 |
| — `impl/classic/**` | 28 | 2,365 |
| — `impl/others` | 2 | 231 |
| `managers/GuiManager.java` (screen stack and input) | 1 | 443 |
| HUD modules `module/impl/gui/**` | 16 | 3,033 |
| Render utilities `util/game/render/**` | — | 1,936 |
| Render utilities `util/client/render/**` | — | 845 |
| `util/system/network/ImageUtil.java` | 1 | 256 |
| `managers/MusicManager` (spectrum and overlay) | 1 | 806 |
| `managers/NotificationManager` (toasts) | 1 | 141 |
| `org/newdawn/slick/**` (vendored Slick2D: fonts and textures) | — | 6,472 |
| Patched vanilla GUI and render files (hooks) | ~24 | — |

**Hard requirement (from the user):** the port must **look exactly like the old client**. That means the same fonts, glyph rasterization, sizes, colors, shadows, rounded corners, blur, animation and easing timings, and layout. It also means keeping Sigma's own pixel units, which ignore MC's GUI scale. §6 is written against that requirement. §3–§5 record the exact old behaviour a port must reproduce.

---

## 1. Architecture

### 1.1 Base framework class map

| Class | Lines | Role |
|---|---|---|
| `gui/combined/CustomGuiScreen` | 874 | Root of every Sigma component; implements `IGuiEventListener`. It is a retained-mode tree with these parts:<ul><li>`children`, plus pending-add/remove lists (`field20916`/`field20918`)</li><li>focused child `field20919`, brought to front</li><li>bounds `xA,yA,widthA,heightA`, relative to the parent</li><li>scale `field20899/20900` and translate `field20901/20902`</li><li>flags `visible, hovered, focused, field20908` (mouse-over) and `field20909` (pressed)</li><li>`text`, `font` (Slick `TrueTypeFont`, default `JelloLightFont25`) and `textColor`</li><li>`IWidthSetter` list and deferred `runOnDimensionUpdate` runnables</li><li>Gson JSON persistence via `toConfigWithExtra`/`loadConfig`: id, x, y, w, h, index, children</li></ul> |
| `gui/combined/AnimatedIconPanel` | 188 | Extends CGS and implements `INestedGuiEventHandler`. It adds dragging:<ul><li>Modes: clamp to parent or window (`field20882`), allow Y overflow (`field20883`), drag after a 300 ms hold (`field20884`/`field20888`), drag after 2 px of movement (`field20885`/`field20889`), immediate (`field20886`).</li><li>Drag-start listeners are `Class6751`.</li></ul> |
| `gui/base/elements/Element` | 40 | Extends AIP and adds an `IHandler` list (`onPress`, `callUIHandlers`). It is the base of most widgets. |
| `gui/base/elements/impl/critical/Screen` | 34 | Abstract root screen. Its size is the window size in **window pixels**. It handles the fullscreen key. |
| `gui/combined/ContentSize` | 25 | `IWidthSetter` that fits content. |
| `gui/combined/Class2188` | 6 | Enum: animation direction for `AnimatedImage`. |
| `gui/base/animations/Animation` | 92 | Time-based 0→1 progress built on `java.util.Date`. Has `duration` and `reverseDuration`, a FORWARDS/BACKWARDS direction, `changeDirection` that keeps progress, and static `calculateProgress*`. There are **68 instantiations**. |
| `gui/base/interfaces/*` | 12 files, 127 | <ul><li>`IGuiEventListener` 42, `INestedGuiEventHandler` 13, `IHandler` 9, `IWidthSetter` 7, `OnlineProfileListener` 7</li><li>7 generated interfaces of 6–8 lines each (§7)</li></ul> |
| `gui/base/alerts/AlertComponent`, `ComponentType` | 13 + 9 | Alert dialog schema. `ComponentType` values are FIRST_LINE, SECOND_LINE, BUTTON, HEADER and TEXTBOX. |
| `gui/base/JelloPortal` | 10 | `ViaLoadingBase.getInstance().getTargetVersion()` (version spoofing). |
| `managers/GuiManager` | 443 | Parallel screen stack, input queues, watermark, HUD event, resize and HiDPI handling (§1.4). |
| `managers/AnimationManager` | 55 | Random drift value. |
| `util/system/math/smoothing/QuadraticEasing` / `EasingFunctions` / `SmoothInterpolator` | 21 / 44 / 111 | Easing functions. Uses in `gui/`: easeOutQuad 15, easeOutBack 14, easeInQuad 8, `MathHelper.calculate(Backward)Transition` 5+5, easeInOutQuad 2. |

Generated `CustomGuiScreen` members and their real meaning (gui-wide use counts in parentheses). Rename these first. They account for most of the 1,264 `methodNNNN` uses in `gui/`.

| Generated name | Meaning (uses) |
|---|---|
| `method13298` | isMouseOver (35) |
| `method13272` / `method13271` | absoluteY (30) / absoluteX (29) |
| `method13212` | isPressed (27) |
| `method13216` | isDragging (24) |
| `method13114(x,y)` | containsAbsolutePoint (19) |
| `method13225` | applyTranslate (17) |
| `method13279` | setScale(x,y) (16) |
| `method13224` | applyScaleAroundCenter (16) |
| `method13242` | requestFocus / bringToFront (13) |
| `method13215` | setDraggable (12) |
| `method13284` | setTranslateX (9) |
| `method13234` | removeChildDeferred (9) |
| `method13246(Class7261)` | applyLayout (7) |
| `method13214` | isDraggable (7) |
| `method13217` | setDragging (6) |
| `method13282` / `13280` | getTranslateY / X (6 / 5) |
| `method13294` | setSendToBack (5) |
| `method13228` | isTopmostAt (5) |
| `method13227` | hasFocusedTextField (4) |
| `method13260` | getWidthSetters (4) |
| `method13221` | findChildByName (4) |
| `method13249` | addMouseListener (3) |

Two methods are misnamed: `drawBackground(int)` actually sets translateY, and `draw(int,int)` sets the translate.

### 1.2 Event dispatch

- **Capture.** Patched vanilla input callbacks queue raw GLFW events whenever a Sigma screen is active:
  - `net/minecraft/client/KeyboardListener` line 344 (key) and line 569 (char)
  - `MouseHelper` line 51 (button) and lines 162/203 (scroll)

  Each callback **returns early**, so the vanilla screen never sees the input. The queues are `keysPressed`, `modifiersPressed` (key releases), `mouseButtonsPressed/Released`, `charsTyped` and a scroll accumulator `field41347`.
- **Dispatch.** `GuiManager.endTick()` runs once per frame (`Minecraft` line 618, after `runGameLoop`). It:
  1. clamps the polled mouse to the window
  2. drains the queues into the root's `keyPressed`, `modifierPressed`, `charTyped`, `onClick`, `onClick2` and `voidEvent3(scroll)`
  3. calls `root.updatePanelDimensions(mouseX, mouseY)`
- **Propagation.**
  - `onClick` walks children **in reverse** (topmost first). `ScrollableContentPanel` is special-cased. A hit focuses the child (`method13242`, which brings it to front) and fires `Class7914` listeners.
  - `onClick2` (release) fires `MouseListener`s. If the child is pressed and the mouse is over it, it calls `onClick3`, which runs the `IRunnable` "onClick" handlers.
  - Key, char and scroll events go only to visible, hovered or focused children.
- **Per-frame update.** `updatePanelDimensions(mx,my)` does hover and hit-testing, runs deferred runnables, recurses into children, applies `IWidthSetter`s and flushes pending add/remove.
- **Draw.** `drawChildren(partial)` does `glTranslatef(xA,yA)`, then for each visible child `glPushMatrix` → `child.draw(partial)` → `glPopMatrix`. `glAlphaFunc(GL_ALWAYS)` is set first.
- **Coordinates are raw window pixels, not GUI-scaled.** The frame hook in `GameRenderer` (~lines 630–655) applies `glScaled(1/guiScale)` and then `GuiManager.scaleFactor`, the framebuffer-to-window ratio (HiDPI/Retina, `max(fbW/winW, fbH/winH)`). It also translates z by 1000.

### 1.3 Animation and layout

- **Animation** is pure Java and needs no changes. It is time-based (`Animation`, 68 instances) with eased progress. Typical uses: ClickGUI open (`new Animation(450,125)` drives scale and blur radius), panel slide-ins and hover fades. Replace `Date` with `Util.getMillis()`.
- **Layout is absolute.** Children are placed in pixel units relative to the parent. Dynamic sizing comes from:
  - `IWidthSetter` implementations (`ContentSize`, `ModListViewSize`), applied each frame
  - `Class7261` layout visitors (`method13246`): `Class7262` stacks dropdown/list items vertically, and `Picker.Class7260` lays out a grid

  There is no flex or constraint engine. **Font metrics feed layout directly**: there are 89 `getWidth/getHeight` calls on fonts. This drives the font recommendation in §4.

### 1.4 Screen registry, opening, and coexistence with vanilla

- **Registry.** `GuiManager.replacementScreens: Map<Class<? extends vanilla Screen>, Class<? extends Sigma Screen>>`, plus `screenToScreenName`.

  | Mode | Holder → Sigma screen |
  |---|---|
  | `useJello()` | MainMenuHolder→`MainMenuScreen`, ClickGuiHolder→`ClickGuiScreen`, KeyboardHolder→`KeyboardScreen`, MapsHolder→`MapsScreen`, SnakeHolder→`SnakeGameScreen`, BirdHolder→`BirdGameScreen`, SpotlightHolder→`SpotlightScreen`, JelloOptionsHolder→`JelloOptions`, CreditsHolder→`CreditsScreen` |
  | `useClassic()` | MainMenuHolder→`ClassicMainScreen`, ClickGuiHolder→`ClassicClickGui` |

  `Client.setupClient(mode)` chooses between them.
- **Opening.**
  1. Code calls `mc.displayGuiScreen(new XHolder(ITextComponent))`. Callers include the Bind command, the `ClickGui` module, `JelloOptionsGroup` via `JelloOptions.showGUI(...)`, and `ModuleKeyPress`, which constructs holders reflectively after checking `hasReplacement`.
  2. Patched `Minecraft.displayGuiScreen` (line 876) calls `guiManager.handleCurrentScreen()`.
  3. The static `GuiManager.handleScreen(vanilla)` then resolves the screen:
     - INDETERMINATE mode → `SwitchScreen`
     - `method33457` intercepts: `MultiplayerScreen` → `JelloPortalScreen`, `IngameMenuScreen` → `JelloOptionsButton`, and NOADDONS + MainMenuHolder → `NoAddonHolder`
     - otherwise it calls `newInstance()` reflectively on the replacement
  4. The instance `handleScreen(Screen)` saves the old screen's UI JSON config, swaps the screen, loads the new config and runs `updatePanelDimensions`.
- **Navigation within Sigma** calls `Client.getInstance().guiManager.handleScreen(new X())` directly (e.g. JelloMainMenu→AltManagerScreen, all classic alt menus). The vanilla holder stays as `currentScreen`.
- **Coexistence.** There are two parallel stacks: vanilla `Minecraft.currentScreen` (often an empty holder) and `GuiManager.screen`. Rendering and input follow from that:
  - `GameRenderer` line 682 renders the vanilla screen **only if the Sigma screen is null**. `EventRenderShulker` follows.
  - The Sigma screen is drawn from `GuiManager.renderWatermark()` during the frame hook. Classic mode draws a rounded rect plus "Sigma 5.1.0" in bold22/bold14 with a hue cycle. Jello mode blits `jello_watermark(@2x).png` at 170×104 through the vanilla TextureManager. Then it fires `EventRender2DOffset` (the HUD event) and finally `screen.draw(1.0F)`.

  Three kinds of vanilla integration exist:

  | Kind | Examples |
  |---|---|
  | (a) Holder → Sigma replacement | the `useJello`/`useClassic` maps above |
  | (b) Sigma subclasses of vanilla screens | `JelloOptionsButton extends IngameMenuScreen` (adds a Jello button); `JelloPortalScreen extends MultiplayerScreen` (95 lines, version slider) |
  | (c) Patched vanilla screens | `MainMenuHolder` 336 lines (NOADDONS checks, portal); `MultiplayerScreen` line 156; `DisconnectedScreen` (AutoReconnect button); `DownloadTerrainScreen` (via-version ≥1.20.2); `Widget` line 254 (mutes click in the Jello main menu); `NewChatGui` (EventRenderChat) |

- **Resize.** `GuiManager.onResize()` is called from `Minecraft` line 1116 and `MainWindow` line 325. It recreates the screen by reflection and recomputes `scaleFactor`.
- **Cursors.** Arrow, hand and ibeam GLFW cursors are created but never switched (dead code).
- **Config keys:** `guiBlur`, `hqIngameBlur`, `hidpicocoa`.
- **Loading overlay.** `combined/impl/LoadingScreen` (126 lines) extends vanilla `LoadingGui` and is installed at `Minecraft` lines 524/779.

### 1.5 Render hooks (events)

| Hook | Location | Handlers | Notes |
|---|---|---|---|
| `EventRender2D(partialTicks, nanoTime)` | `GameRenderer` line 552, **before** `renderWorld` | 21 | A pre-frame event, not an overlay. Classify each handler during porting. |
| `EventRender2DOffset` | `GuiManager.renderWatermark` | 18 | **The real HUD event**: watermark → HUD → Sigma screen. |
| `EventRender3D` | `GameRenderer` ~lines 870–885, in the "hand" section | 29 | `RenderSystem.multMatrix(view)`, depth test off, depthMask false. |
| `EventRender2DCustom` | `IngameGui` line 212 | 1 | Scaled block; binds `gingerbreadIconPNG`. |
| `EventRenderGUI` | `IngameGui` lines 421/427 | 1 | Scoreboard pre/post, cancellable. |
| `EventRenderChat`, `EventRenderShulker`, `EventRenderFire`(3), NameTag(2), Entity(2), CapeLayer, Blocks | various | — | Mostly world or entity rendering. |

`Client.textureList` / `addTexture(Texture)` defers Slick texture release to the render thread. The release happens in the frame hook.

---

## 2. Screen, panel and widget inventory

Base abbreviations: **CGS** = CustomGuiScreen, **AIP** = AnimatedIconPanel, **E** = Element, **Scr** = `critical/Screen`, **V:** = vanilla class.

### 2.1 Widget library `gui/base/elements/impl/**` (42 files, 4,919 lines)

| Class | Lines | Base | Purpose |
|---|---|---|---|
| `Alert` | 378 | E | Modal dialog built from `AlertComponent`s. Uses a CPU-blurred screenshot background (`ImageUtil.method35036`). |
| `Dropdown` | 281 | E | Dropdown with `Sub` popouts. |
| `Child` | 191 | E | One key cap on the virtual keyboard (Lock/Return/Back labels). |
| `Picker` | 161 | E | Searchable block/item picker grid. Inner `Class7260` is the grid layout. Used by SettingPanel. |
| `VerticalScrollBar` | 148 | AIP | Scrollbar. |
| `Sub` | 145 | E | Dropdown sub-menu. |
| `Slider` | 143 | E | Numeric slider. |
| `Bezier` | 124 | E | Bezier curve editor (direct GL lines, 27 GL calls). |
| `Keyboard` | 96 | E | Virtual keyboard grid of `Child` (KeyboardScreen). |
| `FloatingBubble` | 88 | CGS | Main-menu floating particles. |
| `Checkbox` | 79 | E | Toggle. |
| `Change` | 61 | CGS | Changelog entry (title, changes, deprecated). |
| `Text` | 57 | AIP | Label, optional glow font. |
| `altmanager/AccountUI` | 193 | AIP | Account card (username, offline/error icons). |
| `altmanager/Account` | 184 | AIP | Alt list row (skin, name, status). |
| `altmanager/Ban` | 269 | AIP | Server-ban row with server icon (CPU blur). |
| `altmanager/Head` | 138 | AIP | 3D player preview: `InventoryScreen.drawEntityOnScreen` plus `DynamicTexture` skin. Inner `Class7991` is an IntSupplier. |
| `altmanager/Info` | 89 | AIP | Account info panel. |
| `altmanager/UIClientPlayerEntity` | 72 | V:AbstractClientPlayerEntity | Fake player for the preview. |
| `button/Button` | 94 | E | Base text button. |
| `button/types/ThumbnailButton` | 224 | AIP | YouTube thumbnail (music player; CPU blur). |
| `button/types/VerticalScrollBarButton` | 104 | AIP | Scrollbar thumb. |
| `button/types/SliderButton` | 70 | Button | Slider knob. |
| `button/types/TextButton` | 65 | E | Text-only button. |
| `button/types/AltManagerButton` | 53 | AIP | Alt-manager toolbar button. |
| `button/types/BezierButton` | 53 | AIP | Bezier control point. |
| `button/types/BlockButton` | 50 | E | Picker cell; renders an ItemStack. |
| `button/types/ChangingButton` | 41 | E | Repeat-toggle button (scissored icon). |
| `button/types/SpectrumButton` | 38 | E | Spectrum toggle. |
| `button/types/EditButton` | 34 | AIP | Edit button with right shadow. |
| `colorpicker/ColorPicker` | 100 | E | Color setting. |
| `colorpicker/ColorPickerBlock` | 126 | E | Saturation/brightness square (gradient quads). |
| `colorpicker/ColorPickerSlider` | 85 | E | Hue slider. |
| `colorpicker/ColorPickerBubble` | 42 | E | Picker knob. |
| `dropdown/Class7262` | 62 | — | Vertical list layout visitor. |
| `image/Image` | 32 | AIP | Static image. |
| `image/types/AnimatedImage` | 187 | — | Sprite-sheet animation. Inner enum `Class2311`. |
| `image/types/FadedImage` | 74 | Button | Fading image button. |
| `image/types/SmallImage` | 81 | Button | Icon button. |
| `maps/MapFrame` | 214 | E | Minimap canvas. Uses `RenderUtil.method11453`, the ByteBuffer→texture path that **leaks a texture every frame**. |
| `maps/Zoom` | 178 | E | Zoom control with stencil and rounded clip. Inner `Class7086`. |
| `maps/Chunk` | 15 | — | Chunk record. |

### 2.2 Screens and frames

| Class | Lines | Base | Purpose |
|---|---|---|---|
| `combined/impl/LoadingScreen` | 126 | V:LoadingGui | Resource-reload overlay (sigma/logo.png, loading/back.png). |
| `combined/impl/SwitchScreen` | 157 | Scr | First-run Jello/Classic/NoAddons chooser. |
| `combined/holders/NoAddonHolder` | 26 | V:MainMenuHolder | Vanilla menu for NOADDONS mode. |
| `impl/jello/mainmenu/MainMenuScreen` | 294 | Scr | Parallax background/middle/foreground, FloatingBubbles, embeds JelloMainMenu. |
| `impl/jello/mainmenu/JelloMainMenu` | 191 | CGS | Singleplayer, Multiplayer, Options, Shop, Alts buttons. |
| `impl/jello/mainmenu/ChangelogScreen` | 350 | CGS | Changelog from `changelog.json` (`Class576` loader runnable). |
| `impl/jello/mainmenu/MainMenuButton` | 135 | SmallImage | Main-menu icon button. |
| `impl/jello/altmanager/AltManagerScreen` | 483 | Scr | Alt manager (`AccountListUpdater` 48 lines, a record). |
| `impl/jello/viamcp/JelloPortalScreen` | 95 | V:MultiplayerScreen | Server list with protocol-version slider. |
| `impl/jello/buttons/TextField` | 434 | AIP | Text input. |
| `impl/jello/buttons/ScrollableContentPanel` | 120 | AIP | Scroll container. |
| `impl/jello/buttons/LoadingIndicator` | 43 | AIP | Spinner. |
| `impl/jello/KeyManager` | 102 | — | Keybind persistence ("keybinds" config). |
| `ingame/clickgui/ClickGuiScreen` | 303 | Scr | **Jello ClickGUI**:<ul><li>a PanelGroup per category</li><li>MusicPlayer</li><li>"more" SmallImage → ConfigScreen</li><li>`Animation(450,125)`</li><li>animated post-blur radius</li></ul> |
| `ingame/clickgui/groups/PanelGroup` | 171 | — | Category panel with ModListView (`Class9476` listener). |
| `ingame/clickgui/groups/SettingGroup` | 108 | — | Module settings group. |
| `ingame/clickgui/groups/BirdGroup` | 133 | — | Flappy-bird game panel (runtime-loaded `games/*.png`). |
| `ingame/clickgui/panels/SettingPanel` | 345 | ScrollableContentPanel | Settings list (Picker, Dropdown, Slider, ColorPicker, …). |
| `ingame/clickgui/panels/ModListView` | 136 | — | Module list. |
| `ingame/clickgui/panels/ModListViewSize` | 17 | IWidthSetter | Sizing for the module list. |
| `ingame/clickgui/musicplayer/MusicPlayer` | 558 | AIP | YouTube music player (thumbnails, CPU-blurred background, spectrum). |
| `ingame/clickgui/musicplayer/MusicInitializer` | 87 | — | Player setup. |
| `ingame/clickgui/musicplayer/elements/ProgressBar` | 79 | — | Track progress. |
| `ingame/clickgui/musicplayer/elements/SearchBox` | 81 | — | Search input. |
| `ingame/clickgui/musicplayer/elements/VolumeSlider` | 113 | — | Volume (`Class6649` listener). |
| `ingame/clickgui/configs/ConfigScreen` | 202 | E | Profiles popover. |
| `ingame/clickgui/configs/ProfileGroup` | 222 | — | Profile list. |
| `ingame/clickgui/configs/ConfigGroup` | 146 | — | Config group. |
| `ingame/clickgui/configs/ConfigButton` | 19 | — | Config button. |
| `ingame/clickgui/BrainFreezeOverlay` | 126 | AIP | Easter-egg frost overlay. |
| `ingame/clickgui/BlurOverlay` | 19 | — | Blur overlay. |
| `ingame/KeyboardScreen` | 180 | Scr | Keybind editor: `Keyboard` + `PopOver` + `ModsPanel`. Runnables `Class1376/1533/543/544/635`. |
| `ingame/MapsScreen` | 103 | Scr | Full-screen map with waypoints (`Class774` runnable). |
| `ingame/SnakeGameScreen` | 89 | Scr | Snake game. |
| `ingame/BirdGameScreen` | 89 | Scr | Flappy bird. |
| `ingame/SpotlightScreen` | 25 | Scr | Spotlight-style module search, hosts `SpotlightDialog` (116 lines, E). |
| `ingame/buttons/Waypoint` | 61 | Button | Map waypoint. |
| `ingame/buttons/keybind/PopOver` | 179 | E | Bind popover (`Class6601` listener). |
| `ingame/buttons/keybind/Bound` | 112 | — | Bound key. |
| `ingame/buttons/keybind/Keys` | 103 | — | Key table. |
| `ingame/buttons/keybind/Class4253` | 83 | E | Bind row (scissored label and delete button). |
| `ingame/buttons/keybind/Class4263` | 41 | E | Delete (x) button. |
| `ingame/buttons/keybind/Class6984` | 41 | — | Bind target (module or screen). |
| `ingame/buttons/keybind/KeybindTypes`, `KeybindTypesWrapper` | 6, 18 | — | Bind types. |
| `ingame/buttons/snake/Class4297` | 84 | AIP | Snake board widget. |
| `ingame/buttons/snake/Class8455` | 80 | — | Snake game state. |
| `ingame/buttons/snake/Class8438` | 61 | — | Snake body. |
| `ingame/buttons/snake/Class8437` | 20 | — | Direction→vector. |
| `ingame/buttons/snake/Class7463` | 24 | — | Enum switch map. |
| `ingame/buttons/snake/Class2097` | 8 | — | Direction enum. |
| `ingame/options/JelloOptions` | 109 | Scr | Jello options menu. |
| `ingame/options/JelloOptionsGroup` | 98 | — | Options list (opens ClickGUI, Keyboard, Credits). |
| `ingame/options/JelloOptionsButton` | 69 | V:IngameMenuScreen | Pause menu plus Jello button. |
| `ingame/options/CreditsScreen` | 67 | — | Credits. |
| `ingame/options/WaypointList` | 147 | — | Waypoint list. |
| `ingame/options/Waypoint` | 100 | — | Waypoint editor. |
| `ingame/options/Waypoint2` | 74 | — | Waypoint editor (name, color). |
| `ingame/panels/ModsPanel` | 237 | — | Module chooser (KeyboardScreen; `Class7875`). |
| `ingame/panels/WaypointPanel` | 160 | — | Waypoint create (`Class9073` listener). |
| `ingame/panels/MapPanel` | 132 | — | Map panel (stencil rounded clip; `Class9514`). |
| `ingame/panels/others/BadgeSelect` | 43 | — | Badge picker. |
| `ingame/panels/others/Waypoint` | 23 | — | Waypoint row. |
| `ingame/panels/others/Class774` | 29 | — | Waypoint-add runnable. |
| `ingame/holders/*` (8: Bird, ClickGui, Credits, JelloOptions, Keyboard, Maps, Snake, Spotlight) | 15–17 each | V:Screen | Empty triggers only. |
| `impl/others/ChatUtil` | 166 | — | Chat message helpers. |
| `impl/others/AccountSorter` | 65 | — | Alt sorting. |

### 2.3 Classic UI `impl/classic/**` (28 files, 2,365 lines)

| Area | Classes (lines) |
|---|---|
| altmanager | `ClassicAltScreen` 258, `ClassicAltScreenGroup` 72, `AddAltScreen` 106, `DirectLoginScreen` 104, `EditAltScreen` 84, `AltList` 35, `DimensionUpdateListener` 8 |
| clickgui | <ul><li>Screens and panels: `ClassicClickGui` 89, `ModuleSettingGroup` 87, `CategoryHolder` 49, `CategoryPanel` 66, `ClickGuiPanel` 68</li><li>Widgets: `Class4345` 206 (setting row: label, description, checkbox), `Dropdown` 214, `Slider` 108, `Textbox` 89, `Checkbox` 61, `Image` 43, `Input` 40, `Setting` 35, `AnimatedImageButton` 33, `Text` 28, `Exit` 18</li></ul> |
| mainmenu | `ClassicMainScreen` 158, `ClassicMainScreenGroup` 93, `Particle` 83, `ParticleOverlay` 79, `BoxedButton` 51 |

Classic uses vanilla `FontRenderer` ×2 (`DefaultClientFont`) and SF-UI fonts. It also draws through `uglygui/*.png` textures.

### 2.4 HUD modules `module/impl/gui/**` (16 files, 3,033 lines) and overlays

| Module | Lines | Hook | Rendering notes |
|---|---|---|---|
| `jello/TabGUI` | 449 | 2DOffset | BlurEngine HQ blur, plus `getColorFromScreen` (glReadPixels) for contrast. |
| `classic/TabGUI` | 392 | 2DOffset | Fills and text. |
| `jello/ShulkerInfo` | 369 | Shulker | Items in GUI, 34 GL calls. |
| `jello/MiniMap` | 281 | 2DOffset | `method11453` per-frame texture upload (leak). |
| `jello/KeyStrokes` | 249 | 2DOffset | BlurEngine. |
| `jello/ActiveMods` | 218 | 2DOffset + RenderGUI | Moves under the scoreboard. |
| `jello/RearView` | 214 | 2DOffset | **Own Framebuffer plus a second world render.** |
| `classic/ActiveMods` | 198 | 2DOffset | — |
| `jello/InfoHUD` | 181 | 2DOffset | Entity in HUD (drawEntityOnScreen) and items. |
| `jello/Compass` | 161 | 2DOffset | — |
| `jello/MusicParticles` | 122 | — | — |
| `jello/Coords` | 94 | 2DOffset | Glow font. |
| `minimap/MinimapChunkHandler` | 63 | — | — |
| `classic/SortBySuffix` | 16 | — | — |
| `tabgui/Class8224` | 16 | — | TabGUI category animation state. |
| `jello/BrainFreeze` | 10 | — | — |
| `managers/NotificationManager` | 141 | 2DOffset | Toasts. |
| `managers/MusicManager` | 806 | — | Music overlay: spectrum bars with a **stencil** mask, glow font. |

---

## 3. Drawing primitives, ranked by call sites

`RU` = `util/game/render/RenderUtil` (1,519 lines). `RU2` = `RenderUtil2` (201 lines).

"Verbatim" in the last column means the Java body is kept unchanged. Its GL calls then run on the compatibility backend described in §6.2.

| # | Helper (real behaviour) | Call sites | Exact old GL technique | Pixel-faithful 26.x implementation |
|---|---|---|---|---|
| 1 | `RU2.applyAlpha` + `RU.applyAlpha` (color math) | 296 + 54 = **350** | None (int ARGB math). | Verbatim. |
| 2 | `RU.drawString(TrueTypeFont,…)`, arity 5/7/8 | 122 + 17 + 6 = **145** | <ul><li>`FontSizeAdjust` offsets, then `Math.round` of x/y in Sigma units.</li><li>Optional shadow: a second draw at **y+2** in black **α 0.35**. The shadow alpha is not multiplied by the text alpha.</li><li>`glBlendFunc(SRC_ALPHA, ONE_MINUS_SRC_ALPHA)`.</li><li>If `scaleFactor==2`, it swaps 8 fonts to their 2× instance and applies `glScalef(1/scaleFactor)` about (x,y).</li><li>Glyphs are Slick atlas `GL_QUADS` with MODULATE tint (§4).</li></ul> | Verbatim. Glyph quads go through the shim into `sigma:gui_tex` (font atlas LINEAR/LINEAR). |
| 3 | Plain fill: `RU.drawRoundedRect(x1,y1,x2,y2,c)` (**misnamed**, 5-arg) 64; `drawRoundedRect2(x,y,w,h,c)` 49; `drawRect` 16; `drawRect2` 6 | **135** | <ul><li>Tessellator `POSITION` quad with **float** corners. If the corners are reversed, the swapped coordinate is **truncated to int** (`(int)` cast).</li><li>`RenderSystem.color4f`; texture off.</li><li>`blendFuncSeparate(SRC_ALPHA, ONE_MINUS_SRC_ALPHA, ONE, ZERO)`.</li><li>The current alpha-test state applies.</li></ul> | Verbatim. Float vertices go into `sigma:gui_color`. **Not** `GuiGraphicsExtractor.fill`, which takes ints. |
| 4 | `RU.drawImage(Slick Texture, …)`, arity 6/5/7/10, + `drawImage2` 3 + `drawTexture` 4 | 55 + 26 + 4 + 1 + 3 + 4 = **93** | <ul><li>`Math.round` of x, y, w, h.</li><li>MAG filter is set on the bound texture on **every call, with an inverted flag**: `linearFiltering=true` (the default) → `GL_NEAREST`, `false` → `GL_LINEAR`. The setting **persists** on the texture.</li><li>MIN filter is LINEAR (Slick default), wrap is GL default REPEAT, and there are no mipmaps.</li><li>UVs = imageSize/pow2TextureSize; tint via MODULATE.</li><li>`drawTexture` draws twice (NEAREST, then LINEAR), which **compounds alpha**.</li></ul> | Verbatim. The compat `TextureImpl` keeps the padded pow2 GPU texture plus mutable sampler state (`sigma:gui_tex`). |
| 5 | Scissor push: `startScissor` 16 + `drawBlurredBackground` (**misnamed**) 11 + `method11415(CGS)` 10; pop: `restoreScissor` 37 | **37 / 37** | <ul><li>`startScissor(x,y,x2,y2,scale)`. With `scale=true`, the points go through the current `GL_MODELVIEW_MATRIX` (`glGetFloatv`) × guiScale and are `Math.round`ed. With `false`, they are multiplied by `scaleFactor` and truncated.</li><li>The result intersects the current `GL_SCISSOR_BOX`, which is pushed. Y is flipped by the framebuffer height. `glScissor` runs only if w,h ≥ 0.</li><li>`restoreScissor` pops, or disables the scissor when the stack is empty.</li></ul> | Verbatim on shim state. Enforced **in the fragment shader** against a framebuffer-pixel rect (1 px granularity). Vanilla GUI scissor is in int GUI units, i.e. guiScale-pixel granularity (verify). |
| 6 | `RU.drawRoundedRect(x,y,w,h,size,float alpha)`: **shadow 9-slice** | ~30 | <ul><li>`glAlphaFunc(ALWAYS)`.</li><li>8 `drawImage` calls tinted `0xFFFEFEFE`×alpha.</li><li>Corners (20×20 sources) use the default flag (NEAREST mag). Edges (20×1 / 1×20 strips) pass `false` (LINEAR mag).</li><li>Sources are padded to pow2 (32) by Slick.</li></ul> | Verbatim. |
| 7 | `RU.drawRoundedRect(x,y,w,h,radius,int color)`: **true rounded rect** | ~22 (52 six-arg calls total incl. #6) | <ul><li>3 non-overlapping fills.</li><li>For each corner: scissor (`scale=true`) to the r×r corner square, then a smooth point Ø 2r (#9).</li></ul> | Verbatim. Points are emulated as in §6.4. |
| 8 | `RU2.shiftTowardsOther` / `shiftTowardsBlack` | 21 / 4 | Color math. | Verbatim. |
| 9 | `RU.drawCircle(cx,cy,size,color)` | **21** (plus internal use in #7 and #12) | <ul><li>`GL_POINT_SMOOTH` and `glPointSize(size × scaleFactor)` in **framebuffer pixels**. The diameter is **not affected by modelview scale or rotation**; only the centre is transformed.</li><li>Standard blend, texture off.</li><li>The anti-aliasing is driver-defined.</li></ul> | `sigma:gui_point` (§6.4), calibrated to the reference. |
| 10 | `RU.getGuiScaleFactor` | 14 | Reads `mc.mainWindow`. | `Window.getGuiScale()`. |
| 11 | `RU.render3DColoredBox` (24 `GL_QUADS`) | 13 | <ul><li>Immediate-mode 3D with blend on.</li><li>Sets `GL_LINE_SMOOTH` and `glLineWidth(1.8×sf)`, which have no effect on quads.</li><li>Runs inside `EventRender3D`, where depth test is **off**.</li></ul> | World bridge (§6.8). |
| 12 | `RU.drawRoundedButton(x,y,w,h,r,c)` | 8 | <ul><li>2 **overlapping** fills: the centre is blended twice when the color is translucent.</li><li>4 **unclipped** smooth points Ø 2r overlapping the fills.</li></ul> | Verbatim. The double-blend quirk is preserved. |
| 13 | `RU.renderWireframeBox(AABB,[w],c)` | 8 | `GL_LINE_STRIP`/`GL_LINES` `glVertex3d`, `glLineWidth` (default 2.8), `GL_LINE_SMOOTH`, depth off. | World AA-line pipeline (§6.8). |
| 14 | `RU2.resetShaders` / `RU2.blur` | 8 / 6 | <ul><li>Vanilla 1.16 post `blur.json` with its `Radius` uniform overridden.</li><li>Callers: ClickGui, ClassicClickGui, Bird, Keyboard, Maps, Snake.</li></ul> | `sigma:blur116` passes (§6.4). |
| 15 | `RU.method11429` (outline with thickness) / `method11428` (1 px outline) | 7 / 7 | 4 fills. | Verbatim. |
| 16 | `RU.worldToScreen` | 6 | `glGetFloatv` modelview/projection plus viewport, then divides by `scaleFactor`. | Use matrices captured in the level render event. |
| 17 | `RU.method17690` (blend) / `method17709` (to float[]) / `method17691` / `17682` / `17681` | 6 / 5 / 1 / 3 / 1 | Color math. | Verbatim. |
| 18 | `RU.method11434` (triangle) / `method11430` (bordered rect) / `getKeyName` | 4 / 4 / 4 | `GL_TRIANGLE_FAN` of 3+1 vertices / 5 fills. | Verbatim; the shim converts fans to triangles. |
| 19 | `BlurEngine.drawBlur` / `endBlur` | 3 / 2 | HQ in-game blur (§6.4). | §6.4. |
| 20 | Stencil `initStencilBuffer` / `configureStencilTest` / `restorePreviousStencilBuffer` (+ ESP variants `method11476/7/8`) | 3 / 3 / 3 (+3 each) | <ul><li>Recreates the depth renderbuffer as `GL_DEPTH24_STENCIL8` (EXT FBO).</li><li>Writes the mask with `colorMask(false)`, `glStencilFunc(ALWAYS,1,1)`, `REPLACE`.</li><li>Then tests with `EQUAL` (or `NOTEQUAL` in the ESP variants).</li></ul> | Mask-texture emulation (§6.4). |
| 21 | `RU.renderItem` / `drawItem` | 3 / 1 | 1.16 `renderItemIntoGUI` under `glScalef(w/16,h/16,0)`, `glDepthFunc(ALWAYS)`, GUI flat/3D lighting. | 26.x item rendering. Cannot be identical (§6.6). |
| 22 | `RU.method11465/11466/11467` ("floating" panel) | 3 / – / 2 | <ul><li>Fill inset 10.</li><li>36-px `floating_corner.png` rotated 90/180/270 with `glRotatef` about computed centres.</li><li>`floating_border.png` tiled every 36 px inside a per-edge scissor. `11467` adds a −0.4/+0.4 px overlap.</li></ul> | Verbatim. |
| 23 | `RU.method11464` (inner shadow) / `drawQuad` (4-corner gradient) / `drawFilledArc` | 3 / 3 / 3 | <ul><li>`drawQuad`: `POSITION_COLOR`, `SMOOTH`, alpha test off. Vertex order is (x2,y1),(x1,y1),(x1,y2),(x2,y2), so the quad splits on the **v0–v2 diagonal**.</li><li>`drawFilledArc`: if α > 0.5, an AA `LINE_STRIP` (width 2, radius×1.001, 4° steps), then a `TRIANGLE_FAN`.</li></ul> | Verbatim. **Keep the vertex order** (Blaze3D QUADS index the same diagonal). |
| 24 | `RU.getColorFromScreen` | 3 | `glReadPixels` 1 px as **`GL_BYTE`** (signed: [0,1]→[0,127]), then ×2 (TabGUI). | Readback service with the same conversion. |
| 25 | `RU.method11431` (vertical gradient) | 2 | `POSITION_COLOR`, `SMOOTH`, alpha test off. | Verbatim. |
| 26 | `RU.method11453(… ByteBuffer RGB …)` | 2 | `glTexImage2D(GL_RGB)` into a **new texture every call** (leak), NEAREST mag. | Verbatim UV math. Reuse one GPU texture per caller; the leak fix is invisible. |
| 27 | `RU.renderCategoryBox`, `method11457`, `method11436` | 1 each | <ul><li>`renderCategoryBox`: `GL_POLYGON_SMOOTH` triangle plus 2-px aliased line outline.</li><li>`method11457`: textured quad plus `glPixelStorei` (leaks nothing visible).</li><li>`method11436`: arc whose upstream body is truncated (**no-op**).</li></ul> | Verbatim (edge-AA triangle variant). |
| 28 | `ImageUtil.applyBlur` / `adjustImageHSB` / `method35036`, `35039`, `35037` | 5 / 3 / 1 each | CPU blur (§6.4). `method35036` starts with **`glReadPixels`**. | Verbatim. `glReadPixels` goes to the readback service. |
| 29 | `BufferedImageUtil.getTexture` (Slick) | 12 (in 8 files) | Slick CPU conversion to RGBA8 pow2, LINEAR/LINEAR. | Verbatim CPU path plus GPU upload. |
| 30 | `RU.drawCircle(boolean,h,r,glow,opacity)` (3D glow cylinder) | 0 | `QUAD_STRIP`/`LINE_LOOP`. | Dead; drop. |

Direct GL outside the helpers (`com/mentalfrostbyte` only):

| Area | `GL11.gl*` lines (files) | `RenderSystem.*` | `glBegin` |
|---|---|---|---|
| `gui/` | 159 (32) | 21 | 4 |
| `module/` | 649 (32) | 92 | 19 |
| `util/` | 408 (5) | 112 | 28 |
| `managers/` | 7 | 4 | 0 |

- **In `gui/`, direct GL is mostly matrix work:** glTranslatef 33, push/pop 31, glAlphaFunc 9, glScalef 8, glRotatef 6. The heaviest files are Bezier 27, Head 20, Ban 16, classic Particle 13, LoadingScreen 10 and CustomGuiScreen 9.
- **The heaviest GL users are modules:** Waypoints 64, ShadowESP 44, NameTags 44, Projectiles 38, Auto32k 35, BoxOutlineESP 35, SimsESP 34, ClickTP 34, ShulkerInfo 34, AuraESP 34, KillAuraOG 29, OutlineChestESP 24, Tracers 20, Breadcrumbs 19.
- **Most common calls overall:** glEnable 152, glDisable 148, glPushMatrix 101, glPopMatrix 99, glTranslatef 88, glVertex3d 86, glRotatef 53, glBegin/glEnd 51, glColor4f 50, glVertex2f 46, glTranslated 37, glAlphaFunc 35, glLineWidth 31.

Optional renames. Under the §6 approach the names can stay as they are. Rename only **after** visual parity is green, as a pure IDE refactor:

| Current name | Suggested name |
|---|---|
| 5-arg `drawRoundedRect` | `fillRect` |
| `drawRoundedRect2` | `fillRectWH` |
| shadow `drawRoundedRect` | `drawShadow` |
| `drawBlurredBackground` / `startScissor` / `method11415` | `pushScissor` |
| `restoreScissor` | `popScissor` |
| `method11428` / `method11429` | `outline1px` / `outline` |
| `method11465–7` | `drawFloatingPanel*` |
| `method11431` | `fillGradientV` |
| `method11434` | `fillTriangleFan` |
| `method11453` | `uploadRgb` |
| `method11476/7/8` | ESP mask begin/mode/end |

---

## 4. Fonts

| Item | Detail |
|---|---|
| Renderer | `org/newdawn/slick/TrueTypeFont` (423 lines, vendored Slick2D). |
| Glyph atlas | One atlas per (font, size) instance, built with **java.awt** `Graphics2D`:<ul><li>Glyphs are white and antialiased.</li><li>Chars 0–255 only (ASCII + Latin-1).</li><li>Atlas is 512² (1024² for glow fonts, ×2 if the glyph height is over 60).</li><li>Per-glyph `IntObject{width, actualWidth, height, storedX, storedY}`.</li></ul>`drawString` emits `GL_QUADS` through Slick's `SGL` immediate-mode renderer with a `Color` tint. `getWidth` sums the glyph widths. |
| Glow variants | `ResourceRegistry.getFont2(font, size>0)` builds a 1024² atlas of **Gaussian-blurred, padded** glyphs. Instances: `JelloLightFont18_1` and `JelloMediumFont20_1`, used by the `Text` element, the MusicManager notification and Coords. |
| Factories | `util/client/render/ResourceRegistry` (52 lines): `getFont(path, style, size)` = `new TrueTypeFont(awtFont.deriveFont(size), true)`, with an Arial fallback. `Resources` (219 lines) holds 11 SF-UI fonts. |
| HiDPI | `RU.drawString` swaps 8 Jello fonts to double-size instances when `scaleFactor == 2`, then applies `glScalef(0.5)`. |
| Vanilla font use | `DefaultClientFont` = vanilla `FontRenderer` drawn at ×2 via `glScalef`. Used by the classic alt manager and `Input`/`Class4345`. |
| Metric coupling | 89 direct `getWidth/getHeight` calls position text and size widgets. |

TTF files are in `assets/minecraft/com/mentalfrostbyte/gui/resources/font/`, 6 files, 1,069,892 bytes:

| File | Bytes | Instances (sizes) |
|---|---|---|
| `helvetica-neue-light.ttf` | 136,416 | JelloLightFont 12, 14, 18, 20, 24, 25, 28, 36, 40, 50 (+ glow 18) |
| `helvetica-neue medium.ttf` (space in name) | 39,656 | JelloMediumFont 20, 25, 40, 50 (+ glow 20) |
| `regular.ttf` | 49,424 | RegularFont 20, 40 |
| `SF-UI-Display-Regular.ttf` | 268,724 | regular 12, 15, 17, 20, 25, 28 |
| `SF-UI-Display-Bold.ttf` | 289,304 | bold 14, 16, 18, 22 |
| `SF-UI-Display-Medium.ttf` | 286,368 | medium 17 |

Font usage counts (references):

| Font | Uses |
|---|---|
| JelloLightFont20 | 50 |
| JelloLightFont14 | 36 |
| JelloLightFont18 | 31 |
| JelloLightFont25 | 29 |
| DefaultClientFont | 25 |
| JelloMediumFont40 | 11 |
| JelloMediumFont20 | 9 |
| JelloLightFont24 | 7 |
| JelloLightFont36, bold16 | 6 each |
| regular20, bold18 | 5 each |
| JelloMediumFont25, regular17, JelloLightFont18_1 | 4 each |
| JelloLightFont12, JelloLightFont40, RegularFont20, regular25, regular15 | 3 each |
| JelloMediumFont50, regular12, bold22, bold14, medium17 | 2 each |
| JelloLightFont50, JelloLightFont28, RegularFont40, regular28, JelloMediumFont20_1 | 1 each |

There are about 31 distinct instances. Each eager atlas costs roughly 1 MB of VRAM (4 MB for the glow fonts).

Rasterization facts a port must preserve (from `TrueTypeFont`, `ResourceRegistry`, `RU.drawString`):

| Aspect | Old behaviour |
|---|---|
| Font creation | `Font.createFont(TRUETYPE, stream).deriveFont(0, size)` with float sizes. If loading fails, falls back to Arial. |
| Rendering hints | Only `KEY_ANTIALIASING = ON` (so text AA is grayscale and follows it). No fractional metrics, so **advances are integers** (`FontMetrics.charWidth`). No kerning, no ligatures. Chars 0–255 only. |
| Glyph cell | `charWidth + 2·g` × `fontMetrics.getHeight() + 2·g`, where g = glow size (0 for normal fonts). The glyph is drawn white at (g, g + ascent). Glow fonts get `ImageUtil.applyGaussianBlur(cell, g)` (σ = g/3, kernel 2g+1). That function copies the source with a **y offset of g/2** — a quirk, keep it. |
| Atlas | 512² (1024² for glow, ×2 if cell height > 60). The background is filled with **RGBA (255,255,255,1)**, not fully transparent. Glyphs are packed left to right with 1-px gaps; the row height is the tallest cell + 1. |
| Upload | Via `BufferedImageUtil.getTexture`: RGBA8, MIN and MAG **LINEAR**, wrap REPEAT. |
| Metrics | `getWidth` = Σ cell width (includes the glow padding). `getHeight` = max cell height. The drawing advance = `actualWidth` (charWidth). Glow strings are offset by x −(g−1), y −(g/2−1). |
| Drawing | One `GL_QUADS` quad per glyph, mapping texels 1:1 at the rounded (x, y). Tint is `glColor` × texel (MODULATE). |
| Vanilla font | `DefaultClientFont` builds an unused Arial atlas, then draws with vanilla 1.16 `FontRenderer.renderString` at ×2. The net position is **(x, y+2)**. Width = vanilla width × 2; height = 18. |

---

## 5. Sigma-owned assets and texture loading

The asset root is `src/main/resources/assets/minecraft/com/mentalfrostbyte/gui/resources/`: **125 files** (110 png, 8 mp3, 6 ttf, 1 nbs), **11,966,506 bytes (~12 MB)**.

| Folder | Files | Bytes | Notes |
|---|---|---|---|
| background | 4 | 7,066,698 | panorama5.png 3.4 MB, background.png 2.0 MB, middle.png 932 KB, foreground.png 744 KB (main-menu parallax) |
| sigma/uglygui | 33 | 1,178,329 | Classic UI (mainmenubackground.png 866 KB) |
| loading | 7 | 1,075,601 | back.png 985 KB |
| font | 6 | 1,069,892 | §4 |
| alt | 7 | 761,198 | img.png 700 KB |
| component | 5 | 2,663 | Shadows and floating corner/border |
| audio | 8 | 228,165 | activate, click, clicksound, connect, deactivate, error, pop, switch (.mp3). Played by `SoundManager` (43 lines) through **javazoom JLayer `AdvancedPlayer`**, outside the MC sound engine. |
| jello/icons | 5 | 153,521 | — |
| jello | 17 | 115,950 | — |
| music | 9 | 96,107 | Includes `rememberthis.nbs` |
| mentalfrostbyte | 3 | 95,849 | — |
| sigma | 6 | 78,471 | logo, watermark |
| user | 2 | 23,697 | — |
| games | 5 | 12,938 | Loaded at runtime by BirdGroup |
| notifications | 8 | 7,427 | — |

- **Also Sigma-owned:**
  - `textures/entity/capes/{Minecraft 490 B, Monkey 29,237 B, Spade 619 B}.png` (Cape module)
  - `changelog.json` 6,425 B
  - possibly `pack.png` 13 KB
  - `profiles/*.profile` (8 files of about 45 KB each; these are configs, not GUI)
- **Unreferenced:** `sigma/gem.png`, `sigma/uglygui/visuals.png`, `sigma/uglygui/xmark.png`. `Resources` maps visuals→visuals2 and xmark→xmark2.
- **Shaders:** `assets/minecraft/shaders` holds 26 post JSONs and 65 program files, all **vanilla 1.16.4**. There is no Sigma GLSL and no `glCreateShader` in Sigma code. The Sigma blur is `shader/JelloBlurJSON` (38 lines), an in-code JSON with two passes of the vanilla `blur` program (BlurDir (1,0)/(0,1), Radius 20; main → jelloswap → jello). `SigmaBlurShader` (43 lines) serves it as an `IResourceManager`.
- **Do not carry over:** the vanilla and OptiFine trees (blockstates, models, textures other than capes, lang, font, particles, texts, optifine, data, shaders).

Texture loading uses three paths:

| Path | Users | Mechanism |
|---|---|---|
| Slick `TextureLoader.getTexture(ext, stream)` | `Resources`: **104 static `loadTexture(...)` fields**, loaded on first class touch; plus runtime loads in LoadingScreen (`sigma/logo.png`, `loading/back.png`) and BirdGroup (`games/*.png`) | Classpath `assets/minecraft/<path>` → raw GL RGBA8 texture padded to power of two (`getTextureWidth` vs `getImageWidth`). Not managed by MC; released via `Texture.release()` → `glDeleteTextures`, deferred through `Client.textureList`. |
| Slick `BufferedImageUtil.getTexture` | 12 sites in 8 files: ImageUtil blur results, YouTube thumbnails, server icons, CPU-processed panorama (`createScaledAndProcessedTexture1/2`) | AWT image → raw GL texture. |
| Vanilla `TextureManager` / `DynamicTexture` | Watermark (`jello_watermark(@2x).png`), IngameGui gingerbread icon, Head skins, capes | Standard `ResourceLocation` bind + `AbstractGui.blit`. |

Slick CPU-side details that change pixels:
- **Decoding and padding.** PNGs are decoded by Slick's own `PNGDecoder`/`PNGImageData`, with `ImageIOImageData` as the fallback. Each texture is padded to power-of-two dimensions (e.g. 20×20 → 32×32). The padding is filled by Slick's **"edging" copy**; in `PNGImageData` its index math is quirky, but the result is deterministic. The padding is sampled whenever LINEAR filtering or REPEAT wrapping reaches past the image edge. That affects stretched shadow strips and minified icons.
- **Filters.** The default is MIN = MAG = LINEAR. `drawImage` then overrides MAG on every call (see §3 #4).
- **Reproduction rule.** Keep the Slick loader code verbatim and replace only the final `glTexImage2D`/bind. The GPU textures will then contain byte-identical data.
- **Measured sizes.** Shadow corners are 20×20; strips are 20×1 and 1×20; `floating_corner`/`floating_border` are 36×36; the watermark is 170×104 (340×208 at @2x); `alt/shadow.png` is 330×411.
- **Colors in use.** `ClientColors.LIGHT_GREYISH_BLUE` = `0xFFFEFEFE` (near-white, used to tint shadows and images). `DEEP_TEAL` = `0xFF010101` (near-black, used for text shadows and glow). Keep the constants exact.

---

## 6. Porting recommendation (Minecraft 26.x Fabric, pixel-faithful)

### 6.0 Target facts that shape the port

These were verified against the Fabric 26.1 announcement, the Fabric API 26.1 porting guide, the Fabric GUI docs and the NeoForge 26.1 primer. Items marked "verify" must be checked against 26.1 sources (mcsrc.dev).

- **Mappings and build.** 26.1 is **unobfuscated** and uses Mojang names. Use the non-remapping `net.fabricmc.fabric-loom` (Loom 1.15, Java 25).
- **No raw GL.** Raw OpenGL must go through Blaze3D, and 26.2 adds a Vulkan backend. Every fixed-function feature Sigma relies on must be emulated in shaders: `GL_POINT_SMOOTH`, `glPointSize`, wide/smooth lines, `GL_POLYGON_SMOOTH`, alpha test, stencil, `glReadPixels`, MODULATE texturing, immediate mode.
- **GUI API.** `GuiGraphics` is now `GuiGraphicsExtractor` (`drawString`→`text`, `renderItem`→`item`, `Renderable#render`→`extractRenderState`, `Screen#renderBackground`→`extractBackground`).
  - The GUI is **deferred**: elements go into `GuiRenderState`, which is rendered later.
  - Ordering between elements comes from layering by **bounds**; text is drawn after the other elements of its layer (1.21.6 design, verify).
  - `fill`, `outline` and `enableScissor` take **ints in GUI-scaled units**. The scissor is applied at guiScale-pixel granularity (verify).
- **Pipelines.** `withDepthStencilState` / `withColorTargetState`; `DepthTestFunction.NO_DEPTH_TEST` is now `CompareOp.ALWAYS_PASS`. 26.1 adds a `blit` overload taking `GpuTextureView` + `GpuSampler`.
- **Fabric API.** `HudRenderCallback` was removed; use `HudElementRegistry`. `WorldRenderEvents`/`WorldRenderContext` became `LevelRenderEvents`/`LevelRenderContext` (`…rendering.v1.level`). `SpecialGuiElementRegistry` became `PictureInPictureRendererRegistry`. `KeyBindingHelper` became `KeyMappingHelper`.
- **`ItemStack`** cannot be created before a world loads.

### 6.1 Decision: verbatim port on a compatibility backend (option a)

| Criterion | **(a) Verbatim GUI code + drop-in compat backend** (recommended) | (b) Rewrite call sites onto `GuiGraphicsExtractor` primitives (facade) | (c) Render Sigma into an offscreen texture, composite once |
|---|---|---|---|
| Same draw sequence (overdraw, double blending, state leaks) | **Yes**: identical by construction. | No: every helper is re-expressed. | Yes, inside the texture. |
| Float coordinates / 1-px scissor | **Yes** (custom elements and shader scissor). | No: `fill`/`enableScissor` take GUI ints → snapping to the guiScale grid. | Yes. |
| Blending against the world | Identical. | Mostly. | **Wrong**: compositing a translucent layer is not the same as blending each draw into the frame (and alpha uses ONE/ZERO). |
| Rounded corners, circles, shadows | Same geometry; AA calibrated. | Redesigned → visibly different. | Same as (a). |
| Effort | Backend ≈ 3–4k new lines. GUI and HUD code (20.5k lines) changes mainly imports and MC API names. | 600+ call sites rewritten by hand; 4 people touch rendering. | Backend similar to (a), plus the composite. |
| Testability | The same primitive gallery source compiles in both clients (§6.9). | Only by eye. | Like (a). |
| 26.2 Vulkan | OK if the backend uses Blaze3D only. | OK. | OK. |

- **Verdict: (a).**
- **The principle is "replace only the GPU boundary".** Everything that runs on the CPU stays byte-for-byte: layout math, `Animation`/easing, color math, Slick PNG decoding and pow2 padding, `TrueTypeFont` atlas building, glow blur, `ImageUtil` CPU blurs, and the exact order of draw calls. Only code that touched GL is re-implemented, behind the **same class and method signatures**:
  - `RenderUtil`, `RenderUtil2` (the "ColorUtil" role), `ResourceRegistry`, `Resources`
  - `org.newdawn.slick.TrueTypeFont`/`Color`/`Texture`/`TextureImpl`/`BufferedImageUtil`
  - a GL11-style shim
- **What changes in GUI files:**
  - imports: `org.lwjgl.opengl.GL11` → `compat.gl.GL11`; `com.mojang.blaze3d.systems.RenderSystem` → `compat.gl.RenderSystem116`
  - MC API renames in non-render logic
  - item and entity rendering calls → compat bridges (§6.6)

### 6.2 Compat backend design (owner A)

| Component | Replaces | Notes |
|---|---|---|
| `compat.gl.GL11` | The GL11 functions used in GUI/HUD/render utils (counts): glTranslatef 75, glVertex3d 69, glPushMatrix 60, glPopMatrix 58, glVertex2f 36, glDisable 36, glEnable 35, glBegin/glEnd 32, glRotatef 23, glScalef 19, glAlphaFunc 19, glColor4f 17, glPixelStorei 13, glTexCoord2f 12, glTranslated 8, glLineWidth 7, glScaled 6, glStencil* 12, glDepthMask 6, glTexParameteri 4, glGetFloatv 4, glDepthFunc 4, glColorMask 4, glColor4fv 3, glBlendFunc 3, glScissor 2, glGetIntegerv 2, glClear 2, glReadPixels 1, glPointSize 1, glIsEnabled 1, glTexImage2D 1, plus constants | A GL 1.x state machine (below). Unsupported calls throw in dev builds. |
| `compat.gl.RenderSystem116` | 1.16 `RenderSystem`/`GlStateManager` calls used: color4f 20, enable/disableBlend 35, enable/disableTexture 27, blendFuncSeparate 13, push/popMatrix 14, matrixMode/loadIdentity/ortho (BlurEngine), translatef, rotatef, scalef, shadeModel 6, alpha test 6, depth 9, colorMask, clear | Forwards to the same state machine. |
| `compat.gl.Tessellator116` | `Tessellator.getInstance().getBuffer().begin(mode, POSITION/POSITION_COLOR/POSITION_TEX…).pos().color().tex().endVertex(); draw()` | Used by the fills and gradients. |
| Slick GPU boundary | `TextureImpl.bind/release`, `InternalTextureLoader` upload, `SGL`/`ImmediateModeOGLRenderer` | The CPU parts of Slick stay verbatim. Upload goes to a `GpuTexture` of pow2 size. `bind` sets the shim's current texture. `release` closes it on the render thread (replaces `Client.textureList`). |
| `SigmaFrame` | The `GameRenderer` hook lines 630–655 and `GuiManager.renderWatermark` | Starts a Sigma pass with the same matrix setup (`glScaled(guiScale/guiScale²)`, `glScaled(scaleFactor)`), an empty scissor stack and the old alpha-test state (§6.5). |
| `SigmaGuiElement` | Each flushed batch | Implements `GuiElementRenderState`. Fields: vertices already in GUI units, pipeline, texture view + `GpuSampler`, `scissorArea()=null` (scissor is done in the shader), `bounds()` = transformed AABB ∩ scissor, rounded outwards. |
| Pipelines and shaders | Fixed function | <ul><li>`sigma:gui_color` (POSITION_COLOR)</li><li>`sigma:gui_tex` (POSITION_TEX_COLOR, MODULATE)</li><li>`sigma:gui_point` (smooth point)</li><li>`sigma:gui_line_smooth` / `gui_line` (wide lines as quads)</li><li>`sigma:gui_tri_aa` (polygon smooth)</li><li>`sigma:gui_tex_opaque` (blend off)</li><li>`sigma:gui_tex_masked` (stencil emulation)</li><li>`sigma:blur116`</li></ul>All use blend `SRC_ALPHA, ONE_MINUS_SRC_ALPHA, ONE, ZERO` (as `blendFuncSeparate(770,771,1,0)`) unless opaque. No depth, no culling. Extra per-vertex attributes (flat):<ul><li>scissor rect in framebuffer pixels</li><li>alpha func + ref</li><li>point/line parameters</li></ul>Register them as custom `VertexFormatElement`s (verify the 26.1 API). Per-element uniforms would break batching. |
| `FramebufferReadback` | `glReadPixels` (ImageUtil, getColorFromScreen) | Copies the main target region to a buffer. Synchronous for one-shot uses (Alert open, MusicPlayer), and the previous frame's value for per-frame uses (TabGUI). Rows are returned **bottom-up** and the byte formats (`GL_RGBA/UNSIGNED_BYTE`, `GL_RGB/BYTE`) are converted as GL would. |

State machine (GL semantics, including state that leaks between calls):
- **Matrices.** A 4×4 modelview stack plus projection (BlurEngine's ortho resets). `glGetFloatv(GL_MODELVIEW_MATRIX)` returns it, because `screenCoordinatesToOpenGLCoordinates` and `drawRoundedButton` read it.
- **Per-vertex state:** current color (`glColor*`, `RenderSystem.color4f`, `Slick Color.bind`) and current texcoord.
- **Capabilities:** BLEND, TEXTURE_2D, ALPHA_TEST (+func/ref), SCISSOR_TEST (+box and the `GL_SCISSOR_BOX` query), POINT/LINE/POLYGON_SMOOTH, STENCIL_TEST (+func/op/mask), color mask, shade model, line width, point size.
- **Per-texture sampler state:** MIN/MAG/WRAP, mutated by `glTexParameteri` and persisting like a GL texture object.
- **Primitive conversion at `glEnd`/`Tessellator.draw`.** Vertices are transformed on the CPU into **framebuffer pixels** (the modelview already contains ×scaleFactor and ÷guiScale), then divided by the 26.x guiScale for `GuiRenderState`. The GUI projection multiplies back, so positions land on the same pixel to within 1e-5. Conversions:
  - QUADS → (0,1,2)(0,2,3), the same diagonal as GL
  - TRIANGLE_FAN → (0,i,i+1)
  - LINES/LINE_STRIP/LINE_LOOP → quads of `lineWidth` framebuffer pixels (GL wide lines ignore the matrix scale), with an AA fringe if LINE_SMOOTH is on
  - POINTS → quads (§6.4)
  - FLAT shade model → provoking-vertex color
- **Batching.** Consecutive batches with identical state merge into one element. Painter's order is preserved by bounds layering. If the gallery shows any mis-ordering, fall back to reporting full-viewport bounds, which forces strict order at some draw-call cost.
- **Pixel units.** Sigma's frame equals window px × `scaleFactor` = framebuffer px, independent of MC's GUI scale. The 26.x GUI scale only affects the final ÷guiScale/×guiScale round trip. The mouse is read raw from `MouseHandler` (window px) and clamped as `GuiManager.endTick` did. `Screen` roots get the window width/height, as before.
- **Color precision.** Vertex colors are unorm8; GL fixed function used floats. Sources are 8-bit ints, except constants like the 0.35 text shadow, so expect ≤1 LSB differences. If the gallery exceeds tolerance, switch the color attribute to float.

### 6.3 Fonts (b): keep java.awt rasterization; do not use vanilla TTF providers

| Aspect | Slick `TrueTypeFont` kept (java.awt → atlas → compat quads) | Vanilla `ttf` font provider (stb_truetype) |
|---|---|---|
| Rasterizer | JDK font scaler (FreeType in OpenJDK on Windows/Linux), grayscale AA from `KEY_ANTIALIASING` | stb_truetype with `oversample`, its own hinting and AA |
| Advances | Integer `charWidth`, no kerning | Float advances, `shift` offsets |
| Metrics used by layout (89 calls) | Identical: same code. | Different → layout shifts. |
| Glow fonts (Gaussian, σ = g/3, y/2 quirk) | Identical. | Not possible. |
| Filtering | LINEAR/LINEAR, as old | Nearest, GUI text pipeline |
| Draw path | Our quads, our order | Vanilla text layer (reordered after the elements of its layer) |
| Pixel identical? | Yes, if the JDK produces the same glyph bitmaps (see the check below). | **No.** |

Recommendation:
1. **Keep the font code verbatim.** `TrueTypeFont`, `ResourceRegistry` and the font part of `Resources` build atlases at runtime with java.awt, as before. Headless AWT works for `Font` + `Graphics2D` on a `BufferedImage`; keep `java.awt.headless=true`. Upload through compat `TextureImpl` (512² RGBA8, LINEAR/LINEAR, REPEAT) and draw through the shim.
2. **JDK drift check.** The old client ran on JDK ≥16 (it uses pattern-matching `instanceof`), and 26.x requires JDK 25. The OpenJDK scaler or its bundled FreeType can change glyph bitmaps between releases.
   - The capture fork of the old client (§6.9) dumps every atlas exactly as uploaded (RGBA bytes plus the `IntObject` table) for all ~31 instances.
   - A unit test compares the new client's runtime atlases with those dumps.
   - If any byte differs, **ship the dumped atlases** (`assets/sigma/font_atlas/<name>_<size>.png` + `.json`) and load them instead of rasterizing. That gives bit identity and removes AWT at runtime.
3. **Reference platform.** AWT text already differs by OS (macOS uses a different scaler), so the old client never looked identical across platforms. Pick **Windows, scaleFactor 1** as the reference. Baked atlases then make every platform match it.
4. **HiDPI.** Keep the 8-font swap at `scaleFactor == 2` verbatim (`@2x` watermark included).
5. **`DefaultClientFont`** (vanilla 1.16 font ×2, 25 uses in Classic). Ship the 1.16 `textures/font/ascii.png` under the `sigma` namespace and port 1.16's bitmap-glyph width rule and draw (NEAREST) into the compat layer. Do not rely on 26.x's default font, whose providers and glyph art changed over versions.

### 6.4 What the old effects produced (c), and how to match them

| Effect (where) | Exactly what 1.16 Sigma produced | Matching implementation |
|---|---|---|
| Smooth circle `drawCircle` (21 direct calls + every rounded rect/button corner) | <ul><li>A `GL_POINT_SMOOTH` point: centre = transformed vertex, diameter D = `size × scaleFactor` framebuffer px. D **ignores modelview scale and rotation**, so during scale animations (`setScale` 0.8→1 in ClickGUI, ConfigScreen, PopOver, SettingGroup, BirdGame) corners keep full size while fills shrink.</li><li>Coverage is driver-defined. NVIDIA and Intel produce an AA disc with about a 1-px ramp; some AMD drivers ignore smoothing and draw a **square**.</li></ul> | <ul><li>`sigma:gui_point`: a quad of D+2 px around the transformed centre. Fragment coverage c(d), with d = distance from the fragment centre to the point centre in framebuffer px.</li><li>Start with c = clamp(D/2 + 0.5 − d, 0, 1) and **calibrate on the reference GPU** using gallery circles at D = 2…60 and subpixel offsets.</li><li>If the analytic fit misses the tolerance, use a measured radial profile per D (LUT texture).</li></ul> |
| Rounded rect, int color (`drawRoundedRect` 6-arg) | 3 non-overlapping fills, then for each corner: scissor to that corner's r×r square (through the modelview, ×guiScale, `Math.round`) and a point of Ø 2r. A translucent rect stays uniform. | Verbatim through the shim. |
| Rounded "button" (`drawRoundedButton`, also the stencil-mask shape) | 2 overlapping fills (centre **blended twice**) and 4 unclipped Ø 2r points overlapping the fills. Translucent colors show darker centre and corner bands. | Verbatim; the quirk is preserved automatically. |
| Text shadow (`drawString(..., true)`) | A copy at +2 Sigma units on y in `new Color(0,0,0,0.35)`, independent of the text alpha, drawn before the text. | Verbatim. |
| Drop shadow 9-slice | 4 corner sprites (20×20, NEAREST mag) at `size`, and 4 strips (LINEAR mag) stretched along the edges. All tinted `0xFEFEFE` × alpha with alpha test ALWAYS. Sources are pow2-padded with Slick's edging bytes. | Verbatim, with byte-identical textures (§5). |
| Floating panel (`method11465–7`) | Inset fill (10 px) plus 36-px corner and border sprites, rotated about computed centres, border tiled every 36 px under per-edge scissors. `11467` uses −0.4/+0.4 px overlaps. | Verbatim. |
| Gradients (`method11431`, `drawQuad`, ColorPicker square) | `SMOOTH` vertex interpolation over two triangles split on the v0–v2 diagonal. Alpha test disabled. | Verbatim; keep vertex order. |
| Screen blur (`RU2.blur`: ClickGUI, Classic ClickGUI, Bird, Keyboard, Maps, Snake) | <ul><li>Vanilla 1.16 `blur.fsh`, a separable **box** filter (its `strength` weight is computed but unused). Each pass: rgb = Σ_{r=−R..R} tex(uv + r·texel·dir) / (2R+1); a = Σ alpha (clamped). Taps land on texel centres, so filtering is irrelevant; edges clamp.</li><li>Pass 1 is horizontal main→swap; pass 2 is vertical swap→main.</li><li>It runs **after world + hand, before any GUI**, so the vanilla HUD, Sigma HUD and Sigma screen stay sharp.</li><li>R is an integer. ClickGUI uses R = round(min(1, 4p)·20), with p from `Animation(450,125)`, so R goes 0→20 in the first ~112 ms. The other screens use R = 20. `resetShaders` on close restores the vanilla shader slot.</li></ul> | <ul><li>Port `blur.fsh`/`sobel.vsh` verbatim to a Blaze3D pipeline `sigma:blur116` (uniforms InSize, BlurDir, Radius in a UBO, set per frame).</li><li>Run two full-screen passes main→swap→main at the **same frame point**: a mixin after level+hand rendering and before GUI rendering (vanilla's post-effect slot).</li><li>**Do not use the 26.x menu blur**: different kernel, it blurs the HUD, and the radius comes from an option.</li></ul> |
| HQ in-game blur (`BlurEngine`: Jello TabGUI, KeyStrokes) | <ul><li>Same box filter with **R = 35**, two passes, main→`jelloswap`→`jello`. It runs in `EventRender3D` at `@LowestPriority`, so the source is world + all Sigma 3D overlays, **before the hand**.</li><li>Both passes are scissored to the union of rects requested in the **previous** frame's HUD, expanded by 35 Sigma px vertically.</li><li>`endBlur` copies `jello` over the whole screen **opaque** (blend off, alpha not written) inside the caller's scissor.</li></ul> | <ul><li>The same `sigma:blur116` passes into a Sigma-owned render target, with scissor, at the same frame point (after Sigma 3D overlays, before the hand). Check that `LevelRenderEvents` timing matches in 26.x; if not, use a mixin.</li><li>`endBlur` → a `sigma:gui_tex_opaque` element sampling the target 1:1 (26.1 `GpuTextureView` blit).</li></ul> |
| CPU blur of screen regions (`ImageUtil.method35036`: Alert backdrop, Zoom, MusicPlayer) | <ol><li>`glReadPixels` RGBA of the region (Sigma units × scaleFactor).</li><li>Nearest downsample by k: Alert 5, Zoom 3, MusicPlayer 10.</li><li>Gaussian r=10 (σ = r/3, kernel 2r+1, normalized; `ConvolveOp` H pass + transpose + H pass). Padding: Alert/Zoom stretch-copy; MusicPlayer: none, so the border is black.</li><li>Crop, upload as a Slick texture, draw upscaled.</li></ol> | Verbatim; only `glReadPixels` → `FramebufferReadback` (synchronous, same row order). |
| CPU blur of images | `applyBlur`: thumbnails r14, MusicManager r15, server icon r25 after HSB, panorama r=var with HSB. | Verbatim. |
| Glow fonts | §4 / §6.3. | Verbatim (or baked). |
| Map clip stencil (`MapPanel`, `Zoom`) | The mask is the `drawRoundedButton` shape written with `colorMask(false)`, `ALWAYS/REPLACE`. **Every generated fragment writes 1**, including partly covered smooth-point edge pixels, so the mask is **binary and aliased**. The content is then drawn with `EQUAL`. | Rasterize the same mask geometry into an R8 mask target (coverage > 0 → 1) and draw the content with `sigma:gui_tex_masked` (discard where mask = 0). Calibrate the "generated fragment" rule with the gallery. |
| Spectrum stencil (`MusicManager`) | Mask = 114 bar fills. Content = the song thumbnail over the full window at α 0.4, tint `0xFEFEFE`. | Same mask approach. Because the bars are axis-aligned, the thumbnail quad can also be clipped exactly into per-bar sub-quads. |
| Category triangle (`renderCategoryBox`) | `GL_POLYGON_SMOOTH` triangle (driver edge AA) plus a 2-px **aliased** line outline. | `sigma:gui_tri_aa` + `gui_line`; calibrate. |

### 6.5 GL state that changes the look (d)

| State | Where it is set | Visible effect in 1.16 | Compat handling |
|---|---|---|---|
| **Alpha test** (`glAlphaFunc`, enable/disable) | <ul><li>`CustomGuiScreen.drawChildren`: **ALWAYS** for the whole screen tree.</li><li>Sigma HUD (`EventRender2DOffset`) runs right after the vanilla HUD, which leaves alpha test **on with GREATER 0.1**.</li><li>Module overrides: ActiveMods ALWAYS; ShulkerInfo GREATER 0 / GEQUAL 0.1; `Text` glow GEQUAL 0.01; Classic `Image`/`ClickGuiPanel` GEQUAL 0.1; `BoxedButton` GREATER 0.1; Classic watermark GREATER 0.1.</li><li>After the Sigma pass, `GameRenderer` sets GEQUAL 0.1. Gradient helpers disable alpha test.</li></ul> | In HUD context, fragments with final α ≤ 0.1 are **discarded**: thinner text AA edges, and fades that pop out below 10%. | Track func/ref in the shim and emit them per vertex. `SigmaFrame` starts the HUD pass in the state the vanilla HUD left (enabled, GREATER 0.1). Verify against captures. |
| Blend | Always SRC_ALPHA / ONE_MINUS_SRC_ALPHA for RGB. Alpha channel: ONE/ZERO (`blendFuncSeparate`) or SRC_ALPHA/ONE_MINUS_SRC_ALPHA (`glBlendFunc` in `drawString`). Blend-off draws: `endBlur` copy. | RGB is the same either way. The alpha channel only matters for readbacks. | Pipeline variants per blend state. |
| Texture filtering | Per-texture MAG set by the last `drawImage` (inverted flag). MIN LINEAR. Font atlases LINEAR. Vanilla watermark NEAREST. `method11453` NEAREST. | Sharp vs smooth icons; LINEAR samples Slick padding at edges. | Mutable per-texture sampler emulation (26.1 `GpuSampler`). |
| Texture env | MODULATE (color × texel) | Tinting | Shader multiply. |
| `glLineWidth` / `GL_LINE_SMOOTH` | `Bezier` (1 and 3, smooth); `drawFilledArc` (2, smooth, only if α > 0.5); `renderCategoryBox` (2, aliased); `renderWireframeBox` (2.8 default, smooth); ShulkerInfo (smooth); 3D glow (2.2, dead) | AA wide lines in **framebuffer px** (not scaled by matrices); driver-defined AA | Line-to-quad expansion with an AA fringe; calibrate. |
| `glPointSize` / `GL_POINT_SMOOTH` | `drawCircle` only | §6.4 | §6.4 |
| `GL_POLYGON_SMOOTH` | `renderCategoryBox` | Edge AA | `gui_tri_aa` |
| Shade model | `SMOOTH` in the gradient helpers; FLAT otherwise | Gradient interpolation | Per-vertex color; provoking vertex for FLAT. |
| Scissor | `RU` scissor stack (int framebuffer px) | 1-px exact clipping | Shader-side rect test on interpolated framebuffer position (backend-agnostic; avoids `gl_FragCoord` origin differences under Vulkan). |
| Color mask / stencil | Stencil helpers | Masks | Mask-target emulation (§6.4). |
| Depth | Sigma 2D pass: depth test off. `EventRender3D`: **depth test off and depthMask false for every handler**, so 3D overlays are drawn through walls unless a handler re-enables depth. | Through-walls by default | World pipelines default to `CompareOp.ALWAYS_PASS`, no depth write (§6.8). |
| Current color leaks | `drawRect`/`drawImage` leave `color4f` set; raw `GL11` code (Bezier, classic Particle) draws with whatever is current | Tints of subsequent immediate-mode draws | The shim keeps the current color across calls. |

### 6.6 Vanilla-looking elements inside or around Sigma UI (e)

| Element | Where | What will differ on 26.x | How to keep it identical (or decision) |
|---|---|---|---|
| `DefaultClientFont` (vanilla 1.16 font ×2) | Classic alt manager, Classic setting rows (`Input`, `Class4345`): 25 uses | Default font providers and glyph art have changed since 1.16 | Ship 1.16 `ascii.png` + width rule in the compat layer (§6.3). **Identical.** |
| Jello watermark | `GuiManager.renderWatermark` (vanilla blit 170×104, NEAREST; @2x on HiDPI) | Nothing, if drawn through the compat layer | Compat textured quad with a NEAREST sampler. **Identical.** Note it is drawn even when F1 hides the GUI; most HUD modules check `hideGUI` themselves. |
| ClickGUI/game-screen blur | Vanilla 1.16 `blur.fsh` | 26.x blur kernel and timing differ | Ship `sigma:blur116` (§6.4). **Identical.** |
| Loading overlay | Sigma `LoadingScreen` replaces vanilla's | 26.x `LoadingOverlay` | Mixin plus compat drawing. Load `logo.png` and `back.png` straight from the jar, because they are needed before the first resource reload. **Identical.** |
| Items in GUI | Picker `BlockButton` grid, `ShulkerInfo`, `InfoHUD` | <ul><li>Item textures and models changed, and new items exist.</li><li>26.x renders GUI items into an item atlas at 16·guiScale px and then blits, so scaled items are resampled. 1.16 rasterized at the target size.</li><li>3D GUI lighting differs.</li></ul> | Not identical without shipping 1.16 item assets (impossible for new items). **Recommend:** accept 26.x item art, but render at the exact target size through a custom `PictureInPictureRenderer` to avoid atlas resampling. Mask these regions in regression. |
| Entities in GUI | Alt-manager `Head` (player model + skin), `InfoHUD` | Model, lighting and PiP path differ | Accept; mask in regression. |
| Vanilla screens Sigma extends or patches | <ul><li>Pause menu + Jello button (`JelloOptionsButton`)</li><li>Multiplayer + version slider (`JelloPortalScreen`)</li><li>Disconnected (AutoReconnect)</li><li>DownloadTerrain</li><li>NOADDONS title</li><li>vanilla screens opened from the Jello main menu (world list, Options, Language)</li></ul> | 26.x sprites, menu blur + darkening, different layouts and extra buttons | **Decision for the user:**<ol><li>Accept 26.x vanilla screens (recommended; they are vanilla-owned).</li><li>Ship 1.16 widget textures as a built-in resource pack (button/slider sprites) and override their background with the 1.16 gradient `0xC0101010→0xD0101010` and no menu blur. Layouts would still differ.</li></ol> |
| Vanilla HUD under the Sigma HUD | Hotbar, chat, etc. | 26.x HUD art and layout | Out of scope; mask in regression. |

### 6.7 Screen host, input and timing (owner B)

- **One host screen.** `SigmaScreenHost extends Screen` owns the `CustomGuiScreen` root and replaces the parallel stack:
  - `extractBackground` draws nothing; the blur comes from §6.4.
  - `extractRenderState`, per frame and in this order:
    1. `SigmaFrame.begin(g)`
    2. drain the input queues (same order as `GuiManager.endTick`)
    3. `root.updatePanelDimensions(rawMouseX, rawMouseY)`
    4. `root.draw(1.0F)`
    5. `end()`
  - Input overrides only **enqueue** (1.21.9+ event records). `isPauseScreen` stays true, as for the old holders.
- **Vanilla replacements.**
  - A mixin on `Minecraft.setScreen` swaps `TitleScreen` for the Jello/Classic main menu.
  - `ScreenEvents.AFTER_INIT` adds the Jello button to the pause menu and the AutoReconnect button to the disconnect screen.
  - `JoinMultiplayerScreen` → portal screen; the ViaVersion dependency is out of GUI scope.
- **Navigation.** Intra-Sigma navigation becomes `host.setRoot(new X())`, keeping the UI-JSON save/load. Resize rebuilds the root, as the reflective `newInstance` did.
- **Timing.**
  - `Animation` is wall-clock based and frame-rate independent; keep it.
  - Several effects are **per-frame exponential smoothers**: SwitchScreen ×0.09, ClassicMainScreen ×0.055, FloatingBubble, the MusicPlayer scroll, MiniMap ±0.5. Keep exactly one `updatePanelDimensions` per rendered frame, and match frame caps (1.16 caps menus without a world at 60 FPS; verify the 26.x menu limit).
  - Route the 16 GUI/HUD files that call `new Date()`/`currentTimeMillis` (watermark hue, notifications, …) through one `SigmaClock`. This is invisible in normal play and makes captures deterministic.

### 6.8 HUD and world (owner D)

- **HUD pass.** Run `SigmaFrame` for the HUD: watermark, then `EventRender2DOffset`, then notifications. It goes **after all vanilla HUD elements** (`HudElementRegistry`, last position).
  - Old order was vanilla HUD → Sigma pass → vanilla screen/overlay. A vanilla screen is drawn over the Sigma HUD, and a Sigma screen is drawn over it via the host. This is preserved.
  - `HudElementRegistry` elements are skipped while F1 is active, but the old watermark ignored F1. If parity matters, draw the watermark from a hook that ignores `hideGui`.
- **`EventRender3D`** (29 handlers) → bridge at the end of the main level pass, before the hand. Use the compat world mode: modelview from `LevelRenderContext.poseStack`, **depth test off and no depth write by default** as in 1.16, and AA wide lines. `worldToScreen` uses matrices captured there.
- **`EventRender2D`** (pre-world, 21 handlers): audit them; most are logic.
- **ESP stencil variants:** mask-target emulation.
- **RearView:** a second world render; hard, so defer.

### 6.9 Visual-regression method (owner B)

1. **Reference build.** Make a copy of the upstream 1.16 client (f07acc6b), not the read-only checkout, and add a *capture mode*:
   - injectable `SigmaClock` (Animation/TimerUtil/`currentTimeMillis`)
   - fixed mouse position
   - fixture data: config profile, alts, keybinds, waypoints, local images for thumbnails, skins and server icons; network off
   - fixed seeds (Snake/Bird/bubbles)
   - a scenario runner (open screen X, hover Y, advance the clock to t ms or step N frames, capture)
   - an atlas/texture dump (for §6.3)

   The new client gets the same capture mode.
2. **Fixed environment.**
   - Windows, `scaleFactor` 1, windowed **1920×1080 and 1280×720**.
   - Capture at **GUI scale 2 and 4** to prove Sigma ignores it.
   - en_us; a void superflat world at fixed time and fixed camera, plus no-world runs for menus. Vanilla HUD hidden with F1 where possible; cursor hidden.
   - Frames are read right before swap (1.16 `glReadPixels`; 26.x `Screenshot`/readback).
3. **Primitive gallery (main gate).** One screen built **only** from `RenderUtil`/`RenderUtil2`/`ResourceRegistry`/`Resources`, so the **same source file compiles in both clients**. It covers every primitive across a parameter grid:
   - subpixel offsets 0/.25/.5
   - radii 1–30 and point diameters 2–60
   - alpha 0.05/0.1/0.11/0.5/1 (probes the alpha test) in both screen and HUD contexts
   - scale 0.8/1/1.25 and rotation
   - nested scissors
   - every font and size, with shadow and glow
   - shadows and floating panels
   - gradients and arcs
   - masks
   - blur R = 0…20 and 35

   Backgrounds are black, white, mid-grey and a fixed photo.
4. **Scenario captures:**
   - Jello main menu (t = 0 and settled), changelog
   - alt manager
   - ClickGUI open sequence at t = 0, 25, 50, …, 450 ms
   - ClickGUI: hovered module, each setting type, color picker, dropdown open, config popover
   - music player, keyboard + popover, maps, Snake/Bird first frames
   - options/credits, spotlight
   - Classic main menu, Classic ClickGUI, Classic alt screens
   - HUD: TabGUI (+ HQ blur), ActiveMods, KeyStrokes, Compass, Coords, MiniMap, InfoHUD, notifications, music overlay
   - loading overlay
5. **Compare.**
   - Per-pixel absolute difference per channel.
   - Pass when, inside Sigma-owned masks, ≥ 99.95% of pixels have Δ ≤ 2 and no pixel has Δ > 16.
   - Regions owned by vanilla (items, entities, vanilla HUD and screens) are masked out and checked separately with SSIM ≥ 0.98 or by eye.
   - Output diff heatmaps and failure bounding boxes. Implement with Python (Pillow + numpy, run with `-I`) or ImageMagick `compare -metric AE -fuzz`.
   - Store references with Git LFS under `tests/visual/reference/<renderer>/`.
6. **Determinism and GPUs.**
   - Capture each reference 3× to confirm zero noise.
   - Smoothing is GPU-defined, so keep **two reference sets**: the team's GPU (manual parity, used for AA calibration) and Mesa llvmpipe software GL (deterministic, usable in CI for both clients; verify llvmpipe smooth-point support).
   - Gate any change under `compat/`, `util/game/render/` or `gui/` on the gallery passing.

### 6.10 Hardest parts (ranked)

1. **Compat backend correctness.** GL state machine, painter's order inside `GuiRenderState`, shader scissor at 1-px granularity, alpha-test emulation, Slick sampler state.
2. **Driver-defined anti-aliasing.** Smooth points (every rounded corner), smooth lines and polygon smoothing, plus stencil masks built from smooth points. These need calibration against the reference GPU.
3. **Blur passes at the 1.16 frame points.** Screen blur after world+hand and before GUI; HQ blur before the hand with region scissor and a one-frame lag. Blaze3D only.
4. **Screen host and input parity.** One host instead of two stacks; raw window-pixel mouse; once-per-frame dispatch.
5. **Font bit-identity across JDK 17 → 25.** Dump, compare, and bake if needed.
6. **Vanilla-owned visuals** (items, entities, vanilla screens) cannot be identical. This is a product decision (§6.6).
7. **RearView** second world render.

### 6.11 Proposed split (4 owners, file ownership)

| Owner | Owns (upstream paths) | ~Lines | Delivers |
|---|---|---|---|
| **A: Compat backend** | <ul><li>New `compat/gl/*` (GL11, RenderSystem116, Tessellator116, SigmaFrame, SigmaGuiElement, pipelines, shaders)</li><li>`org/newdawn/slick/**` GPU boundary</li><li>`util/game/render/**` (RenderUtil 1,519, RenderUtil2 201, BlurEngine 135, `shader/*` 81)</li><li>`util/client/render/**`</li><li>`ImageUtil` readback</li><li>item/entity bridges</li><li>asset migration (§5)</li></ul> | ~3.5k new + ~2.8k touched | **Week 1:** a shim that compiles the primitive gallery. Then pipelines, point/line AA calibration, `blur116` + HQ blur, masks, readback, baked-atlas loader. |
| **B: Framework, host, regression** | <ul><li>`gui/combined/**`, `gui/base/**` (incl. the widget library, 4,919 lines, ported verbatim)</li><li>`managers/GuiManager` → `SigmaScreenHost` + input + `SigmaClock`</li><li>`combined/impl/SwitchScreen`, `LoadingScreen`</li><li>**Visual-regression harness:** capture fork of the old client, capture mode in the new one, gallery, comparator, CI</li></ul> | ~7k (mostly verbatim) | Host and input parity; references from the old client in week 1; parity dashboard. |
| **C: Jello screens** | `gui/impl/jello/**` (77 files, 8,267 lines): main menu, alt manager, ClickGUI + music player + configs, keybinds, maps, games, options, spotlight, portal UI | ~8.3k (verbatim) | All Jello screens passing their scenario captures. |
| **D: HUD, world, Classic** | <ul><li>`module/impl/gui/**` (3,033)</li><li>`NotificationManager`, `MusicManager` overlay</li><li>`EventRender3D`/`EventRender2D` bridges</li><li>ESP masks, RearView</li><li>then `gui/impl/classic/**` (2,365) + `impl/others` (231)</li></ul> | ~6.5k | HUD pass in the right order, world compat mode, HUD and Classic scenario captures. |

Ordering:
1. A's shim API (old signatures) and B's old-client references come first.
2. C and D port files verbatim (imports and MC API renames only) and must not call Blaze3D or `GuiGraphicsExtractor` directly.
3. Optional generated-name renames (§3, §7) happen only after the gallery and the scenario captures are green.

---

## 7. Generated-name classes the GUI depends on

All are defined inside `gui/` except the last two rows. "Refs" = number of files referencing the class.

| Class | Refs | Defined in | Real meaning (suggested name) |
|---|---|---|---|
| `Class7914` | 1 | inner of `CustomGuiScreen` | Click/focus listener (`ClickListener`) |
| `Class6751` | 2 | `base/interfaces` | Drag-start listener (`DragListener`) |
| `Class7261` | 4 | `base/interfaces` | Layout visitor (`LayoutStrategy`) |
| `Class7262` | 6 | `base/elements/impl/dropdown` | Vertical list layout (`VerticalListLayout`) |
| `Class7260` | 1 | inner of `Picker` | Grid layout (`GridLayout`) |
| `Class4293` | 2 | `base/interfaces` | Scroll offset provider (`ScrollOffsetProvider`) |
| `Class4342` | 3 | `base/interfaces` | `isExpanded`-style toggle (`Expandable`) |
| `Class7875` | 2 | `base/interfaces` | ModsPanel callback |
| `Class9514` | 2 | `base/interfaces` | MapPanel callback |
| `Class9693` | 2 | `base/interfaces` | MapFrame callback |
| `Class2188` | 3 | `gui/combined` | AnimatedImage direction enum |
| `Class2311` | 1 | inner of `AnimatedImage` | Frame-order enum |
| `Class9448` | 1 | inner of `Alert` | Alert button callback |
| `Class6601` | 1 | inner of `PopOver` | PopOver callback |
| `Class6649` | 1 | inner of `VolumeSlider` | Volume-change listener |
| `Class7086` | 1 | inner of `Zoom` | Zoom state |
| `Class7991` | 1 | inner of `Head` | Rotation IntSupplier |
| `Class8041` | 1 | inner of `MapFrame` | Map click listener (`(MapFrame, x, y, Vector3i)`) |
| `Class9073` | 1 | inner of `WaypointPanel` | Waypoint-created listener |
| `Class9476` | 1 | inner of `PanelGroup` | Module-selected listener |
| `Class4253` | 2 | `ingame/buttons/keybind` | Bind row |
| `Class4263` | 2 | `ingame/buttons/keybind` | Delete button |
| `Class6984` | 7 | `ingame/buttons/keybind` | Bind target (module or screen) |
| `Class1376`, `Class1533`, `Class543`, `Class544`, `Class635` | 2 each | `ingame/buttons/keybind` | KeyboardScreen deferred runnables (open/close PopOver, open ModsPanel, refresh) |
| `Class2097` | 5 | `ingame/buttons/snake` | Snake direction enum |
| `Class7463` | 2 | `ingame/buttons/snake` | Switch map for `Class2097` |
| `Class8437` | 2 | `ingame/buttons/snake` | Direction → vector |
| `Class8438` | 2 | `ingame/buttons/snake` | Snake body |
| `Class8455` | 2 | `ingame/buttons/snake` | Snake game state |
| `Class4297` | 2 | `ingame/buttons/snake` | Snake board widget |
| `Class4345` | 2 | `classic/clickgui/buttons` | Classic setting row |
| `Class576` | 2 | `jello/mainmenu/changelog` | Changelog loader runnable |
| `Class774` | 2 | `ingame/panels/others` | Add-waypoint runnable |
| `Class2329` | — | `module/impl/render/jello/esp/util` | Stencil mode enum (EQUAL/NOTEQUAL), used by RenderUtil and ESP |
| `Class8224` | — | `module/impl/gui/jello/tabgui` | TabGUI category animation state |

Generated members:
- `gui/` has 382 distinct `methodNNNN` (1,264 uses) and 495 distinct `fieldNNNN` (2,464 uses).
- The render utilities have 30 distinct `methodNNNN` (73 generated identifiers in `util/game/render` + `util/client/render`).
- HUD modules have 470 generated identifiers.
- The densest GUI files are MusicPlayer 137, CustomGuiScreen 133, AnimatedImage 112, MapFrame 103, ModsPanel 88, AltManagerScreen 78, SettingPanel 76, Alert 74, Ban 69 and classic Dropdown 68.

### 7.1 Local tree (`gui/unmapped`) → upstream names

These still hold for anyone diffing the stale local checkout.

| Category | Local → upstream |
|---|---|
| Framework | <ul><li>AnimatedIconPanel → `combined/AnimatedIconPanel`; AnimatedIconPanelWrap merged into it</li><li>UIBase → `Element`; UIHandler → `IHandler`; Class4347 → `INestedGuiEventHandler`</li><li>CustomGuiScreenWidthSetter → `ModListViewSize`; Class6665 → `ContentSize` (likely)</li></ul> |
| Widgets and dialogs | <ul><li>AlertPanel → `Alert`; UICheckBox → `Checkbox`</li><li>Class4246 → `SliderButton`; Class4258 → `Picker`; Class4268 → `Child`; Class4270 → `Keyboard`; Class4277 → `Slider`; Class4284 → `EditButton`; Class4288 → `VerticalScrollBarButton`; Class4362 → `Sub`</li><li>Class4252 → `ColorPicker`; Class4264 → `ColorPickerSlider`; Class4265 → `SpectrumButton`; Class4367 → `ColorPickerBlock`; Class4371 → `ColorPickerBubble`; Class4372 → `BlockButton`</li><li>YoutubeVideoThumbnail → `ThumbnailButton`; PNGIconButton → `SmallImage` (likely); UIButton → `TextButton` (likely); TextButtonWithImage → `ChangingButton`? (weak)</li></ul> |
| Alt manager | <ul><li>AccountUI → `altmanager/AccountUI`; Class4296 → `Info`; Class4298/Class7991 → `Head`; Class4348 → `Ban`; Class4349 → `Account`</li><li>UIEntity → `UIClientPlayerEntity`</li></ul> |
| Maps and waypoints | Class4259 → `MapFrame`; Class4266 → `Zoom`; Class7101 → `Chunk`; Class4340 → `WaypointList`; Class4355 → `options/Waypoint`; Class8351 → `Waypoint2` (weak) |
| ClickGUI | Class4299 → `BirdGroup`; Class4359 → `ProgressBar` |
| Removed | MacOSTouchBar (part of it survives in `KeyManager`) |
| No upstream match | Class2421 (extends Random), Class2544 (TouchBar action), Class4238, Class4302, Class4330, Class6353, Class8233, Class8593, Class8666, Class9342, SettingTypeWrapper |

---

## Known upstream bugs, quirks and dead code

Under the pixel-faithful requirement, **visible quirks are preserved** and only **invisible** bugs are fixed.

| Item | Visible? | Port action |
|---|---|---|
| `RU.drawTexture` draws every image twice (NEAREST, then LINEAR), compounding alpha | Yes | Keep. |
| `RU.drawRoundedButton` blends its overlapping centre twice | Yes | Keep. |
| Smooth-point corners ignore the modelview scale | Yes | Keep. |
| `drawImage` filter flag is inverted (`true` → NEAREST) and persists on the texture | Yes | Keep. |
| `applyGaussianBlur` y offset of g/2 in glow glyphs | Yes | Keep. |
| Slick PNG "edging" index quirk in the pow2 padding | Yes (LINEAR edges) | Keep (verbatim loader). |
| `RU.method11446` / `method11436` (filled arc): truncated body, no-op | No-op | Keep as no-op (callers see nothing today). |
| `RU.method11453`: new GL texture every call, never deleted (MiniMap/MapFrame leak) | No | Fix (reuse one texture). |
| `RU.method11457`: textured quad that changes `glPixelStorei` state | No | Port as is. |
| `CustomGuiScreen.drawBackground(int)` / `draw(int,int)` misnamed translate setters; `RU.drawRoundedRect` 5-arg (fill) and `drawBlurredBackground` (scissor) misnamed | No | Optional rename after parity. |
| GLFW cursors created and never used | No | Drop. |
| `Resources` duplicates the visuals/xmark mappings | No | Keep (harmless). |
| `RU.drawCircle(boolean, …)` 3D glow cylinder has no callers | No | Drop. |

## References

- Fabric for Minecraft 26.1 announcement: https://fabricmc.net/2026/03/14/261.html
- Fabric API 26.1 porting guide (rename table): https://docs.fabricmc.net/uk_ua/develop/porting/26.1/fabric-api
- Fabric docs, drawing to the GUI (26.1.2, `GuiGraphicsExtractor`): https://docs.fabricmc.net/26.1.2/develop/rendering/gui-graphics
- NeoForge 26.1 porting primer (GUI/pipeline renames): https://docs.neoforged.net/primer/docs/26.1/
- NeoForge 26.1 release notes: https://neoforged.net/news/26.1release/