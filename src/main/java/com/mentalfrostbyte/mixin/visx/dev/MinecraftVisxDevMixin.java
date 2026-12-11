package com.mentalfrostbyte.mixin.visx.dev;

import com.mentalfrostbyte.jello.module.impl.render.visx.dev.VisxDevCheck;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * TODO(release-remove): drives the in-game VISX module check. Inert unless {@code SIGMA_VISX_TEST} is set.
 */
@Mixin(Minecraft.class)
abstract class MinecraftVisxDevMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void sigmaVisx$devCheckTick(CallbackInfo ci) {
        VisxDevCheck.tick((Minecraft) (Object) this);
    }
}
