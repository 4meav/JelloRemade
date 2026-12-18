package com.mentalfrostbyte.jello.cosmetics;

import org.joml.Vector3f;

/**
 * The cosmetics' shapes, drawn in model pixels (y down, the face towards -z), all from {@link Cosmetic}'s colours.
 * Hats are in head space (the head cube is x -4..4, y -8..0, z -4..4), and
 * pets around their own feet. The wings are {@link WingRig}, the halos {@link HaloModel}.
 */
final class CosmeticModels {
    private static final int BLACK = 0xFF1B1B20;

    private CosmeticModels() {
    }

    static int mix(int a, int b, float t) {
        return CosmeticAtlas.mix(a, b, t);
    }

    static int shade(int color, float k) {
        return mix(color, 0xFF000000, k);
    }

    static int alpha(int color, float a) {
        return Math.round(CosmeticAtlas.clamp(a, 0.0F, 1.0F) * 255.0F) << 24 | color & 0xFFFFFF;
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
                float sway = 0.25F * (float) Math.sin(time * 3.0F);
                m.box(-1.6F + sway, -9.2F, -3.9F, -1.2F + sway, -7.2F, -3.5F, accent);
                m.box(1.2F + sway, -9.2F, -3.9F, 1.6F + sway, -7.2F, -3.5F, accent);
            }
            case "axolotl" -> {
                float wiggle = (float) Math.sin(time * (2.0F + 6.0F * moving)) * (0.4F + 0.6F * moving);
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
                float flap = (float) Math.sin(time * 48.0F) * 0.5F;
                for (int s = -1; s <= 1; s += 2) {
                    Vector3f span = new Vector3f(s * (float) Math.cos(0.35F + flap), -(float) Math.sin(0.35F + flap), 0.0F);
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
