package com.mentalfrostbyte.jello.ui6;

/** ARGB colour helpers for Jello UI 6. Colours are {@code 0xAARRGGBB} ints everywhere in the engine. */
public final class Ui6Color {
    private Ui6Color() {
    }

    public static int argb(int a, int r, int g, int b) {
        return (clamp255(a) << 24) | (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
    }

    public static int alpha(int color) {
        return color >>> 24;
    }

    public static int red(int color) {
        return (color >> 16) & 255;
    }

    public static int green(int color) {
        return (color >> 8) & 255;
    }

    public static int blue(int color) {
        return color & 255;
    }

    /** The colour with its alpha replaced by {@code alpha01} (0 to 1). */
    public static int withAlpha(int color, float alpha01) {
        return (clamp255(Math.round(alpha01 * 255.0F)) << 24) | (color & 0x00FFFFFF);
    }

    /** The colour with its alpha multiplied by {@code k}. */
    public static int mulAlpha(int color, float k) {
        return (clamp255(Math.round(alpha(color) * k)) << 24) | (color & 0x00FFFFFF);
    }

    /** Straight (non-premultiplied) blend of every channel, alpha included. */
    public static int lerp(int from, int to, float t) {
        t = Math.max(0.0F, Math.min(1.0F, t));
        return argb(
                Math.round(alpha(from) + (alpha(to) - alpha(from)) * t),
                Math.round(red(from) + (red(to) - red(from)) * t),
                Math.round(green(from) + (green(to) - green(from)) * t),
                Math.round(blue(from) + (blue(to) - blue(from)) * t));
    }

    /** Mixes the colour toward white by {@code amount}, keeping its alpha. */
    public static int lighten(int color, float amount) {
        return withAlpha(lerp(color | 0xFF000000, 0xFFFFFFFF, amount), alpha(color) / 255.0F);
    }

    /** Mixes the colour toward black by {@code amount}, keeping its alpha. */
    public static int darken(int color, float amount) {
        return withAlpha(lerp(color | 0xFF000000, 0xFF000000, amount), alpha(color) / 255.0F);
    }

    /** Relative luminance (Rec. 709 weights on the stored values), 0 to 1. */
    public static float luminance(int color) {
        return (0.2126F * red(color) + 0.7152F * green(color) + 0.0722F * blue(color)) / 255.0F;
    }

    /**
     * Parses {@code #RRGGBB} or {@code #RRGGBBAA} (CSS order, so the alpha comes last).
     *
     * @throws IllegalArgumentException for any other text
     */
    public static int parse(String hex) {
        String s = hex.startsWith("#") ? hex.substring(1) : hex;
        if (s.length() != 6 && s.length() != 8) {
            throw new IllegalArgumentException("Not a colour: " + hex);
        }

        long value = Long.parseLong(s, 16);
        if (s.length() == 6) {
            return 0xFF000000 | (int) value;
        }

        int rgb = (int) (value >> 8);
        int a = (int) (value & 255);
        return (a << 24) | rgb;
    }

    private static int clamp255(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
