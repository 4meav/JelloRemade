# Lane UX patches

Lane UX only writes in `gui/impl/jello/ux/`. These patches change other lanes' files. Apply them with `git apply docs/ux-patches/NN-*.patch` from the repo root, in number order. All four were verified together in game on 2026-12-11.

## 01-laneA-keymanager-ctrl-chord-command-palette.patch (owner: lane A)

**Files:** `KeyManager`, `mixin/core/KeyboardInputMixin`.

- **Ctrl chords.** A bind key may be written `"ctrl+<key name>"`. `KeyManager.dispatchPress(keyName, ctrl)` runs the chord's binds when Ctrl is held and the chord has binds. Otherwise it runs the plain key's binds, so Space still jumps.
- **Mixin.** The mixin passes `event.hasControlDown()`. In 26.3 that tests the SDL modifier bits `0xC0`.
- **Default bind.** Screen "Command Palette" gets the default `ctrl+key.keyboard.space`. Older configs get it once, through the same "mentioned/explicit unbound entry" rule the Baritone Hub default uses.
- **Screen registration.** Lane UX registers the screen name itself through `GuiManager.registerReplacement` from `UxRuntime`, so no GuiManager change is needed.
- **Optional retarget.** The old "Spotlight" holder (`SpotlightHolder` / `SpotlightScreen`) is untouched. Lane A may retarget or retire it.

## 02-integrator-fabric-mod-json-ux-entrypoint.patch (owner: integrator)

**File:** `fabric.mod.json`.

Adds the client entrypoint `com.mentalfrostbyte.jello.gui.impl.jello.ux.UxClient`. It registers the client tick, which drives the pill, the tour, palette registration and the route overlay. It also registers the chat-screen mouse hooks that make the pill clickable while chat is open. No mixins are needed, so there is no `sigma.ux.mixins.json`.

## 03-W2-maps-uxmapframe.patch (owner: W2)

**Files:** `MapPanel`, `MapsScreen`.

- **MapPanel** builds `ux.maps.UxMapFrame` instead of `MapFrame`. It is a subclass, and it keeps MapFrame's public fields (`chunkPos`, `field20649/50/51`, `selected`) in step every frame. So W2's right-click menu, `focus()` anchoring and list selection keep working.
- **What UxMapFrame adds:**
  - inertial drag
  - smooth zoom at the cursor
  - a spring "fly to" for `focus` and recenter
  - vector pins that scale with zoom
  - a callout card with distance, ETA, Go/Stop and "⋯"
  - zoom and recenter buttons
  - cursor coordinates
  - the Baritone route
- **MapsScreen** points the card's "⋯" at its own `openEditor`.
- **What it replaces in MapFrame:**
  - the hidden `Zoom` buttons
  - the PNG pins
  - the centre-coordinates label to the left of the frame, which becomes a cursor-coordinates chip inside the map
- **Unchanged:** W2's sidebar search and All/Overworld/Nether/End chips are used as they are.

## 04-MU-musicmanager-queue-getters.patch (owner: lane MU)

**Files:** `MusicManager`, `ux/music/MusicManagerSource`.

- **MusicManager** gets read access to the queue: `getQueue()` (a copy), `getQueueIndex()` and `playQueueIndex(int)`.
- **MusicManagerSource** uses them for Now Playing's Up Next, wrapping round when repeat is set to all, and for click-to-play.
- **Without the patch,** Up Next shows its empty state. Artwork (`getSongThumbnail()`), seek, next/previous, repeat and volume already work against main.

## Wanted from W1 (no patch)

**Planned path for the route overlay.** Please expose `PathingService.currentPath()`, returning `List<BlockPos>` with the remaining path nodes in order, or null. Install it with `RouteOverlay.install(() -> PathingService.get().currentPath())`. Until then the route is the straight line to the goal: dashed on the map, and only the first 48 blocks in the world.

**Arrival events.** `onSessionFinished` should fire PATHING → ARRIVED → IDLE. In game the listener only ever saw PATHING → IDLE on arrival. The pill now infers arrival from the player being within 4 blocks of the last goal.

**Map tiles.** `W2Services.mapTile` is still a TODO(W1) stub. UxMapFrame draws W1's tiles when they arrive, and a soft chunk grid until then.
