package com.mentalfrostbyte.jello.atlas.hud.gfx;

import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Element;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mojang.blaze3d.platform.Window;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import com.mentalfrostbyte.compat.GuiPipelines;

/**
 * Draws what {@link Ui6Canvas} cannot yet: filled and stroked polygons with anti-aliased edges, per-vertex gradients,
 * rotated textured quads, and a rounded-box mask for the round minimap. Coordinates are the boards' pixels (see
 * {@link #boardScale}), for the painter and its canvas alike, and both follow the same {@link #push}/{@link #translate}/{@link #scale} transform.
 * <p>
 * Order: {@link #canvas()} submits what the painter holds, and every painter shape first submits what the canvas holds,
 * so later drawing is always on top. Use the canvas only through {@link #canvas()}.
 */
public final class HudPainter implements AutoCloseable {
    private static final int STRIDE = Ui6Element.STRIDE;

    private final GuiGraphicsExtractor graphics;
    private final Ui6Canvas canvas;
    private final boolean enabled;
    private final float unit;
    private final float guiX;
    private final float guiY;
    private final float board;

    // transform, mirrored in the canvas: logical p -> (p * ts + t) logical, * unit physical
    private float tx;
    private float ty;
    private float ts = 1.0F;
    private float opacity = 1.0F;
    private final float[] stack = new float[64];
    private int depth;

    // mask, physical px: centre, half size, radius
    private float maskX;
    private float maskY;
    private float maskHw = 8.0F;
    private float maskHh = 8.0F;
    private float maskR;
    private boolean masked;
    /** The mask's half sizes and radius as each vertex carries them, worked out when the mask changes. */
    private float maskW8 = maskConst(8.0F, 8.0F);
    private float maskH8 = maskConst(8.0F, 8.0F);
    private float maskR16 = maskConst(0.0F, 16.0F);

    // batch
    private float[] data;
    private int[] colors;
    /**
     * The batch arrays of the last painter closed, for the next one (render thread): a frame's batch then starts at the
     * size the last one grew to instead of regrowing from 64 quads every frame (b5-perf-ai-atlas).
     */
    private static float @Nullable [] spareData;
    private static int @Nullable [] spareColors;
    /** Unit-circle points by segment count for {@link #ring}: {cos, sin} of each of its corners, as it worked them out. */
    private static final float[][] CIRCLES = new float[97][];
    private int count;
    private @Nullable GpuTextureView view;
    private @Nullable GpuSampler sampler;
    private int bx0;
    private int by0;
    private int bx1;
    private int by1;

    /** Window pixels per board pixel: the 1280x720 boards on a 1920x1080 window. */
    private static final float WINDOW_PX = 1.5F;

    /**
     * Logical units per board pixel. The in-game HUD is sized in window pixels like the 1.16 HUD around it, whatever the
     * GUI scale and the window's size: a board pixel is always 1.5 window pixels. (Screens follow {@code Ui6Scale}.)
     */
    public static float boardScale() {
        return WINDOW_PX * Ui6Scale.pixelRatio() / Ui6Scale.get();
    }

    public HudPainter(GuiGraphicsExtractor graphics) {
        this.graphics = graphics;
        if (spareData != null && spareColors != null) {
            this.data = spareData;
            this.colors = spareColors;
            spareData = null;
            spareColors = null;
        } else {
            this.data = new float[STRIDE * 6 * 64];
            this.colors = new int[6 * 64];
        }
        this.canvas = new Ui6Canvas(graphics);
        this.unit = Ui6Scale.get();
        this.enabled = this.canvas.isEnabled() && HudPipelines.ready();
        Window window = Minecraft.getInstance().getWindow();
        this.guiX = (float) window.getWidth() / Math.max(1, window.getGuiScaledWidth());
        this.guiY = (float) window.getHeight() / Math.max(1, window.getGuiScaledHeight());
        this.board = boardScale();
        this.ts = this.board;
        this.canvas.scaleAbout(this.board, 0.0F, 0.0F);
    }

