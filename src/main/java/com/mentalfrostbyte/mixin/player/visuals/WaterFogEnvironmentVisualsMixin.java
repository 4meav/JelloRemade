package com.mentalfrostbyte.mixin.player.visuals;

import com.mentalfrostbyte.jello.optivisuals.ClearWater;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.WaterFogEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Visuals, Clear water: under water the fog ends further away. */
@Mixin(WaterFogEnvironment.class)
public abstract class WaterFogEnvironmentVisualsMixin {
    @Inject(method = "setupFog", at = @At("TAIL"))
    private void sigmaVisuals$clearWaterFog(FogData fog, Camera camera, ClientLevel level, float renderDistance, DeltaTracker delta,
                                            CallbackInfo ci) {
        ClearWater.fog(fog);
    }
}
