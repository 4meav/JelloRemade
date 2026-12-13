package com.mentalfrostbyte.jello.gui.impl.jello.ux;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.RenderSystem116;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.compat.gl.Tessellator116;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.ItemStack;
import org.newdawn.slick.TrueTypeFont;
import org.slf4j.Logger;

/**
 * Lane UX's only seam to the render lane's services (blur, item drawing, UI sounds, fonts) plus the anti-aliased
 * vector shapes every UX feature is drawn with. Everything here draws through the compat layer inside a Sigma frame,
 * in Sigma units; shapes get a 1 framebuffer pixel alpha fringe, so they stay crisp at any GUI scale and HiDPI factor.
 * <ul>
 *   <li><b>Fonts:</b> all text goes through {@link #text}/{@link #width} with a {@link Font} handle. Today these are
 *   the Jello TrueType fonts (chars below 256 only, so UX code never uses glyphs at or above 256: icons and the
 *   ellipsis are drawn as shapes). When lane B's distance-field font lands, only {@link Font} changes.</li>
 *   <li><b>Tabular numbers:</b> {@link #tabular} draws digits in fixed-width cells so changing coordinates, ETA,
 *   ping and distances do not jitter.</li>
 *   <li><b>Sounds:</b> {@link #sound} plays {@code sigma:ui.<name>} and does nothing while that event is not
 *   registered (lane B adds sounds.json).</li>
 * </ul>
 */
public final class UxRender {
    private static final Logger LOGGER = LogUtils.getLogger();

    // ---- palette: one accent, Jello's near-black text on white ----
    /** Jello blue, the one accent colour. */
    public static final int ACCENT = ColorHelper.field27961.getPrimaryColor();
    public static final int TEXT = ClientColors.DEEP_TEAL.getColor();
    public static final int WHITE = ClientColors.LIGHT_GREYISH_BLUE.getColor();
    public static final int GREEN = 0xFF2FBF71;
    public static final int RED = 0xFFF0544F;
    public static final int ORANGE = 0xFFF5A623;
    /** Jello's dark notification card (0.14 grey). */
    public static final int DARK = 0xFF242424;

    private UxRender() {
    }

    // =====================================================================================================
    // Fonts
    // =====================================================================================================

    /** A font handle. Swapped for lane B's Unicode SDF font later; keep every text call on this type. */
    public record Font(TrueTypeFont tt) {
    }

    public static final Font LIGHT12 = new Font(ResourceRegistry.JelloLightFont12);
    public static final Font LIGHT14 = new Font(ResourceRegistry.JelloLightFont14);
    public static final Font LIGHT18 = new Font(ResourceRegistry.JelloLightFont18);
    public static final Font LIGHT20 = new Font(ResourceRegistry.JelloLightFont20);
    public static final Font LIGHT25 = new Font(ResourceRegistry.JelloLightFont25);
    public static final Font LIGHT36 = new Font(ResourceRegistry.JelloLightFont36);
    public static final Font MEDIUM20 = new Font(ResourceRegistry.JelloMediumFont20);
    public static final Font MEDIUM25 = new Font(ResourceRegistry.JelloMediumFont25);
    public static final Font MEDIUM40 = new Font(ResourceRegistry.JelloMediumFont40);

