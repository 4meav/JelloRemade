# Add-on jars: pins and licences

The jars themselves are **not in this repository**. Gradle fetches each one from its authors' own release (the `addons` map in `build.gradle`) into its cache, and `gradlew verifyAddonJars` (run before `compileJava` and `bundledMods`) checks it against the SHA-256 in `<file>.sha256` here, so the build gets exactly the bytes listed below. This folder keeps only Jello's own files: those pins, this README, and the licence texts Jello's jar carries in `META-INF/licenses/`. `.gitignore` keeps jars out of `libs/`.

| Mod id | Gradle coordinates (official source) | Fetched from | Pin (`<file>.sha256`) |
|---|---|---|---|
| `baritone` | `cabaletta:baritone-api-fabric:1.20.0` | GitHub release `v1.20.0` of cabaletta/baritone (Ivy repository on `github.com/cabaletta/baritone/releases/download`) | `baritone-api-fabric-1.20.0.jar` |
| `sodium` | `maven.modrinth:AANobbMI:Q5eO2uNw` | Modrinth's Maven, `https://api.modrinth.com/maven` (redirects to the same `cdn.modrinth.com` file the launcher downloads) | `sodium-fabric-0.9.4+mc26.4.jar` |
| `lithium` | `maven.modrinth:gvQqBUqZ:8yeb3Imo` | Modrinth's Maven | `lithium-fabric-0.27.1+mc26.4.jar` |
| `ferritecore` | `maven.modrinth:uXXizFIs:d5ddUdiB` | Modrinth's Maven | `ferritecore-9.0.0-fabric.jar` |
| `immediatelyfast` | `maven.modrinth:5ZwdcRci:VMPIPJjH` | Modrinth's Maven | `ImmediatelyFast-Fabric-1.18.0+26.4.jar` |
| `continuity` | `maven.modrinth:1IjD5062:Jt2sCWTQ` | Modrinth's Maven | `continuity-3.0.1+26.3.jar` |
| `entity_texture_features` | `maven.modrinth:BVzZfTc1:LHoVj4ck` | Modrinth's Maven | `entity_texture_features-7.2.10-26.4-fabric.jar` |
| `nuit` | `maven.modrinth:YBz7DOs8:EIBY5Qn5` | Modrinth's Maven | `nuit-fabric-1.0.0+mc26.4.jar` |
| `nuit_interop` | `maven.modrinth:HpdHOPOp:JdCRaFdB` | Modrinth's Maven | `nuit-interop-fabric-1.0.2+mc26.4.1.jar` |
| `viafabricplus` | `maven.modrinth:rIC2XJV4:SEqOLZ4C` | Modrinth's Maven | `ViaFabricPlus-5.1.4.jar` |
| `viafabric` | `maven.modrinth:YlKdE5VK:wNLPnJK1` | Modrinth's Maven | `ViaFabric-0.4.22+203-26.x.jar` |
| `viaversion` | `maven.modrinth:P1OZGk5p:XHMZp9nz` | Modrinth's Maven | `ViaVersion-5.13.2.jar` |
| `viabackwards` | `maven.modrinth:NpvuJQoq:nNseUa6j` | Modrinth's Maven | `ViaBackwards-5.13.2.jar` |

