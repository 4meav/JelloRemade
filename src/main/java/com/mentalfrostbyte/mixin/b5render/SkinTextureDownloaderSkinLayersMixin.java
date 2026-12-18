package com.mentalfrostbyte.mixin.b5render;

import com.mentalfrostbyte.jello.module.impl.render.b5.SkinLayerMesh;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import net.minecraft.core.ClientAsset;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/**
 * Since 26.4.1 a downloaded skin keeps no pixels once it is on the GPU, so Skin Layers 3D copies them here, after the
 * legacy-skin fix-up and before the upload.
 */
@Mixin(SkinTextureDownloader.class)
public abstract class SkinTextureDownloaderSkinLayersMixin {
    @Inject(method = "registerTextureInManager", at = @At("HEAD"))
    private void jello$keepSkinPixels(ClientAsset.Texture texture, NativeImage image,
                                      CallbackInfoReturnable<CompletableFuture<ClientAsset.Texture>> cir) {
        SkinLayerMesh.offer(texture.texturePath(), image);
    }
}
