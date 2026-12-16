package com.mentalfrostbyte.mixin.j6render;

import com.mentalfrostbyte.jello.module.impl.render.j6.Ambience;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ambience "End sky": the Overworld's sky is drawn as the End's. */
@Mixin(SkyRenderer.class)
abstract class SkyRendererAmbienceMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void sigmaJ6$endSky(ClientLevel level, float partialTicks, Camera camera, SkyRenderState state, CallbackInfo ci) {
        if (state.skybox == DimensionType.Skybox.OVERWORLD && Ambience.endSky()) {
            state.skybox = DimensionType.Skybox.END;
            state.endFlashIntensity = 0.0F;
        }
    }
}
