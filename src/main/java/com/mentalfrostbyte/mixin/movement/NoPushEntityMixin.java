package com.mentalfrostbyte.mixin.movement;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.movement.NoPush;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * NoPush "Entities": the local player is not pushable, so {@code Entity#push(Entity)} leaves it in place and other
 * entities' push checks skip it.
 */
@Mixin(LivingEntity.class)
public abstract class NoPushEntityMixin {
    @ModifyReturnValue(method = "isPushable", at = @At("RETURN"))
    private boolean sigma$noPush(boolean pushable) {
        if (!pushable || (Object) this != Minecraft.getInstance().player) {
            return pushable;
        }

        NoPush noPush = Client.getInstance().getModule(NoPush.class);
        return noPush == null || !noPush.entities();
    }
}
