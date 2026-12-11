package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mentalfrostbyte.jello.event.impl.player.EventKeepSprint;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventSafeWalk;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import team.sdhq.eventBus.EventBus;

/**
 * E13 {@link EventSafeWalk} around {@code Player#maybeBackOffFromEdge}, for the local player only (the old hook also
 * fired for the singleplayer server's players). Pre ({@code onEdge=true}) fires on entry. Post ({@code onEdge=false})
 * fires on every exit, before {@code move} runs {@code collide}, so a step height set there applies to this move.
 * <p>
 * {@link EventSafeWalk.Situation#SAFE} forces the edge back-off, as before: the flying, upward-motion, mover-type,
 * sneaking and on-ground checks all pass. {@code setSafe(false)} does not turn off vanilla sneak safe-walk.
 */
@Mixin(Player.class)
public abstract class PlayerMixin {
    @Unique
    private boolean sigma$forceSafeWalk;

    @WrapMethod(method = "maybeBackOffFromEdge")
    private Vec3 sigma$safeWalk(Vec3 delta, MoverType moverType, Operation<Vec3> original) {
        if (!((Object) this instanceof LocalPlayer)) {
            return original.call(delta, moverType);
        }

        EventSafeWalk pre = new EventSafeWalk(true);
        EventBus.call(pre);
        boolean previous = this.sigma$forceSafeWalk;
        this.sigma$forceSafeWalk = pre.getSituation() == EventSafeWalk.Situation.SAFE;
        Vec3 result;
        try {
            result = original.call(delta, moverType);
        } finally {
            this.sigma$forceSafeWalk = previous;
        }

        EventBus.call(new EventSafeWalk(false));
        return result;
    }

    @ModifyExpressionValue(method = "maybeBackOffFromEdge", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/player/Abilities;flying:Z", opcode = Opcodes.GETFIELD))
    private boolean sigma$safeWhileFlying(boolean flying) {
        return flying && !this.sigma$forceSafeWalk;
    }

    /** Only the first read of {@code delta.y}, the "not moving up" check; the returned vector keeps the real y. */
    @ModifyExpressionValue(method = "maybeBackOffFromEdge", at = @At(value = "FIELD", target = "Lnet/minecraft/world/phys/Vec3;y:D", opcode = Opcodes.GETFIELD, ordinal = 0))
    private double sigma$safeWhileRising(double y) {
        return this.sigma$forceSafeWalk ? 0.0 : y;
    }

    /** {@code moverType == SELF} holds for any mover type. */
    @ModifyExpressionValue(method = "maybeBackOffFromEdge", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/MoverType;SELF:Lnet/minecraft/world/entity/MoverType;", opcode = Opcodes.GETSTATIC))
    private MoverType sigma$safeForAnyMover(MoverType self, @Local(argsOnly = true) MoverType moverType) {
        return this.sigma$forceSafeWalk ? moverType : self;
    }

    @ModifyExpressionValue(method = "maybeBackOffFromEdge", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;isStayingOnGroundSurface()Z"))
    private boolean sigma$safeWithoutSneaking(boolean sneaking) {
        return sneaking || this.sigma$forceSafeWalk;
    }

    @ModifyExpressionValue(method = "maybeBackOffFromEdge", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;isAboveGround(F)Z"))
    private boolean sigma$safeInAir(boolean aboveGround) {
        return aboveGround || this.sigma$forceSafeWalk;
    }

    /**
     * E25 {@link EventKeepSprint}: after a hit lands in {@code attack}, for the local player. {@code greater} starts as
     * "this hit knocks back"; cancel or {@code greater = false} skips the knockback block (target knockback, own x0.6
     * slowdown, sprint stop).
     */
    @WrapOperation(method = "attack", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;causeExtraKnockback(Lnet/minecraft/world/entity/Entity;FLnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/damagesource/DamageSource;FZ)V"))
    private void sigma$keepSprint(Player self, Entity target, float knockback, Vec3 oldMovement, DamageSource source, float damage,
                                  boolean fromEffect, Operation<Void> original) {
        if (self == Minecraft.getInstance().player && EventBus.hasListeners(EventKeepSprint.class)) {
            EventKeepSprint event = new EventKeepSprint(knockback > 0.0F);
            EventBus.call(event);
            if (event.isCancelled() || !event.greater) {
                return;
            }
        }

        original.call(self, target, knockback, oldMovement, source, damage, fromEffect);
    }
}
