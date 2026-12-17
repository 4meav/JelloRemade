package com.mentalfrostbyte.mixin.movement;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.movement.NoPush;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * NoPush "Liquids": flowing water and lava do not push the local player ({@code Player#isPushedByFluid}).
 */
@Mixin(Player.class)
public abstract class NoPushFluidMixin {
    @ModifyReturnValue(method = "isPushedByFluid", at = @At("RETURN"))
    private boolean sigma$noFluidPush(boolean pushed) {
        if (!pushed || (Object) this != Minecraft.getInstance().player) {
            return pushed;
        }

        NoPush noPush = Client.getInstance().getModule(NoPush.class);
        return noPush == null || !noPush.liquids();
    }
}
