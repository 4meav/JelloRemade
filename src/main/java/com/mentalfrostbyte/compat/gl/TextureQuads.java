package com.mentalfrostbyte.compat.gl;

import com.mentalfrostbyte.compat.pipeline.SigmaPipelines;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;

/**
 * A render target's colour texture drawn into a rectangle of the Sigma 2D frame, opaque, clipped by the current
 * scissor. {@link GuiBridge#drawRenderTarget} covers the whole window; this one scales the whole texture into the
 * rectangle, as 1.16 {@code RearView.renderFramebuffer} did with its own viewport. Added by lane M5 for RearView,
 * without changes to the rest of the package.
 */
public final class TextureQuads {
    private TextureQuads() {
    }

    /**
     * @param x      left edge in Sigma units (1.16 window pixels)
     * @param y      top edge in Sigma units
     * @param linear linear filtering; false samples nearest like a 1.16 {@code Framebuffer} texture
     */
    public static void drawRenderTarget(GpuTextureView view, float x, float y, float width, float height, boolean linear) {
        drawRenderTarget(view, x, y, width, height, linear, false);
    }

    /** @param mirror flipped left to right, like a car mirror */
    public static void drawRenderTarget(GpuTextureView view, float x, float y, float width, float height, boolean linear,
                                        boolean mirror) {
        if (GlState.target == null) {
            GlState.warnOnce("render-target-quad-outside-frame", "render target quad outside a Sigma 2D frame dropped");
            return;
        }

        GlState.flushBatch();
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(linear ? FilterMode.LINEAR : FilterMode.NEAREST);
        float scale = SigmaFrame.guiUnitsPerSigmaUnit();
        // Render target rows start at the bottom: v = 1 at the top edge.
        GlState.emitExternalQuad(SigmaPipelines.gui(true, false), view, sampler, x * scale, y * scale, (x + width) * scale,
                (y + height) * scale, mirror ? 1.0F : 0.0F, 1.0F, mirror ? 0.0F : 1.0F, 0.0F, GlState.ALPHA_TEST_OFF);
        GlState.flushBatch();
    }
}
