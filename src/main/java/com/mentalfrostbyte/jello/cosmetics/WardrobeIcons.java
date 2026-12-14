package com.mentalfrostbyte.jello.cosmetics;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;

/**
 * Flat pictures of the cosmetics for the Wardrobe's tiles, drawn with the UX shapes in each cosmetic's own colours
 * (the 3D models are on the preview next to the grid).
 */
final class WardrobeIcons {
    private static final int BLACK = 0xFF1B1B20;

    private WardrobeIcons() {
    }

    /** The cosmetic's picture centred on (cx, cy), about {@code size} across. */
    static void draw(Cosmetic c, float cx, float cy, float size, float alpha) {
        float u = size / 20.0F;
        int light = UxRender.alpha(c.light(), alpha);
        int dark = UxRender.alpha(c.dark(), alpha);
        int accent = UxRender.alpha(c.accent(), alpha);
        switch (c.category()) {
            case CAPES -> {
                // A cape hanging from a collar: wider at the hem, two-tone like the texture's gradient.
                UxRender.convex(new float[]{cx - 6 * u, cy - 8 * u, cx + 6 * u, cy - 8 * u, cx + 8.5F * u, cy + 9 * u, cx - 8.5F * u, cy + 9 * u}, light);
                UxRender.convex(new float[]{cx - 7.3F * u, cy + 1 * u, cx + 7.3F * u, cy + 1 * u, cx + 8.5F * u, cy + 9 * u, cx - 8.5F * u, cy + 9 * u}, dark);
                UxRender.round(cx - 7 * u, cy - 9.5F * u, 14 * u, 2.6F * u, 1.3F * u, dark);
                if ("night_sky".equals(c.id()) || "snow".equals(c.id()) || "ember".equals(c.id())) {
                    UxRender.circle(cx - 2.5F * u, cy - 3 * u, 0.9F * u, accent);
                    UxRender.circle(cx + 3 * u, cy + 4 * u, 0.8F * u, accent);
                    UxRender.circle(cx + 1 * u, cy - 5.5F * u, 0.6F * u, accent);
                } else {
                    UxRender.circle(cx, cy - 2.5F * u, 2.6F * u, UxRender.alpha(UxRender.mix(c.light(), 0xFFFFFFFF, 0.35F), alpha));
                }
            }
            case WINGS -> {
                for (int side = -1; side <= 1; side += 2) {
                    float s = side;
                    float[] wing = switch (c.model()) {
                        case "dragon" -> new float[]{cx + s * 1.5F * u, cy - 2 * u, cx + s * 10 * u, cy - 8 * u, cx + s * 9 * u, cy + 1 * u,
                                cx + s * 6 * u, cy + 6 * u, cx + s * 1.5F * u, cy + 3 * u};
                        case "butterfly" -> new float[]{cx + s * 1.2F * u, cy - 1 * u, cx + s * 6 * u, cy - 9 * u, cx + s * 10 * u, cy - 6 * u,
                                cx + s * 8 * u, cy + 2 * u, cx + s * 5 * u, cy + 8 * u, cx + s * 1.2F * u, cy + 4 * u};
                        case "leaf" -> new float[]{cx + s * 1.2F * u, cy, cx + s * 4 * u, cy - 7 * u, cx + s * 10 * u, cy - 6 * u,
                                cx + s * 9 * u, cy + 1 * u, cx + s * 4 * u, cy + 5 * u};
                        default -> new float[]{cx + s * 1.5F * u, cy - 3 * u, cx + s * 7 * u, cy - 8 * u, cx + s * 10.5F * u, cy - 6 * u,
                                cx + s * 9 * u, cy + 2 * u, cx + s * 5 * u, cy + 8 * u, cx + s * 1.5F * u, cy + 4 * u};
                    };
                    UxRender.convex(wing, light);
                    float[] inner = new float[wing.length];
                    for (int i = 0; i < wing.length; i += 2) {
                        inner[i] = cx + (wing[i] - cx) * 0.62F + s * 0.6F * u;
                        inner[i + 1] = cy + (wing[i + 1] - cy) * 0.62F + 1.2F * u;
                    }
                    UxRender.convex(inner, dark);
                    if ("butterfly".equals(c.model())) {
                        UxRender.circle(cx + s * 7 * u, cy - 5 * u, 1.2F * u, UxRender.alpha(0xFFFFFFFF, alpha));
                    }
                }
                UxRender.round(cx - 1.2F * u, cy - 4 * u, 2.4F * u, 9 * u, 1.2F * u, UxRender.alpha(0xFF8E9AAF, alpha));
            }
            case HATS -> drawHat(c, cx, cy, u, light, dark, accent, alpha);
            case HALOS -> {
                float[] ring = new float[34];
                for (int i = 0; i < 17; i++) {
                    double a = Math.PI * 2 * i / 16;
                    ring[2 * i] = cx + (float) Math.cos(a) * 8.5F * u;
                    ring[2 * i + 1] = cy - 2 * u + (float) Math.sin(a) * 3.2F * u;
                }
                UxRender.glow(cx, cy - 2 * u, 10 * u, UxRender.alpha(c.light(), 0.35F * alpha));
                UxRender.polyline(ring, 2.4F * u, light);
                UxRender.round(cx - 4 * u, cy + 4 * u, 8 * u, 6 * u, 1.5F * u, UxRender.alpha(0xFFD9DEE6, alpha));
            }
            case PETS -> drawPet(c, cx, cy, u, light, dark, accent, alpha);
            default -> {
            }
        }
    }

