package com.mentalfrostbyte.jello.ui6.gfx;

import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;

/**
 * The UI 6 painter. Coordinates and sizes are <b>logical units</b> ({@link Ui6Scale}); everything is rasterised at the
 * physical resolution of the framebuffer, so edges and text are sharp at any GUI scale.
 *
 * <p>Make one per frame and widget tree ({@code new Ui6Canvas(graphics)}), draw back to front, then {@link #end()} (or use
 * try-with-resources). Drawing is recorded as GUI elements and the GUI renderer draws it after the frame has been extracted,
 * so what is drawn later appears on top, also of vanilla widgets submitted before.
 *
 * <p>State: {@link #push}/{@link #pop} save and restore the transform ({@link #translate}, {@link #scaleAbout}), the
 * opacity and the clip rectangle.
 */
public final class Ui6Canvas implements AutoCloseable {
    public enum Align { LEFT, CENTER, RIGHT }

    /** How an image fills its box: {@code COVER} crops to fill, {@code CONTAIN} fits inside, {@code STRETCH} distorts. */
    public enum Fit { COVER, CONTAIN, STRETCH }

    private static final int STACK_DEPTH = 32;
    private static final int STATE_FLOATS = 8;
    /** Pixels added around a shape's box so its anti-aliased edge has room. */
    private static final float MARGIN = 1.5F;

    private final GuiGraphicsExtractor graphics;
    private final boolean enabled;
    /** Physical pixels per logical unit. */
    private final float unit;
    /** Physical pixels per GUI unit, x and y (vertex positions are GUI units). */
    private final float guiX;
    private final float guiY;

    // Transform: logical point p becomes (p * ts + t) logical in the root, then * unit physical.
    private float tx;
    private float ty;
    private float ts = 1.0F;
    private float opacity = 1.0F;
    // Clip in physical px; an open clip is +-infinity.
    private float clipX0 = Float.NEGATIVE_INFINITY;
    private float clipY0 = Float.NEGATIVE_INFINITY;
    private float clipX1 = Float.POSITIVE_INFINITY;
    private float clipY1 = Float.POSITIVE_INFINITY;
    private final float[] stack = new float[STACK_DEPTH * STATE_FLOATS];
    private int depth;

    // Shape attributes of the quads being emitted (see ui6_common.glsl).
    private int shapeHalfX;
    private int shapeHalfY;
    private int shapeRadius;
    private int shapeBorder;
    private float shapeParam;

    // The batch being built: consecutive quads with the same pipeline and texture become one GUI element.
    private float[] data = new float[Ui6Element.STRIDE * 6 * 64];
    private int[] colors = new int[6 * 64];
    private int count;
    private @Nullable RenderPipeline batchPipeline;
    private @Nullable GpuTextureView batchView;
    private @Nullable GpuSampler batchSampler;
    private @Nullable ScreenRectangle batchScissor;
    private int boundsX0;
    private int boundsY0;
    private int boundsX1;
    private int boundsY1;

    public Ui6Canvas(GuiGraphicsExtractor graphics) {
        this.graphics = graphics;
        Ui6Gc.tick();
        this.enabled = Ui6Pipelines.ready();
        this.unit = Ui6Scale.get();
        Window window = Minecraft.getInstance().getWindow();
        // The GUI projection spans getGuiScaledWidth units over the framebuffer, which is the GUI scale only when it divides evenly.
        this.guiX = (float) window.getWidth() / Math.max(1, window.getGuiScaledWidth());
        this.guiY = (float) window.getHeight() / Math.max(1, window.getGuiScaledHeight());
    }

    /** False when a UI 6 pipeline failed to compile; every draw call is then a no-op. */
    public boolean isEnabled() {
        return this.enabled;
    }

    /** Physical pixels per logical unit at the root (what {@link Ui6Scale#get()} returned when this canvas was made). */
    public float unit() {
        return this.unit;
    }

