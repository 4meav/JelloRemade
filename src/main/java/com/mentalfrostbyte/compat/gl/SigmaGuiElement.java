package com.mentalfrostbyte.compat.gl;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jspecify.annotations.Nullable;

/**
 * One flushed batch of compat-layer geometry, submitted to the 26.x {@code GuiRenderState}.
 * <p>
 * Vertices are already in GUI units (independent triangles). The scissor is applied in the fragment shader from
 * per-vertex data, so {@link #scissorArea()} is always null; {@link #bounds()} is the union of every triangle's
 * AABB clipped to its scissor, rounded outwards, which is what {@code GuiRenderState} layers on to keep painter's
 * order.
 *
 * @param data   {@link #STRIDE} floats per vertex: guiX, guiY, u, v, scissor x0, y0, x1, y1 (framebuffer px,
 *               top-left origin), fbX, fbY, packed alpha test; shared storage, the element's vertices start at
 *               {@code first}
 * @param colors one ARGB color per vertex
 * @param first  index of the element's first vertex in {@code data} and {@code colors}
 */
public record SigmaGuiElement(
        RenderPipeline pipeline,
        TextureSetup textureSetup,
        float[] data,
        int[] colors,
        int first,
        int vertexCount,
        @Nullable ScreenRectangle bounds
) implements GuiElementRenderState {
    public static final int STRIDE = 11;

    @Override
    public void buildVertices(final VertexConsumer consumer) {
        float[] d = this.data;
        int[] c = this.colors;
        for (int i = this.first, end = this.first + this.vertexCount, o = this.first * STRIDE; i < end; i++, o += STRIDE) {
            consumer.addVertex(d[o], d[o + 1], 0.0F)
                    .setColor(c[i])
                    .setUv(d[o + 2], d[o + 3])
                    .setUv1((int) d[o + 4], (int) d[o + 5])
                    .setUv2((int) d[o + 6], (int) d[o + 7])
                    .setUv3(d[o + 8], d[o + 9])
                    .setLineWidth(d[o + 10]);
        }
    }

    @Override
    public @Nullable ScreenRectangle scissorArea() {
        return null;
    }
}
