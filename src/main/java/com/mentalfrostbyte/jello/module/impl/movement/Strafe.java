package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.impl.movement.util.MoveEvents;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code movement/Strafe}: keeps the current horizontal speed but points it along the input.
 * Upstream called {@code MovementUtil.strafe}, which wrote the motion field that the old EventMove vector aliased.
 * On 26.x the event holds its own copy, so the speed goes through {@code setMotion(EventMove, double)}.
 */
@InDevelopment
public class Strafe extends Module {
    private double currentSpeed;

    public Strafe() {
        super(ModuleCategory.MOVEMENT, "Strafe", "Strafe in mid air");
    }

    @EventTarget
    public void onMove(EventMove event) {
        double magnitude = MovementUtil.isMoving() ? Math.sqrt(event.getX() * event.getX() + event.getZ() * event.getZ()) : 0.0;
        // A sudden jump in speed (knockback, a boost) is left alone for one tick.
        if (magnitude <= this.currentSpeed + 0.1F) {
            MoveEvents.setMotion(event, magnitude);
        }

        this.currentSpeed = magnitude;
    }
}
