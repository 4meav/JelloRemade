package com.mentalfrostbyte.jello.cosmetics;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Textures drawn in code at first use (no image files): the atlas every cosmetic model is drawn with
 * ({@link CosmeticAtlas}), and one per cape. Capes use vanilla's 64x32 cape layout at four times the
 * resolution (the cape model's UVs are fractions of the texture, so any multiple maps the same); the elytra corner is
 * filled too, so an elytra worn with a Jello cape takes its colours, as vanilla does with real capes.
 */
public final class CosmeticTextures {
    public static final Identifier ATLAS = Identifier.fromNamespaceAndPath("sigma", "dynamic/cosmetics/atlas");
    private static final int S = 4;
    private static final Map<String, Identifier> CAPES = new HashMap<>();
    private static boolean atlas;

    private CosmeticTextures() {
    }

    /** Registers the cosmetics atlas (render thread, once the texture manager exists). */
    public static Identifier atlas() {
        if (!atlas) {
            atlas = true;
            int size = CosmeticAtlas.SIZE;
            int[] pixels = CosmeticAtlas.pixels();
            NativeImage image = new NativeImage(size, size, false);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    image.setPixel(x, y, pixels[y * size + x]);
                }
            }
            Minecraft.getInstance().getTextureManager().register(ATLAS, new DynamicTexture(() -> "sigma cosmetics atlas", image));
        }
        return ATLAS;
    }

    /** The cape's texture, drawn and registered the first time. */
    public static @Nullable Identifier cape(@Nullable Cosmetic cape) {
        if (cape == null || cape.category() != CosmeticCategory.CAPES) {
            return null;
        }
        return CAPES.computeIfAbsent(cape.id(), id -> {
            Identifier location = Identifier.fromNamespaceAndPath("sigma", "dynamic/cosmetics/cape_" + id);
            Minecraft.getInstance().getTextureManager().register(location, new DynamicTexture(() -> "sigma cape " + id, drawCape(cape)));
            return location;
        });
    }

    private static NativeImage drawCape(Cosmetic cape) {
        int w = 64 * S;
        int h = 32 * S;
        NativeImage image = new NativeImage(w, h, false);
        // Everything (sides, top, the elytra corner) gets the gradient by height first.
        for (int y = 0; y < h; y++) {
            int color = mix(cape.light(), cape.dark(), y / (float) (h - 1));
            for (int x = 0; x < w; x++) {
                image.setPixel(x, y, color);
            }
        }
        face(image, cape, S, S);
        face(image, cape, 12 * S, S);
        return image;
    }

    /** One 10x16 face of the cape (40x64 here), top-left at (x0, y0). */
    private static void face(NativeImage image, Cosmetic cape, int x0, int y0) {
        int fw = 10 * S;
        int fh = 16 * S;
        long seed = cape.id().hashCode();
        for (int y = 0; y < fh; y++) {
            float v = y / (float) (fh - 1);
            for (int x = 0; x < fw; x++) {
                float u = x / (float) (fw - 1);
                int color = mix(cape.light(), cape.dark(), v);
                color = motif(cape, color, u, v, x, y, seed);
                // A soft darker rim, two texels wide, so the cape reads as a shape against the skin.
                int edge = Math.min(Math.min(x, fw - 1 - x), Math.min(y, fh - 1 - y));
                if (edge < 2) {
                    color = mix(color, 0xFF000000, edge == 0 ? 0.22F : 0.1F);
                }
                image.setPixel(x0 + x, y0 + y, color);
            }
        }
    }

    private static int motif(Cosmetic cape, int color, float u, float v, int x, int y, long seed) {
        switch (cape.id()) {
            case "jello_blue" -> {
                // A soft jelly drop in the middle.
                float dx = (u - 0.5F) / 0.26F;
                float dy = (v - 0.42F) / 0.2F;
                float r = dx * dx + dy * dy - Math.max(0.0F, -dy) * 0.35F * Math.abs(dx);
                float a = Mth.clamp((1.0F - r) * 3.0F, 0.0F, 1.0F) * 0.55F;
                return mix(color, cape.accent(), a);
            }
            case "sunset" -> {
                // A low sun and two thin bands across it.
                float dx = (u - 0.5F) / 0.32F;
                float dy = (v - 0.72F) / 0.2F;
                float sun = Mth.clamp((1.0F - (dx * dx + dy * dy)) * 4.0F, 0.0F, 1.0F);
                boolean band = Math.abs(v - 0.74F) < 0.012F || Math.abs(v - 0.8F) < 0.01F;
                return mix(color, cape.accent(), band ? sun * 0.25F : sun * 0.7F);
            }
            case "mint" -> {
                // Light diagonal stripes.
                float stripe = (u * 1.6F + v) * 5.0F;
                float s = stripe - (float) Math.floor(stripe);
                return mix(color, cape.accent(), s < 0.18F ? 0.22F : 0.0F);
            }
            case "night_sky" -> {
                // Stars, a few bright with a cross of light.
                if (star(x, y, seed, 70)) {
                    return mix(color, cape.accent(), 0.95F);
                }
                if (star(x - 1, y, seed, 300) || star(x + 1, y, seed, 300) || star(x, y - 1, seed, 300) || star(x, y + 1, seed, 300)) {
                    return mix(color, cape.accent(), 0.4F);
                }
                return star(x, y, seed, 300) ? cape.accent() : color;
            }
            case "snow" -> {
                // Small flakes, thicker towards the hem.
                return star(x, y, seed, v > 0.6F ? 45 : 90) ? mix(color, cape.accent(), 0.75F) : color;
            }
            case "ember" -> {
                // Sparks rising from the hem.
                int chance = v > 0.55F ? 40 : 160;
                return star(x, y, seed, chance) ? mix(color, cape.accent(), 0.9F) : color;
            }
            default -> {
                return color;
            }
        }
    }

    /** A sparse, stable pattern: true for about one texel in {@code oneIn}. */
    private static boolean star(int x, int y, long seed, int oneIn) {
        long h = seed * 31L + x * 73856093L ^ y * 19349663L;
        h ^= h >>> 13;
        h *= 0x5bd1e995L;
        h ^= h >>> 15;
        return Math.floorMod(h, oneIn) == 0;
    }

    static int mix(int a, int b, float t) {
        float k = Mth.clamp(t, 0.0F, 1.0F);
        int aa = a >>> 24, ar = a >> 16 & 0xFF, ag = a >> 8 & 0xFF, ab = a & 0xFF;
        int ba = b >>> 24, br = b >> 16 & 0xFF, bg = b >> 8 & 0xFF, bb = b & 0xFF;
        return Math.round(aa + (ba - aa) * k) << 24 | Math.round(ar + (br - ar) * k) << 16 | Math.round(ag + (bg - ag) * k) << 8
                | Math.round(ab + (bb - ab) * k);
    }
}
