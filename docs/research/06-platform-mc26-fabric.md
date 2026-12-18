# 06 - Platform research: Minecraft Java 26.x + Fabric (porting a 1.16.4 MCP client)

Research date: 2026-12-11. Every version number below was read from a primary source on that date: Mojang `piston-meta` version manifest, `meta.fabricmc.net`, `maven.fabricmc.net` metadata, GitHub repos/API, the Modrinth API, fabricmc.net blog, docs.fabricmc.net and the NeoForged primers. Anything I could not confirm is marked **unverified**.

---

## DECISION SUMMARY

> **Update 2026-12-17 (Jello 6.0 beta 5):** the client was built on 26.3 first and now builds on **26.4.1**
> (protocol 779) with Fabric API **0.169.5+26.4.1**, Loader 0.20.1, Loom 1.19-SNAPSHOT and Gradle 9.8.2. ViaFabricPlus
> 5.2.0 is a 26.4-only release; nothing is released for 26.4.1 yet. What changed from 26.3 is in
> `docs/PORTING_GUIDE.md`, section "Minecraft 26.4.1". The rows below are the 2026-12-11 research as it was.

| Item | Decision | Evidence |
|---|---|---|
| Target MC | **26.4** ("Deep Freeze", released 2026-12-08). Let `"minecraft": "~26.4"` also accept the coming 26.4.1 hotfix (RC1 shipped 2026-12-10). | Mojang manifest `latest.release = 26.4` |
| Java | **Java 25**, for both the toolchain and the Gradle JVM. Mixins need IntelliJ IDEA 2025.3+. | 26.4 version JSON `javaVersion.majorVersion = 25`. Fabric 26.1 blog |
| Fabric Loader | **0.20.1** (only stable 0.20.x, 2026-10-19). Bundles MixinExtras 0.5.5 and Mixin 0.17.5+mixin.0.8.7. | meta.fabricmc.net. fabric-loader tag 0.20.1 `gradle.properties` |
| Fabric API | **0.169.3+26.4**, a release build from 2026-12-09. Use `0.169.3+26.4.1` once 26.4.1 ships. | maven-metadata.xml, Modrinth |
| Loom | Plugin id **`net.fabricmc.fabric-loom`** (the non-remapping one). Version **`1.19-SNAPSHOT`** (resolves to 1.19.7) or pin **1.19.7**. Loom 1.20.1 came out on 2026-12-10 and needs Gradle 9.9.0+. | fabricmc.net template generator. Fabric 26.4 blog ("Loom 1.19"). Maven module metadata |
| Gradle | **9.8.2** (the official template wrapper). Loom 1.19.x needs ≥ 9.8.0. If you move to Loom 1.20.x, use 9.9.x (latest is 9.9.4). | Template `gradle-wrapper.properties`. `org.gradle.plugin.api-version` attribute |
| Mappings | **No mappings line.** 26.x is unobfuscated, so mods compile against Mojang names directly. Yarn and Intermediary are dead from 26.1 on. Use `implementation`, not `modImplementation`, and `jar`, not `remapJar`. | Fabric 26.1 blog, Loom docs |
| Rendering | **Zero raw OpenGL.** Vulkan is the default backend in 26.4 and OpenGL is the fallback. Build one thin internal render layer on Mojang's `RenderPipeline` / `RenderPass` / `GuiPipeline` APIs (`com.mojang.renderpearl.*` + `com.mojang.blaze3d.*`) with your own Vulkan-compatible GLSL. **2D:** `HudElementRegistry` + `Screen#extractRenderState(GuiGraphicsExtractor)`. **3D:** Fabric `LevelExtractionEvents` / `LevelRenderEvents`, where the 26.4 drawing events expose `renderPass()`. **Fonts:** start with the vanilla `ttf` font provider, and move to an STB TrueType atlas (the Meteor model) only if needed. | 26.2/26.3/26.4 primers, minecraft.wiki 26.4, Fabric API 26.4 source |
| Multi-version | Do **not** bundle Via. Use an optional dependency on **ViaFabricPlus**, compiled against `viafabricplus-api`. Its 26.4 port is still WIP on branch `ver/26.4` (5.2.0-SNAPSHOT). The latest release, 5.1.4, is 26.3-only. | GitHub, Modrinth |

---

## 1. Versions

**Release dates.** Source: Mojang manifest https://piston-meta.mojang.com/mc/game/version_manifest_v2.json, `releaseTime`. Drop names are from minecraft.wiki.

| Version | Release (UTC) | Drop name | Protocol | Java |
|---|---|---|---|---|
| 26.1 | 2026-03-24 | Tiny Takeover | 775 | 25 |
| 26.1.1 | 2026-04-01 | hotfix | - | 25 |
| 26.1.2 | 2026-04-09 | hotfix | - | 25 |
| 26.2 | 2026-06-16 | Chaos Cubed | 776 | 25 |
| 26.3 | 2026-09-15 | Wilderness Bound | (777, unverified) | 25 |
| **26.4** | **2026-12-08** | **Deep Freeze** | 778 | 25 |
| 26.4.1-rc-1 | 2026-12-10 (snapshot channel) | hotfix RC | - | 25 |

- **Current state.** As of 2026-12-11 the latest release is 26.4. The latest snapshot is 26.4.1-rc-1. **26.4 is not in snapshots any more.** There are no 26.5 snapshots yet.
- **Release cadence.** Drops have landed in March, June, September and December. Expect 26.5 around March 2027 (inferred, unverified).
- **Java.** The version JSONs for 26.1 through 26.4 all declare `"javaVersion": {"component": "java-runtime-epsilon", "majorVersion": 25}`. 26.1 was the first to require Java 25 (minecraft.wiki).

**Which version to target: 26.4.** The tradeoff is ecosystem maturity against API churn.

- **26.4 ecosystem today.** Fabric API is a stable release build. Sodium, Iris, Lithium and ImmediatelyFast all have 26.4 releases. Mod Menu is at RC. Wurst already runs on 26.4. ViaFabricPlus, Meteor and LiquidBounce are still on 26.3.
- **Why not 26.3.** The 26.3 to 26.4 render changes are large: `TextureProvider`/`TextureHandle` replaced `AbstractTexture`, `RenderPassLayout`, dynamic pipelines, `GuiPipeline`, and `Renderable` lost its mouse/delta parameters. Porting a 1.16 client is a months-long job, so starting on 26.3 means doing the render port twice.
- **Fallback.** Use 26.3 only if a released ViaFabricPlus is required on day one.

Sources:
- https://minecraft.wiki/w/Java_Edition_26.4
- https://minecraft.wiki/w/Java_Edition_26.2
- https://minecraft.wiki/w/Java_Edition_26.1
- https://piston-meta.mojang.com/v1/packages/3a6156214e8e872d28b5b9e8a0ec6d668db7508c/26.4.json
- https://meta.fabricmc.net/v2/versions/game

