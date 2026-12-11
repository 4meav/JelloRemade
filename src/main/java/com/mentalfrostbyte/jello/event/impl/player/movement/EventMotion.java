package com.mentalfrostbyte.jello.event.impl.player.movement;

import com.mentalfrostbyte.jello.event.CancellableEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * The core position/rotation spoof, fired from {@code LocalPlayer#sendPosition}. Pre: the values are written into the
 * move packet and into the last-reported position, rotation and onGround fields; cancel skips the whole method. After
 * the packets, the queued {@link #attackPost(Runnable) runnables} run, then {@link #postUpdate()}, then the same object
 * is dispatched again with {@code pre == false} (cancel ignored).
 */
public class EventMotion extends CancellableEvent {
    public static float _prevYaw;
    public static float _prevPitch;
    public static float _yaw;
    public static float _pitch;
    public boolean pre;
    private double x;
    private double y;
    private double z;
    private float yaw;
    private float pitch;
    private boolean onGround;
    private boolean horizontalCollision;
    private boolean moving;
    private final List<Runnable> runnables = new ArrayList<>();

    public EventMotion(double x, double y, double z, float yaw, float pitch, boolean onGround) {
        this(x, y, z, yaw, pitch, onGround, false);
    }

    public EventMotion(double x, double y, double z, float yaw, float pitch, boolean onGround, boolean horizontalCollision) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.onGround = onGround;
        this.horizontalCollision = horizontalCollision;
        this.pre = true;
        this.moving = false;
    }

    /**
     * Switches this event to its post state and rotates the static rotation history. Called by the hook between the
     * pre and post dispatch of the same object.
     */
    public void postUpdate() {
        _yaw = _prevYaw;
        _pitch = _prevPitch;
        _prevYaw = this.yaw;
        _prevPitch = this.pitch;
        this.pre = false;
    }

    public boolean isMoving() {
        return this.moving;
    }

    public void setMoving(boolean moving) {
        this.moving = moving;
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

    public float getYaw() {
        return this.yaw;
    }

    public void setYaw(float yaw) {
        this.yaw = yaw;
    }

    public float getPitch() {
        return this.pitch;
    }

    public void setPitch(float pitch) {
        this.pitch = pitch;
    }

    public boolean isOnGround() {
        return this.onGround;
    }

    public void setOnGround(boolean onGround) {
        this.onGround = onGround;
    }

    /**
     * The {@code horizontalCollision} flag written into the 26.x move packet.
     */
    public boolean isHorizontalCollision() {
        return this.horizontalCollision;
    }

    public void setHorizontalCollision(boolean horizontalCollision) {
        this.horizontalCollision = horizontalCollision;
    }

    public boolean isPre() {
        return this.pre;
    }

    /**
     * Queues a task to run after the movement packet is sent, before the post dispatch (KillAura "attack after
     * rotation").
     */
    public void attackPost(Runnable runnable) {
        this.runnables.add(runnable);
    }

    public List<Runnable> getRunnableList() {
        return this.runnables;
    }
}
