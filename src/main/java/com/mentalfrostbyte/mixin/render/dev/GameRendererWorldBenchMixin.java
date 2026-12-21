package com.mentalfrostbyte.mixin.render.dev;

import com.mentalfrostbyte.jello.module.impl.render.dev.WorldBench;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Development only (TODO(release-remove)): times {@code renderLevel} for the world-render bench ({@link WorldBench}). */
@Mixin(GameRenderer.class)
abstract class GameRendererWorldBenchMixin {
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void sigma$worldBenchLevelStart(CallbackInfo ci) {
        if (WorldBench.ENABLED) {
            WorldBench.levelStart();
        }
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void sigma$worldBenchLevelEnd(CallbackInfo ci) {
        if (WorldBench.ENABLED) {
            WorldBench.levelEnd();
        }
    }
}
