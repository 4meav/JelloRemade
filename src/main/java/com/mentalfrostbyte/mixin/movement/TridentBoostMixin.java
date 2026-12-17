package com.mentalfrostbyte.mixin.movement;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.movement.TridentBoost;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * TridentBoost: "On land" lets the Riptide checks in {@code use} and {@code releaseUsing} pass out of water, and the
 * Riptide push in {@code releaseUsing} is scaled by "Multiplier". Local player only; the integrated server's player
 * is a different object, so singleplayer's server side is untouched.
 */
@Mixin(TridentItem.class)
public abstract class TridentBoostMixin {
    @ModifyExpressionValue(
            method = {"use", "releaseUsing"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;isInWaterOrRain()Z")
    )
    private boolean sigma$riptideOnLand(boolean inWater, @Local(argsOnly = true) Level level) {
        if (inWater || !level.isClientSide()) {
            return inWater;
        }

        TridentBoost boost = sigma$boost();
        return boost != null && boost.onLand();
    }

    @WrapOperation(
            method = "releaseUsing",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;push(DDD)V")
    )
    private void sigma$riptideStrength(Player player, double x, double y, double z, Operation<Void> original) {
        TridentBoost boost = player == Minecraft.getInstance().player ? sigma$boost() : null;
        float multiplier = boost == null ? 1.0F : boost.multiplier();
        original.call(player, x * multiplier, y * multiplier, z * multiplier);
    }

    private static TridentBoost sigma$boost() {
        return Client.getInstance() == null ? null : Client.getInstance().getModule(TridentBoost.class);
    }
}
