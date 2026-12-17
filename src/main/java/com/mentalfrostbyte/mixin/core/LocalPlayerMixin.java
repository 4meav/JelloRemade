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
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.hooks.ViaGates;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveButton;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventSlowDown;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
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
    /** {@link EventMoveInput#sneakFactor} of this tick when a listener changed it, else NaN (vanilla attribute). */
    @Unique
    private float sigma$sneakFactor = Float.NaN;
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

    /**
     * VIA A5: on 1.8 and older, ViaFabricPlus redirects this read to {@code !onGround()} so the status packet (1.8's
     * idle flying packet) goes out every tick. Its handler reads the real ground state, which turns the packet off
     * while {@code EventMotion} spoofs it; compare against the event's value instead. Native and Jello Legit: unchanged.
     */
    @ModifyExpressionValue(method = "sendPosition", at = @At(value = "FIELD", target = "Lnet/minecraft/client/player/LocalPlayer;lastOnGround:Z", opcode = Opcodes.GETFIELD, ordinal = 0))
    private boolean sigma$idlePacketOnGround(boolean original, @Share("motion") LocalRef<EventMotion> motion) {
        EventMotion event = motion.get();
        if (event != null && ViaGates.idlePacketFollowsEvent(ViaCompat.emulatedVersion(), ViaGates.legit())) {
            return !event.isOnGround();
        }
        return original;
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
        RotationService.onRotationSent(event.getYaw(), event.getPitch());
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

    // ---- E45 EventMoveButton, E35 EventMoveInput, E38 EventSlowDown and E30 EventSprint: once per aiStep, in that
    // order, right after the input tick. ----

    @Inject(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/ClientInput;tick()V", shift = At.Shift.AFTER))
    private void sigma$slowDownAndSprint(CallbackInfo ci) {
        LocalPlayer self = this.sigma$self();
        this.sigma$moveInput(self);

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

    /**
     * Fires {@link EventMoveButton} (raw keys) and {@link EventMoveInput} (impulses in the old units, -1..1 per axis,
     * not normalized) and writes changes back into the player's input (CR-M2-3):
     * <ul>
     *   <li>{@code keyPresses}: jump and sneak, and the direction keys (from the signs when forward/strafe changed).
     *   Sneak cleared here keeps the crouch pose and the server's sneak state off.</li>
     *   <li>{@code moveVector}: {@code (strafe, forward)}, normalized only when longer than 1 (vanilla normalizes the
     *   diagonal; smaller values are kept), and not on 1.21.4 and older servers through ViaFabricPlus.</li>
     *   <li>{@code sneakFactor}: starts at the sneaking-speed attribute and replaces it in {@code modifyInput}. 26.3
     *   applies it while crouching or crawling, not while the sneak key is held.</li>
     * </ul>
     * Nothing is written when no listener changed anything.
     */
    @Unique
    private void sigma$moveInput(LocalPlayer self) {
        ClientInput input = self.input;
        Input keys = input.keyPresses;
        EventMoveButton buttons = new EventMoveButton(keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), keys.shift());
        EventBus.call(buttons);

        float forward = sigma$impulse(buttons.forward, buttons.back);
        float strafe = sigma$impulse(buttons.left, buttons.right);
        float sneakFactor = (float) self.getAttributeValue(Attributes.SNEAKING_SPEED);
        EventMoveInput move = new EventMoveInput(forward, strafe, buttons.jump, buttons.sneak, sneakFactor);
        EventBus.call(move);
        this.sigma$sneakFactor = move.sneakFactor != sneakFactor ? move.sneakFactor : Float.NaN;

        boolean impulseChanged = move.forward != forward || move.strafe != strafe;
        Input pressed = impulseChanged
                ? new Input(move.forward > 0.0F, move.forward < 0.0F, move.strafe > 0.0F, move.strafe < 0.0F, move.jumping, move.sneaking, keys.sprint())
                : new Input(buttons.forward, buttons.back, buttons.left, buttons.right, move.jumping, move.sneaking, keys.sprint());
        if (!pressed.equals(keys)) {
            input.keyPresses = pressed;
        }

        boolean directionsChanged = buttons.forward != keys.forward() || buttons.back != keys.backward()
                || buttons.left != keys.left() || buttons.right != keys.right();
        if (impulseChanged || directionsChanged) {
            Vec2 moveVector = new Vec2(move.strafe, move.forward);
            // VIA A7: 1.21.4 and older keep the diagonal at sqrt(2) (ViaFabricPlus's input tick does too).
            if (moveVector.lengthSquared() > 1.0F && ViaGates.normalizesDiagonal(ViaCompat.emulatedVersion())) {
                moveVector = moveVector.normalized();
            }
            ((ClientInputAccessor) input).sigma$setMoveVector(moveVector);
        }
    }

    @Unique
    private static float sigma$impulse(boolean positive, boolean negative) {
        return positive == negative ? 0.0F : positive ? 1.0F : -1.0F;
    }

    @WrapOperation(method = "modifyInput", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getAttributeValue(Lnet/minecraft/core/Holder;)D"))
    private double sigma$sneakFactor(LocalPlayer self, Holder<Attribute> attribute, Operation<Double> original) {
        return Float.isNaN(this.sigma$sneakFactor) ? original.call(self, attribute) : this.sigma$sneakFactor;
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

    /**
     * VIA A1: on 1.21.9 and older ViaFabricPlus redirects the sprint checks in {@code aiStep} (and returns early from
     * them), so the two hooks above may not run. A blocked sprint is stopped here instead, before the movement
     * ({@code super.aiStep()}); swimming is left alone, as in vanilla's run-sprint check. Native and Jello Legit: never
     * applies.
     * Not behaviour-tested on an old server.
     */
    @Inject(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/AbstractClientPlayer;aiStep()V"))
    private void sigma$sprintBlockUnderVia(CallbackInfo ci) {
        if (this.sigma$sprintBlocked) {
            LocalPlayer self = this.sigma$self();
            if (ViaGates.forceSprintOff(ViaCompat.emulatedVersion(), ViaGates.legit(), true, self.isSprinting(), self.isSwimming())) {
                self.setSprinting(false);
            }
        }
    }

    // ---- KillAura "Raytrace" (old GameRenderer#getMouseOver override): while RotationService.isPickOverride() is set,
    // the crosshair pick of the local player aims along the server rotation instead of the camera. MinecraftMixin clears
    // the override after the tick's pick. The item attack-range pick (spears) is not overridden. ----

    @WrapOperation(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;pick(DFZ)Lnet/minecraft/world/phys/HitResult;"))
    private static HitResult sigma$pickBlock(Entity camera, double range, float partialTicks, boolean withLiquids, Operation<HitResult> original) {
        if (!sigma$overridesPick(camera)) {
            return original.call(camera, range, partialTicks, withLiquids);
        }

        Vec3 from = camera.getEyePosition(partialTicks);
        Vec3 to = from.add(sigma$serverViewVector().scale(range));
        return camera.level().clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, withLiquids ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE, camera));
    }

    @WrapOperation(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewVector(F)Lnet/minecraft/world/phys/Vec3;"))
    private static Vec3 sigma$pickDirection(Entity camera, float partialTicks, Operation<Vec3> original) {
        return sigma$overridesPick(camera) ? sigma$serverViewVector() : original.call(camera, partialTicks);
    }

    @Unique
    private static boolean sigma$overridesPick(Entity camera) {
        return RotationService.isPickOverride() && camera == Minecraft.getInstance().player;
    }

    @Unique
    private static Vec3 sigma$serverViewVector() {
        return Entity.calculateViewVector(RotationService.getPitch(), RotationService.getYaw());
    }
}
