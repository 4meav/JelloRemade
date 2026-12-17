package com.mentalfrostbyte.mixin.movement;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.movement.NoPose;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * NoPose: the local player's desired pose is standing instead of swimming. {@code updatePlayerPose} still falls back
 * to crouching or crawling when standing does not fit.
 */
@Mixin(Player.class)
public abstract class NoPoseMixin {
    @ModifyReturnValue(method = "getDesiredPose", at = @At("RETURN"))
    private Pose sigma$noSwimPose(Pose pose) {
        if (pose != Pose.SWIMMING || (Object) this != Minecraft.getInstance().player) {
            return pose;
        }

        NoPose noPose = Client.getInstance().getModule(NoPose.class);
        return noPose != null && noPose.isEnabled() ? Pose.STANDING : pose;
    }
}
