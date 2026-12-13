package com.mentalfrostbyte.mixin.pvpcombat;

import com.mentalfrostbyte.jello.module.impl.combat.pvp.HitColor;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hit Color: the red damage flash is rows 0-7 of the 16x16 overlay texture. Before the texture is bound, repaint those
 * rows when the wanted color changed (vanilla's color while the module is off).
 */
@Mixin(OverlayTexture.class)
public abstract class OverlayTextureMixin {
    @Shadow
    private DynamicTexture texture;

    @Unique
    private int sigma$hurtArgb = HitColor.VANILLA_ARGB;

    @Inject(method = "getTextureView", at = @At("HEAD"))
    private void sigma$recolor(CallbackInfoReturnable<GpuTextureView> cir) {
        int wanted = HitColor.overlayArgb();
        if (wanted == this.sigma$hurtArgb) {
            return;
        }
        NativeImage pixels = this.texture.getPixels();
        if (pixels == null) {
            return;
        }
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 16; x++) {
                pixels.setPixel(x, y, wanted);
            }
        }
        this.texture.upload();
        this.sigma$hurtArgb = wanted;
    }
}
