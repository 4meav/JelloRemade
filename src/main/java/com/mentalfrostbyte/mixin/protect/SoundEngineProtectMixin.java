package com.mentalfrostbyte.mixin.protect;

import com.mentalfrostbyte.jello.module.impl.misc.protect.SoundBlocker;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** SoundBlocker: every sound, delayed and ticking ones included, starts through {@code SoundEngine.play}. */
@Mixin(SoundEngine.class)
abstract class SoundEngineProtectMixin {
    @Inject(method = "play", at = @At("HEAD"), cancellable = true)
    private void sigmaProtect$blockSound(SoundInstance instance, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        if (SoundBlocker.shouldBlock(instance)) {
            cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
        }
    }
}
