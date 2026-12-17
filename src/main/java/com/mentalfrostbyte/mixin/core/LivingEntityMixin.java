package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalDoubleRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventJump;
import com.mentalfrostbyte.jello.hooks.ViaGates;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.sdhq.eventBus.EventBus;

/**
 * E10 {@link EventJump} in {@code jumpFromGround}, for the local player only (the old hook fired for every living
 * entity, server copies included). The event's x/z replace the horizontal motion the jump starts from, its y takes
 * part in vanilla's {@code max(jumpPower, y)}, and its yaw sets the sprint-jump boost direction. Cancel is ignored,
 * as before.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {

    @Inject(method = "jumpFromGround", at = @At("HEAD"))
    private void sigma$jump(CallbackInfo ci, @Share("jump") LocalRef<EventJump> jump, @Share("jumpY") LocalDoubleRef initialY) {
        if ((Object) this instanceof LocalPlayer player) {
            EventJump event = new EventJump(player.getDeltaMovement(), player.getYRot());
            initialY.set(event.getY());
            EventBus.call(event);
            jump.set(event);
        }
    }

    /**
     * VIA A7: on 1.21 and older ViaFabricPlus redirects this {@code Math.max(jumpPower, y)} to {@code jumpPower},
     * dropping the event's y; a y a listener changed takes part again ({@code ViaGates.jumpY}). Native and Jello Legit:
     * unchanged.
     * Not behaviour-tested on an old server.
     */
    @ModifyExpressionValue(method = "jumpFromGround", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(DD)D"))
    private double sigma$jumpYUnderVia(double value, @Share("jump") LocalRef<EventJump> jump, @Share("jumpY") LocalDoubleRef initialY) {
        EventJump event = jump.get();
        return event == null ? value : ViaGates.jumpY(ViaCompat.emulatedVersion(), ViaGates.legit(), value, event.getY(), initialY.get());
    }

    @ModifyExpressionValue(method = "jumpFromGround", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getDeltaMovement()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 sigma$jumpMotion(Vec3 original, @Share("jump") LocalRef<EventJump> jump) {
        EventJump event = jump.get();
        return event != null ? new Vec3(event.getX(), event.getY(), event.getZ()) : original;
    }

    @ModifyExpressionValue(method = "jumpFromGround", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getYRot()F"))
    private float sigma$jumpYaw(float original, @Share("jump") LocalRef<EventJump> jump) {
        EventJump event = jump.get();
        return event != null ? event.getYaw() : original;
    }
}
