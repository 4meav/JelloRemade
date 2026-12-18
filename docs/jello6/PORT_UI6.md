# Porting today's Jello screens to UI 6 (lane: ui6-port)

Branch `claude/j6-ui6-port-8dbdb6`, surveyed on main `446fc000`.

**Status: P1 to P8 ported (2026-12-16).** Rows 1-48 draw on UI 6 and follow the Jello 5 / Jello 6 switch (row 30,
Spotlight, ported by the j6-spotlight lane). What other lanes own is under "Not ported by this lane". Shots of each, at
1080p: `jello6/build/ui6-port/{baseline,jello5,jello6}/` in the progress folder; the world geometry's before and after
shots, at 1080p and 4K, are in `jello6/build/ui6-port/world/`.

Paths below are relative to `src/main/java/com/mentalfrostbyte/jello/`.

## Rules for every port

- **Everything renders through UI 6.** UI 5 (the "Jello 5" style) is only a look, never the old renderer (user's rule,
  2026-12-15). No screen falls back to its old class when Jello 5 is picked.
- New class beside the old one; only the entry point is re-pointed. The old class stays, unused. HUD modules are their
  own drawing class, so there the draw calls were replaced in place (the old drawing is in git history). The ClickGUI's
  widgets were done the same way: a second copy of the widget tree (about 5,000 lines of layout, input and animation)
  would have to be kept in step, and only the drawing changes.