## 2. Obfuscation and mappings

**Mojang's announcement.** Mojang announced that Java Edition ships unobfuscated, starting with the first snapshot after the Mounts of Mayhem drop (1.21.11). 26.1 is the first release that is "fully unobfuscated without an accompanying obfuscated variant" (minecraft.wiki). The 26.x version JSONs have no `client_mappings` download, only `client` and `server`. 26.1 also ships parameter and local names.
- https://www.minecraft.net/en-us/article/removing-obfuscation-in-java-edition
- https://fabricmc.net/2025/10/31/obfuscation.html

**What this means for Fabric:**
- **Yarn is discontinued for 26.1+.** The last Yarn is `1.21.11+build.6`. Fabric says "we can't see a way to justify maintaining Yarn". The 26.1 blog says Yarn "is no longer officially supported".
- **Intermediary no longer exists for 26.x.** The last real artifact is `net.fabricmc:intermediary:1.21.11`. meta.fabricmc.net returns a dummy `intermediary:0.0.0` for 26.4, only for launchers. The runtime namespace is now Mojang's names, and the class-tweaker header uses `official`.
- **Mods compile against Mojang names directly.** Nothing is remapped at build or run time.
- **Fabric API was renamed to Mojang names in 26.1, and the renames are not backward compatible.** Examples:
  - `ItemGroupEvents` became `CreativeModeTabEvents`
  - `KeyBindingHelper` became `KeyMappingHelper`
  - `ClientCommandManager` became `ClientCommands`
  - `WorldRenderEvents` became `LevelRenderEvents` + `LevelExtractionEvents`
  - The `fabric` mod id was removed. Depend on `fabric-api`.

