package com.mentalfrostbyte.mixin.player.wave;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mentalfrostbyte.jello.module.impl.player.PotionSaver;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Module wave, player lane. PotionSaver: the local player's effect timers stop counting down on the client. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityWaveMixin {
    @WrapWithCondition(method = "tickEffects", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/effect/MobEffectInstance;tickClient()V"))
    private boolean sigmaPlayer$potionSaver(MobEffectInstance effect) {
        return !PotionSaver.freezes((LivingEntity) (Object) this);
    }
}
