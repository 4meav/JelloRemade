package com.mentalfrostbyte.compat.pipeline;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Pipelines;
import java.lang.reflect.Field;
import java.util.ArrayList;

/**
 * Render pipelines of the GL 1.x compat layer (doc 04 section 6.2).
 * <p>
 * Every Sigma pipeline shares one vertex format so a single CPU emitter serves all of them:
 * <ul>
 *     <li>{@code Position} GUI units (the 26.x GUI projection multiplies back to framebuffer px)</li>
 *     <li>{@code Color} current GL color (unorm8)</li>
 *     <li>{@code UV0} texture coordinate (ignored by untextured pipelines)</li>
 *     <li>{@code UV1}/{@code UV2} scissor rect min/max in framebuffer px, top-left origin</li>
 *     <li>{@code UV3} the vertex position in framebuffer px, top-left origin (for the shader scissor)</li>
 *     <li>{@code LineWidth} packed alpha test, {@code func * 4 + ref}</li>
 * </ul>
 * Geometry is always emitted as independent triangles; QUADS and TRIANGLE_FAN are converted on the CPU.
 * All pipelines blend like {@code blendFuncSeparate(SRC_ALPHA, ONE_MINUS_SRC_ALPHA, ONE, ZERO)}, no depth, no culling.
 */
public final class SigmaPipelines {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NAMESPACE = "sigma";
    public static final VertexFormat SIGMA_GUI_FORMAT = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("UV1", GpuFormat.RG16_SINT)
            .addAttribute("UV2", GpuFormat.RG16_SINT)
            .addAttribute("UV3", GpuFormat.RG32_FLOAT)
            .addAttribute("LineWidth", GpuFormat.R32_FLOAT)
            .build();

    /** GL {@code blendFuncSeparate(770, 771, 1, 0)}. */
    public static final BlendFunction SIGMA_BLEND = new BlendFunction(
            BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ONE, BlendFactor.ZERO);

    private static final RenderPipeline.Snippet SIGMA_GUI_SNIPPET = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withColorTargetState(new ColorTargetState(SIGMA_BLEND))
            .withDepthStencilState(Optional.empty())
            .withCull(false)
            .withVertexBinding(0, SIGMA_GUI_FORMAT)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .buildSnippet();

    /** Untextured fills (POSITION / POSITION_COLOR). */
    public static final RenderPipeline GUI_COLOR = RenderPipelines.register(
            RenderPipeline.builder(SIGMA_GUI_SNIPPET)
                    .withLocation(id("pipeline/gui_color"))
                    .withVertexShader(id("core/gui_color"))
                    .withFragmentShader(id("core/gui_color"))
                    .build());

    /** Textured quads with GL_MODULATE (Slick textures, font atlases). */
    public static final RenderPipeline GUI_TEX = RenderPipelines.register(
            RenderPipeline.builder(SIGMA_GUI_SNIPPET)
                    .withLocation(id("pipeline/gui_tex"))
                    .withVertexShader(id("core/gui_tex"))
                    .withFragmentShader(id("core/gui_tex"))
                    .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                    .build());

    /**
     * {@link #GUI_COLOR} with {@code GL_BLEND} off: 1.16 RenderUtil fills end with {@code disableBlend()} and Slick text
     * inherits that state, so text and fills after them are drawn unblended (alpha test only).
     */
    public static final RenderPipeline GUI_COLOR_OPAQUE = RenderPipelines.register(
            RenderPipeline.builder(SIGMA_GUI_SNIPPET)
                    .withLocation(id("pipeline/gui_color_opaque"))
                    .withVertexShader(id("core/gui_color"))
                    .withFragmentShader(id("core/gui_color"))
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .build());

    /** {@link #GUI_TEX} with {@code GL_BLEND} off. */
    public static final RenderPipeline GUI_TEX_OPAQUE = RenderPipelines.register(
            RenderPipeline.builder(SIGMA_GUI_SNIPPET)
                    .withLocation(id("pipeline/gui_tex_opaque"))
                    .withVertexShader(id("core/gui_tex"))
                    .withFragmentShader(id("core/gui_tex"))
                    .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .build());