- Draw through `ui6` only. Colours, fonts, sizes, radii, shadows and blur come from tokens.
- **Jello 5 style** matches today's look at 1080p. **Jello 6 style** follows the mockups' design language.
- **The HUD keeps its original layout** (user's rule, 2026-12-15): every element keeps its Jello 5.1 default place and
  size in both styles; the style changes the look only.
- Every behaviour, setting, keybind and saved key stays (`hud.json`, `sigma5/config.json`, module settings, keybinds).
- One commit per screen. `jello/ui6/**` is read-only here.

## What "old renderer" means

The compat GL layer (`compat/gl/*`), `util/game/render/RenderUtil*`, the Slick `TrueTypeFont`s in `ResourceRegistry`,
and the `gui/base/elements` widget library over them. Screens live in a `SigmaScreenHost` and are registered in
`managers/GuiManager`; HUD draws in `hud/SigmaHudPass` (watermark, `EventRender2DOffset` stack, `HudRegistry`
elements, notifications), plus `EventRender2DCustom` / `EventRender2D` listeners.

## How HUD code draws on UI 6 (`hud/ui6`)

- `HudCanvas.draw(c -> ...)` opens a canvas inside the running Sigma frame (HUD pass, HUD editor, toasts over menus),
  carrying the frame's transform, so a module's `pushPlacement` and the pass's element translate still apply. Inside,
  one unit is a window pixel (the old HUD's unit, whatever the GUI scale), so `track()`, element sizes and drawing share
  numbers. Measure text with `HudLook.unit()`. Screens, not the HUD, use UI 6 logical units.
- `HudLook` holds every HUD value and fallback (tokens `hud.*` override them) and the old soft-shadow images. The HUD has
  one look, the Jello 5 one, in either style (the Jello 6 HUD style was removed on 2026-12-17).
- `HudUx` is for elements that were written against `UxRender` (and the simpler `RenderUtil` ones): the same call names
  and argument order, so the layout code did not change. Draw inside `HudUx.frame(() -> ...)`, after any GL move or
  scale of the element; measuring works outside it. Line heights are still the old fonts', so rows do not move. Its
  surfaces carry the two looks: `panel` (white card / frosted glass), `glass` (flat dark / blurred glass), `darkCard`
  and `floatingPanel` (the old notification boxes / glass card). `JelloHudElement` opens the frame for its subclasses.
- `compat/gl`: `SigmaFrame.graphics()/flush()/transform()` and `GuiBridge.view(textureId)` are the only additions.
  They go when the last old drawing does.

## The UX drawing kit (`gui/impl/jello/ux/UxRender`)

Some 50 files draw with `UxRender`, so the kit itself was moved: its shapes, text and icons are now `HudUx` calls, one
canvas per call (or the surrounding `HudUx.frame`'s). Line heights are still the old fonts'; widths are the UI 6 face's.
`panel` is the white card in Jello 5 and frosted glass in Jello 6. World-pass lines (`worldStrip`) draw on `Ui6World`. A call
under a compat frame keeps its move and uniform scale but **not its rotation** (the UI 6 canvas cannot turn a drawing):
turn the points instead. Its arc has round ends, so a thick slice is `UxRender.sector` (the emote wheel). Likewise only scissor rectangles clip UI 6 drawing:
a stencil mask (`RenderUtil.initStencilBuffer`, the rounded corners of the Baritone cards and the waypoint list) does not.

## How Jello's widget screens draw on UI 6 (`gui/ui6`)

- `GuiUx` is what the widgets in `gui/base/elements`, `gui/impl/jello/buttons` and the ClickGUI draw with: the
  `RenderUtil` calls they used, by the same geometry (window pixels), on a UI 6 canvas. The compat frame's scissor and
  transform are carried over (`SigmaFrame.clip()/transform()`), so scrolling, popups and their scale animations work as
  before. `GuiUx.six()` picks the Jello 6 look.
- Layout, input, animation and saved values are the old widgets' own. Widgets shared with screens that are still to be
  ported (alt manager, settings, keyboard, Baritone) now draw on UI 6 there too.
- Jello 6 in the ClickGUI: frosted `panel` panes with a bold category name, accent pills for modules that are on, a
  rounded settings card and popovers, filled text fields, rounded sliders and scroll thumbs, and a music player with
  rounded corners and covers.
- What still goes through `compat/gl` in the ClickGUI: scissoring, the world blur behind the panels
  (`RenderUtil2.blur`) and the music player's header blur, which is captured from the frame.

## Port order

HUD first (P1-P3), then the ClickGUI (P4), then the rest. Size: S under ~150 lines of old drawing, M to ~600, L more.

### P1. HUD frame and the module stack

| # | Item | Old files | Size |
|---|---|---|---|
| 1 | HUD pass, layout, column stacking (the `yOffset` stack in UI 6 units; old and new members must stack together during the port) | `hud/SigmaHudPass`, `ModuleHudElement`, `HudColumn`, `SigmaHudElement`, `HudBlur`, `event/impl/game/render/EventRender2DOffset` | M |
| 2 | TabGUI | `module/impl/gui/jello/TabGUI`, `tabgui/Class8224` | M |
| 3 | ActiveMods | `module/impl/gui/jello/ActiveMods` | M |
| 4 | KeyStrokes | `module/impl/gui/jello/KeyStrokes` | M |
| 5 | CPS counter | `module/impl/gui/jello/CPSCounter` | S |
| 6 | Compass | `module/impl/gui/jello/Compass` | S |
| 7 | Info HUD with its player model | `module/impl/gui/jello/InfoHUD`, `InfoHudPlayerModel` | M |
| 8 | Server info | `module/impl/gui/jello/ServerInfoHUD` | S |
| 9 | Notifications and toasts | `managers/NotificationManager`, `managers/util/notifs/*` | M |
| 10 | Status pill | `gui/impl/jello/ux/pill/StatusPill` | M |

### P2. HUD elements

| # | Item | Old files | Size |
|---|---|---|---|
| 11 | Armor, Inventory, Potion timers, Player radar, Text | `hud/elements/*` | M |
| 12 | Info elements: Day counter, Direction, Speedometer, Toggle sneak | `module/impl/gui/info/InfoText`, `InfoStyle`, `DayCounter`, `Direction`, `Speedometer`, `ToggleSneak` | S |
| 13 | Look info card and break ring | `module/impl/gui/info/BlockInfoCard`, `BreakRing` | M |
| 14 | Mini inventory, scoreboard restyle, titles restyle | `module/impl/gui/info/MiniInventory`, `ScoreboardRestyle`, `TitlesRestyle`, `Drops` | M |
| 15 | Target card, Danger radar, Durability halo, Spawn-proofing chip | `module/impl/gui/jello/hud/*` | L |
| 16 | PvP boxes (13 modules, one shared element) | `module/impl/gui/pvp/*` | M |
| 17 | PvP combat boxes and Mouse strokes | `module/impl/combat/pvp/PvpHudElement`, `MouseStrokes` | M |
| 18 | Bedwars HUD, Block info | `module/impl/misc/hypixel/BedwarsHudElement`, `module/impl/player/qol/BlockInfoElement` | S |
| 19 | Path progress card (Classic only: the status pill replaces it in Jello) and guide arrow | `pathing/hud/PathProgressElement`, `GuideArrowElement` | S |
| 20 | Block count (BlockFly), Murderer card, TNT countdown label, DVD logo | `module/impl/movement/BlockFly`, `module/impl/misc/Murderer`, `module/impl/combat/pvp/TntCountdown`, `module/impl/render/DVDSimulator` | S |
| 21 | Music HUD: now-playing card, spectrum bars, chat offset; music particles | `managers/MusicManager` (draw handlers only), `module/impl/gui/jello/MusicParticles` | M |
| 22 | Rear-view frame | `module/impl/gui/jello/RearView` (the frame; the view itself is `visuals/RearViewRenderer`) | S |

### P3. HUD editor

| # | Item | Old files | Size |
|---|---|---|---|
| 23 | HUD editor | `hud/editor/HudEditorScreen` | L |

Ported as `hud/editor/Ui6HudEditorScreen` with its `FormatField`: a plain vanilla screen, not a `SigmaScreenHost`, that
draws through `HudUx` in window pixels, the unit of the HUD it edits. The "HUD Editor" keybind still opens the
`HudEditorHolder`, which `GuiManager` swaps for it. Code that asks whether the editor is open calls
`Ui6HudEditorScreen.isOpen()`.

### P4. ClickGUI

| # | Item | Old files | Size |
|---|---|---|---|
| 24 | Category panels and module lists | `gui/impl/jello/ingame/clickgui/ClickGuiScreen`, `panels/ModListView*`, `groups/PanelGroup`, `BlurOverlay` | L |
| 25 | Settings panel and every setting widget (checkbox, slider, mode dropdown, colour picker, key field, text field, string list, registry picker, sub-options) | `clickgui/panels/SettingPanel`, `groups/SettingGroup`, `gui/base/elements/impl/*`, `gui/impl/jello/buttons/*` | L |
| 26 | Profiles / configs | `clickgui/configs/*`, `clickgui/ProfileSwitcher` (shown when there are two or more profiles) | M |
| 27 | Music player inside the ClickGUI | `clickgui/musicplayer/*` | L |
| 28 | Brain freeze snow and the Bird group | `clickgui/BrainFreezeOverlay`, `groups/BirdGroup` (used only by the Bird game, row 46) | S |

### P5. In-game screens

| # | Item | Old files | Size |
|---|---|---|---|
| 29 | Keybind manager. **Ported**; in Jello 6 a bound key takes the accent | `gui/impl/jello/ingame/KeyboardScreen`, `buttons/keybind/*` | L |
| 30 | Spotlight. **Ported** (2026-12-15, moved to the j6-spotlight lane): `ux/spotlight/ui6/Ui6SpotlightScreen` + `SpotlightPainter`; the old classes stay, unused. It draws in window pixels (`density()`), so it keeps the old size at every resolution and GUI scale, unlike the other ported screens (open point 1) | `gui/impl/jello/ingame/SpotlightScreen`, `buttons/SpotlightDialog` | L |
| 31 | Now Playing. **Ported**; a frosted card and a rounded cover in Jello 6 | `gui/impl/jello/ux/music/NowPlayingScreen` | M |
| 32 | Empty states (the welcome tour moved to the welcome lane: `welcome/*` on UI 6; the 5.x tour is deleted). **Ported**: the whole kit converted in place | `gui/impl/jello/ux/tour/EmptyState`, `ux/UxRender` | S |
| 33 | Container overlays: Shulker info, chest-contents cards, container search bar, item highlight, held-item preview, preview tooltips. **Ported** in place | `module/impl/gui/jello/ShulkerInfo`, `containersearch/ChestCard`, `SearchBar`, `preview/ItemHighlightRenderer`, `HeldPreviewHud`, `JelloTooltip`, `PreviewPanel` | L |
| 34 | Peek screen and `.inventory` equipment screen. **Ported** in place | `preview/PeekScreen`, `command/impl/EquipmentScreen` | M |

### P6. Menus

| # | Item | Old files | Size |
|---|---|---|---|
| 35 | Main menu and changelog. **Ported** in place; in Jello 6 the accent glows behind the button under the pointer | `gui/impl/jello/mainmenu/*`, `gui/base/elements/impl/FloatingBubble` | L |
| 36 | Alt manager. **Ported** in place | `gui/impl/jello/altmanager/*`, `gui/base/elements/impl/altmanager/*` | L |
| 37 | Jello Multiplayer. **Ported** in place | `gui/impl/jello/multiplayer/*` | L |
| 38 | Jello Settings (with Visuals and Performance pages). **Ported** in place | `gui/impl/jello/settings/*` | L |
| 39 | Loading screen, mode switch screen, placeholder screen. **Ported** in place; in Jello 6 the loading bar is a thin accent bar with a glow | `gui/combined/impl/LoadingScreen`, `SwitchScreen`, `gui/host/PlaceholderScreen` | M |

The P6 screens stay the old widget trees (layout, input, animation and saved values), drawing through `GuiUx`. The
loading screen draws before the resource reload ends, so UI 6's shaders are now compiled with the compat ones at startup
(`compat/pipeline/SigmaPipelines.preloadForStartup`); without that, its first draw would fail and UI 6 would stay off
for the session. Classic's alt rows keep their pixel font, and `gui/base/elements/impl/button/types/AltManagerButton` is Classic's alone.

### P7. Feature screens

| # | Item | Old files | Size |
|---|---|---|---|
| 40 | Card-screen kit shared by the next rows. **Ported** in place; in Jello 6 the card takes the glass radius over the popover shadow | `gui/impl/jello/baritone/common/*` (also used by Quickplay, Stats, Schematics and studio's old replay screens) | M |
| 41 | Baritone hub, Goto, Mine, settings, chains. **Ported** in place (chains already drew with the UX kit) | `gui/impl/jello/baritone/{hub,target,mine,settings,chain}` | L |
| 42 | Schematics, Stats, Quickplay. **Ported** in place (Stats already drew with the UX kit) | `gui/impl/jello/{schematic,stats,hypixel}` | L |
| 43 | Screenshots manager. **Ported** in place | `gui/impl/jello/screenshots/ScreenshotsScreen` | L |
| 44 | Skins. **Ported** in place; the player preview stays a vanilla model drawn through `GuiBridge` | `gui/impl/jello/skins/*` | L |
| 45 | Credits. **Ported** in place | `gui/impl/jello/ingame/options/CreditsScreen` | S |
| 46 | Snake and Bird mini-games. **Ported** in place | `gui/impl/jello/ingame/SnakeGameScreen`, `BirdGameScreen`, `buttons/snake/*` | M |

The card's children were clipped by a stencil mask, which UI 6 drawing does not see; they are now clipped by a scissor
rectangle, so a row in a corner of a card would show square corners there.

Item icons: in Jello 5 every ported icon (screens, HUD, world labels) asks `Ui6Canvas.item` for the flat light the old
renderer used; Jello 6 keeps vanilla's shading.

### P8. Counted in by "everything renders through UI 6"

Not drawn by the old renderer, so left out at first. They come last.

| # | Item | Files | Size |
|---|---|---|---|
| 47 | Jello's additions to vanilla screens: pause-menu buttons, AutoReconnect on the disconnect screen, ViaVersion slider, lock-slot icon, tooltip previews | `gui/impl/jello/via`, `visuals/TooltipPreviews` and the pause, disconnect and lock-slot hooks | M |
| 48 | World-space labels and overlays: NameTags, ESP tags, `EntityOwner`, tracers, block and box overlays, spawn-proofing marks (needs a world-space canvas in the engine) | `module/impl/render/*` | L |

**Done: rows 47 and 48.**

- **47.** Jello's own widgets on vanilla screens stay vanilla widgets (input, focus, narration) with a UI 6 face
  (`gui/ui6/vanilla`): `JelloButton` (the pause menu's Jello Options, Wardrobe and Screenshots; AutoReconnect's
  Reconnect), `JelloLabel` and the Via version slider. Jello 5 and Classic draw vanilla's sprites, which is how these
  looked; Jello 6 draws dark glass pills. The lock icon (Legit mode only) and the tooltip preview panels draw on UI 6 in
  both styles (Jello 5: the same flat fills). The map preview is vanilla's map and did not change.
- **48, labels.** NameTags, the ItemESP and EntityOwner tags and the LogoutSpots names draw on UI 6 in screen space
  (`gui/ui6/world/WorldLabels`). `EventRenderWorldLabels` is posted from a mixin at the start of the HUD, so the labels
  lie under every HUD layer and stay with F1, as the world-pass billboards did. The projection is made from the frame's
  camera (view bobbing included, hurt tilt not).
  Being HUD, they now lie over the 3D boxes and lines, where a box drawn after a tag used to tint it.
- **The soft shadow** (all phases). The old renderer's side strips faded to half strength at both ends; the UI 6 copy
  was uniform until P8, which made the corners look cut out. `HudLook.edge` draws the old ramp, for the shadow and for
  the strips used alone (panel footers, pressed tiles). Earlier phases' Jello 5 shots predate this.
- **48, geometry.** Everything the modules draw in the world is on the engine's world canvas (`ui6.gfx.Ui6World`,
  UI_ENGINE.md 5.6): box and area highlights, the chest, item, logout-spot and totem-ghost ESPs, tracers, chunk
  borders, skeletons, projectile paths, click-TP, noteblock lines, the route and breadcrumb strips, the Sims plumbob, the
  KillAura ring, the beacon beams and the spawn-proofing marks (the engine lane moved the Shadow and Box Outline ESPs).
  Widths, alphas and depth testing are the old ones, and it looks the same in both styles. The canvas draws both sides of
  a triangle, so `worldrender/WorldShapes` leaves out the back faces the old pass culled, and holds the boxes drawn
  under a transform. Box faces that lie on block faces need care under a depth test: the old pass lost it there, the
  canvas wins it, so HoleESP and LightOverlay move those faces out of sight. `render/jello/Waypoints.onRender3D` still
  has old-renderer code, but nothing calls it (Atlas draws those markers).
- Jello Studio's pause button (studio's `StudioEntry`, a vanilla button) used to lie under Screenshots; it now sits below
  it, at (6, 30), and is a `JelloButton` like its neighbours.
- Not this lane's: the Waypoints marker labels (atlas-hud), the death screen's
  "Go back" button (waypoints).

## Baseline scenes (old renderer)

One capture scenario per group in `tests/visual/scenarios/`, for shooting the same scene again after a port
(1920x1080, GUI scale 2). The extra commands they use are in `debug/capture/PortCommands`.

| Scenario | Rows |
|---|---|
| `ui6port-hud.txt` | 1-4, 6-10 |
| `ui6port-elements.txt` | 11-14 |
| `ui6port-cards.txt` | 15 |
| `ui6port-legit.txt` | 5, 16-18, 19 (guide arrow), 20 (TNT countdown) |
| `ui6port-misc.txt` | 20-22 |
| `ui6port-editor.txt` | 23 |
| `ui6port-clickgui.txt` | 24-27, 28 (snow) |
| `ui6port-screens.txt` | screens that share the widgets or the kit (Classic, Baritone, schematics, skins, multiplayer, settings) |
| `ui6port-p5.txt` | 29, 31, 32 |
| `ui6port-p6.txt` | 35-39 (with `tests/visual/fixtures/status_server.py` for the two online server cards) |
| `ui6port-p7.txt` | 40-46 (`fixture shots`, `schematics` and `skins` make the files the lists show) |
| `ui6port-p8.txt` | 47 (pause menu, disconnect screen), 48 (labels) |
| `ui6port-p8b.txt` | 47 (lock icon, tooltip previews, Via slider with a stand-in ViaFabricPlus; Jello Legit mode) |
| `ui6port-world.txt` | 48 (geometry); modules a live server feeds get a stand-in (`esp ...`) |
| `ui6port-world-ore.txt` | 48 (OreSim, which needs a generated world) |
| `ui6port-world-legit.txt` | 48 (Chunk Borders, Legit mode only) |
| `ui6port-kit.txt` | later rows' screens that draw with the kit: Stats, screenshots, Quickplay, wardrobe, emote wheel, Maps |

Rows 33 and 34 are shot by the preview check (`preview/dev/PreviewDevCheck`, env `SIGMA_PREVIEW_TEST`), which saves its
pictures to `SIGMA_PREVIEW_TEST_OUT`.

The music HUD and the Murderer card are filled with fixed test values (no server or network). The sky behind each
shot is the harness backdrop. Clock, FPS, memory and playtime readouts differ from run to run.

## Not ported by this lane

**Owned by other sessions**

| Item | Owner |
|---|---|
| Jello options screen (`options/JelloOptions*`, `buttons/JelloOptionsButton`), watermark, coordinates | j6-ui-engine |
| Maps (`MapsScreen`, `panels/*`, `ux/maps/*`, `base/elements/impl/maps/*`, `options/Waypoint*`), MiniMap (`module/impl/gui/jello/MiniMap`, `minimap/*`), in-world waypoint markers (`module/impl/render/jello/Waypoints`, `render/beacons/BeaconHud`) | atlas-map, atlas-hud |
| Replay screens and replay HUD (`gui/impl/jello/replay/*`, `module/impl/misc/replay/ReplayHud`) | studio |
| Wardrobe, emote wheel, cosmetics, friends | network-client |

**Vanilla elements Jello only adjusts** (crosshair, boss bar, scoreboard and title tweaks in `render/tweaks`):
Minecraft draws them, so there is no Jello screen to port.

**Not Jello:** the Classic screens (`gui/impl/classic/*`, `module/impl/gui/classic/*`). Classic is not offered on the
switch screen.

**Dev only:** `GalleryScreen`, `CompatTestScreen`, the `dev/` harnesses.

## What the engine needs (for j6-ui-engine)

Checked against `ui6` at `446fc000`, which has rounded rects, circles, rings, lines, shadows, images, glass, text,
`card` and `button`.

| Need | First used by |
|---|---|
| Item icons with count and durability placed by logical rect (bridge to vanilla item drawing), and clipped with the canvas | P1 (Info HUD), P2 |
| Player / entity model in a logical rect | P1 (Info HUD), skins, equipment screen |
| Arcs and gradient fills | P2 (radar, halo, target card, break ring) |
| Blurred glow around text and images (the old `shadowPNG` look) | done (`glow`, `textGlow`) |
| Scroll container: clip, wheel, momentum, rounded-corner clip mask | P4 |
| World-space canvas (labels, lines and boxes placed in the 3D world) | done (`Ui6World`; labels are `gui/ui6/world`) |
| Text field (caret, selection, paste, IME) | done (`Ui6TextField`); Jello 5's underlined look is `hud/editor/FormatField` |
| Drag and drag capture, right click, wheel in `Ui6Input` | done; no middle click (the HUD editor reads the screen's clicks itself) |
| Per-corner radii | P4 does without: a clipped part of one rounded box (`GuiUx.slice`) |
| Blur of already-drawn UI, and a menu backdrop for screens with no world | P4, P6 |
| Rotation transform | compass-style widgets (P4 turns the spinner and dropdown chevron by computing their points) |

## Open points

1. **Scale.** The ported HUD draws in window pixels, like the old one, so it looks the same at every GUI scale. The
   engine's watermark, coordinates line and in-game toasts do the same (`Ui6Hud.density()`). Screens follow `Ui6Scale`: at an explicit GUI scale of 3 or
   4 a ported screen is larger than today's.
2. **Skins** (row 44) may count as cosmetics (network-client). Ported here; tell ui6-port if they should not have been.
3. **Guide arrow.** The old renderer showed only the distance: the arrow's triangles were wound the way the compat
   layer culls (`pathing/hud/GuideArrowElement`). The port draws the arrow, so this one does not match the baseline.
4. **Item counts and durability** keep the elements' own drawing: the icon is given to the canvas as an undamaged copy
   without a count, so vanilla's bar does not sit under Jello's.
5. **A click in the HUD editor only selects.** The old editor snapped an element on any press, so a plain click could
   move it a few pixels, and pinned a stack member where it stood (the ones below then moved up into its place). A press
   now has to move more than 3 px before it drags.
