package com.mentalfrostbyte.mixin.legitmods;

import com.mentalfrostbyte.jello.module.impl.render.legit.MobSize;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mob Size: scales the render state's {@code scale} (and the name tag's height with it) once vanilla has filled it in.
 * Only the render state changes; the entity, its bounding box and the hitbox overlay are untouched.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LegitLivingEntityRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At("TAIL"))
    private void sigmaLegit$mobSize(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
        MobSize module = MobSize.active;
        if (module != null && module.isEnabled()) {
            module.apply(entity, state);
        }
    }
}
