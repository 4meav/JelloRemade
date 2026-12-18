package com.mentalfrostbyte.jello.module.impl.player.b5qol;

/** GUI Scale's sums: how big a container screen is drawn, and where the mouse is on it. Pure, for the tests. */
public final class GuiScaleMath {
    /** Space kept around a container panel drawn larger than usual. */
    static final float MARGIN = 8.0F;

    private GuiScaleMath() {
    }

    /**
     * The size to draw a {@code imageWidth} x {@code imageHeight} panel at on a {@code width} x {@code height} screen:
     * {@code wanted}, but never larger than fits (and never smaller than usual because of that).
     */
    public static float fit(float wanted, int width, int height, int imageWidth, int imageHeight) {
        if (wanted <= 1.0F || imageWidth <= 0 || imageHeight <= 0) {
            return wanted;
        }
        float fits = Math.min((width - MARGIN) / imageWidth, (height - MARGIN) / imageHeight);
        return Math.min(wanted, Math.max(1.0F, fits));
    }

    /** A point on the screen, as the screen drawn at {@code scale} around {@code center} sees it. */
    public static double unscale(double value, double center, float scale) {
        return center + (value - center) / scale;
    }
}