    private static void drawHat(Cosmetic c, float cx, float cy, float u, int light, int dark, int accent, float alpha) {
        switch (c.model()) {
            case "beanie" -> {
                UxRender.convex(arc(cx, cy + 2 * u, 7.5F * u, 8 * u, 180, 360, 12), light);
                UxRender.round(cx - 8.2F * u, cy + 1 * u, 16.4F * u, 4 * u, 1.5F * u, dark);
                UxRender.circle(cx, cy - 7 * u, 2 * u, accent);
            }
            case "top_hat" -> {
                UxRender.round(cx - 5.5F * u, cy - 9 * u, 11 * u, 13 * u, 1 * u, light);
                UxRender.rect(cx - 5.5F * u, cy + 0.5F * u, 11 * u, 2.5F * u, accent);
                UxRender.round(cx - 9.5F * u, cy + 3.5F * u, 19 * u, 2.4F * u, 1.2F * u, dark);
            }
            case "crown" -> {
                UxRender.convex(new float[]{cx - 8 * u, cy + 5 * u, cx + 8 * u, cy + 5 * u, cx + 8 * u, cy - 1 * u, cx - 8 * u, cy - 1 * u}, light);
                for (int i = -1; i <= 1; i++) {
                    UxRender.convex(new float[]{cx + i * 6.5F * u - 2.8F * u, cy - 0.5F * u, cx + i * 6.5F * u + 2.8F * u, cy - 0.5F * u,
                            cx + i * 6.5F * u, cy - 7 * u}, light);
                    UxRender.circle(cx + i * 6.5F * u, cy - 7.2F * u, 1.1F * u, light);
                }
                UxRender.circle(cx, cy + 2 * u, 1.5F * u, accent);
                UxRender.circle(cx - 5 * u, cy + 2 * u, 1.1F * u, UxRender.alpha(0xFF3D99F6, alpha));
                UxRender.circle(cx + 5 * u, cy + 2 * u, 1.1F * u, UxRender.alpha(0xFF3D99F6, alpha));
            }
            case "cap" -> {
                UxRender.convex(arc(cx - 1 * u, cy + 3 * u, 7.5F * u, 8.5F * u, 180, 360, 12), light);
                UxRender.round(cx - 1 * u, cy + 1.8F * u, 11 * u, 2.6F * u, 1.3F * u, dark);
                UxRender.circle(cx - 1 * u, cy - 5.6F * u, 1.1F * u, accent);
            }
            case "party" -> {
                UxRender.convex(new float[]{cx - 6.5F * u, cy + 7 * u, cx + 6.5F * u, cy + 7 * u, cx, cy - 7 * u}, light);
                UxRender.convex(new float[]{cx - 4.3F * u, cy + 2.2F * u, cx + 4.3F * u, cy + 2.2F * u, cx + 3.6F * u, cy + 0.6F * u, cx - 3.6F * u, cy + 0.6F * u}, dark);
                UxRender.convex(new float[]{cx - 2.2F * u, cy - 2.6F * u, cx + 2.2F * u, cy - 2.6F * u, cx + 1.5F * u, cy - 4.2F * u, cx - 1.5F * u, cy - 4.2F * u}, dark);
                UxRender.circle(cx, cy - 7.8F * u, 2 * u, accent);
            }
            case "headphones" -> {
                UxRender.arc(cx, cy + 1 * u, 7.5F * u, 2 * u, 270, 450, light);
                UxRender.round(cx - 10 * u, cy - 1 * u, 4.5F * u, 8 * u, 2 * u, dark);
                UxRender.round(cx + 5.5F * u, cy - 1 * u, 4.5F * u, 8 * u, 2 * u, dark);
                UxRender.round(cx - 6.2F * u, cy + 0.5F * u, 1.2F * u, 5 * u, 0.6F * u, accent);
                UxRender.round(cx + 5 * u, cy + 0.5F * u, 1.2F * u, 5 * u, 0.6F * u, accent);
            }
            default -> {
            }
        }
    }

