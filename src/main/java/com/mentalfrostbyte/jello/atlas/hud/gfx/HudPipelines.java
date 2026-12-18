package com.mentalfrostbyte.jello.atlas.hud.gfx;

import com.mentalfrostbyte.compat.pipeline.SigmaPipelines;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;

import java.util.Optional;
import net.minecraft.client.renderer.RenderPassLayouts;

/**
 * The one pipeline of the Atlas HUD: triangles with per-vertex colour, optionally textured, clipped by a rounded box. It
 * reuses UI 6's vertex shader and vertex format, so {@code Ui6Element} carries the vertices. Like UI 6, it is not
 * registered with the resource reload: a shader mistake turns this drawing off instead of failing the client at boot.
 */
final class HudPipelines {
    private static final Logger LOGGER = LogUtils.getLogger();

    static final RenderPipeline MASK = RenderPipeline.builder(RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                    .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                    .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                    .withColorTargetState(new ColorTargetState(SigmaPipelines.SIGMA_BLEND))
                    .withDepthStencilState(Optional.empty())
                    .withCull(false)
                    .withVertexBinding(0, SigmaPipelines.SIGMA_GUI_FORMAT)
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .buildSnippet())
            .withLocation(Identifier.fromNamespaceAndPath("sigma", "pipeline/atlashud_mask"))
            .withVertexShader(Identifier.fromNamespaceAndPath("sigma", "core/ui6"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("sigma", "core/atlashud_mask"))
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .build();

    private static int state;

    private HudPipelines() {
    }

    static boolean ready() {
        if (state == 0) {
            state = 1;
            try {
                RenderSystem.getCompiledPipeline(MASK, RenderPassLayouts.COLOR_ONLY.subpass(0));
            } catch (Throwable t) {
                LOGGER.error("Atlas HUD pipeline failed to compile, its drawing is off", t);
                state = -1;
            }
        }
        return state > 0;
    }
}