- A Modrinth coordinate is `maven.modrinth:<project id>:<version id>`; a version id names one upload, whose primary file is the jar. Only that jar is taken (`transitive = false`).
- The first build on a machine downloads them (about 37 MB, a quarter of it ViaFabricPlus). After that `--offline` works.
- To change a version: change its coordinate in `build.gradle`, its `.sha256` here (from the source's published hash), the file name in `bundledModList`, and its entry in `launcher/release/addon-sources.json`.
- The sections below are each jar's history: where and when it was first taken, with the user's approval. "This folder" there means the pins; the jars left the repository on 2026-12-17.

## Baritone 1.20.0 (Fabric, API build)

| File | What |
|---|---|
| `baritone-api-fabric-1.20.0.jar` | Official release asset, **unmodified** (fetched by Gradle, not in the repository). Mod id `baritone`, `depends: minecraft ~26.3, fabricloader >=0.19.5`. `baritone.api.*` is unobfuscated; internals are ProGuard-obfuscated. Nests `nether-pathfinder-1.6.jar`. |
| `baritone-api-fabric-1.20.0.jar.sha256` | SHA-256 of the jar. `gradlew verifyAddonJars` (runs before `compileJava`) fails the build on a mismatch. |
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
- `compileOnly` plus `localRuntime` so `runClient` loads it. Since G1 it is not nested in the Jello jar: `gradlew bundledMods` copies it, unmodified, to `build/libs/mods/` (see "Separate jars (G1)" below). `gradlew runClient -PnoBaritone` runs without it to test the fallback.
- Every `baritone.*` import lives in `com.mentalfrostbyte.jello.pathing.baritone`, which is class-loaded only after a runtime probe passes.
- Without Baritone loaded (switched off by the launcher, or the wrong Minecraft version) Sigma uses `FallbackPathing` (guide mode).

### LGPL-3.0 and releases (MIGRATION_PLAN D10, research 07 §C.5.1)
Since 6.0.0 beta 1, Jello's GitHub releases do **not** redistribute Baritone or any other mod in this folder. The client release lists them in `compatible-mods.json` (optional add-ons, each with its official download address, size and SHA-256), and the launcher downloads the authors' own files from Modrinth's CDN or the project's GitHub release, checks each against that SHA-256, and puts it in the mods folder unmodified. `launcher/release/make-release.ps1` downloads every address once and refuses a release whose bytes differ from the `.sha256` files here. So:
1. Never shade, relocate or edit Baritone (or any of these jars), including its `fabric.mod.json`. Jello must keep working without it (`FallbackPathing`).
2. Say that Jello works with Baritone, which is used under LGPL-3.0, and credit it with a link to its source (the client release notes do). `licenses/baritone-LGPL-3.0.txt` and `licenses/GPL-3.0.txt` stay in the Jello jar's `META-INF/licenses/`.
3. If the credits screen shows copyright notices, include Baritone's.
4. Corresponding source: the authors publish it with the files the launcher downloads (Baritone's v1.20.0 tag; the commits and tags listed below for Lithium, ImmediatelyFast, Continuity and Entity Texture Features). Jello publishes no source archive of them because it ships no copy. If a release ever attaches one of these jars again, it must attach that version's source archive next to it.

## Downloads approved by the user, 2026-12-11 ~03:30
Each jar was checked against its source's published SHA-512 at download time. `verifyAddonJars` re-checks the `.sha256` files on every build.

| File | Source | Use | Shipped? |
|---|---|---|---|
| `sodium-fabric-0.9.4+mc26.3.jar` (1,918,734 B) | Modrinth, project `AANobbMI`, version `WpLMZKBh` | `compileOnly` for lane A's `@Pseudo` Sodium XRay hook; `-PwithSodium` adds it to `runClient` | Yes since lane F2 (below), as a separate jar (G1) |
| `ViaFabricPlus-5.1.4.jar` (10,420,655 B) | Modrinth, project `rIC2XJV4`, version `SEqOLZ4C` | `-PwithVia` adds it to `runClient` to test the reflective Via integration | Yes since CR-VIA-1 (below), as a separate jar, off by default |
| `net.raphimc:MinecraftAuth:5.0.2` + `net.lenni0451.commons:{httpclient,gson}:1.9.2` | Maven Central (resolved by Gradle, not vendored) | Microsoft login in the alt manager (lane C2); `compileOnly`, and `runClient` unless `-PnoMicrosoftLogin` | No (LIBS-2): the Jello launcher puts the unmodified jars from Maven Central on the game's classpath (LGPL-3.0 / MIT) |

## Bundled performance mods (lane F2), downloads approved by the user, 2026-12-13
Each jar's SHA-512 matched Modrinth's at download time. The `.sha256` files hold the SHA-256 that `verifyAddonJars` checks on every build. The jars are shipped **unmodified** as separate jars (G1): the copies in `build/libs/mods/` are byte-identical to the pinned files. Licences, authors and source links: `licenses/BUNDLED-MODS.md`. Jello Settings › Performance lists them.

| File | Modrinth project / version | SHA-256 | Licence |
|---|---|---|---|
| `sodium-fabric-0.9.4+mc26.3.jar` (1,918,734 B) | `AANobbMI` / `WpLMZKBh` (mc26.3-0.9.4-fabric) | `eaabe835d00c45d27fecdaeb41f4a1d8b2152882619f8732b0f4a8c79667462f` | PolyForm Shield 1.0.0 (`licenses/sodium-PolyForm-Shield-1.0.0.md`) |
| `lithium-fabric-0.26.6+mc26.3.jar` (924,614 B) | `gvQqBUqZ` / `W9og9eYF` (mc26.3-0.26.6-fabric) | `1105ac94bed633f32e5d79de00139dd2425dca322ba6da74550aceaa889695af` | LGPL-3.0 (`licenses/lithium-LGPL-3.0.txt`) |
| `ferritecore-9.0.0-fabric.jar` (72,677 B) | `uXXizFIs` / `d5ddUdiB` (9.0.0-fabric) | `213966c72ed967acc7392beb28a866fba301ff56b9976c2e7801c2db7de6bf22` | MIT (`licenses/ferritecore-MIT.txt`) |
| `ImmediatelyFast-Fabric-1.17.1+26.3.jar` (99,586 B) | `5ZwdcRci` / `3MP9UR23` (1.17.1+26.3-fabric) | `4b346661cd0811d98a6df8c9faeb8fafd9326ab88248430e8bec845ef1ff6dca` | LGPL-3.0 (`licenses/immediatelyfast-LGPL-3.0.txt`) |

- **Dev runs:** `-PwithPerfMods` (or `=all`) adds all four to `runClient`; `-PwithPerfMods=lithium,immediatelyfast` adds only those. `-PwithSodium` still adds Sodium alone. Without the flag, `runClient` runs without them (as before), so other lanes' captures don't change.
- **Replaceable:** the jars are plain files, so each can be updated or replaced, which the LGPL asks for.
- **One setting changed, not the jar:** `fabric.mod.json` sets `custom."lithium:options"."mixin.entity.collisions.movement": false`. Lithium's movement collision code replaces `Entity.collideBoundingBox` and skips our `EventBlockCollision` hook, which Jesus, AntiCactus and the Phase modes use.

## OptiFine-style visuals mods (lane M3), approved 2026-12-13
Bundling approved by the integrator; the download approved by the user in M3's session. Each jar was checked against Modrinth's published SHA-512 at download; `verifyAddonJars` re-checks the `.sha256` files on every build. All four are **shipped unmodified**, as separate jars (G1), and `localRuntime` so `runClient` has them (`-PnoVisualsMods` runs without). The Visuals page in Jello Settings drives their own config files (`com.mentalfrostbyte.jello.optivisuals.VisualsMods`); on the first start with a bundled copy their features are turned off once, as vanilla looks.

| File | Size | Licence | Modrinth (project / version) | Source of this exact version |
|---|---|---|---|---|
| `continuity-3.0.1+26.3.jar` | 1,002,033 B | LGPL-3.0-only (`licenses/continuity-LGPL-3.0.txt`, the jar's own `LICENSE_continuity`) | `1IjD5062` / `Jt2sCWTQ` | <https://github.com/PepperCode1/Continuity/tree/fe34da420aa188c92a5d3e325b12742d56c88474> (branch `26.3/dev`, "Port to 26.3"; there is no tag for this version) |
| `entity_texture_features-7.2.9-26.3-fabric.jar` | 808,641 B | LGPL-3.0 (`licenses/entity_texture_features-LGPL-3.0.txt`, the repo's LICENSE at `v7.2.9`; the jar has none) | `BVzZfTc1` / `vkh5x5qi` | <https://github.com/Traben-0/Entity_Texture_Features/tree/v7.2.9> |
| `nuit-fabric-1.0.0+mc26.3.jar` | 797,705 B | MIT (`licenses/nuit-MIT.txt`, the repo's LICENSE at the tag) | `YBz7DOs8` / `HWRWbb4u` | <https://github.com/FlashyReese/nuit/tree/mc26.3-1.0.0> |
| `nuit-interop-fabric-1.0.0+mc26.3.jar` | 771,911 B | MIT (`licenses/nuit-interop-MIT.txt`) | `HpdHOPOp` / `Dda2CG1t` | <https://github.com/FlashyReese/nuit-interop/tree/mc26.3-1.0.0> |

- **LGPL-3.0 (Continuity, ETF), as for Baritone above:** never shade or edit the jars; keep the licence texts plus `licenses/GPL-3.0.txt` in `META-INF/licenses/`. Releases don't redistribute them: the launcher downloads the authors' files, and the release notes link the source of each exact version (the commit/tag above).
- **Not bundled:** CIT Resewn (Continuation is a beta fork) and Polytone (its licence forbids it). The page drives a CIT Resewn the player installed (`citresewn`) and shows "Using Polytone" when Polytone is there; otherwise both say "Needs ... / install it yourself".

## ViaFabricPlus (CR-VIA-1), 2026-12-17
A compatible add-on like the others since the user asked for it ("Add Via mods to the compatible mods"); the launcher lists it under "Built into Jello" with its switch **off** by default.

| File | Size | Licence | Modrinth (project / version) | Source of this exact version |
|---|---|---|---|---|
| `ViaFabricPlus-5.1.4.jar` | 10,420,655 B | GPL-3.0-or-later (`licenses/GPL-3.0.txt`; the jar's own `LICENSE_viafabricplus` is the same text) | `rIC2XJV4` / `SEqOLZ4C` | <https://github.com/ViaVersion/ViaFabricPlus/tree/a6b1bf58699eba58f7fe41b44bc16c75c371ee50> (the jar's `vfp:implVersion` is `git-viafabricplus-5.1.4:a6b1bf58`; tag `5.1.4` is a later commit) |

- **One jar is enough:** it nests ViaVersion 5.12.3, ViaBackwards 5.12.3, ViaAprilFools 4.2.4, ViaLegacy 3.1.1-SNAPSHOT and its libraries (`provides: viaversion, viabackwards`), and needs only Fabric API modules and Minecraft 26.3.
- **GPL-3.0:** Jello only talks to it by reflection (`compat/via/ReflectiveViaBackend`), never compiles against it, ships no copy, and copies none of its code (dev rule 11). The release notes link its source.

## ViaFabric and ViaBackwards (CR-VIA-2), 2026-12-17
The other way to join other versions, since the user asked for it ("make it support ViaFabric"). One launcher switch, **off** by default, installs both; it is never on together with ViaFabricPlus (each mod's `breaks` names the other).

| File | Size | Licence | Modrinth (project / version) | Source |
|---|---|---|---|---|
| `ViaFabric-0.4.22+203-26.x.jar` | 6,093,948 B | GPL-3.0-only, as on Modrinth (`licenses/GPL-3.0.txt`) | `YlKdE5VK` / `wNLPnJK1` | <https://github.com/ViaVersion/ViaFabric> (build 203 of 0.4.22) |
| `ViaVersion-5.13.2.jar` | 6,612,292 B | GPL-3.0-or-later, as on Modrinth (`licenses/GPL-3.0.txt`; the jar's own `LICENSE` is the same text) | `P1OZGk5p` / `XHMZp9nz` | <https://github.com/ViaVersion/ViaVersion> (release 5.13.2) |
| `ViaBackwards-5.13.2.jar` | 1,442,227 B | GPL-3.0-only, as on Modrinth (`licenses/GPL-3.0.txt`; the jar's own `LICENSE` is the same text) | `NpvuJQoq` / `nNseUa6j` | <https://github.com/ViaVersion/ViaBackwards> (release 5.13.2) |

- **ViaFabric** nests ViaVersion 5.13.1-SNAPSHOT and its 26.1, 26.2 (for 26.2 and 26.3) and 26.4 modules; it needs Fabric API. Alone it joins older servers (ViaVersion). **ViaBackwards** (`depends: viafabric`) adds newer ones (26.4 from 26.3), but refuses a ViaVersion older than its own version ("VIABACKWARDS WILL NOW DISABLE", seen in a dev run), so **ViaVersion 5.13.2** ships as well: Fabric loads the newest copy. When updating, keep ViaVersion and ViaBackwards on the same version. `gradlew verifyViaSet` (part of `build`) fails when the newest ViaVersion here is older than the one ViaBackwards asks for, so update all three together.
- **GPL-3.0:** Jello only talks to ViaFabric by reflection (`compat/via/ViaFabricBackend`), ships no copy, and copies none of its code. Modrinth's SHA-512 of both downloads matched before the pins were taken.
- **Off by default:** it changes how the game talks to every server, some servers ban it by name, and it was never loaded before.

## Separate jars (G1)

- The mods above (Baritone, the four performance mods, the four visuals mods, ViaFabricPlus) are **not** nested in the Jello jar. `gradlew bundledMods` (also part of `assemble` and `build`) copies the fetched jars byte for byte to `build/libs/mods/` and writes `build/libs/mods/bundled-mods.json` (schema 1: id, file, version, sha256, size, license, licenseFile, category, title, description, homepage, defaultOn, requires). The same manifest is inside the Jello jar at `META-INF/jello/bundled-mods.json`.
- Nothing is nested in the Jello jar (LIBS-2). MinecraftAuth and the lenni0451 libraries are plain libraries, not mods: the Jello launcher downloads them from Maven Central and adds them to the classpath. Without them Jello runs and only the alt manager's Microsoft login is off (it says so).
- Jello runs with any of them absent. The launcher (or the player) puts the wanted jars in the mods folder, or passes them with `-Dfabric.addMods`.

## Minecraft 26.4.1 (CR-B5-MC, downloads approved by the user 2026-12-17)

Jello 6.0 beta 5 moves to Minecraft 26.4.1. Each file below was downloaded from `cdn.modrinth.com` and checked against Modrinth's published SHA-512 and SHA-1 before its SHA-256 was pinned here. Fabric API `0.169.5+26.4.1` comes from Fabric's Maven through Loom.

| File | Modrinth project / version | Game versions | SHA-256 |
|---|---|---|---|
| `sodium-fabric-0.9.4+mc26.4.jar` (2,228,088 B) | `AANobbMI` / `Q5eO2uNw` (mc26.4-0.9.4-fabric) | 26.4, 26.4.1 (`depends: minecraft 26.4.x`) | `bc0ba7ee823b83b141064d7cc6a6c4ad1c364675ca9004d0bfa39dcb3e1004ce` |
| `lithium-fabric-0.27.1+mc26.4.jar` (926,695 B) | `gvQqBUqZ` / `8yeb3Imo` (mc26.4-0.27.1-fabric) | 26.4, 26.4.1 (`~26.4`) | `bacc39d892276ee41d9936f1eb6b192a7c47bb430ff35eefa1cc6b05d270e927` |
| `ImmediatelyFast-Fabric-1.18.0+26.4.jar` (105,392 B) | `5ZwdcRci` / `VMPIPJjH` (1.18.0+26.4-fabric) | 26.4, 26.4.1 (`26.4.x`) | `bdfe21f1d48af0ae51b2fe07ffd935883062e004009c4fb197193fb3fcfd65df` |
| `entity_texture_features-7.2.10-26.4-fabric.jar` (831,071 B) | `BVzZfTc1` / `LHoVj4ck` (7.2.10-fabric-26.4) | 26.4, 26.4.1 | `f1fae459255ccd15248d3906af18ab8ebc0d87948c34feff6cbe3dca04538cee` |
| `nuit-fabric-1.0.0+mc26.4.jar` (800,768 B) | `YBz7DOs8` / `EIBY5Qn5` (mc26.4-1.0.0+fabric) | 26.4, 26.4.1 (`~26.4`) | `15c0d6417f23b62614381bc5b04354651983a0cc8e7f5307dbbb9bf08cba93a3` |
| `nuit-interop-fabric-1.0.2+mc26.4.1.jar` (775,693 B) | `HpdHOPOp` / `JdCRaFdB` (mc26.4.1-1.0.2+fabric) | 26.4, 26.4.1 (`~26.4`) | `35565d8e57a5781ed91020ab2dbf25e74f2d4396f7a9d7e954da36d194729b85` |

- **FerriteCore 9.0.0** (`d5ddUdiB`) is the same file as on 26.3; its `depends.minecraft` is `>=26.1 <27`, so it loads on 26.4.1.
- **Not on 26.4.1 yet**, so not shipped and not loaded by `runClient` (`notOn264` in `build.gradle`): Baritone (1.20.0 pins `~26.3`; Jello uses guide mode), Continuity (no 26.4 build), ViaFabricPlus (5.2.0 is 26.4 only; 5.2.1 is not released), and the ViaFabric set (ViaFabric's exact version list ends at 26.4). Baritone and Continuity stay pinned as compile-time APIs only.
- The licence texts are unchanged from the 26.3 files (same projects, same licences). Corresponding source: each project's repository at the release's tag (the authors publish it with the file; not re-checked for these versions).
- The 26.3 pins of the six files above were removed from this folder; the 26.3 line (`release/26.3`) keeps its own copy.
