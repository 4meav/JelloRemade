# Mods bundled with Jello

Jello ships the four performance mods below as separate jars next to its own jar (`build/libs/mods/`, listed in `bundled-mods.json`). (The Visuals page's mods, Continuity, Entity Texture Features, Nuit and Nuit Interop, Baritone, and ViaFabricPlus (GPL-3.0-or-later, `GPL-3.0.txt`) are shipped the same way; their licences are next to this file.) Each jar is **unmodified**, exactly as its authors published it on Modrinth. The launcher chooses which of them are loaded.
- Jello does not change, shade, rename or rebuild any of them.
- They are ordinary jars: you can replace one with another build of the same mod.
- They are listed in Jello Settings › Performance. That page drives each mod's own config switches where the mod has them.

| Mod | Version | Authors | Licence (full text here) | Source of this exact version |
|---|---|---|---|---|
| Sodium | 0.9.4+mc26.3 | JellySquid (jellysquid3), with IMS212, bytzo, PepperCode1 and other contributors | PolyForm Shield 1.0.0 (`sodium-PolyForm-Shield-1.0.0.md`), <https://polyformproject.org/licenses/shield/1.0.0> | <https://github.com/CaffeineMC/sodium/tree/mc26.3-0.9.4> |
| Lithium | 0.26.6+mc26.3 | JellySquid, 2No2Name | LGPL-3.0-only (`lithium-LGPL-3.0.txt`, with `GPL-3.0.txt`) | <https://github.com/CaffeineMC/lithium/tree/mc26.3-0.26.6> |
| FerriteCore | 9.0.0 (Fabric) | malte0811 | MIT (`ferritecore-MIT.txt`) | <https://github.com/malte0811/FerriteCore/tree/build-9.0.0> |
| ImmediatelyFast | 1.17.1+26.3 (Fabric) | RK_01 | LGPL-3.0-or-later (`immediatelyfast-LGPL-3.0.txt`, with `GPL-3.0.txt`) | <https://github.com/RaphiMC/ImmediatelyFast/tree/v1.17.1> |

Downloads: Modrinth, projects `AANobbMI` (Sodium), `gvQqBUqZ` (Lithium), `uXXizFIs` (FerriteCore) and `5ZwdcRci` (ImmediatelyFast). Each file was checked against Modrinth's SHA-512.

## Sodium
- Sodium is made by JellySquid and its contributors (CaffeineMC), and it stays Sodium: this is their mod, unmodified, under its own name and licence.
- Jello is not a replacement for Sodium or an alternative to it. Jello only bundles it.
- Sodium's licence (PolyForm Shield 1.0.0) is in `sodium-PolyForm-Shield-1.0.0.md`. Get Sodium itself from <https://modrinth.com/mod/sodium>.

## Lithium and ImmediatelyFast (LGPL-3.0)
- You may swap in any other build of these libraries: use it in place of the shipped jar.
- The corresponding source of each bundled version is at the links above.

## Changed settings
- Jello turns off one Lithium option, `mixin.entity.collisions.movement`, through Lithium's supported `lithium:options` override in Jello's `fabric.mod.json`. Jello's movement modules need vanilla's block-collision lookup, which that option replaces.
- Lithium itself is not modified.