    /** Visible width of the window in logical units (root coordinates). */
    public float rootWidth() {
        return Ui6Scale.framebufferWidth() / this.unit;
    }

    public float rootHeight() {
        return Ui6Scale.framebufferHeight() / this.unit;
    }

    // ------------------------------------------------------------------------------------------------ state

    public void push() {
        if (this.depth == STACK_DEPTH) {
            throw new IllegalStateException("Ui6Canvas stack overflow");
        }

        int o = this.depth++ * STATE_FLOATS;
        this.stack[o] = this.tx;
        this.stack[o + 1] = this.ty;
        this.stack[o + 2] = this.ts;
        this.stack[o + 3] = this.opacity;
        this.stack[o + 4] = this.clipX0;
        this.stack[o + 5] = this.clipY0;
        this.stack[o + 6] = this.clipX1;
        this.stack[o + 7] = this.clipY1;
    }

    public void pop() {
        if (this.depth == 0) {
            throw new IllegalStateException("Ui6Canvas stack underflow");
        }

        int o = --this.depth * STATE_FLOATS;
        this.tx = this.stack[o];
        this.ty = this.stack[o + 1];
        this.ts = this.stack[o + 2];
        this.opacity = this.stack[o + 3];
        this.clipX0 = this.stack[o + 4];
        this.clipY0 = this.stack[o + 5];
        this.clipX1 = this.stack[o + 6];
        this.clipY1 = this.stack[o + 7];
    }

    /** Moves the origin by (dx, dy) in the current coordinates. */
    public void translate(float dx, float dy) {
        this.tx += dx * this.ts;
        this.ty += dy * this.ts;
    }

    /** Scales everything drawn after this by {@code k} around the point (cx, cy) of the current coordinates. */
    public void scaleAbout(float k, float cx, float cy) {
        this.tx += cx * this.ts * (1.0F - k);
        this.ty += cy * this.ts * (1.0F - k);
        this.ts *= k;
    }

    /** Multiplies the opacity of everything drawn after this by {@code k} (0 to 1). */
    public void opacity(float k) {
        this.opacity *= Math.max(0.0F, Math.min(1.0F, k));
    }

