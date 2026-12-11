package com.mentalfrostbyte.mixin.visuals;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.renderer.fog.environment.BlindnessFogEnvironment;
import net.minecraft.client.renderer.fog.environment.DarknessFogEnvironment;
import net.minecraft.client.renderer.fog.environment.MobEffectFogEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * NoRender "Blindness"/"Darkness" (old AntiBlind removed the effect client-side; on 26.x the effects drive fog, so the
 * fog environments are switched off instead).
 */
@Mixin(MobEffectFogEnvironment.class)
public abstract class MobEffectFogEnvironmentMixin {
    @ModifyReturnValue(method = "isApplicable", at = @At("RETURN"))
    private boolean sigma$noEffectFog(boolean applicable) {
        if (!applicable) {
            return false;
        }

        Object self = this;
        if (VisualsHooks.noBlindness && self instanceof BlindnessFogEnvironment) {
            return false;
        }

        return !(VisualsHooks.noDarkness && self instanceof DarknessFogEnvironment);
    }
}
