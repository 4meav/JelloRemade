package com.mentalfrostbyte.mixin.render.dev;

import com.mentalfrostbyte.jello.module.impl.render.dev.WorldBench;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Development only (TODO(release-remove)): drives the world-render bench ({@link WorldBench}); inert without its env. */
@Mixin(Minecraft.class)
abstract class MinecraftWorldBenchMixin {
    @Inject(method = "runTick", at = @At("HEAD"))
    private void sigma$worldBenchFrame(boolean advanceGameTime, CallbackInfo ci) {
        if (WorldBench.ENABLED) {
            WorldBench.frame();
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void sigma$worldBenchTick(CallbackInfo ci) {
        if (WorldBench.ENABLED) {
            WorldBench.tick((Minecraft) (Object) this);
        }
    }
}
