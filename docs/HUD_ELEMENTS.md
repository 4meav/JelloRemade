# Jello HUD elements (lane M4, 2026-12-13)

New HUD elements in the Jello style. The user approved three from the integrator's mockups
(`SigmaRemade-progress/integrator/hud-mockups/sheet.png`, tiles 1b, 3 and 6), then the spawn-proofing view
(`sheet2.png`, tile 19). Each is a module, off by default (the three HUD elements in the Gui category, the spawn-proofing
view in Render). Its element registers with M6's `HudRegistry`, so the HUD editor can move, hide and layer it. The code is in
`module/impl/gui/jello/hud/`.

| Element | Module | Element id | Default place | Mode |
|---|---|---|---|---|
| Danger Radar (corner disc) | `DangerRadar` | `jello.danger-radar` | bottom right | Jello only, **not Legit-safe** |
| Target card | `TargetCard` | `jello.target-card` | under the crosshair | Jello and Legit (Legit-safe) |
| Durability halo | `DurabilityHalo` | `jello.durability-halo` | left of the hotbar | Jello and Legit (Legit-safe) |
| Spawn-proofing view | `SpawnProofing` | `jello.spawn-proofing` (the chip) | in the world, chip above the hotbar | Jello and Legit (Legit-safe) |
| Crystal HUD (crystals, obsidian, totems, target, crystal modules) | `AutoCrystal` ("Crystal HUD") | `jello.crystal-hud` | top left, under the watermark | Jello only, **not Legit-safe** |
| Allowed-here tag ("Surround · allowed on ...") | `Surround` | `jello.legit-allowed` | top centre | Legit only, while an allowed Jello-only module runs |
| Portal Linker card (where a nether portal leads, which of your portals catches you, Atlas mini map; board 03, beta 5) | `PortalLinker` | `jello.portal-linker` | under the crosshair, while you stand in or near a portal | Jello and Legit (Legit-safe, server-rules G2) |

## Family rules

These come from ActiveMods, the watermark, TabGUI, the Compass, the UX status pill and the M6 toasts.

- **Type and surfaces.**
  - JelloLight text.
  - Glass (a dark translucent disc) for live information. White cards with a soft shadow (`UxRender.panel`) for things
    you inspect.
  - White text over the world sits on the Jello glow (`shadowPNG`, as ActiveMods and the Compass use).
- **Motion.**
  - Every fade, fill, number and move runs on the shared springs (`ux.Spring`).
  - Nothing blinks. An urgent thing has a slow red pulse, a smooth sine.
- **Calm until it matters.**
  - Each element fades in when it has something to show and fades out a moment after it stops (the card after 2 s).
  - A turned-on element with nothing to show draws nothing, unless its "Always Show" is on.
  - The HUD editor always shows a preview with sample data.
- **Colour.**
  - White, with grey for players.
  - Orange and red only for danger. Red is urgent: a fusing creeper, a projectile on its way, low health, under 15 %
    durability. Orange is hostile or soon: hostile mobs, lava, drops, under 30 % durability.
  - The card's health bar runs green, orange, red.
- **Drawing.**
  - Everything goes through `UxRender` (anti-aliased discs, arcs, glows, lines and text) inside M6's HUD pass.
  - The card's head is the entity's own model, drawn through the shared bridge (`GuiBridge.drawEntityState`) and
    clipped to its tile.
  - No raw GL.
- **Scale.**
  - Elements draw in design units multiplied by `JelloHud.scale()`, the one place F2's Jello UI scale plugs in. It is
    1 until that lands.
  - `size()` reports the scaled size, so the editor box always matches.
  - An element can also shrink itself where its full size does not fit (`fit()`, 1 by default). The halo does.
