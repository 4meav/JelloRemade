package com.mentalfrostbyte.jello.gui.impl.jello.ux;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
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
 * Lane UX's only seam to the render lane's services (blur, item drawing, UI sounds, fonts) plus the shapes every UX
 * feature is drawn with. Everything draws on UI 6 ({@link HudUx}) inside a Sigma frame, in Sigma units, one canvas per
 * call; inside {@link HudUx#frame} the calls share its canvas. So the screens written against this kit follow the Jello
 * 5 / Jello 6 style without knowing of it. World-space lines stay on the compat layer.
 * <ul>
 *   <li><b>Fonts:</b> all text goes through {@link #text}/{@link #width} with a {@link Font} handle: the Jello faces in
 *   Jello 5, SF in Jello 6. Line heights are the old fonts' in both, so layouts do not move.</li>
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

    /** A font handle: the old font for its line height, and the UI 6 face's size and weight. */
    public record Font(TrueTypeFont tt, int size, boolean strong) {
        private HudUx.Font ui() {
            return new HudUx.Font(this.size, this.strong);
        }
    }

    public static final Font LIGHT12 = new Font(ResourceRegistry.JelloLightFont12, 12, false);
    public static final Font LIGHT14 = new Font(ResourceRegistry.JelloLightFont14, 14, false);
    public static final Font LIGHT18 = new Font(ResourceRegistry.JelloLightFont18, 18, false);
    public static final Font LIGHT20 = new Font(ResourceRegistry.JelloLightFont20, 20, false);
    public static final Font LIGHT25 = new Font(ResourceRegistry.JelloLightFont25, 25, false);
    public static final Font LIGHT36 = new Font(ResourceRegistry.JelloLightFont36, 36, false);
    public static final Font MEDIUM20 = new Font(ResourceRegistry.JelloMediumFont20, 20, true);
    public static final Font MEDIUM25 = new Font(ResourceRegistry.JelloMediumFont25, 25, true);
    public static final Font MEDIUM40 = new Font(ResourceRegistry.JelloMediumFont40, 40, true);

    /** Replaces chars at or above 256, for callers that still lay text out for the old Latin-1 fonts. */
    public static String safe(String text) {
        if (text == null) {
            return "";
        }
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) >= 256) {
                StringBuilder out = new StringBuilder(text.length());
                for (int j = 0; j < text.length(); j++) {
                    char c = text.charAt(j);
                    out.append(c < 256 ? c : (c == '\u2026' ? '.' : '?'));
                }
                return out.toString();
            }
        }
        return text;
    }

    public static void text(Font font, float x, float y, String text, int color) {
        if (((color >>> 24) & 0xFF) < 3 || text == null || text.isEmpty()) {
            return;
        }
        HudUx.frame(() -> HudUx.text(font.ui(), x, y, text, color));
    }

    /** Text centred on x. */
    public static void textCentered(Font font, float x, float y, String text, int color) {
        text(font, x - width(font, text) / 2.0F, y, text, color);
    }

    public static int width(Font font, String text) {
        return HudUx.width(font.ui(), text);
    }

    public static int height(Font font) {
        return font.tt().getHeight();
    }

    /** Draws text cut to {@code maxWidth}, ending in an ellipsis when cut. */
    public static void textFit(Font font, float x, float y, String text, int maxWidth, int color) {
        HudUx.frame(() -> HudUx.textFit(font.ui(), x, y, text, maxWidth, color));
    }

    /** Width of {@code text} drawn by {@link #tabular}. */
    public static int tabularWidth(Font font, String text) {
        return HudUx.tabularWidth(font.ui(), text);
    }

    /** Draws text with every digit centred in a cell as wide as the widest digit, so numbers do not jitter. */
    public static void tabular(Font font, float x, float y, String text, int color) {
        HudUx.frame(() -> HudUx.tabular(font.ui(), x, y, text, color));
    }

    /** Tabular text right-aligned to {@code right}. */
    public static void tabularRight(Font font, float right, float y, String text, int color) {
        tabular(font, right - tabularWidth(font, text), y, text, color);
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
        HudUx.frame(() -> HudUx.item(stack, x, y, size));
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
    // Shapes
    // =====================================================================================================

    private static boolean clear(int color) {
        return ((color >>> 24) & 0xFF) == 0;
    }

    /** Plain axis-aligned rectangle. */
    public static void rect(float x, float y, float w, float h, int color) {
        if (w > 0 && h > 0 && !clear(color)) {
            HudUx.frame(() -> HudUx.rect(x, y, w, h, color));
        }
    }

    /** Filled rounded rectangle. */
    public static void round(float x, float y, float w, float h, float r, int color) {
        if (w > 0 && h > 0 && !clear(color)) {
            HudUx.frame(() -> HudUx.round(x, y, w, h, r, color));
        }
    }

    /** Rounded rectangle outline of {@code thickness}, centred on the rectangle's edge. */
    public static void roundStroke(float x, float y, float w, float h, float r, float thickness, int color) {
        if (!clear(color)) {
            HudUx.frame(() -> HudUx.roundStroke(x, y, w, h, r, thickness, color));
        }
    }

    /**
     * Soft drop shadow under a rounded rectangle, {@code spread} wide and moved down by {@code dy}. Draw it before the
     * panel.
     */
    public static void shadow(float x, float y, float w, float h, float r, float spread, float dy, float alpha) {
        if (alpha > 0.0F) {
            HudUx.frame(() -> HudUx.shadow(x, y, w, h, r, spread, dy, alpha));
        }
    }

    /** A Jello panel: a white card over its shadow in Jello 5, frosted glass in Jello 6. {@code alpha} fades it. */
    public static void panel(float x, float y, float w, float h, float r, float alpha) {
        HudUx.frame(() -> HudUx.panel(x, y, w, h, r, alpha));
    }

    /** Filled disc. */
    public static void circle(float cx, float cy, float radius, int color) {
        if (radius > 0 && !clear(color)) {
            HudUx.frame(() -> HudUx.circle(cx, cy, radius, color));
        }
    }

    /** A soft radial glow: {@code color} at the centre fading to clear at {@code radius}. */
    public static void glow(float cx, float cy, float radius, int color) {
        if (radius > 0 && !clear(color)) {
            HudUx.frame(() -> HudUx.glow(cx, cy, radius, color));
        }
    }

    /** Arc stroke centred on {@code radius}; angles in degrees, 0 at 12 o'clock, clockwise. */
    public static void arc(float cx, float cy, float radius, float thickness, float startDeg, float endDeg, int color) {
        if (endDeg > startDeg && !clear(color)) {
            HudUx.frame(() -> HudUx.arc(cx, cy, radius, thickness, startDeg, endDeg, color));
        }
    }

    /** A slice of a wheel with flat ends ({@link #arc} rounds its ends); see {@code HudUx.sector}. */
    public static void sector(float cx, float cy, float inner, float outer, float startDeg, float endDeg, float grow,
                              int color) {
        if (!clear(color)) {
            HudUx.frame(() -> HudUx.sector(cx, cy, inner, outer, startDeg, endDeg, grow, color));
        }
    }

    /** Line of {@code width}; round caps when {@code roundCaps}. */
    public static void line(float x1, float y1, float x2, float y2, float width, int color, boolean roundCaps) {
        if (!clear(color)) {
            HudUx.frame(() -> HudUx.line(x1, y1, x2, y2, width, color, roundCaps));
        }
    }

    /** A polyline with round joins and caps (pairs of x, y). */
    public static void polyline(float[] xy, float width, int color) {
        polyline(xy, xy.length, width, color);
    }

    /** A polyline over the first {@code count} values of {@code xy} (a reused scratch array). */
    public static void polyline(float[] xy, int count, float width, int color) {
        if (count >= 4 && !clear(color)) {
            HudUx.frame(() -> HudUx.polyline(xy, count, width, color));
        }
    }

    /** Filled convex polygon (pairs of x, y, either winding). */
    public static void convex(float[] xy, int color) {
        if (xy.length >= 6 && !clear(color)) {
            HudUx.frame(() -> HudUx.convex(xy, color));
        }
    }

    /** A horizontal hairline (1 framebuffer pixel) for separators. */
    public static void hairline(float x, float y, float w, int color) {
        HudUx.frame(() -> HudUx.hairline(x, y, w, color));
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
