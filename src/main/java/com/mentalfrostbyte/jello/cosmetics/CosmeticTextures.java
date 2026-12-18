package com.mentalfrostbyte.jello.cosmetics;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Textures drawn in code at first use (no image files): the atlas every cosmetic model is drawn with
 * ({@link CosmeticAtlas}), and one per cape. Capes are painted by {@link CapePainter}.
 */
public final class CosmeticTextures {
    public static final Identifier ATLAS = Identifier.fromNamespaceAndPath("sigma", "dynamic/cosmetics/atlas");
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
        int[] pixels = CapePainter.paint(cape);
        NativeImage image = new NativeImage(CapePainter.W, CapePainter.H, false);
        for (int y = 0; y < CapePainter.H; y++) {
            for (int x = 0; x < CapePainter.W; x++) {
                image.setPixel(x, y, pixels[y * CapePainter.W + x]);
            }
        }
        return image;
    }

    static int mix(int a, int b, float t) {
        return CosmeticAtlas.mix(a, b, t);
    }
}