    /** Clips everything drawn after this to the rectangle (intersected with the current clip), exact to the pixel. */
    public void clip(float x, float y, float w, float h) {
        float x0 = this.px(x);
        float y0 = this.py(y);
        this.clipX0 = Math.max(this.clipX0, x0);
        this.clipY0 = Math.max(this.clipY0, y0);
        this.clipX1 = Math.min(this.clipX1, x0 + this.len(w));
        this.clipY1 = Math.min(this.clipY1, y0 + this.len(h));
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

    private int withOpacity(int color) {
        return this.opacity >= 1.0F ? color : Ui6Color.mulAlpha(color, this.opacity);
    }

    // ------------------------------------------------------------------------------------------------ primitives

    public void rect(float x, float y, float w, float h, int fill) {
        this.roundRect(x, y, w, h, 0.0F, fill, 0.0F, 0);
    }

    public void roundRect(float x, float y, float w, float h, float radius, int fill) {
        this.roundRect(x, y, w, h, radius, fill, 0.0F, 0);
    }

    /**
     * A rounded rectangle with a fill and, when {@code borderWidth} > 0, a border drawn inside its edge. {@code radius}
     * is clamped to half the shorter side, so a huge value gives a pill.
     */
    public void roundRect(float x, float y, float w, float h, float radius, int fill, float borderWidth, int borderColor) {
        if (!this.enabled) {
            return;
        }

        float w0 = this.len(w);
        float h0 = this.len(h);
        if (!(w0 > 0.0F) || !(h0 > 0.0F)) {
            return;
        }

        int fillColor = this.withOpacity(fill);
        int ringColor = this.withOpacity(borderColor);
        float border = this.len(borderWidth);
        boolean hasBorder = border > 0.0F && Ui6Color.alpha(ringColor) > 0;
        if (Ui6Color.alpha(fillColor) == 0 && !hasBorder) {
            return;
        }

        float x0 = this.px(x);
        float y0 = this.py(y);
        float hx = w0 * 0.5F;
        float hy = h0 * 0.5F;
        float r = Math.min(this.len(radius), Math.min(hx, hy));
        this.setShape(hx, hy, r, hasBorder ? border : 0.0F, 1.0F);
        float rgb = hasBorder ? ringColor & 0x00FFFFFF : 0.0F;
        float a = hasBorder ? Ui6Color.alpha(ringColor) : 0.0F;
        this.quad(Ui6Pipelines.SHAPE, null, null, x0 - MARGIN, y0 - MARGIN, x0 + w0 + MARGIN, y0 + h0 + MARGIN,
                -hx - MARGIN, hx + MARGIN, -hy - MARGIN, hy + MARGIN, rgb, rgb, a, a, fillColor);
    }

    public void circle(float cx, float cy, float radius, int fill) {
        this.roundRect(cx - radius, cy - radius, radius * 2.0F, radius * 2.0F, radius, fill, 0.0F, 0);
    }

    /** A circle outline of the given stroke width, drawn inside the radius. */
    public void ring(float cx, float cy, float radius, float width, int color) {
        this.roundRect(cx - radius, cy - radius, radius * 2.0F, radius * 2.0F, radius, 0, width, color);
    }

    /** A line with round caps. */
    public void line(float x0, float y0, float x1, float y1, float width, int color) {
        if (!this.enabled) {
            return;
        }

        int c = this.withOpacity(color);
        float ax = this.px(x0);
        float ay = this.py(y0);
        float bx = this.px(x1);
        float by = this.py(y1);
        float thick = Math.max(this.len(width), 0.0F);
        if (Ui6Color.alpha(c) == 0 || thick <= 0.0F) {
            return;
        }

        float dx = bx - ax;
        float dy = by - ay;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length < 1.0E-3F) {
            this.circle(x0, y0, width * 0.5F, color);
            return;
        }

        float ux = dx / length;
        float uy = dy / length;
        float nx = -uy;
        float ny = ux;
        float hy = thick * 0.5F;
        float hx = length * 0.5F + hy;
        float ex = hx + MARGIN;
        float ey = hy + MARGIN;
        float cx = (ax + bx) * 0.5F;
        float cy = (ay + by) * 0.5F;
        this.setShape(hx, hy, hy, 0.0F, 1.0F);

        // A rotated quad cannot be clipped exactly on the CPU, so it gets its own element with a scissor (whole GUI units).
        this.flush();
        this.batchScissor = this.clipAsScissor();
        this.begin(Ui6Pipelines.SHAPE, null, null);
        float[] px = new float[4];
        float[] py = new float[4];
        float[] lx = new float[4];
        float[] ly = new float[4];
        for (int i = 0; i < 4; i++) {
            float su = (i == 0 || i == 3) ? -1.0F : 1.0F;
            float sn = (i < 2) ? -1.0F : 1.0F;
            lx[i] = su * ex;
            ly[i] = sn * ey;
            px[i] = cx + ux * lx[i] + nx * ly[i];
            py[i] = cy + uy * lx[i] + ny * ly[i];
            this.growBounds(px[i], py[i], px[i], py[i]);
        }

        for (int i : new int[]{0, 1, 2, 0, 2, 3}) {
            this.vertex(px[i], py[i], lx[i], ly[i], 0.0F, 0.0F, c);
        }

        this.flush();
        this.batchScissor = null;
    }

