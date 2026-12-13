package com.mentalfrostbyte.mixin.pvpvisuals;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.render.pvp.ParticleChanger;
import net.minecraft.client.particle.CritParticle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Particle Changer "Recolor": the quad color of crit, sharpness and damage-indicator particles (all
 * {@link CritParticle}s) is the chosen tint, scaled by the particle's own brightness, at draw time. Vanilla fades
 * these particles' green and blue as they age, which would otherwise pull the tint towards red.
 */
@Mixin(SingleQuadParticle.class)
public abstract class PvpSingleQuadParticleMixin {
    @WrapOperation(
        method = "extractRotatedQuad(Lnet/minecraft/client/renderer/state/level/QuadParticleRenderState;Lorg/joml/Quaternionf;FFFF)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;colorFromFloat(FFFF)I")
    )
    private int sigma$pvpTint(float alpha, float red, float green, float blue, Operation<Integer> original) {
        Object self = this;
        ParticleChanger module = ParticleChanger.active;
        if (module != null && self instanceof CritParticle && module.isEnabled()) {
            int tint = module.tint();
            if (tint != 0) {
                float brightness = Math.max(red, Math.max(green, blue));
                return ARGB.colorFromFloat(alpha, (tint >> 16 & 0xFF) / 255.0F * brightness,
                        (tint >> 8 & 0xFF) / 255.0F * brightness, (tint & 0xFF) / 255.0F * brightness);
            }
        }

        return original.call(alpha, red, green, blue);
    }
}
