package com.mentalfrostbyte.mixin.j6render;

import com.mentalfrostbyte.jello.module.impl.render.j6.Ambience;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeProbe;
import net.minecraft.world.attribute.EnvironmentAttributes;
import org.joml.Vector3fc;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ambience: the sky and cloud colours the camera's probe reports. The sky disc, the horizon fog and the clouds all read
 * them from here, so they stay in step.
 */
@Mixin(EnvironmentAttributeProbe.class)
abstract class EnvironmentAttributeProbeAmbienceMixin {
    @Inject(method = "getValue", at = @At("RETURN"), cancellable = true)
    private void sigmaJ6$ambience(EnvironmentAttribute<?> attribute, float partialTicks, CallbackInfoReturnable<Object> cir) {
        if (attribute == EnvironmentAttributes.SKY_COLOR && cir.getReturnValue() instanceof Vector3fc vanilla) {
            Vector3fc sky = Ambience.skyColor(vanilla);
            if (sky != null) {
                cir.setReturnValue(sky);
            }
        } else if (attribute == EnvironmentAttributes.CLOUD_COLOR && cir.getReturnValue() instanceof Vector4fc vanilla) {
            Vector4fc clouds = Ambience.cloudColor(vanilla);
            if (clouds != null) {
                cir.setReturnValue(clouds);
            }
        }
    }
}
