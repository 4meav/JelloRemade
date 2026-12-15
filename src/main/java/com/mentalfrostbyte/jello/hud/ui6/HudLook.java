package com.mentalfrostbyte.jello.hud.ui6;

import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;

/**
 * The ported HUD's style values, in one place: each reads {@code hud.<key>} from the active token set and falls back to
 * the value here, per style. Jello 5 values are the old renderer's; Jello 6 values follow the Jello 6 boards.
 */
public final class HudLook {
    private HudLook() {
    }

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

    /** The Jello 6 HUD card: dark glass with rounded corners, over its drop shadow. */
    public static void card(Ui6Canvas c, float x, float y, float width, float height) {
        c.glass(x, y, width, height, Math.min(height / 2.0F, number("card.radius", 14.0F, 14.0F)), Ui6Tokens.glass("dark"));
    }
}
