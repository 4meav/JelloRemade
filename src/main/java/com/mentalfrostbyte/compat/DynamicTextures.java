package com.mentalfrostbyte.compat;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Minecraft 26.3's {@code textureManager.register(id, new DynamicTexture(label, image))} for 26.4.1, which has no
 * DynamicTexture: the image goes to a new texture (repeat, nearest, as DynamicTexture's) registered under {@code id}.
 * The texture manager does not free such textures when they are released, so {@link #release} does; use it instead of
 * {@code TextureManager.release}. Render thread only.
 */
public final class DynamicTextures {
    private static final Map<Identifier, TextureResources> OWNED = new HashMap<>();

    private DynamicTextures() {
    }

    /** Uploads {@code image} under {@code id}, replacing (and freeing) a texture registered here before. Closes the image. */
    public static TextureHandle register(Identifier id, Supplier<String> label, NativeImage image) {
        TextureResources resources;
        try (image) {
            resources = TextureResources.from2dImage(label, image);
        }
        Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(resources));
        TextureResources old = OWNED.put(id, resources);
        if (old != null) {
            old.close();
        }
        return resources;
    }

    /** {@code TextureManager.release(id)}, freeing the texture too when it was registered here. */
    public static void release(Identifier id) {
        Minecraft.getInstance().getTextureManager().release(id);
        TextureResources old = OWNED.remove(id);
        if (old != null) {
            old.close();
        }
    }
}
