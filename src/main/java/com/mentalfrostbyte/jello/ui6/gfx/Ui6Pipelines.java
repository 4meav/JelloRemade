package com.mentalfrostbyte.jello.ui6.gfx;

import com.mentalfrostbyte.compat.pipeline.SigmaPipelines;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;

import java.util.List;
import java.util.Optional;
import net.minecraft.client.renderer.RenderPassLayouts;

/**
 * The render pipelines of Jello UI 6.
 *
 * <p>The GUI pipelines ({@link #SHAPE}, {@link #SHADOW}, {@link #IMAGE}, {@link #TEXT}, {@link #GLASS}) share
 * {@code core/ui6.vsh} and the Sigma GUI vertex format, and differ in the fragment shader; the two Kawase pipelines are
 * full-screen passes that build the glass backdrop.
 *
 * <p>They are <b>not</b> registered with the resource reload. A GLSL mistake in a registered pipeline fails the whole
 * client at boot; here the first use goes through {@link #ready()}, which compiles all of them inside a try block, logs
 * once and turns UI 6 drawing off if one is broken. Drawing code asks {@link #ready()} first.
 */
public final class Ui6Pipelines {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NAMESPACE = "sigma";
    /** Adds the source, weighted by its alpha, and leaves the target's alpha. */
    private static final BlendFunction ADDITIVE = new BlendFunction(
            BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ZERO, BlendFactor.ONE);

    private static final RenderPipeline.Snippet GUI_SNIPPET = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withColorTargetState(new ColorTargetState(SigmaPipelines.SIGMA_BLEND))
            .withDepthStencilState(Optional.empty())
            .withCull(false)
            .withVertexBinding(0, SigmaPipelines.SIGMA_GUI_FORMAT)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .buildSnippet();

    /** Rounded box with fill and border (also circles and lines). */
    public static final RenderPipeline SHAPE = gui("shape", false);
    /** Gaussian soft shadow of a rounded box. */
    public static final RenderPipeline SHADOW = gui("shadow", false);
    /** A mipmapped texture clipped to a rounded box. */
    public static final RenderPipeline IMAGE = gui("image", true);
    /** Glyphs from a font atlas. */
    public static final RenderPipeline TEXT = gui("text", true);
    /** Blurred backdrop with tint and lit edge. */
    public static final RenderPipeline GLASS = gui("glass", true);

    /** Ring segment with round caps. */
    public static final RenderPipeline ARC = gui("arc", false);
    /** Ring slice with flat ends. */
    public static final RenderPipeline SECTOR = gui("sector", false);
    /** Filled triangle. */
    public static final RenderPipeline TRIANGLE = gui("triangle", false);

    /** Dual Kawase downsample (the source is twice the target). */
    public static final RenderPipeline KAWASE_DOWN = kawase("down");
    /** Dual Kawase upsample (the source is half the target). */
    public static final RenderPipeline KAWASE_UP = kawase("up");
    /** A plain copy, turned the right way up ({@link Ui6WorldShot}). */
    public static final RenderPipeline KAWASE_FLIP = kawase("flip");

    /** {@link Ui6World}: through walls, depth tested, and both again blending additively. */
    public static final RenderPipeline WORLD = world("world", false, false);
    public static final RenderPipeline WORLD_DEPTH = world("world_depth", true, false);
    public static final RenderPipeline WORLD_ADD = world("world_add", false, true);
    public static final RenderPipeline WORLD_ADD_DEPTH = world("world_add_depth", true, true);
    /** {@link Ui6World}'s mask pass. */
    public static final RenderPipeline WORLD_MASK = worldBuilder("world_mask")
            .withShaderDefine("UI6_WORLD_MASK")
            .withColorTargetState(ColorTargetState.DEFAULT)
            .build();

    private static final List<RenderPipeline> ALL = List.of(SHAPE, SHADOW, IMAGE, TEXT, GLASS, ARC, SECTOR,
            TRIANGLE, KAWASE_DOWN, KAWASE_UP, KAWASE_FLIP, WORLD, WORLD_DEPTH, WORLD_ADD, WORLD_ADD_DEPTH, WORLD_MASK);

    /** 0 not tried yet, 1 every pipeline compiled, -1 one failed. */
    private static int state;

    private Ui6Pipelines() {
    }

    private static RenderPipeline gui(String name, boolean textured) {
        RenderPipeline.Builder builder = RenderPipeline.builder(GUI_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath(NAMESPACE, "pipeline/ui6_" + name))
                .withVertexShader(Identifier.fromNamespaceAndPath(NAMESPACE, "core/ui6"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(NAMESPACE, "core/ui6_" + name));
        if (textured) {
            builder.withBindGroupLayout(BindGroupLayouts.SAMPLER0);
        }

        return builder.build();
    }

    private static RenderPipeline.Builder worldBuilder(String name) {
        return RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath(NAMESPACE, "pipeline/ui6_" + name))
                .withVertexShader(Identifier.fromNamespaceAndPath(NAMESPACE, "core/ui6_world"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(NAMESPACE, "core/ui6_world"))
                .withCull(false)
                .withVertexBinding(0, SigmaPipelines.SIGMA_WORLD_FORMAT)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES);
    }

    private static RenderPipeline world(String name, boolean depthTest, boolean additive) {
        BindGroupLayout samplers = BindGroupLayout.builder()
                .withUniform("Ui6Mask", UniformType.COMBINED_IMAGE_SAMPLER)
                .build();
        return worldBuilder(name)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                .withBindGroupLayout(samplers)
                .withColorTargetState(new ColorTargetState(additive ? ADDITIVE : SigmaPipelines.SIGMA_BLEND))
                // reverse Z: nearer is greater; the canvas never writes depth
                .withDepthStencilState(depthTest
                        ? Optional.of(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
                        : Optional.empty())
                .build();
    }

    private static RenderPipeline kawase(String direction) {
        return RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath(NAMESPACE, "pipeline/ui6_kawase_" + direction))
                .withVertexShader(Identifier.withDefaultNamespace("core/screentriangle"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(NAMESPACE, "core/ui6_kawase_" + direction))
                .withShaderDefine("UI6_KAWASE_OFFSET", 1.0F)
                .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
                .withColorTargetState(ColorTargetState.DEFAULT)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .build();
    }

    /**
     * True when every UI 6 pipeline compiles. The first call compiles them (a small hitch, once); a failure is logged
     * and every later call returns false, so UI 6 draws nothing instead of crashing the frame.
     */
    public static boolean ready() {
        if (state == 0) {
            state = 1;
            for (RenderPipeline pipeline : ALL) {
                try {
                    RenderSystem.getCompiledPipeline(pipeline, RenderPassLayouts.COLOR_ONLY.subpass(0));
                } catch (Throwable t) {
                    LOGGER.error("UI 6 pipeline {} failed to compile, UI 6 drawing is off", pipeline.getLocation(), t);
                    state = -1;
                    break;
                }
            }
        }

        return state > 0;
    }
}
