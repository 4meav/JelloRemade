package com.mentalfrostbyte.jello.ui6;

import com.mentalfrostbyte.jello.gui.base.animations.Spring;

import java.awt.Color;
import java.awt.image.BufferedImage;

/**
 * The live theme: token colours plus the <b>runtime accent</b>.
 *
 * <p>Colours and glass come from the active style's tokens. The accent starts as that style's blue. {@link #setAccent} moves it to any colour (the playing song's
 * artwork, a per-module colour, the user's choice); the three channels run on springs, so everything that reads
 * {@link #accent()} while drawing eases to the new colour on its own. The hover, pressed and soft variants and the text
 * colour that sits on the accent are derived from the current accent every time, so they follow it.
 */
public final class Ui6Theme {
    private static final Spring.Params ACCENT_MOTION = Spring.GENTLE;

    private static final Spring RED = channel(Ui6Color.red(Ui6Tokens.color("accent")));
    private static final Spring GREEN = channel(Ui6Color.green(Ui6Tokens.color("accent")));
    private static final Spring BLUE = channel(Ui6Color.blue(Ui6Tokens.color("accent")));
    /** True while a caller's accent is on, so a style switch leaves it alone. */
    private static boolean custom;

    private Ui6Theme() {
    }

    private static Spring channel(int initial) {
        return new Spring(ACCENT_MOTION, initial).precision(0.25F);
    }

    // ------------------------------------------------------------------------------------------------ accent

    /** Eases the accent to {@code rgb} (alpha ignored). */
    public static void setAccent(int rgb) {
        custom = true;
        ease(rgb);
    }

    private static void ease(int rgb) {
        RED.setTarget(Ui6Color.red(rgb));
        GREEN.setTarget(Ui6Color.green(rgb));
        BLUE.setTarget(Ui6Color.blue(rgb));
    }

    /** Jumps to the accent with no easing. */
    public static void setAccentImmediate(int rgb) {
        custom = true;
        RED.snapTo(Ui6Color.red(rgb));
        GREEN.snapTo(Ui6Color.green(rgb));
        BLUE.snapTo(Ui6Color.blue(rgb));
    }

    /** Back to the style's own accent. */
    public static void resetAccent() {
        custom = false;
        ease(Ui6Tokens.color("accent"));
    }

    static void styleChanged() {
        if (!custom) {
            ease(Ui6Tokens.color("accent"));
        }
    }

    /** The accent right now (mid-transition while it eases). */
    public static int accent() {
        if (!custom && JelloUi.isPinned()) {
            return Ui6Tokens.color("accent") | 0xFF000000; // the pinned style's own, not the eased one
        }
        return Ui6Color.argb(255, Math.round(RED.get()), Math.round(GREEN.get()), Math.round(BLUE.get()));
    }

    /** The style's {@code color.accentHover}; a lighter shade of a caller's own accent. */
    public static int accentHover() {
        return custom ? Ui6Color.lighten(accent(), 0.14F) : Ui6Tokens.color("accentHover");
    }

    /** The style's {@code color.accentPressed}; a darker shade of a caller's own accent. */
    public static int accentPressed() {
        return custom ? Ui6Color.darken(accent(), 0.14F) : Ui6Tokens.color("accentPressed");
    }

    /** A see-through wash of the accent, for selected rows and focus rings. */
    public static int accentSoft() {
        return Ui6Color.withAlpha(accent(), 0.16F);
    }

    /** White on a dark accent, ink on a light one. */
    public static int onAccent() {
        return Ui6Color.luminance(accent()) > 0.72F ? Ui6Tokens.color("ink") : Ui6Tokens.color("inkOnAccent");
    }

    /**
     * A UI accent picked from artwork: the dominant hue weighted by saturation and brightness, so a mostly grey or dark
     * cover still gives its one colourful part. The colour is then pulled into a range that stays readable under white
     * text. A cover with no colour at all gives the token accent.
     */
    public static int accentFromImage(BufferedImage image) {
        final int buckets = 12;
        double[] weight = new double[buckets];
        double[] sumR = new double[buckets];
        double[] sumG = new double[buckets];
        double[] sumB = new double[buckets];
        int stepX = Math.max(1, image.getWidth() / 48);
        int stepY = Math.max(1, image.getHeight() / 48);
        float[] hsb = new float[3];
        for (int y = 0; y < image.getHeight(); y += stepY) {
            for (int x = 0; x < image.getWidth(); x += stepX) {
                int argb = image.getRGB(x, y);
                if ((argb >>> 24) < 128) {
                    continue;
                }

                int r = Ui6Color.red(argb);
                int g = Ui6Color.green(argb);
                int b = Ui6Color.blue(argb);
                Color.RGBtoHSB(r, g, b, hsb);
                double w = hsb[1] * hsb[1] * hsb[2];
                int bucket = Math.min(buckets - 1, (int) (hsb[0] * buckets));
                weight[bucket] += w;
                sumR[bucket] += r * w;
                sumG[bucket] += g * w;
                sumB[bucket] += b * w;
            }
        }

        int best = 0;
        for (int i = 1; i < buckets; i++) {
            if (weight[i] > weight[best]) {
                best = i;
            }
        }

        if (weight[best] < 0.5) {
            return Ui6Tokens.color("accent");
        }

        int r = (int) Math.round(sumR[best] / weight[best]);
        int g = (int) Math.round(sumG[best] / weight[best]);
        int b = (int) Math.round(sumB[best] / weight[best]);
        Color.RGBtoHSB(r, g, b, hsb);
        float s = Math.max(0.45F, hsb[1]);
        float v = Math.max(0.55F, Math.min(0.95F, hsb[2]));
        return 0xFF000000 | (Color.HSBtoRGB(hsb[0], s, v) & 0x00FFFFFF);
    }

    // ------------------------------------------------------------------------------------------------ colours

    public static int card() {
        return Ui6Tokens.color("card");
    }

    public static int panel() {
        return Ui6Tokens.color("panel");
    }

    public static int ink() {
        return Ui6Tokens.color("ink");
    }

    public static int inkMuted() {
        return Ui6Tokens.color("inkMuted");
    }

    public static int inkFaint() {
        return Ui6Tokens.color("inkFaint");
    }

    public static int inkInverse() {
        return Ui6Tokens.color("inkInverse");
    }

    public static int divider() {
        return Ui6Tokens.color("divider");
    }

    public static int scrim() {
        return Ui6Tokens.color("scrim");
    }

    // ------------------------------------------------------------------------------------------------ glass

    /** The default (clear) glass. */
    public static GlassStyle glass() {
        return Ui6Tokens.glass("default");
    }

    /**
     * The tinted glass, tinted with the live accent: what the "Glass Tinted" option selects. Because it reads
     * {@link #accent()} each time, it follows the runtime accent.
     */
    public static GlassStyle glassTinted() {
        return Ui6Tokens.glass("tinted").withTint(accent());
    }

    public static GlassStyle glassDark() {
        return Ui6Tokens.glass("dark");
    }
}
