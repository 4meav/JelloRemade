package com.mentalfrostbyte.mixin.j6render;

import com.mentalfrostbyte.jello.module.impl.misc.protect.SoundBlocker;
import com.mentalfrostbyte.jello.module.impl.render.j6.SoundESP;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * SoundESP: every sound the game plays (delayed and ticking ones included) goes through {@code SoundEngine.play}.
 * Taken before the engine checks the volume, so the markers work with the sound muted; SoundBlocker's blocked sounds
 * are left out.
 */
@Mixin(SoundEngine.class)
abstract class SoundEngineSoundEspMixin {
    @Inject(method = "play", at = @At("HEAD"))
    private void sigmaJ6$heard(SoundInstance instance, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        if (!SoundBlocker.shouldBlock(instance)) {
            SoundESP.heard(instance);
        }
    }
}