    /** A soft drop shadow of the rounded box (x, y, w, h, radius), cut away inside the box itself like CSS box-shadow. */
    public void shadow(float x, float y, float w, float h, float radius, ShadowStyle style) {
        if (!this.enabled) {
            return;
        }

        int color = this.withOpacity(style.color());
        float w0 = this.len(w);
        float h0 = this.len(h);
        float sigma = this.len(style.blur()) * 0.5F;
        if (Ui6Color.alpha(color) == 0 || !(w0 > 0.0F) || !(h0 > 0.0F)) {
            return;
        }

        float spread = this.len(style.spread());
        float offX = this.len(style.dx());
        float offY = this.len(style.dy());
        float hx = Math.max(0.0F, w0 * 0.5F + spread);
        float hy = Math.max(0.0F, h0 * 0.5F + spread);
        float r = Math.max(0.0F, Math.min(this.len(radius), Math.min(w0, h0) * 0.5F) + spread);
        float cx = this.px(x) + w0 * 0.5F + offX;
        float cy = this.py(y) + h0 * 0.5F + offY;
        float m = (float) Math.ceil(sigma * 3.0F) + 2.0F;
        this.setShape(hx, hy, r, Math.max(sigma, 0.5F), spread);
        this.quad(Ui6Pipelines.SHADOW, null, null, cx - hx - m, cy - hy - m, cx + hx + m, cy + hy + m,
                -hx - m, hx + m, -hy - m, hy + m, offX, offX, offY, offY, color);
    }

    /**
     * Draws a texture clipped to a rounded box.
     *
     * @param tint multiplies the texture (white for as-is, white with alpha to fade it)
     */
    public void image(Ui6Texture texture, float x, float y, float w, float h, float radius, Fit fit, int tint) {
        if (!this.enabled) {
            return;
        }

        GpuTextureView view = texture.view();
        if (view == null) {
            // Not uploaded yet (or refused this frame): a quiet placeholder rather than a hole.
            this.roundRect(x, y, w, h, radius, Ui6Color.withAlpha(Ui6Theme.panel(), 0.6F));
            return;
        }

        float boxAspect = w / Math.max(h, 1.0E-4F);
        float texAspect = texture.width() / (float) Math.max(texture.height(), 1);
        float cropX = 1.0F;
        float cropY = 1.0F;
        float dx = x;
        float dy = y;
        float dw = w;
        float dh = h;
        switch (fit) {
            case COVER -> {
                if (texAspect > boxAspect) {
                    cropX = boxAspect / texAspect;
                } else {
                    cropY = texAspect / boxAspect;
                }
            }
            case CONTAIN -> {
                if (texAspect > boxAspect) {
                    dh = w / texAspect;
                    dy = y + (h - dh) * 0.5F;
                } else {
                    dw = h * texAspect;
                    dx = x + (w - dw) * 0.5F;
                }
            }
            case STRETCH -> {
            }
        }

        float w0 = this.len(dw);
        float h0 = this.len(dh);
        int color = this.withOpacity(tint);
        if (!(w0 > 0.0F) || !(h0 > 0.0F) || Ui6Color.alpha(color) == 0) {
            return;
        }

        float x0 = this.px(dx);
        float y0 = this.py(dy);
        float hx = w0 * 0.5F;
        float hy = h0 * 0.5F;
        this.setShape(hx, hy, Math.min(this.len(radius), Math.min(hx, hy)), 0.0F,
                Math.round(cropX * 1023.0F) * 1024.0F + Math.round(cropY * 1023.0F));
        this.quad(Ui6Pipelines.IMAGE, view, Ui6Texture.sampler(), x0 - MARGIN, y0 - MARGIN, x0 + w0 + MARGIN, y0 + h0 + MARGIN,
                -hx - MARGIN, hx + MARGIN, -hy - MARGIN, hy + MARGIN, 0.0F, 0.0F, 0.0F, 0.0F, color);
    }