- **On screen.** Every element draws wholly inside the window. M6's HUD pass places elements without a bounds check
  (the editor's drag does clamp), so a placement made in a larger window would hang off the edge of a smaller one.
  `JelloHudElement` moves the drawing back inside. It reads M6's `HudLayoutStore` for that, read-only.
- **Defaults.**
  - All off.
  - The 1.16 static shots do not change: no module is on, and lane V's capture filter keeps the ClickGUI and TabGUI
    rows to the 1.16 ones.

## Danger Radar (Jello only)

**What it is.** A small top-down disc of dark glass, 140 units across. By default it sits in the bottom-right corner,
above the potion effects.

**What it shows.**
- **The disc.** Two faint range rings, a faint cross, and your white arrow in the middle.
- **Threats** are dots where they are:
  - red with a slow pulse for urgent ones: a fusing creeper (the pulse quickens as it swells), or an arrow, trident,
    fireball or shulker bullet whose path passes you;
  - orange for hostile mobs (neutral ones such as endermen only once they come for you);
  - grey for players (never FriendManager's friends, never invisible ones);
  - orange diamonds for lava next to you or on your path, and for drops of 5 or more blocks (or the void) on your path.
- **Brightness.** A dot is brighter the closer it is. Distance is on a square-root scale, so near threats get the room.
- **Low health** (4 hearts or less) is a soft red inner glow; under about 2 hearts it breathes slowly.
- **The legend.** It names the nearest three ("Creeper 3 m") beside the disc, on the side away from the screen edge.

**Settings.**
- Range: 32 blocks by default, 8 to 96.
- One switch per threat type: Mobs, Creepers, Players, Projectiles, Lava, Drops, Low Health.
- Legend (on).
- Rotate With View (on: where you look is up; off: north is up and the arrow turns).
- Always Show (off).

**When it shows.** It fades out when nothing is in range and your health is fine, unless Always Show is on.

**Not Legit-safe.** It shows mobs and players through walls.

**For chain triggers (CR-M4-3).** `DangerRadar.currentThreats()` and `currentThreat(type)` expose the scan.

## Target card (Legit-safe)

**What it is.** A white card under the crosshair, 336 × 74 units.

**What it shows.**
- On the left, the head of the player or mob you look at, turned three-quarters, in a light rounded tile.
- On the right:
  - the name, and the distance ("6.2 m");
  - a health bar that runs green, orange, red;
  - a row with "14 / 20 ♥", "Armour 15" and the held item's name.
- Numbers tween on springs. A card that opens fresh starts on the new numbers.

**When it shows.**
- It appears when you look at a player or a mob within your reach plus 3 blocks, not behind a block.
- It fades out 2 s after you look away.
- Settings: Players and Mobs.

**Legit-safe.** It shows only what you are looking at, reads what the client already has, and sends nothing.

The head is a picture-in-picture model, which cannot fade. It joins when the card is nearly opaque and leaves as the
card starts to fade.

## Durability halo (Legit-safe)

**What it is.** A row of thin rings left of the hotbar, 54 units apart. Where the window leaves less room between its
left edge and the hotbar than the row's 270 units, the row shrinks to fit, down to 60 %. At 854x480 (GUI scale 2) it
draws at about 86 %. Below 60 % it keeps that size and is clamped to the window's edge, beside or over the hotbar.

**What it shows.**
- One ring each for helmet, chest, legs, boots and the held item, for slots holding something that wears.
- The percentage left inside, and the name below ("Helmet", or the last word of the item's name, such as "Pickaxe").
- A ring is white normally, orange under the warning level and red under the critical level.

**When it shows.**
- Only while one piece is under the warning level, unless Always Show is on.
- Settings: Warn Below (30 %), Critical Below (15 %), Always Show (off).

**Legit-safe.** It shows only your own gear.

## Spawn-proofing view (Legit-safe)

**What it is.** While you hold a torch or any block that gives light, the floor blocks where hostile mobs can spawn get
a soft orange tint and an outline on their top face. They are drawn in the world, so they follow slopes, steps, cave
floors and the ground under trees, and are hidden behind walls (depth-tested). A glass chip above the hotbar reads
"Holding torch · 23 spawnable blocks nearby".

**What counts as spawnable.** The hostile-mob rule, checked as a zombie:
- the space has block light 0 (with Sky Light on, it is also not lit by daylight right now: sky light minus the
  sky's darkening is 7 or less);
- the floor below takes a spawn (`isValidSpawn`: a sturdy top, so not glass, leaves, bottom slabs or similar);
- the space and the block above it are empty spawn spaces (`isValidEmptySpawnBlock`: no rails, fluids, redstone or
  similar) with no collision (so not carpet: vanilla's last collision check refuses a mob there).

The tint sits on the floor's real top (a path block's 15/16) or on a thin layer lying in the space, such as snow.

**Live.**
- A spot that gets lit fades out over a third of a second.
- Preview (on by default): the spots the held light would light from where you aim dim to 40 %, and the chip adds
  "lights N here". The preview is a flood fill from the aimed spot that loses one level per block and stops at opaque
  blocks.
- Suggest Lights (on by default): up to three soft ghost torches where a light would cover the most remaining spots
  (at least 8 each).
- The view eases out over its last 3 blocks of radius, so there is no hard edge.

**How it scans.**
- A worker thread (one, low priority) scans 16-block sections, six per tick, nearest first, within the radius around you
  and half the radius (at least 8) up and down.
- It re-checks only the sections the client marks dirty: block changes, light updates and chunk arrivals all end in
  `LevelExtractor.setSectionDirty`, which `LevelExtractorSectionDirtyMixin` forwards (with the sections above and below,
  since a spot looks one block down and one up).
- With Sky Light on, sections also re-scan when the sky's darkening changes (dusk and dawn).

**When it shows.** While you hold a light, or always with Always On. It fades in and out.

**Settings.** Radius (16, 4 to 32), Always On (off), Sky Light (off), Preview (on), Suggest Lights (on).

**Legit-safe.** It reads only the blocks and light the client already has, and sends nothing.

## Dropped

The first round had more elements: an Elytra HUD, a light chip, an inventory meter, a day and weather ribbon, and a
crosshair-arc radar style. The user did not pick them. Their code is kept outside the repository, in
`SigmaRemade-progress/m4/hud-wip-dropped/`.
