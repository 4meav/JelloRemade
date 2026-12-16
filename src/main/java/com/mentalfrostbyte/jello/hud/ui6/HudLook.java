package com.mentalfrostbyte.jello.hud.ui6;

import com.mentalfrostbyte.compat.gl.GuiBridge;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.newdawn.slick.opengl.Texture;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;

/**
 * The ported HUD's style values, in one place: each reads {@code hud.<key>} from the active token set and falls back to
 * the value here, per style. Jello 5 values are the old renderer's; Jello 6 values follow the Jello 6 boards.
 */
public final class HudLook {
    private HudLook() {
    }

    /** The old HQ-blurred HUD panel: a square blur with a faint grey wash, no border or shadow of its own. */
    public static final GlassStyle HQ_PANEL = new GlassStyle(0xFF999999, 0.05F, 1.0F, 0.0F, 0.0F, null, false);

    /** True in the Jello 6 style. */
    public static boolean six() {
        return JelloUi.isUi6();
    }

    public static float number(String key, float five, float six) {
        return Ui6Tokens.number("hud." + key, six() ? six : five);
    }

    public static int color(String key, int five, int six) {
        return Ui6Tokens.color("hud." + key, six() ? six : five);
    }

    /** HUD text: Helvetica Neue Light in Jello 5, the SF UI face in Jello 6. */
    public static Ui6Font text() {
        return Ui6Font.get(six() ? "ui" : "body");
    }

    /** Emphasised HUD text. */
    public static Ui6Font strong() {
        return Ui6Font.get(six() ? "title" : "bodyMedium");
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
        piece(c, "left", x - size, y, size, h, tint);
        piece(c, "right", x + w, y, size, h, tint);
        piece(c, "top", x, y - size, w, size, tint);
        piece(c, "bottom", x, y + h, w, size, tint);
    }

    private static void piece(Ui6Canvas c, String name, float x, float y, float w, float h, int tint) {
        image(c, SHADOW_DIR + name + ".png", x, y, w, h, tint);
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
        GpuTextureView view = texture == null ? null : GuiBridge.view(texture.getTextureID());
        if (view != null) {
            c.texture(view, Ui6Texture.sampler(), 0.0F, 0.0F, texture.getWidth(), texture.getHeight(), x, y, w, h, radius, tint);
        }
    }

    /** Physical px per unit of {@link HudCanvas} (a window pixel): measure text with this, as the canvas draws it. */
    public static float unit() {
        return Ui6Scale.pixelRatio();
    }

    /** The Jello 6 HUD card: dark glass with rounded corners, over its drop shadow. */
    public static void card(Ui6Canvas c, float x, float y, float width, float height) {
        c.glass(x, y, width, height, cardRadius(height), Ui6Tokens.glass("dark"));
    }

    /** The corner radius of {@link #card}. */
    public static float cardRadius(float height) {
        return Math.min(height / 2.0F, number("card.radius", 14.0F, 14.0F));
    }
}
