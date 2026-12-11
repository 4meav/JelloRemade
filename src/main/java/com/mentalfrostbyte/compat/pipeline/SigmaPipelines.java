package com.mentalfrostbyte.compat.pipeline;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.util.Optional;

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

    private SigmaPipelines() {
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("sigma", path);
    }

    /** Forces class init so the pipelines are registered before the first resource reload. */
    public static void bootstrap() {
    }
}
