# Atlas dumps

These are the Slick font atlases and Sigma textures exactly as the old client uploads them
(`glTexImage2D` input, RGBA), together with each font's glyph table. They were written by
`capture/atlas-dump.sh`, which loads `Resources` and `ResourceRegistry` headlessly.

- `jdk17/`: Eclipse Adoptium 17.0.11, Windows 11. Contains `index.json` plus all 130 textures
  and 30 font atlases. This is the reference: the old client runs on JDK 17.
- `jdk25/`: Eclipse Adoptium 25.0.5.1. Contains `index.json` plus the 30 font atlases.
  Textures are identical to JDK 17, so they are not repeated.

`index.json` → `fonts[]` gives, per font, the `field` (for example `Resources.regular20`),
the `awtFont`, the size and antiAlias setting, `fontHeight`, the atlas file and its sha256, and
`glyphs`. Each glyph is `[char, width, actualWidth, height, storedX, storedY]`, for chars 0..255.

## JDK drift (2026-12-11)

`python -I tests/visual/atlas_diff.py <dumpA> <dumpB>`

| Compared with Adoptium 17.0.11 | Result |
|---|---|
| Amazon Corretto 17 | byte-identical (textures, atlases, glyph tables) |
| BellSoft Liberica 21 | byte-identical |
| Adoptium 25.0.5.1 | all 30 font atlases differ; the 130 image textures are identical |

These are the JDK 25 differences:

- **Glyph widths.** Control and format chars 11, 12, 133 and 173 (soft hyphen) get width 1
  instead of their JDK 17 width. Every later glyph is therefore packed at a different
  `storedX`/`storedY`. As a result, every atlas byte layout and glyph table differs, even
  though the printable ASCII metrics are the same.
- **Glyph bitmaps.** 326 of the 7680 glyph bitmaps differ.
  - Nearly all are Latin-1 letters with accents (most often `Ã Ñ Õ ã ñ õ`, in every font).
  - A few ASCII glyphs differ (`G` in DefaultClientFont; `i` and `j` in JelloLightFont12 and
    bold16). These are probably neighbour bleed at the new packing positions.
- **Edge clipping.** 12 glyphs in the 40/50 px fonts land across the atlas edge at their new
  positions.
- **Headless vs in-client.** A headless dump and an in-client dump on the same JDK are
  byte-identical.

**Consequence for the new client (MC 26.3, JDK 25).** It cannot rebuild the Slick atlases from
the TTFs at runtime and still match the old client exactly. To match, it has to use the JDK 17
atlases and glyph tables from `jdk17/`, or an equivalent build-time bake on JDK 17/21.
