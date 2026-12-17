package com.mentalfrostbyte.mixin.j6render;

import com.mentalfrostbyte.jello.module.impl.render.j6.TrueSight;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * TrueSight: invisible entities are not invisible to the local player, so the renderer draws them see-through (as an
 * invisible teammate). Only asks for the local viewer, so the integrated server's checks are untouched.
 */
@Mixin(Entity.class)
abstract class EntityTrueSightMixin {
    @Inject(method = "isInvisibleTo", at = @At("HEAD"), cancellable = true)
    private void sigmaJ6$trueSight(Player player, CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (player instanceof LocalPlayer && self != player && TrueSight.reveals(self)) {
            cir.setReturnValue(false);
        }
    }
}
