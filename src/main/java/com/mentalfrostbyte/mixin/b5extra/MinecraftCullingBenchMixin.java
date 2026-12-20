package com.mentalfrostbyte.mixin.b5extra;

import com.mentalfrostbyte.jello.module.impl.render.culling.dev.CullingBench;
import com.mentalfrostbyte.jello.module.impl.render.culling.dev.UndergroundCheck;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Development only (TODO(release-remove)): drives EntityCulling's frame-time bench ({@link CullingBench}) and the
 * Freecam and XRay check ({@link UndergroundCheck}). Inert unless {@code SIGMA_B5X_TEST} is set.
 */
@Mixin(Minecraft.class)
abstract class MinecraftCullingBenchMixin {
    @Inject(method = "runTick", at = @At("HEAD"))
    private void sigmaB5extra$benchFrame(boolean advanceGameTime, CallbackInfo ci) {
        CullingBench.frame();
        UndergroundCheck.frame();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void sigmaB5extra$benchTick(CallbackInfo ci) {
        CullingBench.tick((Minecraft) (Object) this);
        UndergroundCheck.tick((Minecraft) (Object) this);
    }
}