    public boolean enabled() {
        return this.enabled;
    }

    /** The UI 6 canvas, with everything painted so far submitted below what it draws next. */
    public Ui6Canvas canvas() {
        this.flush();
        return this.canvas;
    }

    /** Physical pixels per board pixel at the root. */
    public float unit() {
        return this.unit * this.board;
    }

    /** Physical pixels per board pixel under the current transform. */
    public float pixels() {
        return this.unit * this.ts;
    }

    // ------------------------------------------------------------------------------------------------ state

    public void push() {
        int o = this.depth++ * 4;
        this.stack[o] = this.tx;
        this.stack[o + 1] = this.ty;
        this.stack[o + 2] = this.ts;
        this.stack[o + 3] = this.opacity;
        this.canvas().push();
    }

    public void pop() {
        int o = --this.depth * 4;
        this.tx = this.stack[o];
        this.ty = this.stack[o + 1];
        this.ts = this.stack[o + 2];
        this.opacity = this.stack[o + 3];
        this.canvas().pop();
    }

    public void translate(float dx, float dy) {
        this.tx += dx * this.ts;
        this.ty += dy * this.ts;
        this.canvas().translate(dx, dy);
    }

    /** Scales what follows about the point (cx, cy) of the current coordinates. */
    public void scale(float k, float cx, float cy) {
        this.tx += cx * this.ts * (1.0F - k);
        this.ty += cy * this.ts * (1.0F - k);
        this.ts *= k;
        this.canvas().scaleAbout(k, cx, cy);
    }

    public void opacity(float k) {
        this.opacity *= Math.max(0.0F, Math.min(1.0F, k));
        this.canvas().opacity(k);
    }

    /** Clips painter drawing (not the canvas) to a rounded box, anti-aliased. */
    public void mask(float x, float y, float w, float h, float radius) {
        this.flush();
        this.maskX = this.px(x + w * 0.5F);
        this.maskY = this.py(y + h * 0.5F);
        this.maskHw = this.len(w * 0.5F);
        this.maskHh = this.len(h * 0.5F);
        this.maskR = Math.min(this.len(radius), Math.min(this.maskHw, this.maskHh));
        this.masked = true;
        this.maskW8 = maskConst(this.maskHw, 8.0F);
        this.maskH8 = maskConst(this.maskHh, 8.0F);
        this.maskR16 = maskConst(this.maskR, 16.0F);
    }

    public void noMask() {
        this.flush();
        this.masked = false;
        this.maskW8 = maskConst(8.0F, 8.0F);
        this.maskH8 = maskConst(8.0F, 8.0F);
        this.maskR16 = maskConst(0.0F, 16.0F);
    }

    private float px(float x) {
        return (x * this.ts + this.tx) * this.unit;
    }

    private float py(float y) {
        return (y * this.ts + this.ty) * this.unit;
    }

    private float len(float l) {
        return l * this.ts * this.unit;
    }

    // ------------------------------------------------------------------------------------------------ text

    /** {@link Ui6Canvas#text} under the current transform, rasterised at the size it shows at. */
    public float text(Ui6Font font, String text, float x, float y, float size, int color, Ui6Canvas.Align align) {
        return text(this.canvas(), this.ts, font, text, x, y, size, color, align);
    }

    public float text(Ui6Font font, String text, float x, float y, float size, int color) {
        return this.text(font, text, x, y, size, color, Ui6Canvas.Align.LEFT);
    }

    /**
     * Text on a canvas that is scaled by {@code scale}. The canvas only re-rasterises glyphs for scales above 1.1, in
     * quarter steps, so the scale is undone around the text and put into its size instead: sharp and measured exactly at
     * any board scale. Returns the width in the caller's units.
     */
    public static float text(Ui6Canvas canvas, float scale, Ui6Font font, String text, float x, float y, float size,
                             int color, Ui6Canvas.Align align) {
        if (Math.abs(scale - 1.0F) < 1.0E-3F) {
            return canvas.text(font, text, x, y, size, color, align);
        }
        canvas.push();
        canvas.translate(x, y);
        canvas.scaleAbout(1.0F / scale, 0.0F, 0.0F);
        float width = canvas.text(font, text, 0.0F, 0.0F, size * scale, color, align);
        canvas.pop();
        return width / scale;
    }

