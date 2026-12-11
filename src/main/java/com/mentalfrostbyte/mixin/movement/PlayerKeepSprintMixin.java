package com.mentalfrostbyte.mixin.movement;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.player.AutoSprint;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Sprint "Keep Sprint": skips the attacker's x0.6 slowdown and sprint stop in {@code Player#causeExtraKnockback} for
 * the local player. The target's knockback is untouched (unlike {@code EventKeepSprint}, which skips the whole block).
 * Lands in src/ after contracts-v1.
 */
@Mixin(Player.class)
public abstract class PlayerKeepSprintMixin {
    @WrapWithCondition(
            method = "causeExtraKnockback",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V")
    )
    private boolean sigma$keepSpeed(Player self, Vec3 movement) {
        return !this.sigma$keepSprint();
    }

    @WrapWithCondition(
            method = "causeExtraKnockback",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;setSprinting(Z)V")
    )
    private boolean sigma$keepSprinting(Player self, boolean sprinting) {
        return !this.sigma$keepSprint();
    }

    private boolean sigma$keepSprint() {
        if ((Object) this != Minecraft.getInstance().player) {
            return false;
        }

        AutoSprint sprint = Client.getInstance().getModule(AutoSprint.class);
        return sprint != null && sprint.keepSprint();
    }
}
