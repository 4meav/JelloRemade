package com.mentalfrostbyte.jello.atlas.render;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;

/**
 * A batch of free-form quads for the GUI renderer (gradients, polygons, dashed lines, the 3D relief and seamless map
 * tiles), in GUI units. Corners may be given in either winding; textured when made with a texture.
 */
public final class Mesh {
    private final @Nullable Ui6Texture texture;
    private float[] data = new float[16 * 64];
    private int[] colors = new int[4 * 64];
    private int quads;
    private float minX = Float.MAX_VALUE;
    private float minY = Float.MAX_VALUE;
    private float maxX = -Float.MAX_VALUE;
    private float maxY = -Float.MAX_VALUE;

    public Mesh() {
        this.texture = null;
    }

    public Mesh(Ui6Texture texture) {
        this.texture = texture;
    }

    public boolean isEmpty() {
        return this.quads == 0;
    }

    /** Four corners with their colours and texture coordinates ({@code u, v} unused without a texture). */
    public void quad(float x0, float y0, int c0, float u0, float v0,
                     float x1, float y1, int c1, float u1, float v1,
                     float x2, float y2, int c2, float u2, float v2,
                     float x3, float y3, int c3, float u3, float v3) {
        if (this.quads * 16 == this.data.length) {
            this.data = Arrays.copyOf(this.data, this.data.length * 2);
            this.colors = Arrays.copyOf(this.colors, this.colors.length * 2);
        }
        // the GUI pipelines draw one winding only: vanilla's has a negative shoelace area with y down
        float area = x0 * y1 - x1 * y0 + x1 * y2 - x2 * y1 + x2 * y3 - x3 * y2 + x3 * y0 - x0 * y3;
        int o = this.quads * 16;
        int c = this.quads * 4;
        if (area <= 0) {
            this.vertex(o, c, x0, y0, c0, u0, v0);
            this.vertex(o + 4, c + 1, x1, y1, c1, u1, v1);
            this.vertex(o + 8, c + 2, x2, y2, c2, u2, v2);
            this.vertex(o + 12, c + 3, x3, y3, c3, u3, v3);
        } else {
            this.vertex(o, c, x0, y0, c0, u0, v0);
            this.vertex(o + 4, c + 1, x3, y3, c3, u3, v3);
            this.vertex(o + 8, c + 2, x2, y2, c2, u2, v2);
            this.vertex(o + 12, c + 3, x1, y1, c1, u1, v1);
        }
        this.quads++;
    }

    private void vertex(int o, int c, float x, float y, int color, float u, float v) {
        this.data[o] = x;
        this.data[o + 1] = y;
        this.data[o + 2] = u;
        this.data[o + 3] = v;
        this.colors[c] = color;
        this.minX = Math.min(this.minX, x);
        this.minY = Math.min(this.minY, y);
        this.maxX = Math.max(this.maxX, x);
        this.maxY = Math.max(this.maxY, y);
    }

    public void quad(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2, float x3, float y3, int c3) {
        this.quad(x0, y0, c0, 0, 0, x1, y1, c1, 0, 0, x2, y2, c2, 0, 0, x3, y3, c3, 0, 0);
    }

    public void triangle(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2) {
        this.quad(x0, y0, c0, x1, y1, c1, x2, y2, c2, x2, y2, c2);
    }

    /** The element to submit, or null when empty or wholly outside {@code scissor}. */
    public @Nullable GuiElementRenderState element(@Nullable ScreenRectangle scissor) {
        if (this.quads == 0) {
            return null;
        }
        int bx = (int) Math.floor(this.minX);
        int by = (int) Math.floor(this.minY);
        ScreenRectangle bounds = new ScreenRectangle(bx, by, Math.max(1, (int) Math.ceil(this.maxX) - bx),
                Math.max(1, (int) Math.ceil(this.maxY) - by));
        if (scissor != null) {
            bounds = scissor.intersection(bounds);
            if (bounds == null) {
                return null;
            }
        }
        RenderPipeline pipeline = RenderPipelines.GUI;
        TextureSetup setup = TextureSetup.noTexture();
        if (this.texture != null) {
            GpuTextureView view = this.texture.view();
            if (view == null) {
                return null;
            }
            pipeline = RenderPipelines.GUI_TEXTURED;
            setup = TextureSetup.singleTexture(view, Ui6Texture.sampler());
        }
        return new Element(pipeline, setup, this.data, this.colors, this.quads * 4, this.texture != null, bounds, scissor);
    }

    private record Element(RenderPipeline pipeline, TextureSetup textureSetup, float[] data, int[] colors, int vertices,
                           boolean textured, @Nullable ScreenRectangle bounds,
                           @Nullable ScreenRectangle scissorArea) implements GuiElementRenderState {
        @Override
        public void buildVertices(VertexConsumer consumer) {
            for (int i = 0; i < this.vertices; i++) {
                VertexConsumer vertex = consumer.addVertex(this.data[i * 4], this.data[i * 4 + 1], 0.0F);
                if (this.textured) {
                    vertex.setUv(this.data[i * 4 + 2], this.data[i * 4 + 3]);
                }
                vertex.setColor(this.colors[i]);
            }
        }
    }
}