    /**
     * A glass card over the world: its shadow, then the blurred backdrop with raised saturation, the tint and a lit
     * edge. Outside a world, or on the first frame, there is no backdrop yet and the card is a frosted tint.
     */
    public void glass(float x, float y, float w, float h, float radius, GlassStyle style) {
        if (!this.enabled) {
            return;
        }

        if (style.shadow() != null) {
            this.shadow(x, y, w, h, radius, style.shadow());
        }

        Ui6Backdrop.request();
        GpuTextureView view = Ui6Backdrop.view();
        float w0 = this.len(w);
        float h0 = this.len(h);
        if (view == null || Ui6Backdrop.width() <= 0 || !(w0 > 0.0F) || !(h0 > 0.0F)) {
            int frosted = Ui6Color.withAlpha(style.tint(), Math.min(0.92F, 0.45F + style.tintStrength()));
            this.roundRect(x, y, w, h, radius, frosted, style.borderWidth(), Ui6Color.withAlpha(0xFFFFFFFF, style.borderAlpha()));
            return;
        }

        float x0 = this.px(x);
        float y0 = this.py(y);
        float hx = w0 * 0.5F;
        float hy = h0 * 0.5F;
        float border = this.len(style.borderWidth());
        int tint8 = Math.round(Math.max(0.0F, Math.min(1.0F, style.tintStrength())) * 255.0F);
        int border8 = Math.round(Math.max(0.0F, Math.min(1.0F, style.borderAlpha())) * 255.0F);
        int saturation8 = Math.max(0, Math.min(255, Math.round(style.saturation() * 128.0F)));
        this.setShape(hx, hy, Math.min(this.len(radius), Math.min(hx, hy)), border, tint8 + 256.0F * border8 + 65536.0F * saturation8);

        float bw = Ui6Backdrop.width();
        float bh = Ui6Backdrop.height();
        float qx0 = x0 - MARGIN;
        float qy0 = y0 - MARGIN;
        float qx1 = x0 + w0 + MARGIN;
        float qy1 = y0 + h0 + MARGIN;
        int color = this.withOpacity(0xFF000000 | style.tint());
        this.quad(Ui6Pipelines.GLASS, view, Ui6Backdrop.sampler(), qx0, qy0, qx1, qy1,
                -hx - MARGIN, hx + MARGIN, -hy - MARGIN, hy + MARGIN,
                qx0 / bw, qx1 / bw, 1.0F - qy0 / bh, 1.0F - qy1 / bh, color);
    }

    // ------------------------------------------------------------------------------------------------ text

