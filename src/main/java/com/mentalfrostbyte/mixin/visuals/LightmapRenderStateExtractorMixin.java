package com.mentalfrostbyte.mixin.visuals;

import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fullbright and NoRender "Darkness". 26.x validates gamma to 0..1, so the old {@code gamma = 999} cannot work. The
 * lightmap shader computes {@code max(ambient, nightVisionColor * nightVisionFactor)} before adding sky and block
 * light, so a full-strength white night vision lights every cell fully, with no potion effect on the player.
 */
@Mixin(LightmapRenderStateExtractor.class)
public abstract class LightmapRenderStateExtractorMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(method = "extract", at = @At("TAIL"))
    private void sigma$fullbright(LightmapRenderState renderState, float partialTicks, CallbackInfo ci) {
        if (VisualsHooks.noDarkness) {
            renderState.darknessEffectScale = 0.0F;
            renderState.brightness = this.minecraft.options.gamma().get().floatValue();
        }

        if (VisualsHooks.fullbright) {
            renderState.nightVisionEffectIntensity = 1.0F;
            renderState.nightVisionColor = LightmapRenderStateExtractor.WHITE;
        }
    }
}
