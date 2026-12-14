# Vendored libraries (lane W1)

## Baritone 1.20.0 (Fabric, API build)

| File | What |
|---|---|
| `baritone-api-fabric-1.20.0.jar` | Official release asset, **unmodified**. Mod id `baritone`, `depends: minecraft ~26.3, fabricloader >=0.19.5`. `baritone.api.*` is unobfuscated; internals are ProGuard-obfuscated. Nests `nether-pathfinder-1.6.jar`. |
| `baritone-api-fabric-1.20.0.jar.sha256` | SHA-256 of the jar. `gradlew verifyVendoredLibs` (runs before `compileJava`) fails the build on a mismatch. |
| `baritone-1.20.0-checksums.txt` | The release's own `checksums.txt` (SHA-1 per asset), kept for provenance. |
| `licenses/baritone-LGPL-3.0.txt` | Baritone's `LICENSE` at tag v1.20.0 (LGPL-3.0). |
| `licenses/GPL-3.0.txt` | GPL-3.0 text from gnu.org (the LGPL incorporates it, so both ship). |

- **Source:** <https://github.com/cabaletta/baritone/releases/tag/v1.20.0> (published 2026-09-23, "For Minecraft 26.3").
- **Download URL:** <https://github.com/cabaletta/baritone/releases/download/v1.20.0/baritone-api-fabric-1.20.0.jar>
- **Size:** 4,821,430 bytes.
- **SHA-256:** `49adfc063cfbfd0b6f08e9d814359807baa2d1768c0d39d6c5968268547cbca6` (matches GitHub's asset digest).
- **SHA-1:** `8c0de04b371a466f7c6808119ea18f5554653fb6` (matches the release `checksums.txt`).
- **Downloaded:** 2026-12-11, with the user's approval.

### How it is used
- `compileOnly` + `include` (Fabric jar-in-jar, nested under `META-INF/jars/`), plus `localRuntime` so `runClient` loads it. `gradlew runClient -PnoBaritone` runs without it to test the fallback.
- Every `baritone.*` import lives in `com.mentalfrostbyte.jello.pathing.baritone`, which is class-loaded only after a runtime probe passes.
- Nested mods load `IF_POSSIBLE`: on a Minecraft version Baritone doesn't support, the nested jar is skipped quietly and Sigma uses `FallbackPathing`. A `baritone` jar the user puts in `mods/` wins over ours (root mods first), which keeps the library replaceable.

### LGPL-3.0 obligations for releases (MIGRATION_PLAN D10, research 07 §C.5.1)
1. Ship this jar **unmodified** as a separate nested jar. Never shade, relocate or edit it, including its `fabric.mod.json`.
2. Put a prominent notice that Sigma uses Baritone under LGPL-3.0, plus `licenses/baritone-LGPL-3.0.txt` and `licenses/GPL-3.0.txt`, into the release jar (`META-INF/licenses/`) and on the download page.
3. If the credits screen shows copyright notices, include Baritone's.
4. Publish the corresponding source next to each release: the v1.20.0 tag's source archive (`baritone-1.20.0-sources.zip`), not only a link. Rebuild instructions: the reproducible Docker build in Baritone's `SETUP.md`.

## Downloads approved by the user, 2026-12-11 ~03:30
Each jar was checked against its source's published SHA-512 at download time. `verifyVendoredLibs` re-checks the `.sha256` files on every build.

| File | Source | Use | Shipped? |
|---|---|---|---|
| `sodium-fabric-0.9.4+mc26.3.jar` (1,918,734 B) | Modrinth, project `AANobbMI`, version `WpLMZKBh` | `compileOnly` for lane A's `@Pseudo` Sodium XRay hook; `-PwithSodium` adds it to `runClient` | No |
| `dev/ViaFabricPlus-5.1.4.jar` (10,420,655 B) | Modrinth, project `rIC2XJV4`, version `SEqOLZ4C` | `-PwithVia` adds it to `runClient` to test the reflective Via integration | No |
| `net.raphimc:MinecraftAuth:5.0.2` + `net.lenni0451.commons:{httpclient,gson}:1.9.2` | Maven Central (resolved by Gradle, not vendored) | Microsoft login in the alt manager (lane C2) | Yes, nested via `include` (LGPL-3.0 / MIT) |

## OptiFine-style visuals mods (lane M3), approved 2026-12-13
Bundling approved by the integrator; the download approved by the user in M3's session. Each jar was checked against Modrinth's published SHA-512 at download; `verifyVendoredLibs` re-checks the `.sha256` files on every build. All four are **shipped unmodified**, nested jar-in-jar (`include`), and `localRuntime` so `runClient` has them (`-PnoVisualsMods` runs without). A copy the player puts in `mods/` wins over the nested one (root mods first). The Visuals page in Jello Settings drives their own config files (`com.mentalfrostbyte.jello.optivisuals.VisualsMods`); on the first start with a bundled copy their features are turned off once, as vanilla looks.

| File | Size | Licence | Modrinth (project / version) | Source of this exact version |
|---|---|---|---|---|
| `continuity-3.0.1+26.3.jar` | 1,002,033 B | LGPL-3.0-only (`licenses/continuity-LGPL-3.0.txt`, the jar's own `LICENSE_continuity`) | `1IjD5062` / `Jt2sCWTQ` | <https://github.com/PepperCode1/Continuity/tree/fe34da420aa188c92a5d3e325b12742d56c88474> (branch `26.3/dev`, "Port to 26.3"; there is no tag for this version) |
| `entity_texture_features-7.2.9-26.3-fabric.jar` | 808,641 B | LGPL-3.0 (`licenses/entity_texture_features-LGPL-3.0.txt`, the repo's LICENSE at `v7.2.9`; the jar has none) | `BVzZfTc1` / `vkh5x5qi` | <https://github.com/Traben-0/Entity_Texture_Features/tree/v7.2.9> |
| `nuit-fabric-1.0.0+mc26.3.jar` | 797,705 B | MIT (`licenses/nuit-MIT.txt`, the repo's LICENSE at the tag) | `YBz7DOs8` / `HWRWbb4u` | <https://github.com/FlashyReese/nuit/tree/mc26.3-1.0.0> |
| `nuit-interop-fabric-1.0.0+mc26.3.jar` | 771,911 B | MIT (`licenses/nuit-interop-MIT.txt`) | `HpdHOPOp` / `Dda2CG1t` | <https://github.com/FlashyReese/nuit-interop/tree/mc26.3-1.0.0> |

- **LGPL-3.0 (Continuity, ETF), as for Baritone above:** ship the jars unmodified as separate nested jars (never shade or edit them); keep the licence texts plus `licenses/GPL-3.0.txt` in `META-INF/licenses/`; publish the corresponding source (the commit/tag above, as an archive) next to each release.
- **Not bundled:** CIT Resewn (Continuation is a beta fork) and Polytone (its licence forbids it). The page drives a CIT Resewn the player installed (`citresewn`) and shows "Using Polytone" when Polytone is there; otherwise both say "Needs ... / install it yourself".
