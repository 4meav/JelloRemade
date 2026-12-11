package com.mentalfrostbyte.mixin.player;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.player.FakePlayerEntity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** FakePlayer: your melee hit on the copy deals the damage vanilla computed for it, client-side (lane M3). */
@Mixin(Player.class)
public class PlayerFakePlayerAttackMixin {
    @WrapOperation(method = "attack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;hurtOrSimulate(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean sigmaPlayer$hurtFakePlayer(Entity target, DamageSource source, float damage, Operation<Boolean> original) {
        return target instanceof FakePlayerEntity fake ? fake.hurtBy((Player) (Object) this, source, damage) : original.call(target, source, damage);
    }
}
