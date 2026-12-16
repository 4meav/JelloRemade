package com.mentalfrostbyte.mixin.legitmods;

import com.mentalfrostbyte.jello.module.impl.render.pvp.ParticleChanger;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Particle Changer's multiplier: vanilla starts every crit and magic-crit burst with the two-argument
 * {@code createTrackingEmitter} ({@code LocalPlayer.crit}, {@code LocalPlayer.magicCrit}). The module adds copies, or
 * drops a server copy of a hit its "Always" options already showed. Totems use the three-argument form and are left
 * alone.
 */
@Mixin(ParticleEngine.class)
public abstract class LegitParticleEngineMixin {
    @Inject(method = "createTrackingEmitter(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/particles/ParticleOptions;)V",
            at = @At("HEAD"), cancellable = true)
    private void sigmaLegit$multiply(Entity entity, ParticleOptions particle, CallbackInfo ci) {
        ParticleChanger module = ParticleChanger.active;
        if (module != null && module.isEnabled() && module.onVanillaBurst(entity, particle)) {
            ci.cancel();
        }
    }
}
