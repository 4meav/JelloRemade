package com.mentalfrostbyte.mixin.movement.dev;

import com.mentalfrostbyte.jello.module.impl.movement.dev.M2DevCheck;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Development-only: drives the in-game M2 module check (temporary, lane M2; TODO(release-remove)). Inert unless
 * {@code SIGMA_M2_TEST} is set.
 */
@Mixin(Minecraft.class)
abstract class MinecraftM2DevMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void sigmaMovement$m2DevCheckTick(CallbackInfo ci) {
        M2DevCheck.tick((Minecraft) (Object) this);
    }
}
