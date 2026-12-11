package com.mentalfrostbyte.jello.event.impl.player.movement;

import com.mentalfrostbyte.jello.event.CancellableEvent;
import net.minecraft.world.phys.Vec3;

/**
 * Head of {@code LocalPlayer#move}. {@code Vec3} is immutable on 26.x: modules change the motion through the
 * setters, and the hook passes {@link #getVector()} on as the move argument and applies it to the delta movement (the
 * old client's in-place edits aliased the motion field). Unlike the old client, {@link #setVector(Vec3)} works.
 */
public class EventMove extends CancellableEvent {
    private double x;
    private double y;
    private double z;

    public EventMove(Vec3 vector) {
        this.x = vector.x;
        this.y = vector.y;
        this.z = vector.z;
    }

    public double getX() {
        return this.x;
    }

    public void setX(double x) {
        this.x = x;
    }

    public double getY() {
        return this.y;
    }

    public void setY(double y) {
        this.y = y;
    }

    public double getZ() {
        return this.z;
    }

    public void setZ(double z) {
        this.z = z;
    }

    public Vec3 getVector() {
        return new Vec3(this.x, this.y, this.z);
    }

    public void setVector(Vec3 vector) {
        this.x = vector.x;
        this.y = vector.y;
        this.z = vector.z;
    }
}
