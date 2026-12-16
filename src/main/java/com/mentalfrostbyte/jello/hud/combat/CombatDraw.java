package com.mentalfrostbyte.jello.hud.combat;

import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;

/**
 * What the combat HUD pieces (cooldown rings, damage numbers, Mace HUD) share: the three accent colours of each style
 * and text with a soft dark shadow, for text that sits straight on the world. Sizes are window pixels, as the rest of
 * the HUD's.
 */
public final class CombatDraw {
    private CombatDraw() {
    }

    public static int accent() {
        return HudLook.six() ? Ui6Tokens.color("accent") : 0xFF3B99FD;
    }

    public static int warning() {
        return HudLook.six() ? Ui6Tokens.color("warning") : 0xFFFFAA55;
    }

    public static int danger() {
        return HudLook.six() ? Ui6Tokens.color("danger") : 0xFFFF5555;
    }

    /** White (or any colour) with its alpha set. */
    public static int alpha(int argb, float alpha) {
        return HudLook.alpha(argb, alpha);
    }

    /** The heavy face: numbers and tags. */
    public static Ui6Font bold() {
        return HudLook.strong();
    }

    /** The running face. */
    public static Ui6Font plain() {
        return HudLook.text();
    }

    /** Text whose line is centred on {@code cy}, over a soft dark shadow as strong as {@code color}. */
    public static void shadowed(Ui6Canvas c, Ui6Font font, String text, float x, float cy, float size, int color,
                                Ui6Canvas.Align align) {
        float alpha = (color >>> 24) / 255.0F;
        float y = cy - c.lineHeight(font, size) / 2.0F;
        c.textGlow(font, text, x, y + 1.0F, size, alpha(0, 0.55F * alpha), Math.max(3.0F, size * 0.2F), align);
        c.textGlow(font, text, x, y, size, alpha(0, 0.6F * alpha), 2.0F, align);
        c.text(font, text, x, y, size, color, align);
    }

    /** Text whose line is centred on {@code cy}. */
    public static void centredOn(Ui6Canvas c, Ui6Font font, String text, float x, float cy, float size, int color,
                                 Ui6Canvas.Align align) {
        c.text(font, text, x, cy - c.lineHeight(font, size) / 2.0F, size, color, align);
    }

    /** Letter-spaced capitals centred on {@code cx}; returns the width drawn. */
    public static float tracked(Ui6Canvas c, Ui6Font font, String text, float cx, float cy, float size, float spacing,
                                int color, boolean shadow) {
        float width = trackedWidth(c, font, text, size, spacing);
        float x = cx - width / 2.0F;
        for (int i = 0; i < text.length(); i++) {
            String letter = String.valueOf(text.charAt(i));
            if (shadow) {
                shadowed(c, font, letter, x, cy, size, color, Ui6Canvas.Align.LEFT);
            } else {
                centredOn(c, font, letter, x, cy, size, color, Ui6Canvas.Align.LEFT);
            }
            x += c.textWidth(font, letter, size) + size * spacing;
        }
        return width;
    }

    public static float trackedWidth(Ui6Canvas c, Ui6Font font, String text, float size, float spacing) {
        float width = -size * spacing;
        for (int i = 0; i < text.length(); i++) {
            width += c.textWidth(font, String.valueOf(text.charAt(i)), size) + size * spacing;
        }
        return Math.max(0.0F, width);
    }
}
