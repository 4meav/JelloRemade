package com.mentalfrostbyte.jello.cosmetics;

import net.minecraft.util.Mth;
import org.joml.Vector3f;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * The cosmetics' shapes, drawn in model pixels (y down, the face towards -z), all from {@link Cosmetic}'s colours.
 * Hats are in head space (the head cube is x -4..4, y -8..0, z -4..4), wings in body space (the back is z = 2), the
 * halo around a point above the head, pets around their own feet.
 */
final class CosmeticModels {
    private static final int BLACK = 0xFF1B1B20;

    private CosmeticModels() {
    }

    static int mix(int a, int b, float t) {
        return CosmeticTextures.mix(a, b, t);
    }

    static int shade(int color, float k) {
        return mix(color, 0xFF000000, k);
    }

    static int alpha(int color, float a) {
        return Math.round(MthCompat.clamp(a, 0.0F, 1.0F) * 255.0F) << 24 | color & 0xFFFFFF;
    }

    // =================================================================================================================
    // Hats (head space)

    static void hat(Mesh m, Cosmetic hat) {
        int light = hat.light();
        int dark = hat.dark();
        int accent = hat.accent();
        switch (hat.model()) {
            case "beanie" -> {
                m.box(-4.7F, -9.3F, -4.7F, 4.7F, -6.1F, 4.7F, light, shade(light, 0.06F));
                m.box(-3.9F, -10.1F, -3.9F, 3.9F, -9.3F, 3.9F, light);
                // knitted ribs
                for (int i = -3; i <= 3; i += 2) {
                    m.box(i - 0.35F, -9.45F, -4.85F, i + 0.35F, -6.1F, -4.7F, shade(light, 0.12F));
                    m.box(i - 0.35F, -9.45F, 4.7F, i + 0.35F, -6.1F, 4.85F, shade(light, 0.12F));
                }
                m.box(-5.0F, -6.3F, -5.0F, 5.0F, -4.7F, 5.0F, dark);
                m.cube(0.0F, -11.1F, 0.0F, 2.8F, 2.2F, 2.8F, accent);
                m.cube(0.0F, -11.1F, 0.0F, 2.0F, 2.8F, 2.0F, accent);
            }
            case "top_hat" -> {
                m.box(-6.3F, -8.95F, -6.3F, 6.3F, -8.25F, 6.3F, dark);
                m.box(-4.2F, -16.2F, -4.2F, 4.2F, -8.95F, 4.2F, light, dark);
                m.box(-4.35F, -10.7F, -4.35F, 4.35F, -8.95F, 4.35F, accent);
                m.box(-4.25F, -16.35F, -4.25F, 4.25F, -16.2F, 4.25F, shade(light, -0.1F));
            }
            case "crown" -> {
                float y0 = -10.2F;
                float y1 = -7.9F;
                float r = 4.85F;
                float t = 0.8F;
                m.box(-r, y0, -r, r, y1, -r + t, light, dark);
                m.box(-r, y0, r - t, r, y1, r, light, dark);
                m.box(-r, y0, -r + t, -r + t, y1, r - t, light, dark);
                m.box(r - t, y0, -r + t, r, y1, r - t, light, dark);
                float[] along = {-r + t / 2.0F, 0.0F, r - t / 2.0F};
                for (float a : along) {
                    for (int side = 0; side < 4; side++) {
                        float x = side < 2 ? a : side == 2 ? -r + t / 2.0F : r - t / 2.0F;
                        float z = side == 0 ? -r + t / 2.0F : side == 1 ? r - t / 2.0F : a;
                        m.cube(x, y0 - 1.1F, z, 1.5F, 2.2F, 1.5F, light);
                        m.cube(x, y0 - 2.6F, z, 0.8F, 0.9F, 0.8F, light);
                    }
                }
                m.box(-0.8F, -9.6F, -r - 0.25F, 0.8F, -8.4F, -r + 0.05F, accent);
                m.box(-r - 0.25F, -9.5F, -0.6F, -r + 0.05F, -8.5F, 0.6F, 0xFF3D99F6);
                m.box(r - 0.05F, -9.5F, -0.6F, r + 0.25F, -8.5F, 0.6F, 0xFF3D99F6);
                m.box(-0.6F, -9.5F, r - 0.05F, 0.6F, -8.5F, r + 0.25F, accent);
            }
            case "cap" -> {
                m.box(-4.7F, -9.1F, -4.7F, 4.7F, -5.6F, 4.7F, light, shade(light, 0.05F));
                m.box(-3.7F, -9.7F, -3.7F, 3.7F, -9.1F, 3.7F, light);
                m.box(-4.3F, -6.0F, -9.2F, 4.3F, -5.3F, -4.7F, dark);
                m.cube(0.0F, -10.0F, 0.0F, 1.3F, 0.7F, 1.3F, accent);
                m.box(-1.1F, -8.3F, -4.9F, 1.1F, -6.4F, -4.7F, accent);
            }
            case "party" -> {
                float size = 7.4F;
                float y = -8.3F;
                for (int i = 0; i < 8; i++) {
                    float h = 1.15F;
                    int color = i % 2 == 0 ? light : dark;
                    m.cube(0.4F, y - h / 2.0F, 0.0F, size, h, size, color);
                    y -= h;
                    size -= 0.9F;
                }
                m.cube(0.4F, y - 0.9F, 0.0F, 2.2F, 2.2F, 2.2F, accent);
                // a thin elastic down to the jaw on both sides
                m.box(-4.65F, -8.0F, -0.15F, -4.5F, -0.4F, 0.15F, 0xFFEDEDF2);
                m.box(4.5F, -8.0F, -0.15F, 4.65F, -0.4F, 0.15F, 0xFFEDEDF2);
            }
            case "headphones" -> {
                int segments = 11;
                for (int i = 0; i <= segments; i++) {
                    double a = Math.PI * i / segments;
                    float x = (float) (Math.cos(a) * 5.2);
                    float y = (float) (-4.6 - Math.sin(a) * 4.9);
                    m.cube(x, y, 0.0F, 1.3F, 1.3F, 1.7F, light);
                }
                for (int s = -1; s <= 1; s += 2) {
                    float x0 = s < 0 ? -6.3F : 4.5F;
                    float x1 = s < 0 ? -4.5F : 6.3F;
                    m.box(x0, -6.4F, -2.4F, x1, -1.6F, 2.4F, dark);
                    float c0 = s < 0 ? -6.7F : 6.3F;
                    float c1 = s < 0 ? -6.3F : 6.7F;
                    m.box(c0, -5.6F, -1.7F, c1, -2.4F, 1.7F, accent);
                }
            }
            default -> {
            }
        }
    }

