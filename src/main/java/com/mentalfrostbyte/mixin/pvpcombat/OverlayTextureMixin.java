package com.mentalfrostbyte.mixin.pvpcombat;

import com.mentalfrostbyte.jello.module.impl.combat.pvp.HitColor;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hit Color: the red damage flash is rows 0-7 of the 16x16 overlay texture. Minecraft 26.4.1 keeps only a view of that
 * texture and closes the texture itself, so it can no longer be repainted; while the wanted color is not vanilla's,
 * {@code getTextureView} hands out a copy of it with those rows in the wanted color instead.
 */
@Mixin(OverlayTexture.class)
public abstract class OverlayTextureMixin {
    @Unique
    private @Nullable GpuTexture sigma$texture;

    @Unique
    private @Nullable GpuTextureView sigma$view;

    @Unique
    private int sigma$hurtArgb;

    @Inject(method = "getTextureView", at = @At("HEAD"), cancellable = true)
    private void sigma$recolor(CallbackInfoReturnable<GpuTextureView> cir) {
        int wanted = HitColor.overlayArgb();
        if (wanted == HitColor.VANILLA_ARGB) {
            return;
        }
        GpuDevice device = RenderSystem.getDevice();
        if (this.sigma$view == null) {
            this.sigma$texture = device.createTexture(() -> "Sigma Hit Color overlay",
                    GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, 16, 16, 1, 1);
            this.sigma$view = device.createTextureView(this.sigma$texture);
            this.sigma$hurtArgb = ~wanted;
        }
        if (wanted != this.sigma$hurtArgb) {
            try (NativeImage pixels = new NativeImage(16, 16, false)) {
                for (int y = 0; y < 16; y++) {
                    for (int x = 0; x < 16; x++) {
                        // rows 8-15 as vanilla paints them (the white flash)
                        pixels.setPixel(x, y, y < 8 ? wanted : ARGB.white((int) ((1.0F - x / 15.0F * 0.75F) * 255.0F)));
                    }
                }
                pixels.writeToGpuTexture(device.createCommandEncoder(), this.sigma$texture);
            }
            this.sigma$hurtArgb = wanted;
        }
        cir.setReturnValue(this.sigma$view);
    }

    @Inject(method = "close", at = @At("TAIL"))
    private void sigma$close(CallbackInfo ci) {
        if (this.sigma$view != null) {
            this.sigma$view.close();
            this.sigma$texture.close();
            this.sigma$view = null;
            this.sigma$texture = null;
        }
    }
}
