package com.mentalfrostbyte.mixin.player.visuals;

import com.mentalfrostbyte.jello.optivisuals.VisualsAnimations;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Visuals, Animated textures: particles whose chip (Redstone, Explosions or Particles) is off are never made. */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineVisualsMixin {
    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
    private void sigmaVisuals$filter(ParticleOptions options, double x, double y, double z, double xa, double ya, double za,
                                     CallbackInfoReturnable<Particle> cir) {
        if (!VisualsAnimations.particleAllowed(options)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void sigmaVisuals$filterCrumbs(Particle particle, CallbackInfo ci) {
        if (!VisualsAnimations.particleAllowed(particle)) {
            ci.cancel();
        }
    }
}
