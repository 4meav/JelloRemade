package com.mentalfrostbyte.mixin.pvpvisuals;

import com.mentalfrostbyte.jello.module.impl.render.pvp.ParticleChanger;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Particle Changer "Hide ...": the chosen particle types are never created. */
@Mixin(ParticleEngine.class)
public abstract class PvpParticleEngineMixin {
    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
    private void sigma$pvpHide(ParticleOptions options, double x, double y, double z, double xa, double ya, double za,
                               CallbackInfoReturnable<Particle> cir) {
        ParticleChanger module = ParticleChanger.active;
        if (module != null && module.isEnabled() && module.hides(options)) {
            cir.setReturnValue(null);
        }
    }
}
