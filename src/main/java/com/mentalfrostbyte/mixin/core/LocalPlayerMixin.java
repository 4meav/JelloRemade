package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventPushBlock;
import com.mentalfrostbyte.jello.event.impl.player.EventSprint;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.action.EventUpdatePlayerActionState;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventSlowDown;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.sdhq.eventBus.EventBus;

/**
 * Local-player events. Old sites: {@code ClientPlayerEntity#tick}, {@code #onUpdateWalkingPlayer}, {@code #move},
 * {@code #livingTick}, {@code #updateEntityActionState}.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    /** Set when {@link EventUpdate} was cancelled: the position packets of that tick are skipped too, as before. */
    @Unique
    private boolean sigma$skipSendChanges;
    /** {@link EventSlowDown} of this tick: fired, cancelled, multiplier. */
    @Unique
    private boolean sigma$slowDownFired;
    @Unique
    private boolean sigma$noSlow;
    @Unique
    private float sigma$slowDown;
    /** {@link EventSprint} of this tick was cancelled. */
    @Unique
    private boolean sigma$sprintBlocked;

    @Shadow
    private float itemUseSpeedMultiplier() {
        throw new AssertionError();
    }

    @Unique
    private LocalPlayer sigma$self() {
        return (LocalPlayer) (Object) this;
    }

    // ---- E04 EventUpdate: tick() HEAD. Cancel skips the tick and this tick's position packets. ----

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void sigma$update(CallbackInfo ci) {
        EventUpdate event = new EventUpdate();
        EventBus.call(event);
        this.sigma$skipSendChanges = event.isCancelled();
        if (event.isCancelled()) {
            ci.cancel();
        }
    }

    @Inject(method = "sendChanges", at = @At("HEAD"), cancellable = true)
    private void sigma$skipCancelledTick(CallbackInfo ci) {
        if (this.sigma$skipSendChanges) {
            this.sigma$skipSendChanges = false;
            ci.cancel();
        }
    }

    // ---- E01 EventMotion: around sendPosition(). The event's x/y/z/yaw/pitch/onGround/horizontalCollision replace
    // every read of the real values in the method, so they go into the move packet and into xLast/yLast/zLast,
    // yRotLast/xRotLast, lastOnGround and lastHorizontalCollision. Cancel (pre) skips the sprint packet, the move packet
    // and the post event. ----

    @Inject(method = "sendPosition", at = @At("HEAD"), cancellable = true)
    private void sigma$motionPre(CallbackInfo ci, @Share("motion") LocalRef<EventMotion> motion) {
        LocalPlayer self = this.sigma$self();
        EventMotion event = new EventMotion(self.getX(), self.getY(), self.getZ(), self.getYRot(), self.getXRot(), self.onGround(), self.horizontalCollision);
        EventBus.call(event);
        if (event.isCancelled()) {
            ci.cancel();
            return;
        }
        motion.set(event);
    }

    @ModifyExpressionValue(method = "sendPosition", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getX()D"))
    private double sigma$motionX(double original, @Share("motion") LocalRef<EventMotion> motion) {
        EventMotion event = motion.get();
        return event != null ? event.getX() : original;
    }

    @ModifyExpressionValue(method = "sendPosition", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getY()D"))
    private double sigma$motionY(double original, @Share("motion") LocalRef<EventMotion> motion) {
        EventMotion event = motion.get();
        return event != null ? event.getY() : original;
    }

    @ModifyExpressionValue(method = "sendPosition", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getZ()D"))
    private double sigma$motionZ(double original, @Share("motion") LocalRef<EventMotion> motion) {
        EventMotion event = motion.get();
        return event != null ? event.getZ() : original;
    }

    @ModifyExpressionValue(method = "sendPosition", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;position()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 sigma$motionPosition(Vec3 original, @Share("motion") LocalRef<EventMotion> motion) {
        EventMotion event = motion.get();
        return event != null ? new Vec3(event.getX(), event.getY(), event.getZ()) : original;
    }

    @ModifyExpressionValue(method = "sendPosition", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getYRot()F"))
    private float sigma$motionYaw(float original, @Share("motion") LocalRef<EventMotion> motion) {
        EventMotion event = motion.get();
        return event != null ? event.getYaw() : original;
    }

    @ModifyExpressionValue(method = "sendPosition", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getXRot()F"))
    private float sigma$motionPitch(float original, @Share("motion") LocalRef<EventMotion> motion) {
        EventMotion event = motion.get();
        return event != null ? event.getPitch() : original;
    }

    @ModifyExpressionValue(method = "sendPosition", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;onGround()Z"))
    private boolean sigma$motionOnGround(boolean original, @Share("motion") LocalRef<EventMotion> motion) {
        EventMotion event = motion.get();
        return event != null ? event.isOnGround() : original;
    }

    @ModifyExpressionValue(method = "sendPosition", at = @At(value = "FIELD", target = "Lnet/minecraft/client/player/LocalPlayer;horizontalCollision:Z", opcode = Opcodes.GETFIELD))
    private boolean sigma$motionCollision(boolean original, @Share("motion") LocalRef<EventMotion> motion) {
        EventMotion event = motion.get();
        return event != null ? event.isHorizontalCollision() : original;
    }

    @Inject(method = "sendPosition", at = @At("RETURN"))
    private void sigma$motionPost(CallbackInfo ci, @Share("motion") LocalRef<EventMotion> motion) {
        EventMotion event = motion.get();
        if (event == null) {
            return;
        }
        motion.set(null);

        for (Runnable runnable : event.getRunnableList()) {
            try {
                runnable.run();
            } catch (RuntimeException exception) {
                Client.logger.error("EventMotion post-callback failed", exception);
            }
        }
        event.postUpdate();
        EventBus.call(event);
    }

    // ---- E03 EventMove: move(MoverType, Vec3). Cancel skips the move. Vec3 is immutable now: a changed vector
    // replaces the argument, and when the argument was the player's own motion (LivingEntity#travel passes
    // getDeltaMovement()) the motion is updated too, which is what in-place edits did in 1.16. ----

    @WrapMethod(method = "move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V")
    private void sigma$move(MoverType type, Vec3 delta, Operation<Void> original) {
        if (EventBus.hasListeners(EventMove.class)) {
            EventMove event = new EventMove(delta);
            EventBus.call(event);
            if (event.isCancelled()) {
                return;
            }

            if (event.getX() != delta.x || event.getY() != delta.y || event.getZ() != delta.z) {
                Vec3 changed = new Vec3(event.getX(), event.getY(), event.getZ());
                LocalPlayer self = this.sigma$self();
                if (delta == self.getDeltaMovement()) {
                    self.setDeltaMovement(changed);
                }
                delta = changed;
            }
        }

        original.call(type, delta);
    }

    // ---- E16 EventPushBlock: the real push out of blocks (the old hook sat on a method the player never called).
    // Cancel skips that push. ----

    @Inject(method = "moveTowardsClosestSpace", at = @At("HEAD"), cancellable = true)
    private void sigma$pushOutOfBlocks(double x, double z, CallbackInfo ci) {
        EventPushBlock event = new EventPushBlock();
        EventBus.call(event);
        if (event.isCancelled()) {
            ci.cancel();
        }
    }

    // ---- E44 EventUpdatePlayerActionState: before the input is copied into xxa/zza/jumping. ----

    @Inject(method = "applyInput", at = @At("HEAD"))
    private void sigma$updateActionState(CallbackInfo ci) {
        EventBus.call(new EventUpdatePlayerActionState());
    }

    // ---- E38 EventSlowDown and E30 EventSprint: once per aiStep, right after the input tick. ----

    @Inject(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/ClientInput;tick()V", shift = At.Shift.AFTER))
    private void sigma$slowDownAndSprint(CallbackInfo ci) {
        LocalPlayer self = this.sigma$self();
        this.sigma$slowDownFired = false;
        this.sigma$noSlow = false;
        if (self.isUsingItem() && !self.isPassenger()) {
            EventSlowDown event = new EventSlowDown(this.itemUseSpeedMultiplier());
            EventBus.call(event);
            this.sigma$slowDownFired = true;
            this.sigma$noSlow = event.isCancelled();
            this.sigma$slowDown = event.slowDown;
        }

        EventSprint sprint = new EventSprint();
        EventBus.call(sprint);
        this.sigma$sprintBlocked = sprint.isCancelled();
    }

    /** The item-use input multiplier: the event's value, or none when it was cancelled. */
    @WrapOperation(method = "modifyInput", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;itemUseSpeedMultiplier()F"))
    private float sigma$slowDownMultiplier(LocalPlayer self, Operation<Float> original) {
        if (this.sigma$slowDownFired) {
            return this.sigma$noSlow ? 1.0F : this.sigma$slowDown;
        }
        return original.call(self);
    }

    /** A cancelled EventSlowDown also lifts the item-use sprint block (start and stop checks, sprint-timer reset). */
    @ModifyReturnValue(method = "isSlowDueToUsingItem", at = @At("RETURN"))
    private boolean sigma$noSlowSprint(boolean original) {
        return original && !this.sigma$noSlow;
    }

    /** A cancelled EventSprint keeps the player from starting to sprint this tick... */
    @ModifyReturnValue(method = "canStartSprinting", at = @At("RETURN"))
    private boolean sigma$sprintStart(boolean original) {
        return original && !this.sigma$sprintBlocked;
    }

    /** ...and stops a sprint already running, without touching the movement input. */
    @ModifyReturnValue(method = "shouldStopRunSprinting", at = @At("RETURN"))
    private boolean sigma$sprintStop(boolean original) {
        return original || this.sigma$sprintBlocked;
    }
}
