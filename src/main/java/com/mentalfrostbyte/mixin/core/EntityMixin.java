package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventStep;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import team.sdhq.eventBus.EventBus;

/**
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

        EventStep event = new EventStep(stepped.y, movementStep);
        EventBus.call(event);
        return event.isCancelled() ? event.getVector() : stepped;
    }
}
