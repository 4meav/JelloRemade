package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;

/**
 * The Jello AI screens' look in the active style, read every frame: the values of the approved boards' {@code .s6}
 * (Jello 6) and {@code .s5} (Jello 5) roots (beta5/ai/gen/common.py). The accent follows the player's accent colour.
 */
public final class AiLook {
    /** A screen with no Jello 5 version is being drawn: it keeps the Jello 6 look in both styles. */
    private static boolean alwaysSix;

    private AiLook() {
    }

    public static boolean six() {
        return alwaysSix || JelloUi.isUi6();
    }

    /** Draws {@code body} in the Jello 6 look whatever the style is. */
    static void inSix(Runnable body) {
        boolean before = alwaysSix;
        alwaysSix = true;
        try {
            body.run();
        } finally {
            alwaysSix = before;
        }
    }

    // ------------------------------------------------------------------------------------------------ colours

    public static int accent() {
        return Ui6Theme.accent();
    }

    public static int accent(float alpha) {
        return Ui6Color.withAlpha(Ui6Theme.accent(), alpha);
    }

    public static int accentSoft() {
        return accent(six() ? 0.13F : 0.12F);
    }

    public static int ink() {
        return six() ? 0xFF1B1E23 : 0xFF010101;
    }

    public static int muted() {
        return six() ? 0xFF69707C : 0x99010101;
    }

    public static int faint() {
        return six() ? 0xFF9AA1AC : 0x66010101;
    }

    public static int card() {
        return six() ? 0xFFFFFFFF : 0xFFFEFEFE;
    }

    /** The screen card's fill over its glass. */
    public static int cardGlass() {
        return six() ? 0xDBFFFFFF : 0xEDFEFEFE;
    }

    public static int panel() {
        return six() ? 0xFFF5F6F8 : 0xFFF5F5F5;
    }

    public static int field() {
        return six() ? 0xFFEEF0F3 : 0xFFF0F0F0;
    }

    public static int divider() {
        return six() ? 0x14000000 : 0x24000000;
    }

    /** A selected row. */
    public static int selected() {
        return six() ? 0xFFE4F0FD : accent(0.10F);
    }

    public static int track() {
        return six() ? 0xFFE3E6EA : 0xFFE0E0E0;
    }

    public static int danger() {
        return six() ? 0xFFE5534B : 0xFFFF5555;
    }

    public static int dangerSoft() {
        return Ui6Color.withAlpha(danger(), 0.12F);
    }

    public static int success() {
        return six() ? 0xFF34C759 : 0xFF72C95C;
    }

    public static int successInk() {
        return six() ? 0xFF1F8F43 : 0xFF3E9A2C;
    }

    public static int successSoft() {
        return Ui6Color.withAlpha(success(), six() ? 0.14F : 0.16F);
    }

    public static int warning() {
        return six() ? 0xFFF5A524 : 0xFFFFAA55;
    }

    public static int warnInk() {
        return six() ? 0xFFA86400 : 0xFFB8670F;
    }

    public static int warnSoft() {
        return Ui6Color.withAlpha(warning(), six() ? 0.16F : 0.18F);
    }

    public static int switchOff() {
        return six() ? 0xFFC9CCD3 : 0xFFCCCCCC;
    }

    public static int tile() {
        return six() ? 0xFFF5F7FA : 0xFFF7F7F7;
    }

    /** White text over the world (titles above the card). */
    public static int onWorld(float alpha) {
        return Ui6Color.withAlpha(0xFFFFFFFF, alpha);
    }

    // ------------------------------------------------------------------------------------------------ radii

    public static float rCard() {
        return six() ? 22.0F : 14.0F;
    }

    public static float rTile() {
        return six() ? 16.0F : 8.0F;
    }

    public static float rControl() {
        return six() ? 10.0F : 8.0F;
    }

    /** A button's radius for its height: a pill in Jello 6. */
    public static float rButton(float h) {
        return six() ? h * 0.5F : 8.0F;
    }

    public static float rRow() {
        return six() ? 10.0F : 0.0F;
    }

    public static float rField() {
        return six() ? 10.0F : 0.0F;
    }

    public static float rMenu() {
        return six() ? 12.0F : 5.0F;
    }

    public static float rSeg(float h) {
        return six() ? h * 0.5F : 8.0F;
    }

    public static float rKey() {
        return six() ? 6.0F : 4.0F;
    }

    public static float rBar(float h) {
        return six() ? Math.min(3.0F, h * 0.5F) : 0.0F;
    }

    public static float barHeight() {
        return six() ? 6.0F : 4.0F;
    }

    // ------------------------------------------------------------------------------------------------ type and shadows

    /** The boards' {@code --wUi}: medium in Jello 6, light in Jello 5. */
    public static Ui6Font ui() {
        return Ui6Font.get("ui");
    }

    /** Weight 500 in both styles: titles and {@code .md}. */
    public static Ui6Font medium() {
        return Ui6Font.get("title");
    }

    /** Weight 300 in both styles: paragraphs and {@code .lt}. */
    public static Ui6Font light() {
        return Ui6Font.get("body");
    }

    /** {@code .h2}: 22 in Jello 6, 25 in Jello 5. */
    public static float h2() {
        return six() ? 22.0F : 25.0F;
    }

    public static ShadowStyle cardShadow() {
        return six() ? new ShadowStyle(0.0F, 24.0F, 60.0F, 0.0F, 0x4D001630) : new ShadowStyle(0.0F, 0.0F, 30.0F, 0.0F, 0x47000000);
    }

    /** The primary button's glow; none in Jello 5. */
    public static ShadowStyle accentGlow() {
        return new ShadowStyle(0.0F, 6.0F, 18.0F, 0.0F, accent(0.38F));
    }

    public static ShadowStyle menuShadow() {
        return new ShadowStyle(0.0F, 14.0F, 40.0F, 0.0F, 0x4D001428);
    }

    public static ShadowStyle dialogShadow() {
        return new ShadowStyle(0.0F, 18.0F, 50.0F, 0.0F, 0x4D000000);
    }
}