    private static void drawPet(Cosmetic c, float cx, float cy, float u, int light, int dark, int accent, float alpha) {
        int black = UxRender.alpha(BLACK, alpha);
        switch (c.model()) {
            case "slime" -> {
                UxRender.round(cx - 8 * u, cy - 7 * u, 16 * u, 15 * u, 3.5F * u, UxRender.alpha(c.light(), 0.85F * alpha));
                UxRender.round(cx - 4.5F * u, cy - 3 * u, 9 * u, 8 * u, 2 * u, dark);
                UxRender.rect(cx - 4 * u, cy - 2 * u, 2.4F * u, 2.4F * u, black);
                UxRender.rect(cx + 1.6F * u, cy - 2 * u, 2.4F * u, 2.4F * u, black);
                UxRender.rect(cx - 0.8F * u, cy + 2 * u, 1.6F * u, 1.2F * u, accent);
            }
            case "bee" -> {
                UxRender.circle(cx - 3 * u, cy - 6 * u, 3.4F * u, UxRender.alpha(0xFFE8F4FF, 0.9F * alpha));
                UxRender.circle(cx + 3 * u, cy - 6 * u, 3.4F * u, UxRender.alpha(0xFFE8F4FF, 0.9F * alpha));
                UxRender.round(cx - 8.5F * u, cy - 4 * u, 17 * u, 11 * u, 3 * u, light);
                UxRender.rect(cx - 1 * u, cy - 4 * u, 2.4F * u, 11 * u, accent);
                UxRender.rect(cx + 4 * u, cy - 4 * u, 2.2F * u, 11 * u, accent);
                UxRender.rect(cx - 6.5F * u, cy - 1 * u, 2 * u, 2.2F * u, black);
            }
            case "axolotl" -> {
                UxRender.round(cx - 2 * u, cy - 1 * u, 11 * u, 5 * u, 2.5F * u, light);
                UxRender.round(cx - 9 * u, cy - 4 * u, 9 * u, 8 * u, 3 * u, light);
                for (int i = -1; i <= 1; i++) {
                    UxRender.line(cx - 9 * u, cy + i * 2.4F * u, cx - 11.5F * u, cy + i * 3.6F * u - 1 * u, 1.3F * u, accent, true);
                    UxRender.line(cx, cy + i * 2.4F * u, cx + 2.5F * u, cy + i * 3.6F * u - 1 * u, 1.3F * u, accent, true);
                }
                UxRender.circle(cx - 6.5F * u, cy - 1 * u, 0.9F * u, black);
                UxRender.circle(cx - 2.8F * u, cy - 1 * u, 0.9F * u, black);
                UxRender.round(cx + 8 * u, cy, 4 * u, 2.4F * u, 1.2F * u, dark);
            }
            default -> {
            }
        }
    }

    /** Points of an elliptical arc (degrees, 0 to the right, clockwise on screen) for a convex fan. */
    private static float[] arc(float cx, float cy, float rx, float ry, float from, float to, int steps) {
        float[] xy = new float[(steps + 1) * 2];
        for (int i = 0; i <= steps; i++) {
            double a = Math.toRadians(from + (to - from) * i / steps);
            xy[2 * i] = cx + (float) Math.cos(a) * rx;
            xy[2 * i + 1] = cy + (float) Math.sin(a) * ry;
        }
        return xy;
    }
}