    /**
     * Draws a line of text with its line box's top-left (or top-centre / top-right, by {@code align}) at (x, y).
     *
     * @param size the font size in logical units
     * @return the text's width in logical units
     */
    public float text(Ui6Font font, String text, float x, float y, float size, int color, Align align) {
        int px = Ui6Font.pixelSize(size, this.unit);
        Ui6Font.Run run = font.layout(text, px);
        float width = run.widthPx() / this.unit;
        if (!this.enabled || text.isEmpty()) {
            return width;
        }

        int c = this.withOpacity(color);
        if (Ui6Color.alpha(c) == 0) {
            return width;
        }

        float left = switch (align) {
            case LEFT -> x;
            case CENTER -> x - width * 0.5F;
            case RIGHT -> x - width;
        };
        boolean snap = Math.abs(this.ts - 1.0F) < 1.0E-3F;
        float ox = this.px(left);
        float oy = this.py(y);
        if (snap) {
            ox = Math.round(ox);
            oy = Math.round(oy);
        }

        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        this.setShape(0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        for (int i = 0; i < run.glyphs().length; i++) {
            Ui6Font.Glyph g = run.glyphs()[i];
            if (g == null || g.page() == null) {
                continue;
            }

            float gx;
            float gy;
            float gw;
            float gh;
            if (snap) {
                gx = ox + Math.round(run.x()[i]) + g.x();
                gy = oy + run.ascent() + g.y();
                gw = g.w();
                gh = g.h();
            } else {
                gx = ox + (run.x()[i] + g.x()) * this.ts;
                gy = oy + (run.ascent() + g.y()) * this.ts;
                gw = g.w() * this.ts;
                gh = g.h() * this.ts;
            }

            this.quad(Ui6Pipelines.TEXT, g.page().view(), sampler, gx, gy, gx + gw, gy + gh,
                    g.u0(), g.u1(), g.v0(), g.v1(), 0.0F, 0.0F, 0.0F, 0.0F, c);
        }

        return width;
    }

    public float text(Ui6Font font, String text, float x, float y, float size, int color) {
        return this.text(font, text, x, y, size, color, Align.LEFT);
    }

    /** Text in a token type style ({@code caption}, {@code body}, {@code title}, ...). */
    public float text(Ui6Tokens.TypeStyle style, String text, float x, float y, int color, Align align) {
        return this.text(Ui6Font.of(style), text, x, y, style.size(), color, align);
    }

    public float text(Ui6Tokens.TypeStyle style, String text, float x, float y, int color) {
        return this.text(style, text, x, y, color, Align.LEFT);
    }

    // ------------------------------------------------------------------------------------------------ emission

    private void setShape(float halfX, float halfY, float radius, float border, float param) {
        this.shapeHalfX = Math.min(32767, Math.round(halfX * 8.0F));
        this.shapeHalfY = Math.min(32767, Math.round(halfY * 8.0F));
        this.shapeRadius = Math.min(32767, Math.round(radius * 16.0F));
        this.shapeBorder = Math.min(32767, Math.round(border * 16.0F));
        this.shapeParam = param;
    }

    /**
     * Emits an axis-aligned quad covering physical pixels [x0, x1] x [y0, y1], clipped to the canvas clip. UV0 and UV3 are
     * given at the left/right and top/bottom edges and interpolated linearly, so clipping adjusts them exactly.
     */
    private void quad(RenderPipeline pipeline, @Nullable GpuTextureView view, @Nullable GpuSampler sampler,
                      float x0, float y0, float x1, float y1,
                      float uL, float uR, float vT, float vB,
                      float u3L, float u3R, float v3T, float v3B, int color) {
        float w = x1 - x0;
        float h = y1 - y0;
        if (!(w > 0.0F) || !(h > 0.0F)) {
            return;
        }

        float nx0 = Math.max(x0, this.clipX0);
        float ny0 = Math.max(y0, this.clipY0);
        float nx1 = Math.min(x1, this.clipX1);
        float ny1 = Math.min(y1, this.clipY1);
        if (!(nx1 > nx0) || !(ny1 > ny0)) {
            return;
        }

        if (nx0 != x0 || ny0 != y0 || nx1 != x1 || ny1 != y1) {
            float a = (nx0 - x0) / w;
            float b = (nx1 - x0) / w;
            float c = (ny0 - y0) / h;
            float d = (ny1 - y0) / h;
            float nuL = uL + (uR - uL) * a;
            float nuR = uL + (uR - uL) * b;
            float nvT = vT + (vB - vT) * c;
            float nvB = vT + (vB - vT) * d;
            float nu3L = u3L + (u3R - u3L) * a;
            float nu3R = u3L + (u3R - u3L) * b;
            float nv3T = v3T + (v3B - v3T) * c;
            float nv3B = v3T + (v3B - v3T) * d;
            uL = nuL;
            uR = nuR;
            vT = nvT;
            vB = nvB;
            u3L = nu3L;
            u3R = nu3R;
            v3T = nv3T;
            v3B = nv3B;
            x0 = nx0;
            y0 = ny0;
            x1 = nx1;
            y1 = ny1;
        }

        this.begin(pipeline, view, sampler);
        this.growBounds(x0, y0, x1, y1);
        this.vertex(x0, y0, uL, vT, u3L, v3T, color);
        this.vertex(x1, y0, uR, vT, u3R, v3T, color);
        this.vertex(x1, y1, uR, vB, u3R, v3B, color);
        this.vertex(x0, y0, uL, vT, u3L, v3T, color);
        this.vertex(x1, y1, uR, vB, u3R, v3B, color);
        this.vertex(x0, y1, uL, vB, u3L, v3B, color);
    }

    /** Starts (or continues) the batch for this pipeline and texture. */
    private void begin(RenderPipeline pipeline, @Nullable GpuTextureView view, @Nullable GpuSampler sampler) {
        if (this.count > 0 && (pipeline != this.batchPipeline || view != this.batchView || sampler != this.batchSampler)) {
            this.flush();
        }

        if (this.count == 0) {
            this.batchPipeline = pipeline;
            this.batchView = view;
            this.batchSampler = sampler;
            this.boundsX0 = Integer.MAX_VALUE;
            this.boundsY0 = Integer.MAX_VALUE;
            this.boundsX1 = Integer.MIN_VALUE;
            this.boundsY1 = Integer.MIN_VALUE;
        }
    }

    /** Grows the batch bounds (GUI units, rounded outwards) by a physical-pixel box. */
    private void growBounds(float x0, float y0, float x1, float y1) {
        this.boundsX0 = Math.min(this.boundsX0, (int) Math.floor(x0 / this.guiX) - 1);
        this.boundsY0 = Math.min(this.boundsY0, (int) Math.floor(y0 / this.guiY) - 1);
        this.boundsX1 = Math.max(this.boundsX1, (int) Math.ceil(x1 / this.guiX) + 1);
        this.boundsY1 = Math.max(this.boundsY1, (int) Math.ceil(y1 / this.guiY) + 1);
    }

    private void vertex(float px, float py, float u, float v, float u3, float v3, int color) {
        if (this.count == this.colors.length) {
            this.colors = Arrays.copyOf(this.colors, this.count * 2);
            this.data = Arrays.copyOf(this.data, this.count * 2 * Ui6Element.STRIDE);
        }

        int o = this.count * Ui6Element.STRIDE;
        float[] d = this.data;
        d[o] = px / this.guiX;
        d[o + 1] = py / this.guiY;
        d[o + 2] = u;
        d[o + 3] = v;
        d[o + 4] = this.shapeHalfX;
        d[o + 5] = this.shapeHalfY;
        d[o + 6] = this.shapeRadius;
        d[o + 7] = this.shapeBorder;
        d[o + 8] = u3;
        d[o + 9] = v3;
        d[o + 10] = this.shapeParam;
        this.colors[this.count++] = color;
    }

    private @Nullable ScreenRectangle clipAsScissor() {
        if (this.clipX0 == Float.NEGATIVE_INFINITY && this.clipX1 == Float.POSITIVE_INFINITY
                && this.clipY0 == Float.NEGATIVE_INFINITY && this.clipY1 == Float.POSITIVE_INFINITY) {
            return null;
        }

        float big = 1.0E6F;
        int x0 = (int) Math.floor(Math.max(this.clipX0, -big) / this.guiX);
        int y0 = (int) Math.floor(Math.max(this.clipY0, -big) / this.guiY);
        int x1 = (int) Math.ceil(Math.min(this.clipX1, big) / this.guiX);
        int y1 = (int) Math.ceil(Math.min(this.clipY1, big) / this.guiY);
        return new ScreenRectangle(x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0));
    }

    private void flush() {
        if (this.count == 0) {
            return;
        }

        TextureSetup setup = this.batchView != null && this.batchSampler != null
                ? TextureSetup.singleTexture(this.batchView, this.batchSampler)
                : TextureSetup.noTexture();
        ScreenRectangle bounds = new ScreenRectangle(this.boundsX0, this.boundsY0,
                Math.max(1, this.boundsX1 - this.boundsX0), Math.max(1, this.boundsY1 - this.boundsY0));
        this.graphics.guiRenderState.addGuiElement(new Ui6Element(this.batchPipeline, setup,
                Arrays.copyOf(this.data, this.count * Ui6Element.STRIDE), Arrays.copyOf(this.colors, this.count),
                this.count, bounds, this.batchScissor));
        this.count = 0;
        this.batchPipeline = null;
        this.batchView = null;
        this.batchSampler = null;
    }

    /** Submits everything drawn so far. Call once when done with the canvas. */
    public void end() {
        this.flush();
    }

    @Override
    public void close() {
        this.end();
    }
}