    // ------------------------------------------------------------------------------------------------ shapes

    /** A triangle with a colour at each corner (no anti-aliasing: for gradients and fringes). */
    public void triangle(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2) {
        if (!this.enabled) {
            return;
        }
        this.begin(null, null);
        this.vertex(this.px(x0), this.py(y0), 0, 0, this.withOpacity(c0));
        this.vertex(this.px(x1), this.py(y1), 0, 0, this.withOpacity(c1));
        this.vertex(this.px(x2), this.py(y2), 0, 0, this.withOpacity(c2));
    }

    /** A quad (corners in order) with a colour at each corner. */
    public void gradient(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2,
                         float x3, float y3, int c3) {
        this.triangle(x0, y0, c0, x1, y1, c1, x2, y2, c2);
        this.triangle(x0, y0, c0, x2, y2, c2, x3, y3, c3);
    }

    /**
     * A filled polygon with a one-pixel anti-aliased edge. {@code xy} holds {@code n} points; the fill is a fan from the
     * first, so the shape must be convex or star-shaped from it (an arrowhead with its tip first is).
     */
    public void polygon(float[] xy, int n, int color) {
        if (!this.enabled || n < 3 || Ui6Color.alpha(color) == 0) {
            return;
        }
        float px = 0.5F / this.pixels();
        float area = 0.0F;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            area += xy[i * 2] * xy[j * 2 + 1] - xy[j * 2] * xy[i * 2 + 1];
        }
        float wind = area >= 0 ? 1.0F : -1.0F;
        float[] in = new float[n * 2];
        float[] out = new float[n * 2];
        for (int i = 0; i < n; i++) {
            int p = (i + n - 1) % n;
            int q = (i + 1) % n;
            float e0x = xy[i * 2] - xy[p * 2], e0y = xy[i * 2 + 1] - xy[p * 2 + 1];
            float e1x = xy[q * 2] - xy[i * 2], e1y = xy[q * 2 + 1] - xy[i * 2 + 1];
            float l0 = (float) Math.hypot(e0x, e0y), l1 = (float) Math.hypot(e1x, e1y);
            float n0x = l0 > 0 ? e0y / l0 * wind : 0, n0y = l0 > 0 ? -e0x / l0 * wind : 0;
            float n1x = l1 > 0 ? e1y / l1 * wind : 0, n1y = l1 > 0 ? -e1x / l1 * wind : 0;
            float mx = n0x + n1x, my = n0y + n1y;
            float ml = mx * mx + my * my;
            // miter: keeps the fringe one pixel wide on both edges, limited at sharp corners
            float k = ml > 0.2F ? 2.0F / ml : 0.0F;
            float ox = k > 0 ? mx * k : n1x, oy = k > 0 ? my * k : n1y;
            in[i * 2] = xy[i * 2] - ox * px;
            in[i * 2 + 1] = xy[i * 2 + 1] - oy * px;
            out[i * 2] = xy[i * 2] + ox * px;
            out[i * 2 + 1] = xy[i * 2 + 1] + oy * px;
        }
        int clear = Ui6Color.withAlpha(color, 0.0F);
        for (int i = 1; i + 1 < n; i++) {
            this.triangle(in[0], in[1], color, in[i * 2], in[i * 2 + 1], color, in[i * 2 + 2], in[i * 2 + 3], color);
        }
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            this.gradient(in[i * 2], in[i * 2 + 1], color, out[i * 2], out[i * 2 + 1], clear,
                    out[j * 2], out[j * 2 + 1], clear, in[j * 2], in[j * 2 + 1], color);
        }
    }

    /** A polyline of {@code n} points with round caps and joins, anti-aliased. */
    public void stroke(float[] xy, int n, float width, int color, boolean closed) {
        if (!this.enabled || n < 2 || Ui6Color.alpha(color) == 0) {
            return;
        }
        float half = width * 0.5F;
        float feather = 0.5F / this.pixels();
        float inner = Math.max(0.0F, half - feather);
        float outer = half + feather;
        int clear = Ui6Color.withAlpha(color, 0.0F);
        int segments = closed ? n : n - 1;
        for (int i = 0; i < segments; i++) {
            int j = (i + 1) % n;
            float ax = xy[i * 2], ay = xy[i * 2 + 1], bx = xy[j * 2], by = xy[j * 2 + 1];
            float dx = bx - ax, dy = by - ay;
            float l = (float) Math.hypot(dx, dy);
            if (l < 1.0E-3F) {
                continue;
            }
            float nx = -dy / l, ny = dx / l;
            this.gradient(ax - nx * inner, ay - ny * inner, color, bx - nx * inner, by - ny * inner, color,
                    bx + nx * inner, by + ny * inner, color, ax + nx * inner, ay + ny * inner, color);
            this.gradient(ax + nx * inner, ay + ny * inner, color, bx + nx * inner, by + ny * inner, color,
                    bx + nx * outer, by + ny * outer, clear, ax + nx * outer, ay + ny * outer, clear);
            this.gradient(ax - nx * inner, ay - ny * inner, color, bx - nx * inner, by - ny * inner, color,
                    bx - nx * outer, by - ny * outer, clear, ax - nx * outer, ay - ny * outer, clear);
        }
        // round caps and joins
        for (int i = 0; i < n; i++) {
            boolean end = !closed && (i == 0 || i == n - 1);
            if (end || n > 2) {
                this.disc(xy[i * 2], xy[i * 2 + 1], half, color);
            }
        }
    }

    /** A filled, anti-aliased circle (masked, unlike the canvas's). */
    public void disc(float cx, float cy, float radius, int color) {
        this.ring(cx, cy, 0.0F, radius, color, color, true);
    }

    /**
     * An annulus from {@code r0} (colour {@code c0}) to {@code r1} (colour {@code c1}), for radial gradients; with
     * {@code aa} the outer edge gets a one-pixel fringe.
     */
    public void ring(float cx, float cy, float r0, float r1, int c0, int c1, boolean aa) {
        if (!this.enabled || r1 <= 0.0F) {
            return;
        }
        int segments = Math.max(12, Math.min(96, (int) (r1 * this.pixels() * 0.7F) + 8));
        float feather = 0.5F / this.pixels();
        float outer = aa ? r1 - feather : r1;
        int clear = Ui6Color.withAlpha(c1, 0.0F);
        float cos = 1.0F, sin = 0.0F;
        float[] circle = circle(segments);
        for (int i = 1; i <= segments; i++) {
            float ncos = circle[i * 2], nsin = circle[i * 2 + 1];
            if (r0 > 0.0F) {
                this.gradient(cx + cos * r0, cy + sin * r0, c0, cx + cos * outer, cy + sin * outer, c1,
                        cx + ncos * outer, cy + nsin * outer, c1, cx + ncos * r0, cy + nsin * r0, c0);
            } else {
                this.triangle(cx, cy, c0, cx + cos * outer, cy + sin * outer, c1, cx + ncos * outer, cy + nsin * outer, c1);
            }
            if (aa) {
                float far = r1 + feather;
                this.gradient(cx + cos * outer, cy + sin * outer, c1, cx + cos * far, cy + sin * far, clear,
                        cx + ncos * far, cy + nsin * far, clear, cx + ncos * outer, cy + nsin * outer, c1);
            }
            cos = ncos;
            sin = nsin;
        }
    }

    /**
     * A textured quad: corners in order (x, y) with their texture coordinates (u, v), tinted. Used for the rotated map
     * and the party heads.
     */
    public void image(GpuTextureView texture, GpuSampler with, float[] xy, float[] uv, int tint) {
        if (!this.enabled) {
            return;
        }
        int c = this.withOpacity(tint);
        this.begin(texture, with);
        for (int i : new int[]{0, 1, 2, 0, 2, 3}) {
            this.vertex(this.px(xy[i * 2]), this.py(xy[i * 2 + 1]), uv[i * 2], uv[i * 2 + 1], c);
        }
    }

    private static float[] circle(int segments) {
        float[] circle = CIRCLES[segments];
        if (circle == null) {
            circle = new float[(segments + 1) * 2];
            for (int i = 1; i <= segments; i++) {
                double a = Math.PI * 2 * i / segments;
                circle[i * 2] = (float) Math.cos(a);
                circle[i * 2 + 1] = (float) Math.sin(a);
            }
            CIRCLES[segments] = circle;
        }
        return circle;
    }

    // ------------------------------------------------------------------------------------------------ emission

    private int withOpacity(int color) {
        return this.opacity >= 1.0F ? color : Ui6Color.mulAlpha(color, this.opacity);
    }

    private void begin(@Nullable GpuTextureView texture, @Nullable GpuSampler with) {
        if (this.count == 0) {
            this.canvas.end();
        } else if (texture != this.view || with != this.sampler) {
            this.flush();
            this.canvas.end();
        }
        if (this.count == 0) {
            this.view = texture;
            this.sampler = with;
            this.bx0 = Integer.MAX_VALUE;
            this.by0 = Integer.MAX_VALUE;
            this.bx1 = Integer.MIN_VALUE;
            this.by1 = Integer.MIN_VALUE;
        }
    }

    private void vertex(float px, float py, float u, float v, int color) {
        if (this.count == this.colors.length) {
            this.colors = Arrays.copyOf(this.colors, this.count * 2);
            this.data = Arrays.copyOf(this.data, this.count * 2 * STRIDE);
        }
        int o = this.count * STRIDE;
        float[] d = this.data;
        float gx = px / this.guiX;
        float gy = py / this.guiY;
        d[o] = gx;
        d[o + 1] = gy;
        d[o + 2] = this.masked ? px - this.maskX : 0.0F;
        d[o + 3] = this.masked ? py - this.maskY : 0.0F;
        d[o + 4] = this.maskW8;
        d[o + 5] = this.maskH8;
        d[o + 6] = this.maskR16;
        d[o + 7] = 0.0F;
        d[o + 8] = u;
        d[o + 9] = v;
        d[o + 10] = this.view != null ? 1.0F : 0.0F;
        this.colors[this.count++] = color;
        this.bx0 = Math.min(this.bx0, (int) Math.floor(gx) - 1);
        this.by0 = Math.min(this.by0, (int) Math.floor(gy) - 1);
        this.bx1 = Math.max(this.bx1, (int) Math.ceil(gx) + 1);
        this.by1 = Math.max(this.by1, (int) Math.ceil(gy) + 1);
    }

    private static float maskConst(float v, float k) {
        return Math.min(32767, Math.round(v * k));
    }

    private void flush() {
        if (this.count == 0) {
            return;
        }
        // the pipeline always declares Sampler0: untextured batches bind the game's white texture
        TextureSetup setup = this.view != null && this.sampler != null
                ? TextureSetup.singleTexture(this.view, this.sampler)
                : TextureSetup.singleTexture(HudTextures.white(), HudTextures.nearest());
        ScreenRectangle bounds = new ScreenRectangle(this.bx0, this.by0,
                Math.max(1, this.bx1 - this.bx0), Math.max(1, this.by1 - this.by0));
        this.graphics.guiRenderState.addGuiElement(new Ui6Element(GuiPipelines.of(HudPipelines.MASK), setup,
                Arrays.copyOf(this.data, this.count * STRIDE), Arrays.copyOf(this.colors, this.count),
                this.count, bounds, null));
        this.count = 0;
        this.view = null;
        this.sampler = null;
    }

    @Override
    public void close() {
        this.flush();
        this.canvas.end();
        if (spareData == null || spareData.length < this.data.length) {
            spareData = this.data;
            spareColors = this.colors;
        }
    }
}
