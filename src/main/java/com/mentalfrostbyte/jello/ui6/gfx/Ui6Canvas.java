package com.mentalfrostbyte.jello.ui6.gfx;

import com.mentalfrostbyte.compat.gl.GuiItemPip;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import com.mentalfrostbyte.compat.GuiPipelines;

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
    /** A shadow's "card" offset this far out cuts nothing away. */
    private static final float NO_CARD = 1.0E6F;

    private float clipX0 = Float.NEGATIVE_INFINITY;
    private float clipY0 = Float.NEGATIVE_INFINITY;
    private float clipX1 = Float.POSITIVE_INFINITY;
    private float clipY1 = Float.POSITIVE_INFINITY;
    private final float[] stack = new float[STACK_DEPTH * STATE_FLOATS];
    private int depth;
    /** True after {@link #beginGlassLayer}: glass samples the backdrop that includes the UI drawn before it. */
    private boolean glassLayer;

    // Shape attributes of the quads being emitted (see ui6_common.glsl).
    private int shapeHalfX;
    private int shapeHalfY;
    private int shapeRadius;
    private int shapeBorder;
    private float shapeParam;

    // The batch being built: consecutive quads with the same pipeline and texture become one GUI element.
    // Taken from Ui6Buffers on the first vertex and given back by end(); empty in between.
    private static final int BUILD_VERTICES = 6 * 64;
    private static final float[] NO_DATA = new float[0];
    private static final int[] NO_COLORS = new int[0];
    private float[] data = NO_DATA;
    private int[] colors = NO_COLORS;
    private Ui6Buffers.@Nullable Build build;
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
        this(graphics, 1.0F);
    }

    /**
     * A canvas whose unit is {@code density} logical units: with 1.5, a 1280 x 720 design (the Jello 6 boards) fills a
     * 1080p screen, shapes and text still rasterised at the framebuffer's resolution. Everything drawn and
     * {@link #rootWidth()} are then in these design units; divide the pointer by {@code density} too.
     */
    public Ui6Canvas(GuiGraphicsExtractor graphics, float density) {
        JelloUi.style(); // picks up a style switch before anything is drawn
        this.graphics = graphics;
        Ui6Gc.tick();
        this.enabled = Ui6Pipelines.ready();
        this.unit = Ui6Scale.get() * density;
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

    // ------------------------------------------------------------------------------------------------ vanilla items and models

    /** A vanilla item icon with its durability bar and count, in a square of {@code size} logical units. */
    public void item(ItemStack stack, float x, float y, float size) {
        this.item(stack, x, y, size, true);
    }

    /**
     * As {@link #item(ItemStack, float, float, float)}; {@code count} false leaves the number out, for callers that write it
     * in their own font. Drawn over what the canvas has drawn so far and clipped with it. Vanilla items cannot fade: the
     * item shows from half opacity.
     */
    public void item(ItemStack stack, float x, float y, float size, boolean count) {
        this.item(stack, x, y, size, count, false);
    }

    /**
     * As {@link #item(ItemStack, float, float, float, boolean)}; {@code flat} lights the icon evenly, as Jello 5.1's screens
     * drew items, where vanilla shades the sides of blocks. A flat icon is drawn at its on-screen size, in a texture of
     * its own.
     */
    public void item(ItemStack stack, float x, float y, float size, boolean count, boolean flat) {
        if (!this.enabled || stack.isEmpty() || this.opacity < 0.5F) {
            return;
        }

        float gx = this.px(x) / this.guiX;
        float gy = this.py(y) / this.guiY;
        float scale = this.len(size) / this.guiX / 16.0F;
        this.vanilla(() -> {
            if (flat) {
                this.flatIcon(stack, gx, gy, scale * 16.0F);
            }

            this.graphics.pose().translate(gx, gy);
            this.graphics.pose().scale(scale, scale);
            if (!flat) {
                this.graphics.item(stack, 0, 0);
            }

            if (count) {
                this.graphics.itemDecorations(Minecraft.getInstance().font, stack, 0, 0);
            } else {
                this.graphics.itemDecorations(Minecraft.getInstance().font, stack, 0, 0, "");
            }
        });
    }

    /** The item's GUI model under flat light ({@link GuiItemPip}), in a square of {@code size} GUI units at (x, y). */
    private void flatIcon(ItemStack stack, float x, float y, float size) {
        Minecraft mc = Minecraft.getInstance();
        TrackingItemStackRenderState item = new TrackingItemStackRenderState();
        mc.getItemModelResolver().updateForTopItem(item, stack, ItemDisplayContext.GUI, mc.level, mc.player, 0);
        if (item.isEmpty()) {
            return;
        }

        // The texture covers whole GUI units; the icon sits inside it where it was asked for.
        int x0 = (int) Math.floor(x);
        int y0 = (int) Math.floor(y);
        int x1 = (int) Math.ceil(x + size);
        int y1 = (int) Math.ceil(y + size);
        ScreenRectangle scissor = this.graphics.scissorStack.peek();
        this.graphics.guiRenderState.addPicturesInPictureState(new GuiItemPip.State(item, x0, y0, x1, y1,
                x + size / 2.0F - (x0 + x1) / 2.0F, y + size / 2.0F - (y0 + y1) / 2.0F, size, size, scissor,
                PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissor)));
    }

    /**
     * An entity's model standing in a logical rect, as the inventory screen shows the player. {@code yaw} and
     * {@code pitch} turn it, in degrees (0, 0 faces the viewer). Drawn over what the canvas has drawn so far.
     */
    public void entity(LivingEntity entity, float x, float y, float w, float h, float yaw, float pitch) {
        if (!this.enabled || this.opacity < 0.5F) {
            return;
        }

        EntityRenderState state = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity).createRenderState(entity, 1.0F);
        if (state instanceof LivingEntityRenderState living) {
            living.bodyRot = 180.0F + yaw;
            living.yRot = yaw;
            living.xRot = -pitch;
        }

        this.model(state, entity.getBbHeight(), x, y, w, h);
    }

    /**
     * A model from a render state the caller built (a player with no world, for the skin screens), centred in a logical
     * rect that fits an entity {@code boxHeight} blocks tall.
     */
    public void model(EntityRenderState state, float boxHeight, float x, float y, float w, float h) {
        if (!this.enabled || this.opacity < 0.5F || !(boxHeight > 0.0F)) {
            return;
        }

        state.shadowPieces.clear();
        state.outlineColor = 0;
        state.lightCoords = 0xF000F0; // full bright
        int x0 = Math.round(this.px(x) / this.guiX);
        int y0 = Math.round(this.py(y) / this.guiY);
        int x1 = Math.round((this.px(x) + this.len(w)) / this.guiX);
        int y1 = Math.round((this.py(y) + this.len(h)) / this.guiY);
        float scale = (y1 - y0) / (boxHeight * 1.1F);
        if (x1 <= x0 || !(scale > 0.0F)) {
            return;
        }

        Vector3f translation = new Vector3f(0.0F, boxHeight * 0.5F + 0.0625F, 0.0F);
        Quaternionf upright = new Quaternionf().rotateZ((float) Math.PI);
        this.vanilla(() -> this.graphics.entity(state, scale, translation, upright, null, x0, y0, x1, y1));
    }

    /** Vanilla GUI drawing between the canvas's batches: identity pose, the canvas clip as the scissor. */
    private void vanilla(Runnable draw) {
        this.flush();
        boolean clipped = this.clipX0 != Float.NEGATIVE_INFINITY || this.clipY0 != Float.NEGATIVE_INFINITY
                || this.clipX1 != Float.POSITIVE_INFINITY || this.clipY1 != Float.POSITIVE_INFINITY;
        if (clipped && (this.clipX1 <= this.clipX0 || this.clipY1 <= this.clipY0)) {
            return;
        }

        this.graphics.pose().pushMatrix();
        this.graphics.pose().identity();
        if (clipped) {
            float big = 1.0E6F;
            this.graphics.enableScissor((int) Math.floor(Math.max(this.clipX0, -big) / this.guiX),
                    (int) Math.floor(Math.max(this.clipY0, -big) / this.guiY),
                    (int) Math.ceil(Math.min(this.clipX1, big) / this.guiX),
                    (int) Math.ceil(Math.min(this.clipY1, big) / this.guiY));
        }

        try {
            draw.run();
        } finally {
            if (clipped) {
                this.graphics.disableScissor();
            }

            this.graphics.pose().popMatrix();
        }
    }

    // ------------------------------------------------------------------------------------------------ gradients

    /** A rounded box with a colour per corner (top left, top right, bottom right, bottom left), blended bilinearly. */
    public void gradient(float x, float y, float w, float h, float radius, int topLeft, int topRight, int bottomRight,
                         int bottomLeft) {
        if (!this.enabled) {
            return;
        }

        float w0 = this.len(w);
        float h0 = this.len(h);
        if (!(w0 > 0.0F) || !(h0 > 0.0F)) {
            return;
        }

        float x0 = this.px(x);
        float y0 = this.py(y);
        float hx = w0 * 0.5F;
        float hy = h0 * 0.5F;
        this.setShape(hx, hy, Math.min(this.len(radius), Math.min(hx, hy)), 0.0F, 1.0F);
        this.quad4(Ui6Pipelines.SHAPE, null, null, x0 - MARGIN, y0 - MARGIN, x0 + w0 + MARGIN, y0 + h0 + MARGIN,
                -hx - MARGIN, hx + MARGIN, -hy - MARGIN, hy + MARGIN, 0.0F, 0.0F, 0.0F, 0.0F,
                this.withOpacity(topLeft), this.withOpacity(topRight), this.withOpacity(bottomRight),
                this.withOpacity(bottomLeft));
    }

    /** Top to bottom. Fade with the same colour at alpha 0, not with 0. */
    public void gradientV(float x, float y, float w, float h, float radius, int top, int bottom) {
        this.gradient(x, y, w, h, radius, top, top, bottom, bottom);
    }

    /** Left to right. */
    public void gradientH(float x, float y, float w, float h, float radius, int left, int right) {
        this.gradient(x, y, w, h, radius, left, right, right, left);
    }

    // ------------------------------------------------------------------------------------------------ arcs, triangles, lines

    /**
     * A ring segment with round caps, drawn inside {@code radius}. Angles are degrees, clockwise from 12 o'clock.
     *
     * @param sweep the arc's length in degrees; 360 or more is the whole ring
     */
    public void arc(float cx, float cy, float radius, float width, float start, float sweep, int color) {
        if (!this.enabled || !(sweep > 0.0F)) {
            return;
        }

        int c = this.withOpacity(color);
        float r = this.len(radius);
        float thick = Math.min(this.len(width), r);
        if (Ui6Color.alpha(c) == 0 || !(r > 0.0F) || !(thick > 0.0F)) {
            return;
        }

        float half = (float) Math.toRadians(Math.min(sweep, 360.0F) * 0.5F);
        float middle = (float) Math.toRadians(start) + half;
        float x0 = this.px(cx);
        float y0 = this.py(cy);
        this.setShape(r, r, r - thick * 0.5F, thick * 0.5F, 0.0F);
        this.quad(Ui6Pipelines.ARC, null, null, x0 - r - MARGIN, y0 - r - MARGIN, x0 + r + MARGIN, y0 + r + MARGIN,
                -r - MARGIN, r + MARGIN, -r - MARGIN, r + MARGIN, middle, middle, half, half, c);
    }

    /** {@link #sector(float, float, float, float, float, float, float, int)} with sharp corners. */
    public void sector(float cx, float cy, float inner, float outer, float start, float sweep, int color) {
        this.sector(cx, cy, inner, outer, start, sweep, 0.0F, color);
    }

    /**
     * A filled slice of a ring with flat ends (an annular sector), between {@code inner} and {@code outer} from the centre.
     * Angles are as {@link #arc}: degrees, clockwise from 12 o'clock. Each end lies on a radius, so slices side by side
     * with a gap in degrees get a gap that widens outwards.
     *
     * @param inner  0 for a pie slice
     * @param sweep  the slice's length in degrees; 360 or more is the whole ring
     * @param corner rounds the corners by this radius, 0 for sharp ones; the point of a pie slice stays sharp
     */
    public void sector(float cx, float cy, float inner, float outer, float start, float sweep, float corner, int color) {
        if (!this.enabled || !(sweep > 0.0F)) {
            return;
        }

        int c = this.withOpacity(color);
        float ro = this.len(outer);
        float ri = Math.max(0.0F, this.len(inner));
        if (Ui6Color.alpha(c) == 0 || !(ro > ri)) {
            return;
        }

        float half = (float) Math.toRadians(Math.min(sweep, 360.0F) * 0.5F);
        float middle = (float) Math.toRadians(start) + half;
        float round = Math.min(Math.max(0.0F, this.len(corner)), (ro - ri) * 0.5F);
        if (half < (float) (Math.PI * 0.5)) {
            // No rounder than the circle that still fits between the two ends at the outer edge.
            float sin = (float) Math.sin(half);
            round = Math.min(round, ro * sin / (1.0F + sin));
        }

        float x0 = this.px(cx);
        float y0 = this.py(cy);
        this.setShape(ro, ro, ri, ro, round);
        this.quad(Ui6Pipelines.SECTOR, null, null, x0 - ro - MARGIN, y0 - ro - MARGIN, x0 + ro + MARGIN, y0 + ro + MARGIN,
                -ro - MARGIN, ro + MARGIN, -ro - MARGIN, ro + MARGIN, middle, middle, half, half, c);
    }

    /**
     * A filled triangle with smooth edges. A {@code round} above 0 grows it by that much with rounded corners.
     * The three corners may be in either winding.
     */
    public void triangle(float x0, float y0, float x1, float y1, float x2, float y2, float round, int color) {
        if (!this.enabled) {
            return;
        }

        int c = this.withOpacity(color);
        if (Ui6Color.alpha(c) == 0) {
            return;
        }

        float ax = this.px(x0);
        float ay = this.py(y0);
        float bx = this.px(x1);
        float by = this.py(y1);
        float qx = this.px(x2);
        float qy = this.py(y2);
        float minX = Math.min(ax, Math.min(bx, qx));
        float maxX = Math.max(ax, Math.max(bx, qx));
        float minY = Math.min(ay, Math.min(by, qy));
        float maxY = Math.max(ay, Math.max(by, qy));
        float mx = (minX + maxX) * 0.5F;
        float my = (minY + maxY) * 0.5F;
        float grow = Math.max(0.0F, this.len(round));
        float ex = (maxX - minX) * 0.5F + grow + MARGIN;
        float ey = (maxY - minY) * 0.5F + grow + MARGIN;
        this.setShape(ax - mx, ay - my, bx - mx, by - my, grow);
        this.quad(Ui6Pipelines.TRIANGLE, null, null, mx - ex, my - ey, mx + ex, my + ey, -ex, ex, -ey, ey,
                qx - mx, qx - mx, qy - my, qy - my, c);
    }

    /**
     * A connected line through {@code points} ({@code x0, y0, x1, y1, ...}) with round joints, or a dashed one when
     * {@code dash} is above 0 ({@code dash} drawn, {@code gap} skipped, running on across the joints).
     */
    public void polyline(float[] points, float width, float dash, float gap, int color) {
        float phase = 0.0F;
        for (int i = 0; i + 3 < points.length; i += 2) {
            float ax = points[i];
            float ay = points[i + 1];
            float bx = points[i + 2];
            float by = points[i + 3];
            if (!(dash > 0.0F)) {
                this.line(ax, ay, bx, by, width, color);
                continue;
            }

            float length = (float) Math.hypot(bx - ax, by - ay);
            float period = dash + Math.max(gap, 0.0F);
            for (float at = -phase; at < length; at += period) {
                float from = Math.max(at, 0.0F);
                float to = Math.min(at + dash, length);
                if (to > from) {
                    this.line(ax + (bx - ax) * from / length, ay + (by - ay) * from / length,
                            ax + (bx - ax) * to / length, ay + (by - ay) * to / length, width, color);
                }
            }

            phase = (phase + length) % period;
        }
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

        // A rotated quad cannot be clipped exactly on the CPU, so lines are batched apart with a scissor (whole GUI units).
        ScreenRectangle scissor = this.clipAsScissor();
        if (scissor != null && (scissor.width() <= 0 || scissor.height() <= 0)) {
            return; // clipped away entirely, or off the screen
        }

        this.begin(Ui6Pipelines.SHAPE, null, null, scissor);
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
    }

    /** A soft drop shadow of the rounded box (x, y, w, h, radius), cut away inside the box itself like CSS box-shadow. */
    public void shadow(float x, float y, float w, float h, float radius, ShadowStyle style) {
        this.softBox(x, y, w, h, radius, style, true);
    }

    /**
     * A soft glow in the shape of a rounded box, over its inside too: the old {@code shadowPNG} look behind text and images.
     * Draw it first, then what glows. For a halo in the shape of the letters use {@link #textGlow}.
     */
    public void glow(float x, float y, float w, float h, float radius, float blur, int color) {
        this.softBox(x, y, w, h, radius, new ShadowStyle(0.0F, 0.0F, blur, 0.0F, color), false);
    }

    private void softBox(float x, float y, float w, float h, float radius, ShadowStyle style, boolean cutAway) {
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
        // The shader cuts the shadow away where its card is, at minus this offset: a card far away means no cut.
        float cutX = cutAway ? offX : NO_CARD;
        float cutY = cutAway ? offY : NO_CARD;
        this.setShape(hx, hy, r, Math.max(sigma, 0.5F), spread);
        this.quad(Ui6Pipelines.SHADOW, null, null, cx - hx - m, cy - hy - m, cx + hx + m, cy + hy + m,
                -hx - m, hx + m, -hy - m, hy + m, cutX, cutX, cutY, cutY, color);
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

        this.textureQuad(view, Ui6Texture.sampler(), this.px(dx), this.py(dy), w0, h0, this.len(radius), cropX, cropY,
                0.0F, 0.0F, color);
    }

    /**
     * Draws the part {@code (u0, v0)-(u1, v1)} (0 to 1 of the texture) of any texture, clipped to a rounded box: map tiles,
     * player skins, render targets. {@code u1 > u0} and {@code v1 > v0}.
     *
     * @param sampler linear or nearest ({@code RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST)} for pixel art)
     */
    public void texture(GpuTextureView view, GpuSampler sampler, float u0, float v0, float u1, float v1,
                        float x, float y, float w, float h, float radius, int tint) {
        if (!this.enabled) {
            return;
        }

        float w0 = this.len(w);
        float h0 = this.len(h);
        int color = this.withOpacity(tint);
        if (!(w0 > 0.0F) || !(h0 > 0.0F) || Ui6Color.alpha(color) == 0) {
            return;
        }

        this.textureQuad(view, sampler, this.px(x), this.py(y), w0, h0, this.len(radius), u1 - u0, v1 - v0,
                (u0 + u1) * 0.5F - 0.5F, (v0 + v1) * 0.5F - 0.5F, color);
    }

    /** The image quad: {@code crop} is the visible fraction of the texture per axis, {@code off} moves its centre. */
    private void textureQuad(GpuTextureView view, GpuSampler sampler, float x0, float y0, float w0, float h0, float radius,
                             float cropX, float cropY, float offX, float offY, int color) {
        float hx = w0 * 0.5F;
        float hy = h0 * 0.5F;
        float packed = Math.round(Math.max(0.0F, Math.min(1.0F, cropX)) * 4095.0F) * 4096.0F
                + Math.round(Math.max(0.0F, Math.min(1.0F, cropY)) * 4095.0F);
        this.setShape(hx, hy, Math.min(radius, Math.min(hx, hy)), 0.0F, packed);
        this.quad(Ui6Pipelines.IMAGE, view, sampler, x0 - MARGIN, y0 - MARGIN, x0 + w0 + MARGIN, y0 + h0 + MARGIN,
                -hx - MARGIN, hx + MARGIN, -hy - MARGIN, hy + MARGIN, offX, offX, offY, offY, color);
    }

    // ------------------------------------------------------------------------------------------------ glass

    /**
     * Starts the second layer of this frame: glass drawn after this call blurs what was drawn before it, UI included
     * (a dialog or side sheet over a screen), not only the world. Can happen once per frame, and only a {@code Screen}
     * may call it (vanilla blurs one layer of its own menus through the same hook).
     *
     * @return false when the frame already has a blurred layer; glass then shows the blurred world as before
     */
    public boolean beginGlassLayer() {
        if (!this.enabled) {
            return false;
        }

        this.flush();
        this.graphics.nextStratum();
        try {
            this.graphics.blurBeforeThisStratum();
        } catch (IllegalStateException alreadyBlurred) {
            return false;
        }

        Ui6Backdrop.requestUiLayer();
        this.glassLayer = true;
        return true;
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
        GpuTextureView view = this.glassLayer ? Ui6Backdrop.uiView() : Ui6Backdrop.view();
        float w0 = this.len(w);
        float h0 = this.len(h);
        if (view == null || !(w0 > 0.0F) || !(h0 > 0.0F)) {
            int frosted = Ui6Color.withAlpha(style.tint(), Math.min(0.92F, 0.45F + style.tintStrength()));
            this.roundRect(x, y, w, h, radius, frosted, style.borderWidth(), Ui6Color.withAlpha(0xFFFFFFFF, style.borderAlpha()));
            return;
        }

        float x0 = this.px(x);
        float y0 = this.py(y);
        float hx = w0 * 0.5F;
        float hy = h0 * 0.5F;
        float border = this.len(style.borderWidth());
        if (border <= 0.0F && !style.dimBright()) {
            border = -1.0F; // the glass shader reads a negative border as "leave bright backdrops alone"
        }

        int tint8 = Math.round(Math.max(0.0F, Math.min(1.0F, style.tintStrength())) * 255.0F);
        int border8 = Math.round(Math.max(0.0F, Math.min(1.0F, style.borderAlpha())) * 255.0F);
        int saturation8 = Math.max(0, Math.min(255, Math.round(style.saturation() * 128.0F)));
        this.setShape(hx, hy, Math.min(this.len(radius), Math.min(hx, hy)), border, tint8 + 256.0F * border8 + 65536.0F * saturation8);

        float bw = this.glassLayer ? Ui6Backdrop.uiWidth() : Ui6Backdrop.width();
        float bh = this.glassLayer ? Ui6Backdrop.uiHeight() : Ui6Backdrop.height();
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
     * A soft halo in the shape of the text (the old blurred "shadow fonts"): draw it, then the text on top. {@code blur} is
     * how far it reaches in logical units; {@code color}'s alpha is about its strength under the letters.
     */
    public void textGlow(Ui6Font font, String text, float x, float y, float size, int color, float blur, Align align) {
        float target = Ui6Color.alpha(color) / 255.0F;
        if (!this.enabled || target <= 0.0F) {
            return;
        }

        int one = Ui6Color.withAlpha(color, 1.0F - (float) Math.pow(1.0F - Math.min(0.98F, target), 1.0F / 6.0F));
        for (int ring = 1; ring <= 2; ring++) {
            float r = blur * 0.5F * ring;
            for (int i = 0; i < 8; i++) {
                double a = Math.PI * 0.25 * i + (ring - 1) * Math.PI * 0.125;
                this.text(font, text, x + (float) Math.cos(a) * r, y + (float) Math.sin(a) * r, size, one, align);
            }
        }
    }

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
        // Scaled up, the glyphs are rasterised at (near) the size they show at, so they stay sharp. The size steps in
        // quarters: an opening animation does not build an atlas per frame. Measurement stays that of the unscaled line.
        float step = this.ts > 1.1F ? (float) Math.ceil(this.ts * 4.0F - 0.01F) / 4.0F : 1.0F;
        if (step != 1.0F) {
            run = font.layout(text, Ui6Font.pixelSize(size, this.unit * step));
        }

        float stretch = this.ts / step;
        boolean snap = Math.abs(stretch - 1.0F) < 1.0E-3F;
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
                gx = ox + (run.x()[i] + g.x()) * stretch;
                gy = oy + (run.ascent() + g.y()) * stretch;
                gw = g.w() * stretch;
                gh = g.h() * stretch;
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

    /** Width of a line as this canvas draws it (use these rather than {@code Ui6Font}'s, which ignore the density). */
    public float textWidth(Ui6Font font, String text, float size) {
        return font.width(text, size, this.unit);
    }

    public float lineHeight(Ui6Font font, float size) {
        return font.lineHeight(size, this.unit);
    }

    /** {@code text} cut to {@code maxWidth} with an ellipsis. */
    public String fit(Ui6Font font, String text, float size, float maxWidth) {
        return font.fit(text, size, maxWidth, this.unit);
    }

    public java.util.List<String> wrap(Ui6Font font, String text, float size, float maxWidth, int maxLines) {
        return font.wrap(text, size, maxWidth, maxLines, this.unit);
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
        this.quad4(pipeline, view, sampler, x0, y0, x1, y1, uL, uR, vT, vB, u3L, u3R, v3T, v3B, color, color, color, color);
    }

    /** {@link #quad} with a colour per corner: top left, top right, bottom right, bottom left. */
    private void quad4(RenderPipeline pipeline, @Nullable GpuTextureView view, @Nullable GpuSampler sampler,
                       float x0, float y0, float x1, float y1,
                       float uL, float uR, float vT, float vB,
                       float u3L, float u3R, float v3T, float v3B, int tl, int tr, int br, int bl) {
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
            if (tl != tr || tl != br || tl != bl) {
                int left0 = Ui6Color.lerp(tl, bl, c);
                int right0 = Ui6Color.lerp(tr, br, c);
                int left1 = Ui6Color.lerp(tl, bl, d);
                int right1 = Ui6Color.lerp(tr, br, d);
                tl = Ui6Color.lerp(left0, right0, a);
                tr = Ui6Color.lerp(left0, right0, b);
                bl = Ui6Color.lerp(left1, right1, a);
                br = Ui6Color.lerp(left1, right1, b);
            }

            x0 = nx0;
            y0 = ny0;
            x1 = nx1;
            y1 = ny1;
        }

        this.begin(pipeline, view, sampler, null);
        this.growBounds(x0, y0, x1, y1);
        this.vertex(x0, y0, uL, vT, u3L, v3T, tl);
        this.vertex(x1, y0, uR, vT, u3R, v3T, tr);
        this.vertex(x1, y1, uR, vB, u3R, v3B, br);
        this.vertex(x0, y0, uL, vT, u3L, v3T, tl);
        this.vertex(x1, y1, uR, vB, u3R, v3B, br);
        this.vertex(x0, y1, uL, vB, u3L, v3B, bl);
    }

    /** Starts (or continues) the batch for this pipeline, texture and scissor. */
    private void begin(RenderPipeline pipeline, @Nullable GpuTextureView view, @Nullable GpuSampler sampler,
                       @Nullable ScreenRectangle scissor) {
        if (this.count > 0 && (pipeline != this.batchPipeline || view != this.batchView || sampler != this.batchSampler
                || !java.util.Objects.equals(scissor, this.batchScissor))) {
            this.flush();
        }

        if (this.count == 0) {
            this.batchPipeline = pipeline;
            this.batchView = view;
            this.batchSampler = sampler;
            this.batchScissor = scissor;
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
            if (this.count == 0) {
                Ui6Buffers.Build build = Ui6Buffers.build(BUILD_VERTICES);
                this.build = build;
                this.data = build.data();
                this.colors = build.colors();
            } else {
                this.colors = Arrays.copyOf(this.colors, this.count * 2);
                this.data = Arrays.copyOf(this.data, this.count * 2 * Ui6Element.STRIDE);
            }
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

        // Kept on the screen: the GUI renderer refuses a scissor that leaves it (a ClickGUI panel mid-animation does).
        int w = this.graphics.guiWidth();
        int h = this.graphics.guiHeight();
        int x0 = (int) Math.clamp(Math.floor(this.clipX0 / this.guiX), 0, w);
        int y0 = (int) Math.clamp(Math.floor(this.clipY0 / this.guiY), 0, h);
        int x1 = (int) Math.clamp(Math.ceil(this.clipX1 / this.guiX), 0, w);
        int y1 = (int) Math.clamp(Math.ceil(this.clipY1 / this.guiY), 0, h);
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
        this.graphics.guiRenderState.addGuiElement(new Ui6Element(GuiPipelines.of(this.batchPipeline), setup,
                Ui6Buffers.elementFloats(this.graphics.guiRenderState, this.data, this.count, Ui6Element.STRIDE),
                Ui6Buffers.elementInts(this.graphics.guiRenderState, this.colors, this.count),
                this.count, bounds, this.batchScissor));
        this.count = 0;
        this.batchPipeline = null;
        this.batchView = null;
        this.batchSampler = null;
        this.batchScissor = null;
    }

    /** Submits everything drawn so far. Call once when done with the canvas. */
    public void end() {
        this.flush();
        if (this.data != NO_DATA) {
            Ui6Buffers.Build build = this.build;
            Ui6Buffers.returnBuild(build != null && build.data() == this.data && build.colors() == this.colors
                    ? build : new Ui6Buffers.Build(this.data, this.colors));
            this.build = null;
            this.data = NO_DATA;
            this.colors = NO_COLORS;
        }
    }

    @Override
    public void close() {
        this.end();
    }
}