    /**
     * Jello's floating panel with its drop shadow, computed per pixel ({@code core/gui_rounded}): UV0 is the offset from
     * the panel's inner rectangle in corner radii. Always blended, as 1.16's textured version was.
     */
    public static final RenderPipeline GUI_ROUNDED = RenderPipelines.register(
            RenderPipeline.builder(SIGMA_GUI_SNIPPET)
                    .withLocation(id("pipeline/gui_rounded"))
                    .withVertexShader(id("core/gui_tex"))
                    .withFragmentShader(id("core/gui_rounded"))
                    .build());

    /** Parameters of {@link #BLUR116}: {@code vec2 BlurDir; float Radius;} (std140). */
    public static final BindGroupLayout SIGMA_BLUR = BindGroupLayout.builder()
            .withUniform("SigmaBlur", UniformType.UNIFORM_BUFFER)
            .build();

    /**
     * One pass of 1.16's {@code blur} post program (box of {@code 2 * Radius + 1} texels along {@code BlurDir}), as a
     * full-screen triangle: {@code InSampler} in, the render pass's color target out, no blending.
     */
    public static final RenderPipeline BLUR116 = RenderPipelines.register(
            RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                    .withLocation(id("pipeline/blur116"))
                    .withVertexShader(Identifier.withDefaultNamespace("core/screenquad"))
                    .withFragmentShader(id("core/blur116"))
                    .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
                    .withBindGroupLayout(SIGMA_BLUR)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .build());

    /** GUI stencil emulation: a draw into a mask texture (writes 1 where the fragment passes scissor and alpha test). */
    public static final RenderPipeline GUI_MASK_WRITE = RenderPipelines.register(
            RenderPipeline.builder(SIGMA_GUI_SNIPPET)
                    .withLocation(id("pipeline/gui_mask_write"))
                    .withVertexShader(id("core/gui_color"))
                    .withFragmentShader(id("core/gui_color"))
                    .withShaderDefine("SIGMA_GUI_MASK_WRITE")
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .build());

    /**
     * GUI pipelines tested against a stencil mask texture ({@code Sampler1}), by {@code [textured][blend]}; the test
     * (pass where set / clear) is packed into the alpha-test value times 32.
     */
    private static final RenderPipeline[][] GUI_MASKED = new RenderPipeline[2][2];

    static {
        for (int t = 0; t < 2; t++) {
            for (int b = 0; b < 2; b++) {
                String name = t == 1 ? "gui_tex" : "gui_color";
                RenderPipeline.Builder builder = RenderPipeline.builder(SIGMA_GUI_SNIPPET)
                        .withLocation(id("pipeline/" + name + "_masked" + (b == 1 ? "" : "_opaque")))
                        .withVertexShader(id("core/" + name))
                        .withFragmentShader(id("core/" + name))
                        .withShaderDefine("SIGMA_GUI_MASK_TEST")
                        .withBindGroupLayout(t == 1 ? BindGroupLayouts.SAMPLER0_SAMPLER1 : BindGroupLayouts.SAMPLER1);
                if (b == 0) {
                    builder.withColorTargetState(ColorTargetState.DEFAULT);
                }

                GUI_MASKED[t][b] = RenderPipelines.register(builder.build());
            }
        }
    }

    /** The GUI pipeline for the GL texture and blend state. */
    public static RenderPipeline gui(boolean textured, boolean blend) {
        return textured ? (blend ? GUI_TEX : GUI_TEX_OPAQUE) : (blend ? GUI_COLOR : GUI_COLOR_OPAQUE);
    }

    /** As {@link #gui(boolean, boolean)}, tested against a GUI stencil mask when {@code masked}. */
    public static RenderPipeline gui(boolean textured, boolean blend, boolean masked) {
        return masked ? GUI_MASKED[textured ? 1 : 0][blend ? 1 : 0] : gui(textured, blend);
    }

