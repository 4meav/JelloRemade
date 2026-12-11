package com.mentalfrostbyte.jello.event.impl.player.movement;

import com.mentalfrostbyte.jello.event.CancellableEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * Head of {@code LivingEntity#jumpFromGround}, for every living entity. The hook applies the (possibly changed) motion
 * with {@code setDeltaMovement} and uses {@link #yaw} for the sprint-jump boost direction. {@code Vec3} is immutable on
 * 26.x, so the motion is held as x/y/z with get/set accessors.
 */
public class EventJump extends CancellableEvent {
    public float yaw;
    private double x;
    private double y;
    private double z;

    public EventJump(Vec3 vector, float yaw) {
        this.x = vector.x;
        this.y = vector.y;
        this.z = vector.z;
        this.yaw = yaw;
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

    public float getYaw() {
        return this.yaw;
    }

    public void setYaw(float yaw) {
        this.yaw = yaw;
    }

    /**
     * Sets the horizontal motion to {@code speed} in the direction of the local player's movement input.
     */
    public void setStrafeSpeed(double speed) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }

        Vec2 input = player.input.getMoveVector();
        float forward = input.y;
        float strafe = input.x;
        float yaw = player.getYRot() + 90.0F;
        if (forward != 0.0F) {
            if (strafe >= 1.0F) {
                yaw += forward > 0.0F ? -45.0F : 45.0F;
                strafe = 0.0F;
            } else if (strafe <= -1.0F) {
                yaw += forward > 0.0F ? 45.0F : -45.0F;
                strafe = 0.0F;
            }

            forward = forward > 0.0F ? 1.0F : -1.0F;
        }

        double cos = Math.cos(Math.toRadians(yaw));
        double sin = Math.sin(Math.toRadians(yaw));
        this.x = (forward * cos + strafe * sin) * speed;
        this.z = (forward * sin - strafe * cos) * speed;
    }
}