**Loom plugin ids** (Loom 1.14+, https://github.com/FabricMC/fabric-loom/releases/tag/1.14, docs https://docs.fabricmc.net/develop/loom/):
- **`net.fabricmc.fabric-loom`** is for unobfuscated MC, 26.1+. It skips all remapping. **Use this one.**
- `net.fabricmc.fabric-loom-remap` is for obfuscated MC, 1.21.11 and older.
- `fabric-loom` is the legacy id, kept for backward compatibility and slated for removal in Loom 2.0.
- Other ids: `net.fabricmc.fabric-loom-companion` and `net.fabricmc.fabric-loom-repositories`.

**Build script changes** (Fabric 26.1 blog, https://fabricmc.net/2026/03/14/261.html):
- **No `mappings` line.**
- `modImplementation`, `modCompileOnly`, `modApi` and `modRuntimeOnly` become `implementation`, `compileOnly`, `api` and `runtimeOnly`.
- `remapJar` becomes `jar`.
- `include` (jar-in-jar) still works. It attaches to `jar` in non-remap Loom.

**Gradle requirements:**

| Loom | Gradle | Notes |
|---|---|---|
| 1.14 | ≥ 9.2 | |
| 1.16 | ≥ 9.4 | |
| 1.17 | built on 9.5 | |
| 1.19.x | ≥ 9.8.0 | Module metadata `org.gradle.plugin.api-version: 9.8.0`. Official template uses 9.8.2 |
| 1.20.1 | ≥ 9.9.0 | Released 2026-12-10, no GitHub release notes yet |

Current Gradle is 9.9.4 (https://services.gradle.org/versions/current).

## 3. Exact versions and a minimal build

| Artifact | Version | Source |
|---|---|---|
| Fabric Loader | 0.20.1 (stable). Also present: 0.20.0, 0.19.x | https://meta.fabricmc.net/v2/versions/loader |
| Fabric API, 26.4 | **0.169.3+26.4** (2026-12-09). Earlier 26.4 release builds: 0.169.2+26.4, 0.169.1+26.4, 0.169.0+26.4 | https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/maven-metadata.xml |
| Fabric API, 26.4.1 | 0.169.3+26.4.1 (2026-12-10, beta, for 26.4.1-rc-1) | same |
| Fabric API, 26.3 | 0.169.0+26.3 (2026-12-04) | same |
| Loom | plugin marker `net.fabricmc.fabric-loom:net.fabricmc.fabric-loom.gradle.plugin`. Versions: 1.19.7 / 1.19-SNAPSHOT (2026-12-01); 1.20.1 (2026-12-10) | https://maven.fabricmc.net/net/fabricmc/fabric-loom/net.fabricmc.fabric-loom.gradle.plugin/maven-metadata.xml |
| fabricmc.net/develop generator | `loom_version=1.19-SNAPSHOT`, Gradle 9.8.2 | https://github.com/FabricMC/fabricmc.net/tree/main/scripts/src/lib/template/templates/gradle |

**Example mod.** The official example mod's default branch is `26.3`. There is **no `26.4` branch yet**, though Wurst's 26.4 build uses the same layout. On branch 26.3, `depends` is `fabricloader >=0.20.1`, `minecraft ~26.3`, `java >=25`, `fabric-api *`. Mixin json `compatibilityLevel` is `JAVA_25`.
- https://github.com/FabricMC/fabric-example-mod/tree/26.3

**Fabric API's own `fabric.mod.json`** (26.4 branch): `"fabricloader": ">=0.20.0", "java": ">=25", "minecraft": "~26.4-"`.

**Minimal files.** These are the official template rendered for the unobfuscated case, with the versions bumped to 26.4.

`gradle/wrapper/gradle-wrapper.properties`
```properties
distributionUrl=https\://services.gradle.org/distributions/gradle-9.8.2-bin.zip
```

`gradle.properties`
```properties
org.gradle.jvmargs=-Xmx2G
org.gradle.parallel=true
org.gradle.configuration-cache=true
minecraft_version=26.4
loader_version=0.20.1
loom_version=1.19-SNAPSHOT
fabric_api_version=0.169.3+26.4
version=0.1.0
group=dev.sigma
```

`settings.gradle.kts`
```kotlin
pluginManagement {
    repositories {
        maven { name = "Fabric"; url = uri("https://maven.fabricmc.net/") }
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        id("net.fabricmc.fabric-loom") version providers.gradleProperty("loom_version")
    }
}
rootProject.name = "sigma"
```

`build.gradle.kts`
```kotlin
plugins {
    id("net.fabricmc.fabric-loom")
    `maven-publish`
}

repositories {
    // add mod mavens here (e.g. https://api.modrinth.com/maven, https://repo.viaversion.com, https://maven.terraformersmc.com)
}

dependencies {
    minecraft("com.mojang:minecraft:${providers.gradleProperty("minecraft_version").get()}")
    implementation("net.fabricmc:fabric-loader:${providers.gradleProperty("loader_version").get()}")
    implementation("net.fabricmc.fabric-api:fabric-api:${providers.gradleProperty("fabric_api_version").get()}")
    // optional integrations: compileOnly(...) only, never include(...)
    // bundled libs: include(implementation("group:artifact:ver"))  (jar-in-jar; transitive deps must be included explicitly)
}

tasks.processResources {
    val version = version
    inputs.property("version", version)
    filesMatching("fabric.mod.json") { expand("version" to version) }
}

tasks.withType<JavaCompile>().configureEach { options.release = 25 }

java {
    withSourcesJar()
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}
```

The template also offers `loom { splitEnvironmentSourceSets() }`. A pure client mod can skip it and keep everything in `main`.

`fabric.mod.json`, the parts that matter:
```json
{
  "schemaVersion": 1,
  "id": "sigma",
  "version": "${version}",
  "environment": "client",
  "entrypoints": { "client": ["dev.sigma.SigmaClient"] },
  "mixins": [{ "config": "sigma.mixins.json", "environment": "client" }],
  "accessWidener": "sigma.classtweaker",
  "depends": {
    "fabricloader": ">=0.20.1",
    "minecraft": "~26.4",
    "java": ">=25",
    "fabric-api": "*"
  },
  "suggests": { "viafabricplus": "*", "modmenu": "*" }
}
```

- **Mixin config.** Use `"compatibilityLevel": "JAVA_25"`.
- **Class tweaker header.** The file must start with `classTweaker v1 official`. The key in `fabric.mod.json` is still named `accessWidener` for backward compatibility (https://docs.fabricmc.net/develop/class-tweakers/).

## 4. Rendering architecture, 1.21.4 to 26.4

**The bottom line.** Every drop since 1.21.5 rewrote part of the renderer. In 26.4, Vulkan is the default backend: "Vulkan is now the default graphics backend, rather than being randomized" (minecraft.wiki 26.4). OpenGL is still shipped as a backend and fallback, under `com.mojang.renderpearl.backend.opengl`. **Raw `GL11`/`GL30` calls are not supported.** Under Vulkan there is no GL context at all. Fabric's 26.1 and 26.2 posts both say mods making raw OpenGL calls must migrate to the Blaze3D API.

The old client's immediate-mode code (GL11 + Tessellator) is a **full rewrite, not a port**.

### Timeline

All of these come from the NeoForged primers unless noted.

| Version | Change |
|---|---|
| 1.21.2 | Shader JSON rewrite. Entity render states (`EntityRenderState`, extract-then-render for entities). Post effects moved to `assets/<ns>/post_effect/*.json`. |
| 1.21.5 | **RenderPipeline rework.** Shader JSONs are removed and replaced by `RenderPipeline` objects built in code. Adds `GpuDevice`, `CommandEncoder`, `RenderPass`, `GpuTexture`, `GpuBuffer`. GL constants are hidden behind `GlConst`. |
| 1.21.6 | **GUI deferred rendering.** GUI methods now submit to a `GuiRenderState` (prepare phase), and `GuiRenderer` draws later. Adds element render states (`GuiItemRenderState`, `GuiTextRenderState`), strata (`nextStratum`), `blurBeforeThisStratum` (once per frame), and picture-in-picture renderers for 3D-in-GUI. |
| 1.21.8 | GUI pose became `Matrix3x2fStack` (Fabric docs). |
| 1.21.9 | **Feature submissions.** World rendering of entities, block entities and particles is split into submit and render. `SubmitNodeCollector#submit*` collects data, and features render later. Also the font glyph pipeline / `FontDescription` rework, and input consolidation (see section 6). |
| 1.21.11 | Another rendering rewrite: `GpuSampler`/`SamplerCache` split from textures, and the `RenderType` creation rework (`RenderType` vs `RenderTypes`, `RenderSetup`). `ResourceLocation` became `Identifier`. |
| 26.1 | Every GUI `render*`/`draw*` method became `extract*`. **`GuiGraphics` was renamed `GuiGraphicsExtractor`** (`renderOutline` to `outline`, `*String*` to `*Text*`). `RenderPipeline` depth and color are now `DepthStencilState`/`CompareOp` and `ColorTargetState`. Blaze3D gained `*Backend` interfaces (`GpuDevice`, `CommandEncoder`, `RenderPass` split into validating wrapper + backend). Features render in solid and translucent passes. `ChunkSectionLayer` replaced terrain `RenderType`s. |
| 26.2 | **Experimental Vulkan backend.** Packages `com.mojang.blaze3d.vulkan` parallel to `.opengl`. The option is Default / Prefer Vulkan / Prefer OpenGL, and Default behaved like OpenGL. Other changes: `GpuFormat` enum; `VertexFormat` rewrite; `PrimitiveTopology`/`IndexType`; up to 16 vertex buffers and 8 color targets; `BindGroupLayout` replaced sampler/uniform lists; reversed depth buffer. **`MultiBufferSource` was removed.** "Feature rendering: the takeover": custom features via `SubmitNode` + `FeatureRenderPhase` + `FeatureRenderer`/`RenderTypeFeatureRenderer`, `StagedVertexBuffer`. **`Font` draw methods were removed**: use `submitText`, or `Font#prepareText` + `GlyphVisitor`. PiP renderers now receive `SubmitNodeCollector`. **`Gui`/`Hud` reorganization**: `Minecraft.getInstance().screen` became `minecraft.gui.screen()` and `setScreen` became `gui.setScreen`. **`ChatFormatting` was mostly gutted** in favor of `Style`. |
| 26.3 | **"Renderpearl".** The render API moved out of Blaze3D into `com.mojang.renderpearl.{api,backend,frontend}`. **LWJGL switched from GLFW to SDL** (see section 6). `RenderSystem#outputColorTextureOverride` was removed; render to your own textures with try-with-resources `RenderPass`. Shaders are compiled with **shaderc for both backends**: `#moj_import` became `#include <ns:file.glsl>`, `in`/`out` variables need `layout(location=N)`, and most shaders require `GL_ARB_separate_shader_objects`. Added order-independent transparency (Wavelet OIT). |
| 26.4 | **Vulkan is the default** and no longer experimental. There is a Windows-only "Prefer DXGI Present" option. `TextureProvider`/`TextureHandle` replaced `AbstractTexture`. **`RenderPassLayout`** describes attachments and subpasses, and `getCompiledPipeline` now takes a `RenderPassLayout$Subpass`. **Dynamic pipelines**: `RenderPipelines.dynamicPipeline(params, id, factory)`, and most vanilla pipelines are no longer constants. `RenderPipeline` moved back to `com.mojang.blaze3d.pipeline`, and `VertexFormat` moved to `com.mojang.blaze3d.vertex`. **`GuiPipeline`** wraps a `RenderPipeline` for GUI draws (`GuiPipeline.of(...)`, `GuiPipeline.TEXTURED`). `Renderable#extractRenderState(GuiGraphicsExtractor)` no longer takes mouse/delta; use `graphics.mouseX()` and `graphics.partialTicks()`. Adds the `Updatable` interface. `ScissorState` moved to renderpearl util. |

### How modern mods draw

These patterns were verified in code. All of the projects below use **no raw GL**.

- **Fabric docs world-render example** (26.3):
  - Defines a pipeline with `RenderPipelines.register(RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)...withDepthStencilState(Optional.empty()).build())` for a through-walls box.
  - Extracts in `LevelExtractionEvents.END_EXTRACTION`, writes vertices into a `StagedVertexBuffer` in `LevelRenderEvents.BEFORE_RENDER_PASS`, and draws with `renderPass.setPipeline(RenderSystem.getCompiledPipeline(...))` + `drawIndexed`.
  - In 26.3 the draw needed a `@WrapOperation` mixin on `LevelRenderer#executeClassicTransparency`.
  - **In Fabric API for 26.4, `START_MAIN`, `AFTER_OPAQUE_TERRAIN`, `AFTER_SOLID_FEATURES` and `END_MAIN` receive `LevelRenderPassRenderContext#renderPass()`**, so that mixin should no longer be needed. I verified the callback signatures in source, but not at runtime.
  - Pages: https://docs.fabricmc.net/develop/rendering/world. Code: https://github.com/FabricMC/fabric-docs/blob/main/reference/latest/src/client/java/com/example/docs/rendering/CustomRenderPipeline.java
- **Meteor Client** (26.3):
  - `MeteorRenderPipelines` builds custom `RenderPipeline`s (`withBindGroupLayout`, `withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)`, `PrimitiveTopology.TRIANGLES/DEBUG_LINES`, `DepthStencilState(CompareOp.ALWAYS_PASS,false)` for ESP).
  - Uses its own shaders in `assets/meteor-client/shaders/*.vsh|fsh` (pos_color, pos_tex_color, text, blur_down/blur_up dual-pass, outline post-process).
  - `MeshBuilder` + `MeshRenderer` open their own `RenderPass` via `RenderSystem.getDevice().createCommandEncoder().createRenderPass(...)`.
  - `Renderer2D` and `Renderer3D` sit on top of that.
- **Wurst 7** (26.4):
  - `WurstShaderPipelines` builds snippets using `BindGroupLayouts.GLOBALS/PROJECTION/DYNAMIC_TRANSFORMS`, with its own `wurst:core/fogless_lines` shader.
  - `WurstRenderLayers` defines custom `RenderType.create("wurst:esp_lines", ...)` types. ESP is "no depth test" pipelines.
- **LiquidBounce** (26.3): `ClientRenderPipelines` plus its own `BlurEffectRenderer`, using `Std140Builder` uniforms and `createRenderPass`.

### Other rendering notes

- **Shader location and format.** There is no shader JSON since 1.21.5. Pipelines reference `Identifier`s for the vertex and fragment shaders, stored under `assets/<ns>/shaders/...`. Since 26.3 the GLSL must be Vulkan-compatible: explicit `layout(location)`, `#include`, and the `GL_ARB_separate_shader_objects` extension. Post effects are JSON in `assets/<ns>/post_effect/`.
- **Menu blur.**
  - Vanilla menu blur has existed since **1.20.5**, not 1.21.2. That release added the `menuBackgroundBlurriness` option and `processBlurEffect`.
  - Since 1.21.6, GUI code can request it with `blurBeforeThisStratum`, at most once per frame. In 26.1 `renderBlurredBackground` became `extractBlurredBackground`.
  - Arbitrary blurred panels for a ClickGUI need your own blur pass. Meteor's dual-pass blur shaders and LiquidBounce's `BlurEffectRenderer` are reference designs.
- **Recommended approach for Sigma:**
  1. One internal render module that wraps `RenderPipeline`, `StagedVertexBuffer`, `RenderPass` and `GuiPipeline`. This keeps churn in one place, since every drop broke these APIs.
  2. **2D:** HUD through `HudElementRegistry`, screens through `extractRenderState`. Custom shapes such as rounded rects and gradients use a custom `GuiPipeline.of(() -> pipeline)` with your own shader.
  3. **3D:** extract in `LevelExtractionEvents.END_EXTRACTION`, upload in `BEFORE_RENDER_PASS`, draw in `END_MAIN` or `AFTER_TRANSLUCENT_TERRAIN`. For depth-correct boxes you can instead submit custom nodes in `LevelRenderEvents.COLLECT_SUBMITS` (`FabricOrderedSubmitNodeCollector#submitCustom`).
  4. **Fonts:**
     - Phase 1 is the vanilla **`ttf` font provider**. Put a font JSON in `assets/<ns>/font/*.json` with `file`, `size`, `oversample`, `shift` and `skip` (https://minecraft.wiki/w/Font_definition). Use it with `Style#withFont(new FontDescription.Resource(id))`, which needs 1.21.9+. This gives zero GPU code and works on both backends.
     - Phase 2, only if the TTF provider's quality or scaling is not good enough: an LWJGL STB TrueType atlas plus your own textured pipeline (Meteor's `renderer/text/Font.java` uses `org.lwjgl.stb.STBTruetype`). LiquidBounce bakes glyphs with AWT instead.

### Documentation

- **Fabric docs.** These currently target 26.3 and are sometimes one drop behind:
  - https://docs.fabricmc.net/develop/rendering/basic-concepts
  - https://docs.fabricmc.net/develop/rendering/gui-graphics
  - https://docs.fabricmc.net/develop/rendering/hud
  - https://docs.fabricmc.net/develop/rendering/world
  - https://docs.fabricmc.net/develop/rendering/gui/custom-screens
  - https://docs.fabricmc.net/develop/rendering/gui/custom-widgets
  - https://docs.fabricmc.net/develop/porting/
  - https://docs.fabricmc.net/develop/key-mappings
- **Fabric per-version blog posts:**
  - https://fabricmc.net/2025/03/24/1215.html (1.21.5)
  - https://fabricmc.net/2025/06/15/1216.html (1.21.6-1.21.8)
  - https://fabricmc.net/2025/09/23/1219.html (1.21.9-1.21.10)
  - https://fabricmc.net/2025/12/05/12111.html (1.21.11)
  - https://fabricmc.net/2026/03/14/261.html (26.1)
  - https://fabricmc.net/2026/06/15/262.html (26.2)
  - https://fabricmc.net/2026/09/15/263.html (26.3)
  - https://fabricmc.net/2026/12/08/264.html (26.4)
- **NeoForged "Mod Migration Primers"** by ChampionAsh5357 et al., licensed CC-BY-4.0. They are loader-agnostic and use Mojang names.
  - Source: `https://github.com/neoforged/.github/blob/main/primers/<v>/index.md`
  - Site: `https://docs.neoforged.net/primer/docs/<v>/`. The site currently lists 26.3 and below. **26.4 returns 404 on the site** but exists on GitHub, along with a full `changelog.md`.
  - Existing versions: **1.14** (1.12 to 1.13/1.14), **1.15**, **1.16.5** (1.15.2 to 1.16.5), **1.17**, **1.19.3**, **1.19.4**, **1.20**, **1.20.5**, **1.20.6**, **1.21**, **1.21.1**, **1.21.2**, **1.21.4**, **1.21.5**, **1.21.6**, **1.21.7**, **1.21.8**, **1.21.9**, **1.21.10**, **1.21.11**, **26.1**, **26.2**, **26.3**, **26.4** (+ https://github.com/neoforged/.github/blob/main/primers/26.4/changelog.md).
  - **No primers exist for 1.18.x, 1.19 to 1.19.2, or 1.20.1 to 1.20.4.** 1.19.3, 1.19.4 and 1.20 also have a `forge.md`.
  - Most important for us: 1.21.2, 1.21.5, 1.21.6, 1.21.9, 1.21.11, 26.1, 26.2, 26.3, 26.4.

## 5. Fabric API events for a utility client (26.4)

Verified against https://github.com/FabricMC/fabric-api/tree/26.4.

| Need | 26.4 API | Notes |
|---|---|---|
| HUD | `HudElementRegistry` (`addFirst`, `addLast`, `attachElementBefore/After(VanillaHudElements.X, id, element)`, `removeElement`, `replaceElement`) | `HudElement extends Updatable`. Its method is `extractRenderState(GuiGraphicsExtractor)`, and in 26.4 there is no `DeltaTracker` parameter. **`HudRenderCallback` was removed in 26.1.** |
| World rendering | `LevelExtractionEvents` (`AFTER_BLOCK_OUTLINE_EXTRACTION`, `END_EXTRACTION`) and `LevelRenderEvents` | `LevelRenderEvents` has `BEFORE_BLOCK_OUTLINE`, `BEFORE_GIZMOS`, `COLLECT_SUBMITS`, `BEFORE_RENDER_PASS`, `START_MAIN`, `AFTER_OPAQUE_TERRAIN`, `AFTER_SOLID_FEATURES`, `AFTER_TRANSLUCENT_FEATURES`, `BEFORE_TRANSLUCENT_TERRAIN`, `AFTER_TRANSLUCENT_TERRAIN`, `END_MAIN`, `AFTER_RENDER_PASS`. Package `net.fabricmc.fabric.api.client.rendering.v1.level`. **`WorldRenderEvents` no longer exists.** Its javadoc still says drawing events "support OpenGL calls"; treat that as stale, because Vulkan is the default. |
| Ticks and lifecycle | `ClientTickEvents` (START/END_CLIENT_TICK, START/END_LEVEL_TICK), `ClientLifecycleEvents`, `ClientLevelEvents`, `ClientEntityEvents`, `ClientChunkEvents`, `ClientBlockEntityEvents` | `ClientWorldEvents` became `ClientLevelEvents`. |
| Screens | `ScreenEvents`, `ScreenKeyboardEvents`, `ScreenMouseEvents`, `Screens` | |
| Keybinds | `KeyMappingHelper.registerKeyMapping(km[, KeyMappingContext])`, `isActiveAndMatches(km, KeyEvent/MouseButtonEvent)`, `getBoundKeyOf` | Renamed from `KeyBindingHelper` in 26.1. **Key mapping contexts arrived in 0.167.0 (26.4)**: `IN_GAME`, `IN_SCREEN`, `ALL`, `KeyMappingContext.forScreen(...)`. Vanilla `KeyMapping.Category.register(Identifier)` dates from 1.21.9. |
| Client commands | `ClientCommandRegistrationCallback`, `ClientCommands.literal/argument`, `FabricClientCommandSource` | Renamed from `ClientCommandManager`. The 26.4 testmod still uses Brigadier `DoubleArgumentType` for client commands. The 26.4 Brigadier crash applies to **server** commands, which now use codec-serialized arguments. 26.2 added `.requires(FabricClientCommandSource::attended)`. |
| Chat prefix commands | `ClientSendMessageEvents` (ALLOW_CHAT/MODIFY_CHAT etc.), `ClientReceiveMessageEvents` | A good fit for a `.bind`-style prefix parser. |
| Connection | `ClientPlayConnectionEvents` (INIT/JOIN/DISCONNECT), `ClientLoginConnectionEvents`, `ClientConfigurationConnectionEvents` | |
| Networking | `ClientPlayNetworking`, `ClientConfigurationNetworking` (CustomPacketPayload-based since 1.20.5) | 26.4 adds a Mod Protocol API (`fabric-mod-protocol-api-v1`). |
| Player input | `ClientPreAttackCallback`, `ClientPlayerBlockBreakEvents`, `ClientHotbarScrollEvents` | |
| Other | `PictureInPictureRendererRegistry`, `FeatureRendererRegistry`, `SubmitRenderPhase(s)`, `FabricRenderPipeline`, `InvalidateRenderStateCallback` | |

**Removed recently:**
- 26.1: `HudRenderCallback`, the `fabric` mod id, `fabric-convention-tags-v1`, `fabric-loot-api-v2`
- 26.3: `CompostingChanceRegistry`, `FuelRegistry`, `FabricPotionBrewingBuilder`, `Strippable`/`Tillable`/`FlattenableBlockRegistry`
- 26.4: `EntityRendererRegistry`, `BlockEntityRendererRegistry` (use vanilla registries), `PoiHelper`, `ArgumentTypeRegistry`

**New in 26.4:** JIT event invokers (`EventFactory.create(..., Behavior)`). Existing `createArrayBacked` still works.

## 6. Input, player and network changes since 1.16 (checklist for movement and combat modules)

| Landed | Change | Impact |
|---|---|---|
| 1.19 | Sequence numbers on `ServerboundUseItemPacket` / `UseItemOn` / `PlayerAction` (`BlockStatePredictionHandler`). Verified: absent in yarn 1.18.2 docs, present in 1.19. | Packet-forging modules (FastPlace, Nuker, AutoEat) must use the prediction sequence (`MultiPlayerGameMode` handles it). |
| 1.19 to 1.19.1 | Chat signing / profile keys. `enforce-secure-profile` was added in 22w17a and defaults to true. | See section 9. |
| 1.20.3 (23w43a) | `/tick` and `TickRateManager`. Client timing follows the server tick rate. | Timer module. |
| 1.20.5 | Reach and step became attributes: `Attributes.ENTITY_INTERACTION_RANGE`, `BLOCK_INTERACTION_RANGE`, `STEP_HEIGHT` (`getPickRange` became `blockInteractionRange` / `entityInteractionRange`). Verified via yarn 1.20.5 docs. Attribute constants later dropped their `GENERIC_`/`PLAYER_` prefixes (exact version unverified). | Reach, Step. Servers validate against the attribute. |
| 1.21 | `DeltaTracker` replaced `net.minecraft.client.Timer` (now `DeltaTracker$Timer`). | Timer module: hook `DeltaTracker$Timer`. Exact 26.4 method names unverified. |
| 1.21.2 | `Input` split into `ClientInput` (client) and the record `net.minecraft.world.entity.player.Input(forward, backward, left, right, jump, shift, sprint)`. `LocalPlayer#input` is a `ClientInput`. `ServerboundPlayerInputPacket` became a record carrying `Input`. | Sprint, Sneak, InvMove, AutoWalk. |
| 1.21.2 | `ServerboundMovePlayerPacket` gained `horizontalCollision` (flags byte alongside `onGround`). Verified: absent in yarn 1.21.1, present in 1.21.2/1.21.3. | Fly, NoFall, Spider: packets must carry plausible flags. |
| 1.21.5 | `HashedStack`: `ServerboundContainerClickPacket` became a record with hashed stacks instead of full `ItemStack`s. | InvManager, ChestStealer, AutoArmor. |
| 1.21.6 | `ServerboundPlayerCommandPacket$Action#PRESS/RELEASE_SHIFT_KEY` removed. Sneaking travels in the `PlayerInput` packet. | Sneak, legit-sneak spoofing. Sprint `START/STOP_SPRINTING` is not listed as removed through 26.4 (unverified). |
| 1.21.9 | `KeyEvent`, `MouseButtonEvent` (with `MouseButtonInfo`) and `CharacterEvent` records replace raw key/scancode/modifier ints in `keyPressed`, `mouseClicked`, `charTyped`, `KeyMapping#matches` and more. Adds `KeyMapping.Category` and an options-level `sprintWindow`. | All GUI and keybind code. |
| 1.21.11 | `ServerboundInteractPacket#isWithinRange`. Added `DataComponents.USE_EFFECTS` (can-sprint-while-using, movement scalar). | NoSlow. |
| 26.1 | **`ServerboundAttackPacket` is new**, so attacks have their own packet. `ServerboundInteractPacket` is a record taking a `Vec3`. `Entity#interactAt` and `MultiPlayerGameMode#interactAt` were removed, and `interact` now takes `EntityHitResult`. `ServerboundContainerClickPacket` takes `ContainerInput` instead of `ClickType`. `ItemStack` cannot be created before a world loads (`ItemStackTemplate`). | KillAura, Criticals, TriggerBot, Velocity, GUI item icons. |
| 26.2 | `Minecraft.screen` became `gui.screen()`. `ChatFormatting` was mostly replaced by `Style`. | All UI code. |
| 26.3 | **GLFW replaced by SDL3.** Key values are now SDL scancodes and all mouse button constants changed. Use `InputConstants` or `SDLScancode`. `KeyEvent.scancode` was renamed `keycode`. Text widgets must call `Minecraft#onTextInputFocusChange` or typing breaks. | **Stored keybind ints from the 1.16 config are invalid.** Persist keys by name (`InputConstants.Key#getName`), not by int. |
| 26.4 | Login: encryption and compression are applied explicitly (`ClientboundApplyOptionsPacket` / `minecraft:apply_options`, `SessionKeyExchange`). Added `minecraft:mod_list` payload. Commands serialize through codecs. | Anything that touches the login pipeline (Via, proxies). |

## 7. Multi-version support

- **ViaFabricPlus** (GPL-3.0, https://github.com/ViaVersion/ViaFabricPlus):
  - Latest release **5.1.4** (2026-11-24) is for **26.3 only**.
  - Branch `ver/26.4` exists. The last commits on 2026-12-08/09 were "Minecraft 26.4" and "Add remaining 26.4 key exchange provider", at version **5.2.0-SNAPSHOT**. There is no 26.4 release on Modrinth.
  - **26.x is supported as the host version**, with branches ver/26.1 through ver/26.4.
  - Public API: `ViaFabricPlus.api()` returns `ViaFabricPlusAPI`, with `protocolTranslation()` (target version, per-connection version, version-change listener), `conversions()`, `limitations()` and `screens()`.
  - Artifacts: `com.viaversion:viafabricplus-api` (compileOnly) and `com.viaversion:viafabricplus` (runtime), from `https://repo.viaversion.com`. Docs: https://github.com/ViaVersion/ViaFabricPlus/blob/ver/26.3/docs/DEVELOPER_API.md
- **ViaFabric** (GPL-3.0): `0.4.22+197-26.x`, alpha, covering 26.1 to 26.3. It is the generic ViaVersion port. For a client joining old servers, ViaFabricPlus is the right tool.
- **Recommendation: confirmed.**
  - Declare `"suggests": {"viafabricplus": "*"}` and use `compileOnly` against `viafabricplus-api`.
  - Gate version-specific module behavior (for example 1.8 combat or no-sprint-reset) behind `FabricLoader.isModLoaded("viafabricplus")` and the API's target-version listener.
  - **Do not bundle Via.** Bundling means GPL code in your jar, a huge dependency surface, and a release lag every drop.

## 8. Reference projects and libraries

These are for architecture reference only. All the clients are **GPL-3.0**, so do not copy code unless the project itself is GPL-3.0.

| Project | MC (default branch, 2026-12-11) | Event bus | 2D/3D rendering | Fonts | License |
|---|---|---|---|---|---|
| Meteor Client (https://github.com/MeteorDevelopment/meteor-client) | **26.3** (`libs.versions.toml`: minecraft 26.3, loom 1.18-SNAPSHOT, fabric-api 0.162.0+26.3, loader 0.19.5) | **Orbit** (`@EventHandler`, lambda factory) | Custom `MeteorRenderPipelines` + `MeshBuilder`/`MeshRenderer` (own `RenderPass`) + `Renderer2D`/`Renderer3D`. Own GLSL incl. dual blur and outline post-process. Separate `meteor-client-sodium/lithium/indigo.mixins.json` with an `IMixinConfigPlugin` | STB TrueType atlas (`renderer/text/Font.java`, `org.lwjgl.stb`), bundled .ttf files, `CustomTextRenderer` + `VanillaTextRenderer` | GPL-3.0 |
| Wurst 7 (https://github.com/Wurst-Imperium/Wurst7) | **26.4** (v7.58-MC26.4, loom 1.19-SNAPSHOT, fabric-api 0.169.3+26.4) | Own `EventManager`: `Listener` interfaces keyed by class, `Event#fire(ArrayList<L>)` | `WurstShaderPipelines` (custom `RenderPipeline` snippets) + `WurstRenderLayers` (custom `RenderType.create`). XRay has sodium-specific mixins (`mixin/xray/sodium/*`) | Vanilla `Font` (no bundled TTF) | GPL-3.0 |
| LiquidBounce nextgen (https://github.com/CCBlueX/LiquidBounce) | **26.3** (`mod_mc_version=>26.2 <26.4`, loom 1.19-SNAPSHOT) | Kotlin `EventManager` with handler DSL | Kotlin `ClientRenderPipelines`, `BlurEffectRenderer`, custom render passes. Main UI is a web theme (Svelte `src-theme`) rendered via a CEF addon | AWT-baked glyph pages (`render/engine/font/GlyphPage.kt`, dynamic glyph cache) | GPL-3.0 |
| ThunderHack-Recode (https://github.com/Pan4ur/ThunderHack-Recode) | **1.21** (yarn). **Archived 2024-11**, no 26.x | - | - | - | GPL-3.0 |

**Libraries:**
- **MixinExtras.** Bundled with Fabric Loader since 0.15.0 ("Include MixinExtras (#854)"). Loader 0.20.1 ships **0.5.5**, which is also the latest on Maven Central. **Do not shade it.**
- **Orbit.** `meteordevelopment:orbit:0.2.4` (2023-12-08) from https://maven.meteordev.org/releases. MIT. Works on Java 25: Meteor 26.3 uses it.
- **MinecraftAuth** (Microsoft login). `net.raphimc:MinecraftAuth:5.0.2` (2026-07-25) on Maven Central. LGPL-3.0. Meteor uses 5.0.2. LiquidBounce uses its fork 5.0.3-SNAPSHOT.
- **Discord RPC:**
  - `meteordevelopment:discord-ipc:1.1` (MIT, pure-Java IPC, used by Meteor on Java 25)
  - CDAGaming/DiscordIPC (Apache-2.0, maintained 2026)
  - jagrosh/DiscordIPC (Apache-2.0, stale)
  - JnCrMx/discord-game-sdk4j (MIT, native GameSDK bindings)
  - Avoid MinnDevelopment/java-discord-rpc, which is archived.
- **Event bus choice.** Orbit is fine. You could also keep a small reflection-free bus of your own, as Wurst does. The old reflection-based bus should become `LambdaMetafactory` or Orbit-style dispatch.

## 9. Account switching on 26.x

- **`Minecraft.user` is `private final`.** In-Game Account Switcher (26.3) shadows it as `@Shadow @Final private User user;`, and both IAS and Auth Me use `@Accessor @Mutable` setters.
- **`User` constructor:** `new User(String name, UUID profileId, String accessToken, Optional<String> xuid, Optional<String> clientId)`, as used by Auth Me on 26.3.
- **What must be replaced when swapping.** This list is from Auth Me `SessionUtils.setUser` (MIT, https://github.com/axieum/authme/blob/main/common/src/main/java/me/axieum/mcmod/authme/api/util/SessionUtils.java) and IAS `MinecraftAccessor` (LGPL-3.0):
  1. `user`
  2. `profileFuture` (`services().sessionService().fetchProfile`)
  3. `offlineDeveloperMode`
  4. `userApiService` (via `MinecraftServicesDiscoveryService.create(proxy, online).createUserApiService(token)`)
  5. `userPropertiesFuture` (IAS)
  6. `services` (IAS)
  7. `remoteFriendListUpdateHandler` + `PlayerSocialManager` (`FriendsService`)
  8. **`profileKeyPairManager = ProfileKeyPairManager.create(userApiService, user, gameDir)`**
  9. `reportingContext = ReportingContext.create(env, userApiService)`
  10. `telemetryManager` (IAS)
  11. The splash manager's user (`gui.splashManager()`, a 26.2 Gui reorg)
  12. The Realms client/data fetcher
- **Chat signing.** The profile key pair comes from Mojang services for the active MSA token.
  - If you skip recreating `ProfileKeyPairManager`, you send the previous account's key, and chat is rejected or flagged.
  - Offline or cracked sessions have no signed key. Servers with `enforce-secure-profile=true`, the default, "only allow players with a Mojang-signed public key to join" (https://minecraft.wiki/w/Server.properties).
  - Swap only while disconnected.
- **Microsoft login.** MinecraftAuth 5.0.2 (device-code or local-webserver flows) produces the MC access token and profile, which feed `new User(...)`. Persist refresh tokens encrypted, never in plain text in config.

## 10. Compatibility with performance and UI mods

**Current versions for 26.4,** from the Modrinth API on 2026-12-11:

| Mod | 26.4 | 26.3 |
|---|---|---|
| Sodium | `mc26.4-0.9.4-fabric` (2026-12-08) | `mc26.3-0.9.4-fabric` |
| Iris | `1.12.4+26.4-fabric` (2026-12-10) | `1.12.3+26.3-fabric` |
| Lithium | `mc26.4-0.27.0-fabric` | `mc26.3-0.26.6-fabric` |
| ImmediatelyFast | `1.18.0+26.4-fabric` | `1.17.1+26.3-fabric` |
| Mod Menu | **`22.0.0-rc.1` (beta)** | `21.0.3` |

Sodium is licensed PolyForm Shield 1.0.0 and has Vulkan draw-context code (`VKDrawContext`). Iris (LGPL-3.0) has an `iris/vulkan` package. Whether Iris shaderpacks run on the Vulkan backend is unverified.

**Rules:**
1. **No `@Overwrite`.** The template mixin json sets `"overwrites": {"requireAnnotations": true}`.
2. Prefer MixinExtras `@WrapOperation`, `@ModifyExpressionValue`, `@ModifyReturnValue` and `@WrapWithCondition` over `@Redirect`, `@ModifyVariable` or cancelling at `HEAD`, so you chain with other mods. Use `@Local` instead of capture-locals.
3. **Sodium replaces chunk meshing,** and Fabric's Indigo renderer replaces vanilla block rendering when Sodium is absent. Block-render hooks such as XRay, BlockESP-in-mesh and WallHack need three paths:
   - vanilla
   - Indigo (Meteor `mixin/indigo/AltModelBlockRendererImplMixin`)
   - Sodium (Meteor `mixin/sodium/*`: `AbstractBlockRenderContextMixin`, `SodiumBlockRendererMixin`, `SodiumChunkBuilderMeshingTaskMixin`, fluid renderers; Wurst `mixin/xray/sodium/*`)

   Put them in separate `"required": false` mixin configs gated by an `IMixinConfigPlugin` that checks `isModLoaded`.
4. **Lithium replaces collision code.** Meteor has `ChunkAwareBlockCollisionSweeperMixin` and `LithiumEntityCollisionsMixin`. Jesus, Phase, NoClip and AntiCactus hooks on vanilla collision methods silently stop firing with Lithium installed.
5. **ImmediatelyFast and Iris** hook GUI, text and world rendering. Do not mixin into `GuiRenderer`, `Font` or feature-renderer internals when a public API exists (`HudElementRegistry`, `LevelRenderEvents`, `GuiPipeline`). Avoid global render-state toggles. Test with Iris shaders on, since Iris swaps pipelines and framebuffers.
6. **Mod Menu.** Provide a `modmenu` entrypoint for the config screen and keep it `compileOnly`. 26.4 is still RC.
7. Declare `breaks` ranges for known-incompatible versions, as Meteor does (for example `"sodium": "<0.9.1"`).

## 11. Converting MCP 1.16.4 names to Mojang names (pre-port step)

**(a) Mojang official mappings for 1.16.4.** The version JSON is https://piston-meta.mojang.com/v1/packages/596ad61fda7612d9edf8881cf81869276bdb7f82/1.16.4.json.
- `client_mappings`: https://piston-data.mojang.com/v1/objects/0837de813d1a6b67e23da3c520a84e872c8d2f0e/client.txt (5,746,047 bytes, sha1 `0837de81...`). It returns HTTP 200.
- `server_mappings`: `.../d9ae0e8e28475254855430ff051daaa0dd041a08/server.txt`.
- The format is ProGuard (Mojang name to obf).
- Note that 1.16.4 runs on Java 8 (`jre-legacy`).

**(b) MCP artifacts. All are still downloadable** (HTTP 200 on 2026-12-11):
- **MCPConfig 1.16.4** (obf to SRG, `config/joined.tsrg`, TSRG v1; classes map to MCP class names such as `net/minecraft/util/math/vector/Matrix3f`, and members map to `field_xxx_`/`func_xxx_`):
  - https://maven.minecraftforge.net/de/oceanlabs/mcp/mcp_config/1.16.4/mcp_config-1.16.4.zip
  - Timestamped variant: `.../mcp_config/1.16.4-20201102.104115/mcp_config-1.16.4-20201102.104115.zip`
  - Also on GitHub: https://github.com/MinecraftForge/MCPConfig/tree/master/versions/release/1.16.4 (`joined.tsrg`, `constructors.txt`)
- **MCP names** (SRG to MCP CSVs: `fields.csv`, `methods.csv`, `params.csv`). **There is no `mcp_stable` for 1.16;** the last stable is `60-1.15`. Use the snapshots:
  - https://maven.minecraftforge.net/de/oceanlabs/mcp/mcp_snapshot/20201028-1.16.3/mcp_snapshot-20201028-1.16.3.zip. This is the usual 1.16.4 choice: Forge MDK and MCP-Reborn's `1.16` branch use `snapshot 20201028-1.16.3`.
  - https://maven.minecraftforge.net/de/oceanlabs/mcp/mcp_snapshot/20210309-1.16.4/mcp_snapshot-20210309-1.16.4.zip, the final one.
  - Check the old client's build config to find which snapshot it actually used.

**(c) Tools:**
- **mapping-io**, `net.fabricmc:mapping-io:0.9.2` on maven.fabricmc.net, MIT. It reads and writes TSRG, TSRG2, ProGuard, Tiny v1/v2, SRG/XSRG/CSRG, Enigma and IntelliJ migration maps. **There is no MCP CSV reader**, so apply the CSVs yourself, which is about 30 lines.
- **Ravel**, an IntelliJ plugin. https://github.com/badasintended/ravel, MIT, v0.6.4 (2026-03-24). JetBrains Marketplace id 28938. It is PSI and mapping-io based, remaps Java, Kotlin and Mixins, and can **chain several mapping files** with chosen source/target namespaces. Fabric used it to move Fabric API from Yarn to Mojmap (https://docs.fabricmc.net/develop/porting/mappings/).
- **Mercury.** The CadixDev original is `org.cadixdev:mercury:0.1.0` (2021, EPL-2.0, effectively unmaintained). The maintained fork is **`net.fabricmc:mercury:0.4.3`** (2025-10-31) plus `net.fabricmc:mercurymixin:0.2.2`, which Loom's `migrateMappings` uses. JDT-based, needs a full classpath.
- **Lorenz.** `org.cadixdev:lorenz:0.5.8` + `lorenz-io-proguard:0.5.8` (2021), a mapping model for Mercury. Superseded in practice by mapping-io.
- **ForgeGradle `updateMappings`.** Community-documented as `gradlew -PUPDATE_MAPPINGS="1.16.5" -PUPDATE_MAPPINGS_CHANNEL="official" updateMappings`, requiring ForgeGradle 4.1/5.x userdev (https://github.com/SizableShrimp/Forge-Class-Remapper, https://gist.github.com/gigaherz/6fc52ee532f36ec432db62458c1620b5). **Unverified** for an MCP-Reborn-style `forgedev.mcp` project.
- **Lookups:**
  - Linkie (https://linkie.shedaniel.dev/mappings). Its MCP namespace is built from Forge maven `mcp_config` + `mcp_snapshot` (see linkie-core `MCPNamespace.kt`), and it can translate MCP to Mojang. It is a JS app, so I could not fetch-verify the UI.
  - https://mappings.dev/1.16.4/... shows obf, Mojang, Intermediary, Yarn and SRG per class, but **not MCP member names**.
- **MCP-Reborn** (https://github.com/Hexeption/MCP-Reborn). Branch `1.16` uses snapshot 20201028-1.16.3; branch **`1.16-MOJO` uses `official` mappings** (both are set to 1.16.5). Its README warns that you cannot publish generated code.

**Recommended route (quickest reliable):**
1. **Build one MCP-to-Mojang mapping file** with a small mapping-io program:
   1. Read `joined.tsrg`, giving obf to (MCP class, SRG members).
   2. Rename members from SRG to MCP using the CSVs. **Keep SRG-only entries too:** 1.16 code still contains `func_12345_a` and `field_..._` where MCP had no name. Emit both the MCP name and the SRG id as sources.
   3. Read `client.txt` with the ProGuard reader and switch namespaces to get obf to Mojang.
   4. Join on obf and write Tiny v2 with namespaces `mcp` and `mojang`.
2. **Remap only the client's own packages with Ravel** in IntelliJ, with the project still resolving against its MCP-named 1.16.4 game source. Mercury plus a classpath is the CLI alternative.
3. **Verify by compiling** against Mojang-named 1.16.4. Use either the MCP-Reborn `1.16-MOJO` branch with `minecraft_version` switched to 1.16.4, or a Loom `net.fabricmc.fabric-loom-remap` project on 1.16.4 with `mappings loom.officialMojangMappings()`. Compile errors list what the mapping missed.
4. **Do not remap the edits inside vanilla classes.** Extract them as a diff against a clean MCP 1.16.4 decompile; that gives you the list of hook points. Re-implement each as a Fabric mixin or event on 26.4, where most targets changed anyway.
5. Use Linkie or mappings.dev for one-off lookups. After this step, the 1.16 to 26.4 API changes in sections 4 to 6 still have to be done by hand, guided by the primers.