    /** Replaces chars the current fonts cannot draw (at or above 256) with '?'; the SDF font will drop this. */
    public static String safe(String text) {
        if (text == null) {
            return "";
        }
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) >= 256) {
                StringBuilder out = new StringBuilder(text.length());
                for (int j = 0; j < text.length(); j++) {
                    char c = text.charAt(j);
                    out.append(c < 256 ? c : (c == '…' ? '.' : '?'));
                }
                return out.toString();
            }
        }
        return text;
    }

    public static void text(Font font, float x, float y, String text, int color) {
        if (((color >>> 24) & 0xFF) < 3) {
            return;
        }
        RenderUtil.drawString(font.tt(), x, y, safe(text), color);
    }

    /** Text centred on x. */
    public static void textCentered(Font font, float x, float y, String text, int color) {
        text(font, x - width(font, text) / 2.0F, y, text, color);
    }

    public static int width(Font font, String text) {
        return font.tt().getWidth(safe(text));
    }

    public static int height(Font font) {
        return font.tt().getHeight();
    }

    /** Draws text cut to {@code maxWidth}, ending in a drawn ellipsis (three dots) when cut. */
    public static void textFit(Font font, float x, float y, String text, int maxWidth, int color) {
        text = safe(text);
        if (width(font, text) <= maxWidth) {
            text(font, x, y, text, color);
            return;
        }
        int dots = Math.max(6, height(font) / 3);
        String cut = text;
        while (!cut.isEmpty() && width(font, cut) + dots > maxWidth) {
            cut = cut.substring(0, cut.length() - 1);
        }
        text(font, x, y, cut, color);
        ellipsis(x + width(font, cut) + 1.0F, y + height(font) * 0.72F, dots, color);
    }

    /** Three small dots, the ellipsis glyph the Latin-1 fonts lack. */
    public static void ellipsis(float x, float baseline, float width, int color) {
        float r = Math.max(0.7F, width / 12.0F);
        for (int i = 0; i < 3; i++) {
            circle(x + r + i * (width - 2 * r) / 2.0F, baseline, r, color);
        }
    }

    /** Width of {@code text} drawn by {@link #tabular}. */
    public static int tabularWidth(Font font, String text) {
        text = safe(text);
        int cell = digitCell(font);
        int w = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            w += Character.isDigit(c) ? cell : font.tt().getWidth(String.valueOf(c));
        }
        return w;
    }

    /** Draws text with every digit centred in a cell as wide as the widest digit, so numbers do not jitter. */
    public static void tabular(Font font, float x, float y, String text, int color) {
        text = safe(text);
        int cell = digitCell(font);
        float pen = x;
        StringBuilder run = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isDigit(c)) {
                if (!run.isEmpty()) {
                    text(font, pen, y, run.toString(), color);
                    pen += font.tt().getWidth(run.toString());
                    run.setLength(0);
                }
                String d = String.valueOf(c);
                text(font, pen + (cell - font.tt().getWidth(d)) / 2.0F, y, d, color);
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

    private static int digitCell(Font font) {
        int max = 0;
        for (char c = '0'; c <= '9'; c++) {
            max = Math.max(max, font.tt().getWidth(String.valueOf(c)));
        }
        return max;
    }

    // =====================================================================================================
    // Services: blur, items, sounds
    // =====================================================================================================

    /** Blurs the world behind Sigma screens (1.16 post shader); undo with {@link #unblur()}. */
    public static void blur() {
        try {
            RenderUtil2.blur();
        } catch (RuntimeException | LinkageError e) {
            LOGGER.debug("UX: blur unavailable", e);
        }
    }

    // ---- world ----

    /** Runs {@code draw} in every world pass (lane B's {@link SigmaFrame} hook), inside the GL 1.x world frame. */
    public static void onWorldPass(Runnable draw) {
        SigmaFrame.addWorldPassListener(draw);
    }

    /** The camera position, for world-pass vertices (they are camera-relative). */
    public static net.minecraft.world.phys.Vec3 camera() {
        return com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender.cameraPos();
    }

    /**
     * A smooth line strip through world points (camera-relative), seen through walls; {@code alphas} fades each
     * vertex (null for opaque). Call from a world pass only.
     */
    public static void worldStrip(double[] xyz, float[] alphas, float width, int color) {
        if (xyz.length < 6) {
            return;
        }
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glLineWidth(width);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        // per-vertex alpha fades the line; the resting flat shading would colour each segment with its last vertex
        GL11.glShadeModel(GL11.GL_SMOOTH);
        GL11.glBegin(GL11.GL_LINE_STRIP);
        for (int i = 0; i < xyz.length / 3; i++) {
            float a = alphas == null ? 1.0F : alphas[i];
            GL11.glColor4fv(RenderUtil.method17709(alpha(color, a)));
            GL11.glVertex3d(xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2]);
        }
        GL11.glEnd();
        GL11.glShadeModel(GL11.GL_FLAT);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glDepthMask(true);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4d(1.0, 1.0, 1.0, 1.0);
    }

    public static void unblur() {
        try {
            RenderUtil2.resetShaders();
        } catch (RuntimeException | LinkageError e) {
            LOGGER.debug("UX: blur reset unavailable", e);
        }
    }

    /** The item's GUI model in a square, or nothing for an empty stack. */
    public static void item(ItemStack stack, float x, float y, float size) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        try {
            RenderUtil.drawItem(stack, Math.round(x), Math.round(y), Math.round(size), Math.round(size));
        } catch (RuntimeException | LinkageError e) {
            LOGGER.debug("UX: drawItem unavailable", e);
        }
    }

    /** Plays the UI sound {@code sigma:ui.<name>}; a no-op until the event exists in sounds.json. */
    public static void sound(String name) {
        Minecraft mc = Minecraft.getInstance();
        try {
            Identifier id = Identifier.fromNamespaceAndPath("sigma", "ui." + name);
            if (mc.getSoundManager().getSoundEvent(id) == null) {
                return;
            }
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(id), 1.0F, 0.6F));
        } catch (RuntimeException e) {
            LOGGER.debug("UX: sound {} failed", name, e);
        }
    }

    /** True in Jello mode, where UX features run. */
    public static boolean jello() {
        Client client = Client.getInstance();
        return client != null && client.clientMode.isJello();
    }

    // =====================================================================================================
    // Clipping
    // =====================================================================================================

    /** Clips to a rectangle (Sigma units, current transform); nests with the parent clip. */
    public static void clip(float x, float y, float w, float h) {
        RenderUtil.startScissor(x, y, w, h);
    }

    public static void unclip() {
        RenderUtil.restoreScissor();
    }

    // =====================================================================================================
    // Anti-aliased shapes
    // =====================================================================================================

    /** One framebuffer pixel in Sigma units: the width of the alpha fringe. */
    private static float px() {
        return 1.0F / Math.max(0.5F, SigmaFrame.scaleFactor);
    }

    private static Tessellator116.Builder begin() {
        RenderSystem116.disableTexture();
        RenderSystem116.enableBlend();
        RenderSystem116.disableAlphaTest();
        RenderSystem116.blendFuncSeparate(RenderSystem116.SourceFactor.SRC_ALPHA, RenderSystem116.DestFactor.ONE_MINUS_SRC_ALPHA,
                RenderSystem116.SourceFactor.ONE, RenderSystem116.DestFactor.ZERO);
        RenderSystem116.shadeModel(GL11.GL_SMOOTH);
        RenderSystem116.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        Tessellator116.Builder b = Tessellator116.getInstance().getBuffer();
        b.begin(GL11.GL_TRIANGLES, Tessellator116.POSITION_COLOR);
        return b;
    }

    private static void end() {
        Tessellator116.getInstance().draw();
        RenderSystem116.shadeModel(GL11.GL_FLAT);
        RenderSystem116.disableBlend();
        RenderSystem116.enableAlphaTest();
        RenderSystem116.enableTexture();
    }

    private static void v(Tessellator116.Builder b, float x, float y, int color, float alpha) {
        b.pos(x, y, 0.0F).color(((color >> 16) & 0xFF) / 255.0F, ((color >> 8) & 0xFF) / 255.0F, (color & 0xFF) / 255.0F,
                ((color >>> 24) & 0xFF) / 255.0F * alpha).endVertex();
    }

    /**
     * One triangle, always counter-clockwise on screen: main's 2D frames cull like 1.16 (clockwise-on-screen
     * triangles are dropped), and the shape builders here emit both windings.
     */
    private static void tri(Tessellator116.Builder b, float x1, float y1, float a1, float x2, float y2, float a2, float x3, float y3, float a3, int color) {
        // y points down on screen, so a negative cross product is counter-clockwise as seen
        float cross = (x2 - x1) * (y3 - y1) - (y2 - y1) * (x3 - x1);
        if (cross == 0.0F) {
            return;
        }
        v(b, x1, y1, color, a1);
        if (cross < 0.0F) {
            v(b, x2, y2, color, a2);
            v(b, x3, y3, color, a3);
        } else {
            v(b, x3, y3, color, a3);
            v(b, x2, y2, color, a2);
        }
    }

    /** A quad (two triangles) a-b-c-d, each corner with its own alpha factor. */
    private static void quad(Tessellator116.Builder b, float ax, float ay, float aa, float bx, float by, float ba,
                             float cx, float cy, float ca, float dx, float dy, float da, int color) {
        tri(b, ax, ay, aa, bx, by, ba, cx, cy, ca, color);
        tri(b, ax, ay, aa, cx, cy, ca, dx, dy, da, color);
    }

    /** Plain axis-aligned rectangle at float precision (no fringe; edges on pixel bounds stay sharp). */
    public static void rect(float x, float y, float w, float h, int color) {
        if (w <= 0 || h <= 0 || ((color >>> 24) & 0xFF) == 0) {
            return;
        }
        Tessellator116.Builder b = begin();
        quad(b, x, y, 1, x + w, y, 1, x + w, y + h, 1, x, y + h, 1, color);
        end();
    }

    /** Outline points of a rounded rectangle, clockwise from the top-left corner, with outward unit normals. */
    private static float[][] roundOutline(float x, float y, float w, float h, float r) {
        r = Math.max(0.0F, Math.min(r, Math.min(w, h) / 2.0F));
        int n = Math.max(3, Math.min(24, (int) Math.ceil(r * SigmaFrame.scaleFactor * 0.6F)));
        float[] px = new float[4 * (n + 1)];
        float[] py = new float[px.length];
        float[] nx = new float[px.length];
        float[] ny = new float[px.length];
        float[][] centres = {{x + r, y + r}, {x + w - r, y + r}, {x + w - r, y + h - r}, {x + r, y + h - r}};
        int k = 0;
        for (int c = 0; c < 4; c++) {
            double start = Math.PI + c * Math.PI / 2.0;
            for (int i = 0; i <= n; i++) {
                double a = start + i * (Math.PI / 2.0) / n;
                float cos = (float) Math.cos(a);
                float sin = (float) Math.sin(a);
                nx[k] = cos;
                ny[k] = sin;
                px[k] = centres[c][0] + cos * r;
                py[k] = centres[c][1] + sin * r;
                k++;
            }
        }
        return new float[][]{px, py, nx, ny};
    }

    /** Filled rounded rectangle with anti-aliased edges. */
    public static void round(float x, float y, float w, float h, float r, int color) {
        if (w <= 0 || h <= 0 || ((color >>> 24) & 0xFF) == 0) {
            return;
        }
        float[][] o = roundOutline(x, y, w, h, r);
        fillOutline(o, x + w / 2.0F, y + h / 2.0F, color);
    }

    private static void fillOutline(float[][] o, float cx, float cy, int color) {
        float[] px = o[0], py = o[1], nx = o[2], ny = o[3];
        float f = px() / 2.0F;
        int n = px.length;
        Tessellator116.Builder b = begin();
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float ix1 = px[i] - nx[i] * f, iy1 = py[i] - ny[i] * f;
            float ix2 = px[j] - nx[j] * f, iy2 = py[j] - ny[j] * f;
            tri(b, cx, cy, 1, ix1, iy1, 1, ix2, iy2, 1, color);
            quad(b, ix1, iy1, 1, px[i] + nx[i] * f, py[i] + ny[i] * f, 0, px[j] + nx[j] * f, py[j] + ny[j] * f, 0, ix2, iy2, 1, color);
        }
        end();
    }

    /** Rounded rectangle outline of {@code thickness}, centred on the rectangle's edge. */
    public static void roundStroke(float x, float y, float w, float h, float r, float thickness, int color) {
        if (((color >>> 24) & 0xFF) == 0) {
            return;
        }
        float[][] o = roundOutline(x, y, w, h, r);
        strokeOutline(o, thickness, color, true);
    }

    private static void strokeOutline(float[][] o, float thickness, int color, boolean closed) {
        float[] px = o[0], py = o[1], nx = o[2], ny = o[3];
        float f = px() / 2.0F;
        float alpha = 1.0F;
        float half = thickness / 2.0F;
        if (thickness < 2 * f) {
            alpha = thickness / (2 * f);
            half = f;
        }
        float out = half + f;
        float core = Math.max(0.0F, half - f);
        int n = px.length;
        int segments = closed ? n : n - 1;
        Tessellator116.Builder b = begin();
        for (int i = 0; i < segments; i++) {
            int j = (i + 1) % n;
            // core band
            if (core > 0) {
                quad(b, px[i] - nx[i] * core, py[i] - ny[i] * core, alpha, px[i] + nx[i] * core, py[i] + ny[i] * core, alpha,
                        px[j] + nx[j] * core, py[j] + ny[j] * core, alpha, px[j] - nx[j] * core, py[j] - ny[j] * core, alpha, color);
            }
            // outer fringe
            quad(b, px[i] + nx[i] * core, py[i] + ny[i] * core, alpha, px[i] + nx[i] * out, py[i] + ny[i] * out, 0,
                    px[j] + nx[j] * out, py[j] + ny[j] * out, 0, px[j] + nx[j] * core, py[j] + ny[j] * core, alpha, color);
            // inner fringe
            quad(b, px[i] - nx[i] * core, py[i] - ny[i] * core, alpha, px[i] - nx[i] * out, py[i] - ny[i] * out, 0,
                    px[j] - nx[j] * out, py[j] - ny[j] * out, 0, px[j] - nx[j] * core, py[j] - ny[j] * core, alpha, color);
        }
        end();
    }

    /**
     * Soft drop shadow under a rounded rectangle: a smooth two-step falloff over {@code spread} units, moved down by
     * {@code dy}. Draw it before the panel.
     */
    public static void shadow(float x, float y, float w, float h, float r, float spread, float dy, float alpha) {
        if (alpha <= 0.0F) {
            return;
        }
        float inset = spread * 0.35F;
        float[][] o = roundOutline(x + inset, y + inset + dy, w - 2 * inset, h - 2 * inset, Math.max(0, r - inset));
        float[] px = o[0], py = o[1], nx = o[2], ny = o[3];
        int color = 0xFF000000;
        float mid = spread * 0.45F, far = spread * 1.35F;
        float a0 = alpha, a1 = alpha * 0.4F;
        float cx = x + w / 2.0F, cy = y + h / 2.0F + dy;
        int n = px.length;
        Tessellator116.Builder b = begin();
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            tri(b, cx, cy, a0, px[i], py[i], a0, px[j], py[j], a0, color);
            quad(b, px[i], py[i], a0, px[i] + nx[i] * mid, py[i] + ny[i] * mid, a1, px[j] + nx[j] * mid, py[j] + ny[j] * mid, a1, px[j], py[j], a0, color);
            quad(b, px[i] + nx[i] * mid, py[i] + ny[i] * mid, a1, px[i] + nx[i] * far, py[i] + ny[i] * far, 0,
                    px[j] + nx[j] * far, py[j] + ny[j] * far, 0, px[j] + nx[j] * mid, py[j] + ny[j] * mid, a1, color);
        }
        end();
    }

    /** A Jello panel: soft shadow, then a white rounded card. {@code alpha} fades both. */
    public static void panel(float x, float y, float w, float h, float r, float alpha) {
        shadow(x, y, w, h, r, 22.0F, 6.0F, 0.09F * alpha);
        round(x, y, w, h, r, RenderUtil2.applyAlpha(WHITE, 0.96F * alpha));
    }

    /** Points on a circle of radius r (12 o'clock is angle 0, clockwise, in degrees). */
    private static float[][] circleOutline(float cx, float cy, float r, float startDeg, float endDeg) {
        float span = endDeg - startDeg;
        int n = Math.max(8, Math.min(160, (int) Math.ceil(Math.abs(span) / 360.0F * r * SigmaFrame.scaleFactor * 2.2F)));
        float[] px = new float[n + 1], py = new float[n + 1], nx = new float[n + 1], ny = new float[n + 1];
        for (int i = 0; i <= n; i++) {
            double a = Math.toRadians(startDeg + span * i / n);
            float sx = (float) Math.sin(a), sy = (float) -Math.cos(a);
            nx[i] = sx;
            ny[i] = sy;
            px[i] = cx + sx * r;
            py[i] = cy + sy * r;
        }
        return new float[][]{px, py, nx, ny};
    }

    /** Filled anti-aliased disc. */
    public static void circle(float cx, float cy, float radius, int color) {
        if (radius <= 0 || ((color >>> 24) & 0xFF) == 0) {
            return;
        }
        float[][] o = circleOutline(cx, cy, radius, 0, 360);
        // drop the duplicated closing point
        float[][] closed = new float[4][];
        for (int i = 0; i < 4; i++) {
            closed[i] = java.util.Arrays.copyOf(o[i], o[i].length - 1);
        }
        fillOutline(closed, cx, cy, color);
    }

    /** A soft radial glow: {@code color} at the centre fading smoothly (eased) to clear at {@code radius}. */
    public static void glow(float cx, float cy, float radius, int color) {
        if (radius <= 0 || ((color >>> 24) & 0xFF) == 0) {
            return;
        }
        int segments = 64;
        float[] rings = {0.0F, 0.35F, 0.65F, 1.0F};
        float[] alphas = {1.0F, 0.72F, 0.3F, 0.0F};
        Tessellator116.Builder b = begin();
        for (int i = 0; i < segments; i++) {
            double t0 = Math.PI * 2 * i / segments, t1 = Math.PI * 2 * (i + 1) / segments;
            float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
            for (int r = 0; r < rings.length - 1; r++) {
                float ri = rings[r] * radius, ro = rings[r + 1] * radius;
                if (ri == 0) {
                    tri(b, cx, cy, alphas[0], cx + c0 * ro, cy + s0 * ro, alphas[1], cx + c1 * ro, cy + s1 * ro, alphas[1], color);
                } else {
                    quad(b, cx + c0 * ri, cy + s0 * ri, alphas[r], cx + c0 * ro, cy + s0 * ro, alphas[r + 1],
                            cx + c1 * ro, cy + s1 * ro, alphas[r + 1], cx + c1 * ri, cy + s1 * ri, alphas[r], color);
                }
            }
        }
        end();
    }

    /** Anti-aliased arc stroke centred on {@code radius}; angles in degrees, 0 at 12 o'clock, clockwise. */
    public static void arc(float cx, float cy, float radius, float thickness, float startDeg, float endDeg, int color) {
        if (endDeg <= startDeg || ((color >>> 24) & 0xFF) == 0) {
            return;
        }
        boolean full = endDeg - startDeg >= 360.0F;
        float[][] o = circleOutline(cx, cy, radius, startDeg, full ? startDeg + 360.0F : endDeg);
        if (full) {
            float[][] closed = new float[4][];
            for (int i = 0; i < 4; i++) {
                closed[i] = java.util.Arrays.copyOf(o[i], o[i].length - 1);
            }
            strokeOutline(closed, thickness, color, true);
        } else {
            strokeOutline(o, thickness, color, false);
        }
    }

    /** Anti-aliased line of {@code width}; round caps when {@code roundCaps}. */
    public static void line(float x1, float y1, float x2, float y2, float width, int color, boolean roundCaps) {
        float dx = x2 - x1, dy = y2 - y1;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1.0E-4F || ((color >>> 24) & 0xFF) == 0) {
            return;
        }
        float nx = -dy / len, ny = dx / len;
        float[][] o = {{x1, x2}, {y1, y2}, {nx, nx}, {ny, ny}};
        strokeOutline(o, width, color, false);
        if (roundCaps) {
            circle(x1, y1, width / 2.0F, color);
            circle(x2, y2, width / 2.0F, color);
        }
    }

    /** A polyline with round joins and caps (pairs of x, y). */
    public static void polyline(float[] xy, float width, int color) {
        polyline(xy, xy.length, width, color);
    }

    /** A polyline over the first {@code count} values of {@code xy} (a reused scratch array). */
    public static void polyline(float[] xy, int count, float width, int color) {
        for (int i = 0; i + 3 < count; i += 2) {
            line(xy[i], xy[i + 1], xy[i + 2], xy[i + 3], width, color, false);
        }
        for (int i = 0; i + 1 < count; i += 2) {
            circle(xy[i], xy[i + 1], width / 2.0F, color);
        }
    }

    /** Filled convex polygon (pairs of x, y, either winding) with an anti-aliased edge. */
    public static void convex(float[] xy, int color) {
        int n = xy.length / 2;
        if (n < 3 || ((color >>> 24) & 0xFF) == 0) {
            return;
        }
        float cx = 0, cy = 0;
        for (int i = 0; i < n; i++) {
            cx += xy[2 * i];
            cy += xy[2 * i + 1];
        }
        cx /= n;
        cy /= n;
        float f = px();
        Tessellator116.Builder b = begin();
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float ax = xy[2 * i], ay = xy[2 * i + 1], bx = xy[2 * j], by = xy[2 * j + 1];
            tri(b, cx, cy, 1, ax, ay, 1, bx, by, 1, color);
            // outward normal of the edge: away from the centroid
            float ex = bx - ax, ey = by - ay;
            float len = (float) Math.sqrt(ex * ex + ey * ey);
            if (len < 1.0E-4F) {
                continue;
            }
            float nx = -ey / len, ny = ex / len;
            if ((ax - cx) * nx + (ay - cy) * ny < 0) {
                nx = -nx;
                ny = -ny;
            }
            quad(b, ax, ay, 1, ax + nx * f, ay + ny * f, 0, bx + nx * f, by + ny * f, 0, bx, by, 1, color);
        }
        end();
    }

    /** A horizontal hairline (1 framebuffer pixel) for separators. */
    public static void hairline(float x, float y, float w, int color) {
        rect(x, y, w, px(), color);
    }

    /** Linear interpolation of two ARGB colours. */
    public static int mix(int a, int b, float t) {
        t = Math.max(0.0F, Math.min(1.0F, t));
        int aa = (a >>> 24) & 0xFF, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    /** The colour with its alpha multiplied by {@code alpha}. */
    public static int alpha(int color, float alpha) {
        int a = (int) (((color >>> 24) & 0xFF) * Math.max(0.0F, Math.min(1.0F, alpha)));
        return (a << 24) | (color & 0xFFFFFF);
    }
}
