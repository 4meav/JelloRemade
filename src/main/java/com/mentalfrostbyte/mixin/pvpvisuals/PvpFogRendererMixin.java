package com.mentalfrostbyte.mixin.pvpvisuals;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.module.impl.render.pvp.FogCustomizer;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Fog Customizer: the computed fog is adjusted before it is uploaded. */
@Mixin(FogRenderer.class)
public abstract class PvpFogRendererMixin {
    @ModifyReturnValue(method = "setupFog", at = @At("RETURN"))
    private FogData sigma$pvpFog(FogData fog, Camera camera, int renderDistanceInChunks, DeltaTracker deltaTracker,
                                 float darkenWorldAmount, ClientLevel level) {
        FogCustomizer.modify(fog, camera, level);
        return fog;
    }
}
