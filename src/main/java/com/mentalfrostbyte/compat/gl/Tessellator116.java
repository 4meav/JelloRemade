package com.mentalfrostbyte.compat.gl;

import java.util.Arrays;

/**
 * Drop-in replacement for the 1.16 {@code Tessellator} / {@code BufferBuilder} / {@code DefaultVertexFormats} usage in
 * Sigma's render code:
 * <pre>{@code
 * Tessellator116 tessellator = Tessellator116.getInstance();
 * Tessellator116.Builder buffer = tessellator.getBuffer();
 * buffer.begin(GL11.GL_QUADS, Tessellator116.POSITION_COLOR);
 * buffer.pos(x, y, 0.0).color(r, g, b, a).endVertex();
 * tessellator.draw();
 * }</pre>
 * Port rule: {@code Tessellator} becomes {@code Tessellator116}, {@code BufferBuilder} becomes
 * {@code Tessellator116.Builder}, {@code DefaultVertexFormats.X} becomes {@code Tessellator116.X}.
 * <p>
 * Formats without a color element take the current GL color at {@link #draw()} time, as 1.16 fixed function did.
 * Formats without a texture element are drawn with whatever GL_TEXTURE_2D state is current (Sigma disables it first).
 */
public final class Tessellator116 {
    public static final Format POSITION = new Format(false, false);
    public static final Format POSITION_COLOR = new Format(true, false);
    public static final Format POSITION_TEX = new Format(false, true);
    public static final Format POSITION_TEX_COLOR = new Format(true, true);
    public static final Format POSITION_COLOR_TEX = new Format(true, true);
    public static final Format POSITION_COLOR_TEX_LIGHTMAP = new Format(true, true);
    public static final Format POSITION_TEX_COLOR_NORMAL = new Format(true, true);
    public static final Format POSITION_TEX_LIGHTMAP_COLOR = new Format(true, true);

    private static final Tessellator116 INSTANCE = new Tessellator116();
    private final Builder builder = new Builder();

    private Tessellator116() {
    }

    public static Tessellator116 getInstance() {
        return INSTANCE;
    }

    public Builder getBuffer() {
        return this.builder;
    }

    /** Submits the built primitives with the current GL state, like 1.16 {@code Tessellator.draw()}. */
    public void draw() {
        this.builder.finish();
    }

    /** A 1.16 vertex format reduced to what changes drawing: per-vertex color and texture coordinates. */
    public record Format(boolean hasColor, boolean hasTexture) {
    }

    /** 1.16 {@code BufferBuilder} subset. */
    public static final class Builder {
        private int mode = -1;
        private Format format = POSITION;
        private float[] pos = new float[3 * 64];
        private float[] uv = new float[2 * 64];
        private int[] colors = new int[64];
        private int count;
        private float curX, curY, curZ, curU, curV;
        private int curColor = -1;
        private boolean colorSet;

        private Builder() {
        }

        public void begin(int glMode, Format format) {
            if (this.mode != -1) {
                throw new IllegalStateException("Already building!");
            }

            this.mode = glMode;
            this.format = format;
            this.count = 0;
        }

        public boolean isDrawing() {
            return this.mode != -1;
        }

        public Builder pos(double x, double y, double z) {
            this.curX = (float) x;
            this.curY = (float) y;
            this.curZ = (float) z;
            return this;
        }

        public Builder pos(float x, float y, float z) {
            this.curX = x;
            this.curY = y;
            this.curZ = z;
            return this;
        }

        public Builder color(float red, float green, float blue, float alpha) {
            return this.color((int) (red * 255.0F), (int) (green * 255.0F), (int) (blue * 255.0F), (int) (alpha * 255.0F));
        }

        /** 1.16 stored colors as unsigned bytes truncated from {@code (int) (f * 255)}. */
        public Builder color(int red, int green, int blue, int alpha) {
            this.curColor = (alpha & 0xFF) << 24 | (red & 0xFF) << 16 | (green & 0xFF) << 8 | blue & 0xFF;
            this.colorSet = true;
            return this;
        }

        public Builder tex(float u, float v) {
            this.curU = u;
            this.curV = v;
            return this;
        }

        public Builder lightmap(int u, int v) {
            return this;
        }

        public Builder lightmap(int packed) {
            return this;
        }

        public Builder overlay(int packed) {
            return this;
        }

        public Builder normal(float x, float y, float z) {
            return this;
        }

        public void endVertex() {
            if (this.count == this.colors.length) {
                int n = this.count * 2;
                this.pos = Arrays.copyOf(this.pos, n * 3);
                this.uv = Arrays.copyOf(this.uv, n * 2);
                this.colors = Arrays.copyOf(this.colors, n);
            }

            this.pos[this.count * 3] = this.curX;
            this.pos[this.count * 3 + 1] = this.curY;
            this.pos[this.count * 3 + 2] = this.curZ;
            this.uv[this.count * 2] = this.curU;
            this.uv[this.count * 2 + 1] = this.curV;
            this.colors[this.count] = this.curColor;
            this.count++;
        }

        void finish() {
            if (this.mode == -1) {
                throw new IllegalStateException("Not building!");
            }

            int glMode = this.mode;
            this.mode = -1;
            if (!this.format.hasColor() || !this.colorSet) {
                int current = GlState.packColor(GlState.colorR, GlState.colorG, GlState.colorB, GlState.colorA);
                Arrays.fill(this.colors, 0, this.count, current);
            }

            if (!this.format.hasTexture()) {
                // No UVs in the format: GL would sample at the current texcoord; Sigma always disables texturing first.
                Arrays.fill(this.uv, 0, this.count * 2, 0.0F);
            }

            GlState.submit(glMode, this.pos, this.uv, this.colors, this.count);
            this.count = 0;
            this.colorSet = false;
        }
    }
}
