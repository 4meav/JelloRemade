package com.mentalfrostbyte.mixin.w2dev.mixin;

import com.mentalfrostbyte.mixin.w2dev.W2DevHarness;
import com.mentalfrostbyte.mixin.w2dev.W2Perf;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** TODO(release-remove): lane W2's dev harness hook; does nothing unless SIGMA_W2_TEST is set. */
@Mixin(Minecraft.class)
abstract class MinecraftW2DevMixin {
    @Inject(method = "runTick", at = @At("HEAD"))
    private void sigma$w2DevFrame(boolean advanceGameTime, CallbackInfo ci) {
        W2Perf.frame();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void sigma$w2DevTick(CallbackInfo ci) {
        W2DevHarness.tick((Minecraft) (Object) this);
    }
}
