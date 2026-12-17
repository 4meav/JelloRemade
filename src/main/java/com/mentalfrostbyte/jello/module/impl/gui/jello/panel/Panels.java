package com.mentalfrostbyte.jello.module.impl.gui.jello.panel;

import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;

/**
 * The look the Jello HUD panels share: the card behind them (dark glass in Jello 6, a flat half-dark square in Jello 5,
 * as the PvP boxes), and their text, which in Jello 5 has the faint glow of the coordinates line. Sizes are window
 * pixels. Draw calls work only inside {@link HudUx#frame}; measuring works anywhere.
 */
public final class Panels {
    public static final int GREEN = 0xFF6DCE27;
    public static final int ORANGE = 0xFFFFAA33;
    public static final int RED = 0xFFFF5555;
    public static final int VIOLET = 0xFFB08CFF;
    /** The Jello blue the Jello 5 accent uses. */
    private static final int BLUE = 0xFF3B99FD;

    private Panels() {
    }

    public static boolean six() {
        return HudLook.six();
    }

    public static int accent() {
        return six() ? Ui6Theme.accent() : BLUE;
    }

    /** White at {@code alpha}. */
    public static int white(float alpha) {
        return HudLook.alpha(0xFFFFFF, alpha);
    }

    public static void card(float x, float y, float width, float height) {
        Ui6Canvas c = HudUx.canvas();
        if (six()) {
            HudLook.card(c, x, y, width, height);
        } else {
            c.rect(x, y, width, height, HudLook.alpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
        }
    }

    public static float width(String text, float size) {
        return HudLook.text().width(text, size, HudLook.unit());
    }

    public static float strongWidth(String text, float size) {
        return HudLook.strong().width(text, size, HudLook.unit());
    }

    public static float lineHeight(float size) {
        return HudLook.text().lineHeight(size, HudLook.unit());
    }

    /** One line of text with its top left at (x, y). */
    public static void text(float x, float y, String text, float size, int color) {
        draw(HudLook.text(), x, y, text, size, color);
    }

    public static void strong(float x, float y, String text, float size, int color) {
        draw(HudLook.strong(), x, y, text, size, color);
    }

    /** Text ending at {@code right}. */
    public static void right(float right, float y, String text, float size, int color) {
        draw(HudLook.text(), right - width(text, size), y, text, size, color);
    }

    public static void strongRight(float right, float y, String text, float size, int color) {
        draw(HudLook.strong(), right - strongWidth(text, size), y, text, size, color);
    }

    public static void centre(float centre, float y, String text, float size, int color) {
        draw(HudLook.text(), centre - width(text, size) / 2.0F, y, text, size, color);
    }

    public static void strongCentre(float centre, float y, String text, float size, int color) {
        draw(HudLook.strong(), centre - strongWidth(text, size) / 2.0F, y, text, size, color);
    }

    /** {@code text} cut with an ellipsis to at most {@code maxWidth}. */
    public static String fit(String text, float size, float maxWidth) {
        return HudLook.text().fit(text, size, maxWidth, HudLook.unit());
    }

    private static void draw(Ui6Font font, float x, float y, String text, float size, int color) {
        if (text == null || text.isEmpty() || color >>> 24 < 3) {
            return;
        }
        Ui6Canvas c = HudUx.canvas();
        if (!six()) {
            int glow = Ui6Tokens.color("hud.coords.shadow", 0x12000000);
            c.textGlow(font, text, x, y, size, glow, Ui6Tokens.number("hud.coords.shadowBlur", 4.0F), Ui6Canvas.Align.LEFT);
        }
        c.text(font, text, x, y, size, color);
    }
}
