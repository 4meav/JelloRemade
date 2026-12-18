package com.mentalfrostbyte.mixin.b5extra;

import com.mentalfrostbyte.jello.module.impl.render.EntityCulling;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** EntityCulling: a level extraction starts (the main camera's, or RearView's), before any entity is checked. */
@Mixin(LevelExtractor.class)
public abstract class LevelExtractorCullingMixin {
    @Inject(method = "extract", at = @At("HEAD"))
    private void sigmaB5extra$beginFrame(DeltaTracker deltaTracker, Camera camera, float worldPartialTicks, CallbackInfo ci) {
        EntityCulling.beginFrame(camera);
    }
}
