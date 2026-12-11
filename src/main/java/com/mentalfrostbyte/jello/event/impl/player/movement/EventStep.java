package com.mentalfrostbyte.jello.event.impl.player.movement;

import com.mentalfrostbyte.jello.event.CancellableEvent;
import net.minecraft.world.phys.Vec3;

/**
 * Step-up in {@code Entity#collide}, local player only. {@code height} is the step-up delta; the vector is the
 * collided movement without stepping. Cancel (or any setter) makes the hook return {@link #getVector()} instead of the
 * step-up result.
 */
public class EventStep extends CancellableEvent {
    private final double height;
    private double x;
    private double y;
    private double z;

    public EventStep(double height, Vec3 vector) {
        this.height = height;
        this.x = vector.x;
        this.y = vector.y;
        this.z = vector.z;
    }

    public double getHeight() {
        return this.height;
    }

    public double getX() {
        return this.x;
    }

    /**
     * Changes the non-step movement and cancels, so it is used instead of the step-up result.
     */
    public void setX(double x) {
        this.cancelled = true;
        this.x = x;
    }

    public double getY() {
        return this.y;
    }

    /**
     * Changes the non-step movement and cancels, so it is used instead of the step-up result.
     */
    public void setY(double y) {
        this.cancelled = true;
        this.y = y;
    }

    public double getZ() {
        return this.z;
    }

    /**
     * Changes the non-step movement and cancels, so it is used instead of the step-up result.
     */
    public void setZ(double z) {
        this.cancelled = true;
        this.z = z;
    }

    public Vec3 getVector() {
        return new Vec3(this.x, this.y, this.z);
    }
}