    /**
     * World mode format (GL 1.x drawing inside {@code EventRender3D}): {@code Position} clip-space x, y, z, {@code Color},
     * {@code UV0} texture coordinate, {@code UV3} = (clip w, packed alpha test). Transform and wide-line expansion run on
     * the CPU, so the shaders take clip coordinates as they are.
     */
    public static final VertexFormat SIGMA_WORLD_FORMAT = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("UV3", GpuFormat.RG32_FLOAT)
            .build();

    private static final RenderPipeline.Snippet SIGMA_WORLD_SNIPPET = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withColorTargetState(new ColorTargetState(SIGMA_BLEND))
            .withCull(false)
            .withVertexBinding(0, SIGMA_WORLD_FORMAT)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .buildSnippet();

    /** Stencil emulation of a world pipeline: none, color draw tested against the mask, or a write into the mask. */
    public static final int MASK_NONE = 0, MASK_TEST = 1, MASK_WRITE = 2;

    private static final BindGroupLayout SIGMA_MASK = BindGroupLayout.builder()
            .withUniform("SigmaMask", UniformType.COMBINED_IMAGE_SAMPLER)
            .build();

    /**
     * World pipelines by {@code [mask kind][textured][CompareOp ordinal + 1]}, depth index 0 = no depth test. Depth is
     * never written.
     */
    private static final RenderPipeline[][][][] WORLD = new RenderPipeline[3][2][2][CompareOp.values().length + 1];

    static {
        // The common variants are registered so they compile with the resource reload; the rest compile on first use.
        for (int textured = 0; textured < 2; textured++) {
            boolean t = textured == 1;
            WORLD[MASK_NONE][1][textured][0] = RenderPipelines.register(worldPipeline(t, true, null, MASK_NONE));
            WORLD[MASK_NONE][1][textured][CompareOp.GREATER_THAN_OR_EQUAL.ordinal() + 1] =
                    RenderPipelines.register(worldPipeline(t, true, CompareOp.GREATER_THAN_OR_EQUAL, MASK_NONE));
            WORLD[MASK_TEST][1][textured][0] = RenderPipelines.register(worldPipeline(t, true, null, MASK_TEST));
            WORLD[MASK_WRITE][0][textured][0] = RenderPipelines.register(worldPipeline(t, false, null, MASK_WRITE));
        }
    }

    /**
     * The world pipeline for a texture state, blend state, depth test and stencil emulation kind.
     *
     * @param depthTest the 26.x (reverse Z) compare op, or null for no depth test
     * @param maskKind  {@link #MASK_NONE}, {@link #MASK_TEST} or {@link #MASK_WRITE} (mask writes ignore blend and depth)
     */
    public static RenderPipeline world(boolean textured, boolean blend, @Nullable CompareOp depthTest, int maskKind) {
        if (maskKind == MASK_WRITE) {
            depthTest = null;
            blend = false;
        }

        int b = blend ? 1 : 0;
        int t = textured ? 1 : 0;
        int d = depthTest == null ? 0 : depthTest.ordinal() + 1;
        RenderPipeline pipeline = WORLD[maskKind][b][t][d];
        if (pipeline == null) {
            pipeline = worldPipeline(textured, blend, depthTest, maskKind);
            WORLD[maskKind][b][t][d] = pipeline;
        }

        return pipeline;
    }

    private static RenderPipeline worldPipeline(boolean textured, boolean blend, @Nullable CompareOp depthTest, int maskKind) {
        String name = textured ? "world_tex" : "world_color";
        String suffix = (maskKind == MASK_TEST ? "_mask_test" : maskKind == MASK_WRITE ? "_mask_write" : "")
                + (blend || maskKind == MASK_WRITE ? "" : "_opaque")
                + (depthTest == null ? "" : "_depth_" + depthTest.name().toLowerCase(java.util.Locale.ROOT));
        RenderPipeline.Builder builder = RenderPipeline.builder(SIGMA_WORLD_SNIPPET)
                .withLocation(id("pipeline/" + name + suffix))
                .withVertexShader(id("core/" + name))
                .withFragmentShader(id("core/" + name))
                .withDepthStencilState(depthTest == null ? Optional.empty() : Optional.of(new DepthStencilState(depthTest, false)));
        if (textured) {
            builder.withBindGroupLayout(BindGroupLayouts.SAMPLER0);
        }

        if (!blend) {
            builder.withColorTargetState(ColorTargetState.DEFAULT);
        }

        if (maskKind == MASK_TEST) {
            builder.withShaderDefine("SIGMA_MASK_TEST").withBindGroupLayout(SIGMA_MASK);
        } else if (maskKind == MASK_WRITE) {
            // The mask target: no blending, the fragment writes the mask value.
            builder.withShaderDefine("SIGMA_MASK_WRITE").withColorTargetState(ColorTargetState.DEFAULT);
        }

        return builder.build();
    }

