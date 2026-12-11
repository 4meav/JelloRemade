package com.mentalfrostbyte.mixin.worldrender;

import com.mentalfrostbyte.jello.module.impl.render.worldrender.EntityGlow;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips vanilla's entity outline overlay in frames where only a mask-only {@link EntityGlow} provider made entities
 * glow: their silhouettes were still drawn into the outline target, which is what the world-mode mask reads.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererEntityOutlineMixin {
    @Inject(method = "blitEntityOutline", at = @At("HEAD"), cancellable = true)
    private void sigmaWorldRender$hideMaskOnlyOutline(CallbackInfo ci) {
        if (EntityGlow.hidesVanillaOutline()) {
            ci.cancel();
        }
    }
}
