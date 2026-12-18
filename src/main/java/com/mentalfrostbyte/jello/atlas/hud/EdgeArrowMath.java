package com.mentalfrostbyte.jello.atlas.hud;

/**
 * Where an edge arrow sits (board 04): on an oval round the crosshair, or just inside the screen's edge, along the screen
 * direction toward a ping that is off screen. No game: tests drive it.
 */
public final class EdgeArrowMath {
    /** The oval's height, as a share of the screen's; its width is {@link #OVAL_WIDE} times that. */
    public static final float OVAL_TALL = 0.54F;
    public static final float OVAL_WIDE = 1.38F;

    private EdgeArrowMath() {
    }

    /**
     * The point on the ellipse with half-axes ({@code rx}, {@code ry}) round (0, 0) in direction ({@code dx}, {@code dy});
     * straight down for no direction.
     */
    public static float[] onOval(float dx, float dy, float rx, float ry) {
        double length = Math.hypot(dx, dy);
        if (length < 1.0E-6) {
            return new float[]{0.0F, ry};
        }
        double ux = dx / length;
        double uy = dy / length;
        // the ray t·(ux, uy) meets (x/rx)² + (y/ry)² = 1 at t = 1 / sqrt((ux/rx)² + (uy/ry)²)
        double t = 1.0 / Math.sqrt(ux * ux / (rx * rx) + uy * uy / (ry * ry));
        return new float[]{(float) (ux * t), (float) (uy * t)};
    }

    /** The point on the box with half-sizes ({@code halfW}, {@code halfH}) round (0, 0) in direction ({@code dx}, {@code dy}). */
    public static float[] onBox(float dx, float dy, float halfW, float halfH) {
        double length = Math.hypot(dx, dy);
        if (length < 1.0E-6) {
            return new float[]{0.0F, halfH};
        }
        double ux = dx / length;
        double uy = dy / length;
        double tx = Math.abs(ux) < 1.0E-9 ? Double.MAX_VALUE : halfW / Math.abs(ux);
        double ty = Math.abs(uy) < 1.0E-9 ? Double.MAX_VALUE : halfH / Math.abs(uy);
        double t = Math.min(tx, ty);
        return new float[]{(float) (ux * t), (float) (uy * t)};
    }

    /** The oval's half-axes for a screen {@code height} tall. */
    public static float[] oval(float height) {
        float ry = height * OVAL_TALL / 2.0F;
        return new float[]{ry * OVAL_WIDE, ry};
    }

    /** True when (x, y) is inside the box (0, 0, width, height) shrunk by {@code inset}. */
    public static boolean inside(float x, float y, float width, float height, float inset) {
        return x >= inset && y >= inset && x <= width - inset && y <= height - inset;
    }
}