    private SigmaPipelines() {
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(NAMESPACE, path);
    }

    /** Forces class init so the pipelines are registered before the first resource reload. */
    public static void bootstrap() {
    }

    /**
     * Compiles every Sigma pipeline into the startup pipeline cache.
     * <p>
     * {@code GameRenderer.preloadUiShader} builds that cache (used until the first resource reload ends) from the
     * vanilla pack only, so Sigma's shaders are not visible to it and a Sigma draw during the startup reload (the
     * loading screen) would fail. Called at the end of {@code preloadUiShader}: Sigma shaders and includes are read
     * from the mod jar, everything else from the vanilla pack.
     */
    public static void preloadForStartup(ResourceManager vanillaResources, PipelineCache startupCache) {
        Map<Identifier, ShaderSource.CachedIncludeSource> includes = ShaderManager.listAllIncludes(vanillaResources);
        ShaderSource source = new ShaderSource() {
            @Override
            public @Nullable String getShader(Identifier id, ShaderType type) {
                Identifier file = type.idConverter().idToFile(id);
                try {
                    if (NAMESPACE.equals(id.getNamespace())) {
                        return readFromJar(file);
                    }

                    return vanillaResources.getResourceOrThrow(file).readAllAsString();
                } catch (IOException e) {
                    LOGGER.error("Couldn't preload shader {}", file, e);
                    return null;
                }
            }

            @Override
            public ShaderSource.@Nullable CachedIncludeSource getInclude(Identifier id) {
                if (!NAMESPACE.equals(id.getNamespace())) {
                    return includes.get(id);
                }

                return includes.computeIfAbsent(id, key -> {
                    Identifier file = Identifier.fromNamespaceAndPath(NAMESPACE, "shaders/include/" + key.getPath());
                    try {
                        return ShaderSource.CachedIncludeSource.create(key, readFromJar(file));
                    } catch (IOException e) {
                        LOGGER.error("Couldn't preload shader include {}", file, e);
                        return null;
                    }
                });
            }

            @Override
            public void close() {
                includes.values().forEach(ShaderSource.CachedIncludeSource::close);
            }
        };

        try (source) {
            List<RenderPipeline> pipelines = new ArrayList<>(List.of(GUI_COLOR, GUI_TEX, GUI_COLOR_OPAQUE, GUI_TEX_OPAQUE, GUI_ROUNDED, BLUR116));
            // every UI 6 pipeline: the loading screen draws with them, and one missing here turns UI 6 off for the session
            for (Field field : Ui6Pipelines.class.getFields()) {
                if (field.getType() == RenderPipeline.class) {
                    pipelines.add((RenderPipeline) field.get(null));
                }
            }
            for (RenderPipeline pipeline : pipelines) {
                CompiledRenderPipeline compiled = RenderSystem.getDevice()
                        .compilePipeline(pipeline, source, Util.backgroundExecutor())
                        .join()
                        .finishCompile();
                if (compiled != null) {
                    startupCache.insert(pipeline, compiled);
                } else {
                    LOGGER.error("Couldn't preload pipeline {}", pipeline.getLocation());
                }
            }
        } catch (IllegalAccessException e) {
            throw new AssertionError(e); // public fields
        }
    }

    private static String readFromJar(Identifier file) throws IOException {
        String path = "assets/" + file.getNamespace() + "/" + file.getPath();
        try (InputStream in = SigmaPipelines.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("Missing " + path);
            }

            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
