# Jello HUD elements (lane M4, 2026-12-13)

New HUD elements in the Jello style. The user approved three from the integrator's mockups
(`SigmaRemade-progress/integrator/hud-mockups/sheet.png`, tiles 1b, 3 and 6). Each is a module in the Gui category, off
by default. Its element registers with M6's `HudRegistry`, so the HUD editor can move, hide and layer it. The code is in
`module/impl/gui/jello/hud/`.

| Element | Module | Element id | Default place | Mode |
|---|---|---|---|---|
| Danger Radar (corner disc) | `DangerRadar` | `jello.danger-radar` | bottom right | Jello only, **not Legit-safe** |
| Target card | `TargetCard` | `jello.target-card` | under the crosshair | Jello and Legit (Legit-safe) |
| Durability halo | `DurabilityHalo` | `jello.durability-halo` | left of the hotbar | Jello and Legit (Legit-safe) |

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

**What it is.** A row of thin rings left of the hotbar, 54 units apart.

**What it shows.**
- One ring each for helmet, chest, legs, boots and the held item, for slots holding something that wears.
- The percentage left inside, and the name below ("Helmet", or the last word of the item's name, such as "Pickaxe").
- A ring is white normally, orange under the warning level and red under the critical level.

**When it shows.**
- Only while one piece is under the warning level, unless Always Show is on.
- Settings: Warn Below (30 %), Critical Below (15 %), Always Show (off).

**Legit-safe.** It shows only your own gear.

## Dropped

The first round had more elements: an Elytra HUD, a light chip, an inventory meter, a day and weather ribbon, and a
crosshair-arc radar style. The user did not pick them. Their code is kept outside the repository, in
`SigmaRemade-progress/m4/hud-wip-dropped/`.
