package com.mentalfrostbyte.jello.hud.ui6;

import com.mentalfrostbyte.jello.util.client.render.Resources;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import com.mentalfrostbyte.compat.gl.GuiBridge;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.newdawn.slick.opengl.Texture;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;

/**
 * The ported HUD's style values, in one place: each reads {@code hud.<key>} from the token set and falls back to the
 * value here. The HUD has one look, the Jello 5 one (the old renderer's values), whichever style the screens use: the
 * Jello 6 HUD style was removed (user, 2026-12-17), and the HUD draws pinned to the Jello 5 tokens
 * ({@code mixin.j5hud.HudStyleMixin}).
 */
public final class HudLook {
    private HudLook() {
    }

    /** The old HQ-blurred HUD panel: a square blur with a faint grey wash, no border or shadow of its own. */
    public static final GlassStyle HQ_PANEL = new GlassStyle(0xFF999999, 0.05F, 1.0F, 0.0F, 0.0F, null, false);

    public static float number(String key, float value) {
        return Ui6Tokens.hudNumber(key, value);
    }

    public static int color(String key, int value) {
        return Ui6Tokens.hudColor(key, value);
    }

    /** HUD text: Helvetica Neue Light. */
    public static Ui6Font text() {
        return Ui6Font.get("body");
    }

    /** Emphasised HUD text. */
    public static Ui6Font strong() {
        return Ui6Font.get("bodyMedium");
    }

    /** The old renderer's colour {@code argb} with its alpha replaced. */
    public static int alpha(int argb, float alpha) {
        int a = Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F);
        return a << 24 | argb & 0xFFFFFF;
    }

    private static final String SHADOW_DIR = "assets/sigma/gui/jello/shadow_";

    /** The old renderer's soft shadow around a box: {@code size} wide, from its eight shadow images. */
    public static void softShadow(Ui6Canvas c, float x, float y, float w, float h, float size, float alpha) {
        int tint = alpha(0xFEFEFE, alpha);
        piece(c, "corner", x - size, y - size, size, size, tint);
        piece(c, "corner_2", x + w, y - size, size, size, tint);
        piece(c, "corner_3", x - size, y + h, size, size, tint);
        piece(c, "corner_4", x + w, y + h, size, size, tint);
        edge(c, "left", x - size, y, size, h, tint);
        edge(c, "right", x + w, y, size, h, tint);
        edge(c, "top", x, y - size, w, size, tint);
        edge(c, "bottom", x, y + h, w, size, tint);
    }

    /** Texels along a side strip's edge; the ramp is straight, so linear filtering needs no more. */
    private static final int RAMP = 64;
    private static final Map<String, Ui6Texture> EDGES = new HashMap<>();

    /**
     * One side of the old soft shadow ({@code left}, {@code right}, {@code top} or {@code bottom}). The strips are 1 px
     * along their edge, which the old renderer stored beside an empty pixel: stretched, they fell to half strength at
     * both ends, and so met the fainter corner pieces without a step.
     */
    public static void edge(Ui6Canvas c, String side, float x, float y, float w, float h, int tint) {
        Ui6Texture texture = EDGES.computeIfAbsent(side, HudLook::ramp);
        if (texture != null) {
            c.image(texture, x, y, w, h, 0.0F, Ui6Canvas.Fit.STRETCH, tint);
        }
    }

    private static Ui6Texture ramp(String side) {
        try (InputStream in = HudLook.class.getClassLoader().getResourceAsStream(SHADOW_DIR + side + ".png")) {
            BufferedImage strip = in == null ? null : ImageIO.read(in);
            if (strip == null) {
                return null;
            }
            boolean alongX = strip.getWidth() == 1;
            BufferedImage out = new BufferedImage(alongX ? RAMP : strip.getWidth(), alongX ? strip.getHeight() : RAMP,
                    BufferedImage.TYPE_INT_ARGB);
            for (int x = 0; x < out.getWidth(); x++) {
                for (int y = 0; y < out.getHeight(); y++) {
                    int argb = strip.getRGB(alongX ? 0 : x, alongX ? y : 0);
                    float along = ((alongX ? x : y) + 0.5F) / RAMP;
                    int alpha = Math.round((argb >>> 24) * (1.0F - Math.abs(along - 0.5F)));
                    out.setRGB(x, y, alpha << 24 | argb & 0xFFFFFF);
                }
            }
            return Ui6Texture.of("jello shadow " + side, out);
        } catch (IOException e) {
            return null;
        }
    }

    private static String side(Texture texture) {
        if (texture == Resources.shadowLeftPNG) {
            return "left";
        }
        if (texture == Resources.shadowRightPNG) {
            return "right";
        }
        if (texture == Resources.shadowTopPNG) {
            return "top";
        }
        return texture == Resources.shadowBottomPNG ? "bottom" : null;
    }

    /** The shadow pieces' resource paths, made once (they were put together for every piece of every shadow, each frame). */
    private static final Map<String, String> PIECES = new HashMap<>();

    private static void piece(Ui6Canvas c, String name, float x, float y, float w, float h, int tint) {
        String path = PIECES.get(name);
        if (path == null) {
            path = SHADOW_DIR + name + ".png";
            PIECES.put(name, path);
        }
        image(c, path, x, y, w, h, tint);
    }

    /** A classpath image stretched over the box; nothing when it cannot be read. */
    public static void image(Ui6Canvas c, String path, float x, float y, float w, float h, int tint) {
        Ui6Texture texture = Ui6Texture.resource(path);
        if (texture != null) {
            c.image(texture, x, y, w, h, 0.0F, Ui6Canvas.Fit.STRETCH, tint);
        }
    }

    /** An image the old renderer loaded (a Slick texture: player art, toast icons), in a rounded box. */
    public static void image(Ui6Canvas c, Texture texture, float x, float y, float w, float h, float radius, int tint) {
        String side = texture == null ? null : side(texture);
        if (side != null) {
            edge(c, side, x, y, w, h, tint);
            return;
        }
        GpuTextureView view = texture == null ? null : GuiBridge.view(texture.getTextureID());
        if (view != null) {
            c.texture(view, Ui6Texture.sampler(), 0.0F, 0.0F, texture.getWidth(), texture.getHeight(), x, y, w, h, radius, tint);
        }
    }

    /** Physical px per unit of {@link HudCanvas} (a window pixel): measure text with this, as the canvas draws it. */
    public static float unit() {
        return Ui6Scale.pixelRatio();
    }
}
