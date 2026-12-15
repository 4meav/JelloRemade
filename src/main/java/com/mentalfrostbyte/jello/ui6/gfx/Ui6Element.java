package com.mentalfrostbyte.jello.ui6.gfx;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jspecify.annotations.Nullable;

/**
 * One batch of UI 6 triangles for the 26.x GUI renderer, which draws it after the frame has been recorded.
 *
 * <p>Vertex positions are GUI units ({@code window.getGuiScale()} framebuffer pixels each); the per-vertex attributes are
 * the Sigma GUI format that {@code core/ui6.vsh} reads. Geometry is independent triangles, six vertices per quad.
 *
 * @param data   {@link #STRIDE} floats per vertex: x, y, UV0 (2), UV1 (2 ints), UV2 (2 ints), UV3 (2), LineWidth
 * @param colors one ARGB colour per vertex
 */
public record Ui6Element(
        RenderPipeline pipeline,
        TextureSetup textureSetup,
        float[] data,
        int[] colors,
        int vertexCount,
        @Nullable ScreenRectangle bounds,
        @Nullable ScreenRectangle scissorArea
) implements GuiElementRenderState {
    public static final int STRIDE = 11;

    @Override
    public void buildVertices(final VertexConsumer consumer) {
        float[] d = this.data;
        int[] c = this.colors;
        for (int i = 0, o = 0; i < this.vertexCount; i++, o += STRIDE) {
            consumer.addVertex(d[o], d[o + 1], 0.0F)
                    .setColor(c[i])
                    .setUv(d[o + 2], d[o + 3])
                    .setUv1((int) d[o + 4], (int) d[o + 5])
                    .setUv2((int) d[o + 6], (int) d[o + 7])
                    .setUv3(d[o + 8], d[o + 9])
                    .setLineWidth(d[o + 10]);
        }
    }
}
