package com.mentalfrostbyte.jello.hud.ui6;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import net.minecraft.world.item.ItemStack;
import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.opengl.Texture;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@link UxRender}'s HUD calls on UI 6, so a HUD element keeps its layout code and only its drawing moves over. Sizes and
 * positions are the same numbers; the look follows the style: Jello 5 keeps the old surfaces and the Helvetica face,
 * Jello 6 draws glass cards and SF text. Line heights stay the old fonts' in both styles, so rows do not move.
 *
 * <p>Draw calls work only inside {@link #frame}; measuring works anywhere. Render thread only.
 */
public final class HudUx {
    public static final int TEXT = UxRender.TEXT;
    public static final int WHITE = UxRender.WHITE;
    public static final int GREEN = UxRender.GREEN;
    public static final int RED = UxRender.RED;
    public static final int ORANGE = UxRender.ORANGE;

    private static final String GLOW = "assets/sigma/gui/alt/shadow.png";
    private static final int GLASS = 0xFF1C1F24;

    private static Ui6Canvas canvas;

    private HudUx() {
    }

    /** A HUD text size: the light (or medium) face in Jello 5, SF in Jello 6. */
    public record Font(int size, boolean strong) {
        public Font(int size) {
            this(size, false);
        }

        private Ui6Font face() {
            return this.strong ? HudLook.strong() : HudLook.text();
        }

        /** The old renderer's font of this size: its line height still lays the rows out. */
        private TrueTypeFont old() {
            if (this.strong) {
                return switch (this.size) {
                    case 20 -> ResourceRegistry.JelloMediumFont20;
                    case 25 -> ResourceRegistry.JelloMediumFont25;
                    case 40 -> ResourceRegistry.JelloMediumFont40;
                    default -> throw new IllegalArgumentException("No medium HUD font of size " + this.size);
                };
            }
            return switch (this.size) {
                case 12 -> ResourceRegistry.JelloLightFont12;
                case 14 -> ResourceRegistry.JelloLightFont14;
                case 18 -> ResourceRegistry.JelloLightFont18;
                case 20 -> ResourceRegistry.JelloLightFont20;
                case 25 -> ResourceRegistry.JelloLightFont25;
                case 36 -> ResourceRegistry.JelloLightFont36;
                case 40 -> ResourceRegistry.JelloLightFont40;
                case 50 -> ResourceRegistry.JelloLightFont50;
                default -> throw new IllegalArgumentException("No HUD font of size " + this.size);
            };
        }
    }

    public static final Font LIGHT12 = new Font(12);
    public static final Font LIGHT14 = new Font(14);
    public static final Font LIGHT18 = new Font(18);
    public static final Font LIGHT20 = new Font(20);
    public static final Font LIGHT25 = new Font(25);
    public static final Font LIGHT36 = new Font(36);
    public static final Font MEDIUM20 = new Font(20, true);
    public static final Font MEDIUM25 = new Font(25, true);
    public static final Font MEDIUM40 = new Font(40, true);
    public static final Font LIGHT40 = new Font(40);
    public static final Font LIGHT50 = new Font(50);

    // ---- frame ------------------------------------------------------------------------------------------------------

    /**
     * Opens a UI 6 canvas over the Sigma frame, with the frame's current move and scale, and runs {@code painter}. Push
     * the element's GL transform before this, not inside it. A nested call draws on the outer canvas.
     */
    public static void frame(Runnable painter) {
        if (canvas != null) {
            painter.run();
            return;
        }

        HudCanvas.draw(c -> {
            canvas = c;
            try {
                painter.run();
            } finally {
                canvas = null;
            }
        });
    }

    /** The canvas of the running {@link #frame}, for what has no call here. */
    public static Ui6Canvas canvas() {
        return canvas;
    }

    // ---- text -------------------------------------------------------------------------------------------------------

    /** The unrounded width, for text placed a piece at a time. */
    public static float advance(Font font, String text) {
        return font.face().width(text, font.size(), HudLook.unit());
    }

    public static void text(Font font, float x, float y, String text, int color) {
        if (((color >>> 24) & 0xFF) < 3 || text == null || text.isEmpty()) {
            return;
        }
        canvas.text(font.face(), text, x, y, font.size(), color);
    }

    /** Text centred on x. */
    public static void textCentered(Font font, float x, float y, String text, int color) {
        text(font, x - width(font, text) / 2.0F, y, text, color);
    }

    public static int width(Font font, String text) {
        return text == null || text.isEmpty() ? 0 : (int) Math.ceil(advance(font, text) - 0.01F);
    }

    public static int height(Font font) {
        return font.old().getHeight();
    }

    /** Draws text cut to {@code maxWidth}, ending in an ellipsis when cut. */
    public static void textFit(Font font, float x, float y, String text, int maxWidth, int color) {
        if (text == null) {
            return;
        }
        Ui6Font face = font.face();
        text(font, x, y, face.fit(text, font.size(), maxWidth, HudLook.unit()), color);
    }

    /** Width of {@code text} drawn by {@link #tabular}. */
    public static int tabularWidth(Font font, String text) {
        float cell = digitCell(font);
        float width = 0.0F;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            width += Character.isDigit(c) ? cell : advance(font, String.valueOf(c));
        }
        return (int) Math.ceil(width - 0.01F);
    }

    /** Draws text with every digit centred in a cell as wide as the widest digit, so numbers do not jitter. */
    public static void tabular(Font font, float x, float y, String text, int color) {
        float cell = digitCell(font);
        float pen = x;
        StringBuilder run = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isDigit(c)) {
                if (!run.isEmpty()) {
                    text(font, pen, y, run.toString(), color);
                    pen += advance(font, run.toString());
                    run.setLength(0);
                }
                String digit = String.valueOf(c);
                text(font, pen + (cell - advance(font, digit)) / 2.0F, y, digit, color);
                pen += cell;
            } else {
                run.append(c);
            }
        }
        if (!run.isEmpty()) {
            text(font, pen, y, run.toString(), color);
        }
    }

    /** Tabular text right-aligned to {@code right}. */
    public static void tabularRight(Font font, float right, float y, String text, int color) {
        tabular(font, right - tabularWidth(font, text), y, text, color);
    }

    private static float digitCell(Font font) {
        float max = 0.0F;
        for (char c = '0'; c <= '9'; c++) {
            max = Math.max(max, advance(font, String.valueOf(c)));
        }
        return max;
    }

    // ---- items and images -------------------------------------------------------------------------------------------

    /** The item's model in a square, without a count or durability bar, as the old renderer drew it. */
    public static void item(ItemStack stack, float x, float y, float size) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        ItemStack icon = stack;
        if (stack.isDamaged()) {
            icon = stack.copy();
            icon.setDamageValue(0);
        }
        canvas.item(icon, x, y, size, false);
    }

    /** A texture the old renderer loaded, stretched over the box. */
    public static void image(Texture texture, float x, float y, float w, float h, int tint) {
        HudLook.image(canvas, texture, x, y, w, h, 0.0F, tint);
    }

    /** A texture the old renderer loaded, in a box with rounded corners. */
    public static void image(Texture texture, float x, float y, float w, float h, float radius, int tint) {
        HudLook.image(canvas, texture, x, y, w, h, radius, tint);
    }

    /** The old dark glow image stretched over the box, behind HUD text. */
    public static void darkGlow(float x, float y, float w, float h, int tint) {
        HudLook.image(canvas, GLOW, x, y, w, h, tint);
    }

    // ---- clipping ---------------------------------------------------------------------------------------------------

    /** Clips to a rectangle until {@link #unclip()}. */
    public static void clip(float x, float y, float w, float h) {
        canvas.push();
        canvas.clip(x, y, w, h);
    }

    public static void unclip() {
        canvas.pop();
    }

    // ---- shapes -----------------------------------------------------------------------------------------------------

    public static void rect(float x, float y, float w, float h, int color) {
        canvas.rect(x, y, w, h, color);
    }

    public static void round(float x, float y, float w, float h, float r, int color) {
        canvas.roundRect(x, y, w, h, r, color);
    }

    /** A rounded rectangle's outline of {@code thickness}, centred on its edge. */
    public static void roundStroke(float x, float y, float w, float h, float r, float thickness, int color) {
        float half = thickness / 2.0F;
        canvas.roundRect(x - half, y - half, w + thickness, h + thickness, r + half, color & 0xFFFFFF, thickness, color);
    }

    /** A soft drop shadow under a rounded rectangle, {@code spread} wide and moved down by {@code dy}. */
    public static void shadow(float x, float y, float w, float h, float r, float spread, float dy, float alpha) {
        if (alpha <= 0.0F) {
            return;
        }
        canvas.shadow(x, y, w, h, r, new ShadowStyle(0.0F, dy, spread * 1.3F, spread * 0.2F, HudLook.alpha(0, alpha)));
    }

    /** A card for things you inspect: white in Jello 5, frosted glass in Jello 6. */
    public static void panel(float x, float y, float w, float h, float r, float alpha) {
        if (HudLook.six()) {
            glassCard(x, y, w, h, r, alpha, "panel");
            return;
        }
        shadow(x, y, w, h, r, 22.0F, 6.0F, 0.09F * alpha);
        round(x, y, w, h, r, UxRender.alpha(WHITE, 0.96F * alpha));
    }

    /** The translucent dark card for live info: flat glass in Jello 5, blurred glass in Jello 6. */
    public static void glass(float x, float y, float w, float h, float r, float alpha) {
        if (HudLook.six()) {
            glassCard(x, y, w, h, r, alpha, "dark");
            return;
        }
        shadow(x, y, w, h, r, 14.0F, 3.0F, 0.16F * alpha);
        round(x, y, w, h, r, UxRender.alpha(GLASS, 0.62F * alpha));
    }

    /** Jello's flat dark box with its soft shadow, as notifications have; a glass card in Jello 6. */
    public static void darkCard(float x, float y, float w, float h, float alpha) {
        if (alpha <= 0.0F) {
            return;
        }
        if (HudLook.six()) {
            canvas.push();
            canvas.opacity(alpha);
            HudLook.card(canvas, x, y, w, h);
            canvas.pop();
            return;
        }
        HudLook.softShadow(canvas, x, y, w, h, 10.0F, alpha);
        canvas.rect(x, y, w, h, HudLook.alpha(UxRender.DARK, 0.93F * alpha));
    }

    /** Jello's floating panel: corners of 10 and a wide, faint shadow in {@code color}; a glass card in Jello 6. */
    public static void floatingPanel(float x, float y, float w, float h, int color) {
        float alpha = (color >>> 24) / 255.0F;
        if (HudLook.six()) {
            canvas.push();
            canvas.opacity(Math.min(1.0F, alpha * 1.25F));
            HudLook.card(canvas, x, y, w, h);
            canvas.pop();
            return;
        }
        canvas.shadow(x, y, w, h, 10.0F, new ShadowStyle(0.0F, 0.0F, 22.0F, 0.0F, HudLook.alpha(0, 0.1F * alpha)));
        canvas.roundRect(x, y, w, h, 10.0F, color);
    }

    private static void glassCard(float x, float y, float w, float h, float r, float alpha, String sheet) {
        // pills stay pills; cards take the Jello 6 card radius
        float radius = r >= h / 2.0F - 0.5F ? h / 2.0F : Math.max(r, HudLook.cardRadius(h));
        canvas.push();
        canvas.opacity(alpha);
        canvas.glass(x, y, w, h, radius, Ui6Tokens.glass(sheet));
        canvas.pop();
    }

    public static void circle(float cx, float cy, float radius, int color) {
        canvas.circle(cx, cy, radius, color);
    }

    /** A soft radial glow: {@code color} at the centre, clear at {@code radius}. */
    public static void glow(float cx, float cy, float radius, int color) {
        canvas.glow(cx - radius / 2.0F, cy - radius / 2.0F, radius, radius, radius / 2.0F, radius * 0.44F, color);
    }

    /** A soft glow filling a wide, flat oval of the given half sizes. */
    public static void glow(float cx, float cy, float rx, float ry, int color) {
        canvas.glow(cx - rx / 2.0F, cy - ry / 2.0F, rx, ry, Math.min(rx, ry) / 2.0F, Math.min(rx, ry) * 0.44F, color);
    }

    /**
     * An arc stroke centred on {@code radius}; angles in degrees, 0 at 12 o'clock, clockwise. Square ends in Jello 5,
     * as the old renderer's, round ones in Jello 6.
     */
    public static void arc(float cx, float cy, float radius, float thickness, float startDeg, float endDeg, int color) {
        float sweep = endDeg - startDeg;
        if (sweep <= 0.0F) {
            return;
        }
        float start = startDeg;
        if (!HudLook.six() && sweep < 360.0F) {
            float cap = (float) Math.toDegrees(thickness / 2.0F / radius);
            start += Math.min(cap, sweep / 2.0F);
            sweep = Math.max(0.5F, sweep - 2.0F * cap);
        }
        canvas.arc(cx, cy, radius + thickness / 2.0F, thickness, start, sweep, color);
    }

    /** A ring slice drawn once, white, for the canvas to tint; {@code x, y} is its corner from the centre. */
    private record Slice(Ui6Texture image, int x, int y) {
    }

    private record SliceKey(int inner, int outer, int start, int sweep) {
    }

    /** The slices in use; one that has not been drawn for longest is freed when there are too many. */
    private static final Map<SliceKey, Slice> SLICES = new LinkedHashMap<>(32, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<SliceKey, Slice> eldest) {
            if (this.size() <= 32) {
                return false;
            }
            eldest.getValue().image().release();
            return true;
        }
    };

    /**
     * A slice of a wheel with flat ends, between the {@code inner} and {@code outer} radius; angles as {@link #arc},
     * {@code grow} scales it about its centre (for an opening animation, so it is not drawn anew each frame). The
     * engine's arc has round ends, which turn a slice this wide into a pill, and see-through triangles show their seams,
     * so it is an image.
     */
    public static void sector(float cx, float cy, float inner, float outer, float startDeg, float endDeg, float grow,
                              int color) {
        if (endDeg <= startDeg || outer <= inner) {
            return;
        }
        Slice slice = SLICES.computeIfAbsent(new SliceKey(Math.round(inner), Math.round(outer), Math.round(startDeg * 10.0F),
                Math.round((endDeg - startDeg) * 10.0F)), HudUx::paintSlice);
        canvas.image(slice.image(), cx + slice.x() * grow, cy + slice.y() * grow, slice.image().width() * grow,
                slice.image().height() * grow, 0.0F, Ui6Canvas.Fit.STRETCH, color);
    }

    private static Slice paintSlice(SliceKey key) {
        double inner = key.inner(), outer = key.outer();
        // Java's angles start at 3 o'clock and run the other way
        Area shape = new Area(new Arc2D.Double(-outer, -outer, outer * 2, outer * 2, 90 - key.start() / 10.0,
                -key.sweep() / 10.0, Arc2D.PIE));
        shape.subtract(new Area(new Ellipse2D.Double(-inner, -inner, inner * 2, inner * 2)));
        Rectangle box = shape.getBounds();
        box.grow(1, 1);
        BufferedImage image = new BufferedImage(box.width, box.height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.translate(-box.x, -box.y);
        g.setColor(Color.WHITE);
        g.fill(shape);
        g.dispose();
        // white where it is clear too, so that smoothing the edge does not darken it
        for (int y = 0; y < box.height; y++) {
            for (int x = 0; x < box.width; x++) {
                image.setRGB(x, y, image.getRGB(x, y) | 0x00FFFFFF);
            }
        }
        return new Slice(Ui6Texture.of("wheel slice", image), box.x, box.y);
    }

    /** A line of {@code width}; round caps when {@code roundCaps}, else it ends at the points. */
    public static void line(float x1, float y1, float x2, float y2, float width, int color, boolean roundCaps) {
        float dx = x2 - x1, dy = y2 - y1;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length < 1.0E-4F) {
            return;
        }
        float inset = roundCaps ? 0.0F : Math.min(width / 2.0F, length / 2.0F);
        float ex = dx / length * inset, ey = dy / length * inset;
        canvas.line(x1 + ex, y1 + ey, x2 - ex, y2 - ey, width, color);
    }

    /** A polyline with round joins and caps (pairs of x, y). */
    public static void polyline(float[] xy, float width, int color) {
        canvas.polyline(xy, width, 0.0F, 0.0F, color);
    }

    /** A polyline over the first {@code count} values of {@code xy} (a reused scratch array). */
    public static void polyline(float[] xy, int count, float width, int color) {
        polyline(count == xy.length ? xy : java.util.Arrays.copyOf(xy, count), width, color);
    }

    /** A filled convex polygon (pairs of x, y). */
    public static void convex(float[] xy, int color) {
        if (color >>> 24 < 128) {
            rows(xy, color);
            return;
        }

        // a fan of triangles, grown a little so no seam shows between them
        for (int i = 2; i + 3 < xy.length; i += 2) {
            canvas.triangle(xy[0], xy[1], xy[i], xy[i + 1], xy[i + 2], xy[i + 3], 0.3F, color);
        }
    }

    /** A faint convex shape, one pixel row at a time: the fan's overlapping triangles would tint twice along each seam. */
    private static void rows(float[] xy, int color) {
        float top = Float.MAX_VALUE;
        float bottom = -Float.MAX_VALUE;
        for (int i = 1; i < xy.length; i += 2) {
            top = Math.min(top, xy[i]);
            bottom = Math.max(bottom, xy[i]);
        }

        float step = 1.0F / Math.max(0.5F, SigmaFrame.scaleFactor);
        for (float y = (float) Math.floor(top / step) * step; y < bottom; y += step) {
            float middle = y + step / 2.0F;
            float left = Float.MAX_VALUE;
            float right = -Float.MAX_VALUE;
            for (int i = 0; i + 1 < xy.length; i += 2) {
                int next = (i + 2) % xy.length;
                float y0 = xy[i + 1];
                float y1 = xy[next + 1];
                if (y0 <= middle != y1 <= middle) {
                    float x = xy[i] + (xy[next] - xy[i]) * (middle - y0) / (y1 - y0);
                    left = Math.min(left, x);
                    right = Math.max(right, x);
                }
            }

            if (right > left) {
                canvas.rect(left, y, right - left, step, color);
            }
        }
    }

    /** A horizontal hairline (1 framebuffer pixel) for separators. */
    public static void hairline(float x, float y, float w, int color) {
        canvas.rect(x, y, w, 1.0F / Math.max(0.5F, SigmaFrame.scaleFactor), color);
    }

    public static int mix(int a, int b, float t) {
        return UxRender.mix(a, b, t);
    }

    /** The colour with its alpha multiplied by {@code alpha}. */
    public static int alpha(int color, float alpha) {
        return UxRender.alpha(color, alpha);
    }
}
