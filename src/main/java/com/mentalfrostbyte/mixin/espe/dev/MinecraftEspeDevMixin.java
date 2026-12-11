package com.mentalfrostbyte.mixin.espe.dev;

import com.mentalfrostbyte.jello.module.impl.render.entityesp.dev.EspeDevCheck;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * TODO(release-remove): drives the in-game ESPE module check (lane ESPE). Inert unless {@code SIGMA_ESPE_TEST} is set.
 */
@Mixin(Minecraft.class)
abstract class MinecraftEspeDevMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void sigmaEspe$devCheckTick(CallbackInfo ci) {
        EspeDevCheck.tick((Minecraft) (Object) this);
    }
}
