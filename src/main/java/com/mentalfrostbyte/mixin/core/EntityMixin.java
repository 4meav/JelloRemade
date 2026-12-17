package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveFlying;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveRideable;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventStep;
import com.mentalfrostbyte.jello.hooks.ViaGates;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import team.sdhq.eventBus.EventBus;

import java.util.List;

/**
 * E36 {@link EventMoveFlying} around {@code Entity#moveRelative} and E37 {@link EventMoveRideable} around
 * {@code Entity#move} (see the handlers).
 * <p>
 * E14 {@link EventStep} in {@code Entity#collide}, local player only, when vanilla is about to take a step-up result
 * (1.21 picks among candidate step heights). {@code getHeight()} is the actual rise, {@code getVector()} the collided
 * move without the step. Cancel (or any {@code setX/Y/Z}) makes {@code collide} return that non-step vector, with the
 * changes, instead of the step.
 * <p>
 * The old hook also fired when a step was computed but not taken; it now fires only for steps that happen.
 */
@Mixin(Entity.class)
public abstract class EntityMixin {

    @ModifyExpressionValue(method = "collide", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;subtract(DDD)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 sigma$step(Vec3 stepped, @Local(ordinal = 1) Vec3 movementStep) {
        if (!((Object) this instanceof LocalPlayer) || stepped.y == 0.0) {
            return stepped;
        }

        this.sigma$stepFired = true;
        EventStep event = new EventStep(stepped.y, movementStep);
        EventBus.call(event);
        return event.isCancelled() ? event.getVector() : stepped;
    }

    /** The native step site ran during the current {@code collide} (see {@link #sigma$stepUnderVia}). */
    @Unique
    private boolean sigma$stepFired;

    /**
     * VIA A2: on 1.20.5 and older ViaFabricPlus replaces {@code collide} from a cancellable HEAD, so the site above never
     * runs. Around the whole method (ViaFabricPlus's replacement included) the step is detected from the result
     * instead: anything else than the plain collision, with a rise, is a step, and {@code EventStep} gets the same
     * height and non-step vector as natively. Skipped when the native site fired. Native and Jello Legit: never applies.
     * Not behaviour-tested on an old server.
     */
    @WrapMethod(method = "collide")
    private Vec3 sigma$stepUnderVia(Vec3 movement, Operation<Vec3> original) {
        if (!((Object) this instanceof LocalPlayer player) || !ViaGates.firesStepUnderVia(ViaCompat.emulatedVersion(), ViaGates.legit())
                || !EventBus.hasListeners(EventStep.class)) {
            return original.call(movement);
        }

        this.sigma$stepFired = false;
        Vec3 result = original.call(movement);
        if (this.sigma$stepFired) {
            return result;
        }

        // Vanilla's plain collision (collide's movementStep).
        AABB box = player.getBoundingBox();
        List<VoxelShape> entityColliders = player.level().getEntityCollisions(player, box.expandTowards(movement).expandTowards(0.0, player.maxUpStep(), 0.0));
        Vec3 plain = movement.lengthSqr() == 0.0 ? movement : Entity.collideBoundingBox(player, movement, box, player.level(), entityColliders);
        if (!ViaGates.isStep(result, plain)) {
            return result;
        }

        EventStep event = new EventStep(result.y, plain);
        EventBus.call(event);
        return event.isCancelled() ? event.getVector() : result;
    }

    @Unique
    private float sigma$flyingYaw = Float.NaN;

    /**
     * E36: the local player's acceleration ({@code moveRelative}). strafe/forward are the input's x/z, friction the
     * speed, yaw the direction the input turns with. Cancel skips the acceleration.
     */
    @WrapMethod(method = "moveRelative")
    private void sigma$moveFlying(float speed, Vec3 input, Operation<Void> original) {
        if (!((Object) this instanceof LocalPlayer player) || !EventBus.hasListeners(EventMoveFlying.class)) {
            original.call(speed, input);
            return;
        }

        EventMoveFlying event = new EventMoveFlying(player.getYRot(), (float) input.x, (float) input.z, speed);
        EventBus.call(event);
        if (event.isCancelled()) {
            return;
        }

        Vec3 changed = event.strafe == (float) input.x && event.forward == (float) input.z ? input : new Vec3(event.strafe, input.y, event.forward);
        this.sigma$flyingYaw = event.yaw;
        try {
            original.call(event.friction, changed);
        } finally {
            this.sigma$flyingYaw = Float.NaN;
        }
    }

    @ModifyExpressionValue(method = "moveRelative", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getYRot()F"))
    private float sigma$moveFlyingYaw(float yaw) {
        return Float.isNaN(this.sigma$flyingYaw) ? yaw : this.sigma$flyingYaw;
    }

    /**
     * E37: {@code move} of the entity the local player rides (on the client; the integrated server's copy never
     * fires). x/y/z replace the movement; cancel skips the move.
     */
    @WrapMethod(method = "move")
    private void sigma$moveRideable(MoverType moverType, Vec3 delta, Operation<Void> original) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.getVehicle() != (Object) this || !EventBus.hasListeners(EventMoveRideable.class)) {
            original.call(moverType, delta);
            return;
        }

        EventMoveRideable event = new EventMoveRideable(delta.x, delta.y, delta.z);
        EventBus.call(event);
        if (event.isCancelled()) {
            return;
        }

        boolean same = event.getX() == delta.x && event.getY() == delta.y && event.getZ() == delta.z;
        original.call(moverType, same ? delta : new Vec3(event.getX(), event.getY(), event.getZ()));
    }
}
