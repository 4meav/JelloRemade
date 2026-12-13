package com.mentalfrostbyte.mixin.pvptweaks;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.BetterSounds;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.TweakHooks;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * BetterSounds: scales the volume {@code SoundEngine} works out when a sound starts and every time it is updated
 * (ticking sounds, a category slider moving). The factor is at most 1, so nothing gets louder than vanilla.
 */
@Mixin(SoundEngine.class)
public abstract class SoundEngineVolumeMixin {
    @WrapOperation(
        method = "play",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundEngine;calculateVolume(FLnet/minecraft/sounds/SoundSource;)F")
    )
    private float sigmaTweaks$playVolume(SoundEngine engine, float volume, SoundSource source, Operation<Float> original, @Local(argsOnly = true) SoundInstance instance) {
        float result = original.call(engine, volume, source);
        BetterSounds module = TweakHooks.sounds();
        return module == null ? result : result * module.factor(instance);
    }

    @ModifyReturnValue(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("RETURN"))
    private float sigmaTweaks$instanceVolume(float volume, SoundInstance instance) {
        BetterSounds module = TweakHooks.sounds();
        return module == null ? volume : volume * module.factor(instance);
    }
}