    // =================================================================================================================
    // Halo: a flat ring around (0, 0, 0), in the horizontal plane

    static void halo(Mesh m, Cosmetic halo) {
        int segments = 28;
        float r1 = 3.9F;
        float r2 = 5.5F;
        float half = 0.35F;
        int top = halo.accent();
        int light = halo.light();
        int dark = halo.dark();
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2 * i / segments;
            double a1 = Math.PI * 2 * (i + 1) / segments;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            // upper face (towards -y), lower face, outer and inner walls; each wound so its normal points out
            m.quad(c0 * r2, -half, s0 * r2, light, c1 * r2, -half, s1 * r2, light,
                    c1 * r1, -half, s1 * r1, mix(top, light, 0.3F), c0 * r1, -half, s0 * r1, mix(top, light, 0.3F));
            m.quad(c0 * r1, half, s0 * r1, dark, c1 * r1, half, s1 * r1, dark, c1 * r2, half, s1 * r2, dark, c0 * r2, half, s0 * r2, dark);
            m.quad(c1 * r2, -half, s1 * r2, light, c0 * r2, -half, s0 * r2, light, c0 * r2, half, s0 * r2, dark, c1 * r2, half, s1 * r2, dark);
            m.quad(c0 * r1, -half, s0 * r1, light, c1 * r1, -half, s1 * r1, light, c1 * r1, half, s1 * r1, dark, c0 * r1, half, s0 * r1, dark);
        }
    }

    /** A soft glow around the halo (translucent pass): a wider, faint ring that fades to clear at both edges. */
    static void haloGlow(Mesh m, Cosmetic halo, float strength) {
        int segments = 28;
        float[] radii = {2.6F, 4.7F, 7.4F};
        float[] alphas = {0.0F, 0.42F * strength, 0.0F};
        int color = halo.light();
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2 * i / segments;
            double a1 = Math.PI * 2 * (i + 1) / segments;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            for (int r = 0; r < 2; r++) {
                int ia = alpha(color, alphas[r]);
                int oa = alpha(color, alphas[r + 1]);
                m.quad(c0 * radii[r], 0.0F, s0 * radii[r], ia, c1 * radii[r], 0.0F, s1 * radii[r], ia,
                        c1 * radii[r + 1], 0.0F, s1 * radii[r + 1], oa, c0 * radii[r + 1], 0.0F, s0 * radii[r + 1], oa);
            }
        }
    }

    // =================================================================================================================
    // Wings (body space). spread: 0 folded along the back, 1 open; flap: radians, up positive.

    static boolean wingsTranslucent(Cosmetic wings) {
        return "frost".equals(wings.model()) || "butterfly".equals(wings.model());
    }

    /** The highest point of a hat, in head model units (y is down; the top of the head is -8). */
    static float hatTop(Cosmetic hat) {
        return switch (hat.model()) {
            case "beanie" -> -12.5F;
            case "top_hat" -> -16.4F;
            case "crown" -> -13.3F;
            case "cap" -> -10.4F;
            case "party" -> -19.5F;
            case "headphones" -> -10.2F;
            default -> -8.0F;
        };
    }

    static void wings(Mesh m, Cosmetic wings, float spread, float flap) {
        for (int side = -1; side <= 1; side += 2) {
            // The wing turns in the plane of the back: folded, it is smaller and its span hangs nearly straight down
            // the back, ending at the waist; open, it reaches out to the side, a little raised; flaps raise it
            // further. Both lean back off the body.
            float theta = Mth.lerp(spread, 1.3F, -0.28F) - flap;
            float back = Mth.lerp(spread, 0.16F, 0.38F);
            float size = Mth.lerp(spread, 0.72F, 1.0F);
            Vector3f span = new Vector3f(side * Mth.cos(theta), Mth.sin(theta), back).normalize().mul(size);
            Vector3f chord = new Vector3f(-side * Mth.sin(theta), Mth.cos(theta), 0.1F).normalize().mul(size);
            // Folded wings overlap at the spine: the left one sits a hair further back.
            Vector3f root = new Vector3f(side * Mth.lerp(spread, 0.9F, 1.4F), 2.4F, 2.6F + (side < 0 ? 0.45F * (1.0F - spread) : 0.0F));
            wing(m, wings, root, span, chord, side);
        }
    }

    private static void wing(Mesh m, Cosmetic wings, Vector3f root, Vector3f span, Vector3f chord, int side) {
        int light = wings.light();
        int dark = wings.dark();
        int accent = wings.accent();
        switch (wings.model()) {
            case "feather" -> {
                float[] outline = {0, 0, 5, -3, 10, -4.6F, 14, -4.2F, 15.6F, -2.6F, 14.6F, 0.6F, 12, 3.6F, 9, 6.6F, 5.8F, 8.6F, 2.8F, 8.4F, 0.4F, 5};
                plate(m, outline, light, dark, 15.6F, root, span, chord, 0.5F, shade(dark, 0.1F));
                // Rows of feathers over the trailing edge, a little proud of the wing.
                Vector3f out = new Vector3f(span).cross(chord).normalize().mul(0.35F * side);
                for (int i = 0; i < 6; i++) {
                    float u = 2.2F + i * 2.3F;
                    float len = 4.0F + (i < 3 ? i * 0.8F : (5 - i) * 0.6F + 2.0F);
                    float v = 4.5F + (i < 4 ? i * 0.7F : 3.0F - (i - 4) * 1.4F);
                    float[] feather = {u - 1.0F, v - len * 0.5F, u + 1.0F, v - len * 0.5F, u + 0.8F, v + len * 0.5F, u, v + len * 0.62F,
                            u - 0.8F, v + len * 0.5F};
                    plate(m, feather, mix(light, accent, 0.5F), shade(dark, 0.05F), 15.6F, new Vector3f(root).add(out), span, chord, 0.3F,
                            shade(dark, 0.15F));
                }
            }
            case "dragon" -> {
                // Fans from the root (0, 0): every corner sits at a larger angle than the last, so no triangles overlap.
                float[] outline = {0, 0, 6, -4, 14, -6.5F, 12.6F, -1.2F, 14.2F, 3.6F, 10.2F, 3.4F, 10.6F, 7.6F, 6.6F, 5.0F, 5.0F, 9.2F, 2.6F, 5.6F, 0, 6};
                plate(m, outline, light, dark, 14.5F, root, span, chord, 0.35F, shade(dark, 0.2F));
                Vector3f out = new Vector3f(span).cross(chord).normalize().mul(0.3F * side);
                Vector3f boneRoot = new Vector3f(root).add(out);
                bone(m, boneRoot, span, chord, 0, 0, 14, -6.5F, 0.9F, accent);
                bone(m, boneRoot, span, chord, 6, -4, 14.2F, 3.6F, 0.6F, accent);
                bone(m, boneRoot, span, chord, 6, -4, 10.6F, 7.6F, 0.6F, accent);
                bone(m, boneRoot, span, chord, 6, -4, 5.0F, 9.2F, 0.6F, accent);
                // a claw at the wrist
                bone(m, boneRoot, span, chord, 14, -6.5F, 15.4F, -7.6F, 0.5F, shade(accent, 0.2F));
            }
            case "butterfly" -> {
                float[] upper = {0, 0, 4.6F, -6, 10.4F, -8.4F, 14.4F, -6.4F, 13.6F, -1.6F, 8.8F, 1.2F, 3.0F, 1.6F};
                float[] lower = {0, 1.2F, 5.8F, 2.2F, 9.4F, 5.8F, 8.4F, 10.2F, 4.6F, 10.4F, 1.6F, 7.0F};
                plate(m, upper, alpha(light, 0.94F), alpha(dark, 0.94F), 14.4F, root, span, chord, 0.2F, alpha(accent, 0.9F));
                plate(m, lower, alpha(mix(light, dark, 0.35F), 0.94F), alpha(dark, 0.94F), 10.0F, root, span, chord, 0.2F,
                        alpha(accent, 0.9F));
                Vector3f out = new Vector3f(span).cross(chord).normalize().mul(0.2F * side);
                Vector3f spots = new Vector3f(root).add(out);
                dot(m, spots, span, chord, 11.6F, -5.6F, 1.1F, alpha(0xFFFFFFFF, 0.92F));
                dot(m, spots, span, chord, 9.0F, -2.2F, 0.8F, alpha(accent, 0.9F));
                dot(m, spots, span, chord, 6.8F, 7.6F, 0.9F, alpha(0xFFFFFFFF, 0.92F));
            }
            case "frost" -> {
                float[] outline = {0, 0, 4, -6, 8, -8.5F, 11, -10.5F, 11.6F, -6, 15.5F, -6.5F, 14, -2, 16.5F, 1.5F, 13, 3, 14, 7.5F, 10, 6,
                        9.5F, 10, 6, 7, 3, 9, 0.4F, 4};
                plate(m, outline, alpha(light, 0.82F), alpha(dark, 0.72F), 16.5F, root, span, chord, 0.3F, alpha(accent, 0.9F));
                Vector3f out = new Vector3f(span).cross(chord).normalize().mul(0.22F * side);
                Vector3f vein = new Vector3f(root).add(out);
                bone(m, vein, span, chord, 0, 0, 11, -10.5F, 0.35F, alpha(accent, 0.95F));
                bone(m, vein, span, chord, 1, 0.5F, 15, 6, 0.3F, alpha(accent, 0.9F));
                bone(m, vein, span, chord, 1, 1, 9, 9.4F, 0.3F, alpha(accent, 0.9F));
            }
            case "leaf" -> {
                float[][] leaves = {{0.3F, -0.4F, -0.55F, 15.0F, 4.6F}, {0.3F, 0.4F, -0.05F, 14.0F, 4.2F}, {0.2F, 1.2F, 0.5F, 11.0F, 3.8F}};
                for (int i = 0; i < leaves.length; i++) {
                    float[] l = leaves[i];
                    float angle = l[2];
                    float len = l[3];
                    float width = l[4];
                    float ca = Mth.cos(angle), sa = Mth.sin(angle);
                    float[] shape = new float[16];
                    for (int k = 0; k < 8; k++) {
                        double t = Math.PI * 2 * k / 8;
                        float lu = (float) ((1 - Math.cos(t)) * 0.5 * len);
                        float lv = (float) (Math.sin(t) * width * 0.5 * Math.sin(Math.PI * lu / len) + 0.0001);
                        shape[2 * k] = l[0] + lu * ca - lv * sa;
                        shape[2 * k + 1] = l[1] + lu * sa + lv * ca;
                    }
                    Vector3f layer = new Vector3f(span).cross(chord).normalize().mul(0.25F * i * side);
                    plate(m, shape, mix(light, dark, i * 0.2F), shade(dark, i * 0.1F), len, new Vector3f(root).add(layer), span, chord,
                            0.3F, shade(dark, 0.25F));
                    bone(m, new Vector3f(root).add(layer).add(new Vector3f(span).cross(chord).normalize().mul(0.2F * side)), span, chord,
                            l[0], l[1], l[0] + len * 0.92F * ca, l[1] + len * 0.92F * sa, 0.3F, accent);
                }
            }
            default -> {
            }
        }
    }

    /** A flat outline in the wing's plane, coloured from {@code root} at the base to {@code tip} at {@code length} out. */
    private static void plate(Mesh m, float[] outline, int rootColor, int tipColor, float length, Vector3f origin, Vector3f span,
                              Vector3f chord, float thickness, int edge) {
        int n = outline.length / 2;
        int[] colors = new int[n];
        for (int i = 0; i < n; i++) {
            colors[i] = mix(rootColor, tipColor, outline[2 * i] / length);
        }
        m.plate(outline, colors, origin, span, chord, thickness, edge);
    }

    /** A thin strip from (u0, v0) to (u1, v1) in the wing's plane. */
    private static void bone(Mesh m, Vector3f origin, Vector3f span, Vector3f chord, float u0, float v0, float u1, float v1, float width,
                             int color) {
        float du = u1 - u0, dv = v1 - v0;
        float len = (float) Math.sqrt(du * du + dv * dv);
        if (len < 1.0E-3F) {
            return;
        }
        float nu = -dv / len * width / 2.0F, nv = du / len * width / 2.0F;
        float[] strip = {u0 + nu, v0 + nv, u1 + nu * 0.4F, v1 + nv * 0.4F, u1 - nu * 0.4F, v1 - nv * 0.4F, u0 - nu, v0 - nv};
        m.plate(strip, new int[]{color, color, color, color}, origin, span, chord, 0.25F, color);
    }

    private static void dot(Mesh m, Vector3f origin, Vector3f span, Vector3f chord, float u, float v, float r, int color) {
        float[] circle = new float[16];
        for (int k = 0; k < 8; k++) {
            double t = Math.PI * 2 * k / 8;
            circle[2 * k] = u + (float) Math.cos(t) * r;
            circle[2 * k + 1] = v + (float) Math.sin(t) * r;
        }
        int[] colors = new int[8];
        java.util.Arrays.fill(colors, color);
        m.plate(circle, colors, origin, span, chord, 0.15F, 0);
    }

    // =================================================================================================================
    // Pets (their own space: feet at y = 0, facing -z)

    /**
     * The opaque part of a pet. {@code time} in seconds drives idle motion; {@code moving} 0..1 how fast it walks.
     */
    static void pet(Mesh m, Cosmetic pet, float time, float moving) {
        int light = pet.light();
        int dark = pet.dark();
        int accent = pet.accent();
        switch (pet.model()) {
            case "slime" -> {
                m.box(-2.6F, -6.6F, -2.6F, 2.6F, -1.4F, 2.6F, dark);
                m.box(-2.4F, -5.4F, -4.05F, -0.8F, -3.8F, -3.85F, BLACK);
                m.box(0.8F, -5.4F, -4.05F, 2.4F, -3.8F, -3.85F, BLACK);
                m.box(-0.6F, -2.8F, -4.05F, 0.6F, -2.2F, -3.85F, accent);
            }
            case "bee" -> {
                m.box(-2.6F, -7.2F, -3.6F, 2.6F, -2.0F, 3.6F, light, dark);
                m.box(-2.7F, -7.3F, -0.6F, 2.7F, -1.9F, 0.6F, accent);
                m.box(-2.7F, -7.3F, 1.8F, 2.7F, -1.9F, 2.8F, accent);
                m.box(-2.2F, -5.8F, -3.75F, -0.8F, -4.2F, -3.6F, BLACK);
                m.box(0.8F, -5.8F, -3.75F, 2.2F, -4.2F, -3.6F, BLACK);
                m.box(-0.3F, -4.9F, 3.6F, 0.3F, -4.3F, 4.8F, accent);
                float sway = 0.25F * Mth.sin(time * 3.0F);
                m.box(-1.6F + sway, -9.2F, -3.9F, -1.2F + sway, -7.2F, -3.5F, accent);
                m.box(1.2F + sway, -9.2F, -3.9F, 1.6F + sway, -7.2F, -3.5F, accent);
            }
            case "axolotl" -> {
                float wiggle = Mth.sin(time * (2.0F + 6.0F * moving)) * (0.4F + 0.6F * moving);
                m.box(-3.0F, -4.6F, -5.2F, 3.0F, -0.9F, -1.0F, light, dark);
                m.box(-2.1F, -3.9F, -1.0F, 2.1F, -1.1F, 5.8F, light, dark);
                m.box(-0.25F + wiggle * 0.5F, -4.2F, 5.4F, 0.25F + wiggle * 0.5F, -0.8F, 10.0F, mix(light, accent, 0.3F));
                for (int s = -1; s <= 1; s += 2) {
                    float x = s * 3.3F;
                    m.box(x - 0.35F, -5.6F, -3.4F, x + 0.35F, -4.7F, -2.6F, accent);
                    m.box(x - 0.35F, -4.4F, -3.6F, x + 0.35F, -3.6F, -2.8F, accent);
                    m.box(x - 0.35F, -3.2F, -3.4F, x + 0.35F, -2.4F, -2.6F, accent);
                    m.box(s * 2.0F - 0.5F, -1.1F, -0.4F + wiggle * s * 0.6F, s * 2.0F + 0.5F, 0.0F, 0.6F + wiggle * s * 0.6F, dark);
                    m.box(s * 2.0F - 0.5F, -1.1F, 3.6F - wiggle * s * 0.6F, s * 2.0F + 0.5F, 0.0F, 4.6F - wiggle * s * 0.6F, dark);
                }
                m.box(-2.4F, -3.4F, -5.35F, -1.4F, -2.4F, -5.2F, BLACK);
                m.box(1.4F, -3.4F, -5.35F, 2.4F, -2.4F, -5.2F, BLACK);
                m.box(-1.0F, -1.8F, -5.35F, 1.0F, -1.5F, -5.2F, shade(dark, 0.3F));
            }
            default -> {
            }
        }
    }

    /** The see-through part of a pet (the slime's jelly, the bee's wings), drawn in the translucent pass. */
    static void petTranslucent(Mesh m, Cosmetic pet, float time) {
        switch (pet.model()) {
            case "slime" -> m.box(-4.0F, -8.0F, -4.0F, 4.0F, 0.0F, 4.0F, alpha(pet.light(), 0.62F), alpha(pet.dark(), 0.7F));
            case "bee" -> {
                float flap = Mth.sin(time * 48.0F) * 0.5F;
                for (int s = -1; s <= 1; s += 2) {
                    Vector3f span = new Vector3f(s * Mth.cos(0.35F + flap), -Mth.sin(0.35F + flap), 0.0F);
                    Vector3f chord = new Vector3f(0.0F, 0.0F, 1.0F);
                    float[] wing = {0, -1.0F, 3.4F, -1.6F, 5.0F, 0.6F, 3.6F, 3.2F, 0.6F, 2.6F};
                    int[] colors = {alpha(0xFFFFFFFF, 0.75F), alpha(0xFFE8F4FF, 0.7F), alpha(0xFFE8F4FF, 0.65F), alpha(0xFFE8F4FF, 0.65F),
                            alpha(0xFFFFFFFF, 0.75F)};
                    m.plate(wing, colors, new Vector3f(s * 1.2F, -7.2F, -0.8F), span, chord, 0.1F, 0);
                }
            }
            default -> {
            }
        }
    }

    /** True for pets that fly (bob in the air instead of hopping or walking). */
    static boolean flies(Cosmetic pet) {
        return "bee".equals(pet.model());
    }
}
