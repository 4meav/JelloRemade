package com.mentalfrostbyte.jello.visuals;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A camera detached from the player (Freecam, FreeLook). Installed in {@link VisualsHooks#camera}; the visuals mixins
 * then route mouse look here instead of to the player and, for Freecam, take the movement keys away from the player
 * and fly this camera with them.
 * <p>
 * Unlike the old Freecam, the real player is never moved client-side and no fake player entity is spawned: the
 * camera is simply detached, so the local player renders where it really is and the server sees no rotation change.
 */
public final class CameraController {
    public enum Kind {
        /** Free-flying camera: own position and rotation, movement keys fly the camera. */
        FREECAM,
        /** Orbit/look-around camera: follows the player, own rotation only. */
        FREELOOK
    }

    private final Kind kind;
    private double x;
    private double y;
    private double z;
    private double prevX;
    private double prevY;
    private double prevZ;
    private float yaw;
    private float pitch;
    /** Blocks per tick (old Freecam: Speed / 2). */
    private float speed;

    private CameraController(Kind kind, Vec3 position, float yaw, float pitch, float speed) {
        this.kind = kind;
        this.x = this.prevX = position.x;
        this.y = this.prevY = position.y;
        this.z = this.prevZ = position.z;
        this.yaw = yaw;
        this.pitch = Mth.clamp(pitch, -90.0F, 90.0F);
        this.speed = speed;
    }

    /**
     * @param eyePosition where the camera starts (the current camera position)
     * @param speed       blocks per tick
     */
    public static CameraController freecam(Vec3 eyePosition, float yaw, float pitch, float speed) {
        return new CameraController(Kind.FREECAM, eyePosition, yaw, pitch, speed);
    }

    public static CameraController freeLook(float yaw, float pitch) {
        return new CameraController(Kind.FREELOOK, Vec3.ZERO, yaw, pitch, 0.0F);
    }

    public Kind kind() {
        return this.kind;
    }

    /** True when the camera has its own position (Freecam), false when it follows the player (FreeLook). */
    public boolean ownsPosition() {
        return this.kind == Kind.FREECAM;
    }

    /** True when the movement keys fly the camera and are taken away from the player. */
    public boolean capturesMovement() {
        return this.kind == Kind.FREECAM;
    }

    /** Mouse look, same maths as {@code Entity.turn}. */
    public void turn(double xo, double yo) {
        this.pitch = Mth.clamp(this.pitch + (float) yo * 0.15F, -90.0F, 90.0F);
        this.yaw += (float) xo * 0.15F;
    }

    /**
     * One client tick of Freecam flight. Port of the old Freecam {@code EventMotion} handler: the strafe/forward
     * direction maths of {@code MovementUtil.getDirectionArray} applied to the camera yaw; up and down move by the full
     * speed.
     */
    public void tick(boolean forward, boolean back, boolean left, boolean right, boolean up, boolean down) {
        this.prevX = this.x;
        this.prevY = this.y;
        this.prevZ = this.z;
        if (this.kind != Kind.FREECAM) {
            return;
        }

        float forwardInput = forward != back ? (forward ? 1.0F : -1.0F) : 0.0F;
        float strafeInput = left != right ? (left ? 1.0F : -1.0F) : 0.0F;
        float directionYaw = this.yaw + 90.0F;
        if (forwardInput != 0.0F) {
            if (strafeInput >= 1.0F) {
                directionYaw += forwardInput > 0.0F ? -45.0F : 45.0F;
                strafeInput = 0.0F;
            } else if (strafeInput <= -1.0F) {
                directionYaw += forwardInput > 0.0F ? 45.0F : -45.0F;
                strafeInput = 0.0F;
            }
        }

        double cos = Math.cos(Math.toRadians(directionYaw));
        double sin = Math.sin(Math.toRadians(directionYaw));
        this.x += (forwardInput * cos + strafeInput * sin) * this.speed;
        this.z += (forwardInput * sin - strafeInput * cos) * this.speed;
        if (up) {
            this.y += this.speed;
        }

        if (down) {
            this.y -= this.speed;
        }
    }

    /** The interpolated camera position for this frame. */
    public Vec3 position(float partialTicks) {
        return new Vec3(
            Mth.lerp(partialTicks, this.prevX, this.x),
            Mth.lerp(partialTicks, this.prevY, this.y),
            Mth.lerp(partialTicks, this.prevZ, this.z)
        );
    }

    public float yaw() {
        return this.yaw;
    }

    public float pitch() {
        return this.pitch;
    }

    public void setRotation(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = Mth.clamp(pitch, -90.0F, 90.0F);
    }

    public void setPosition(Vec3 position) {
        this.x = this.prevX = position.x;
        this.y = this.prevY = position.y;
        this.z = this.prevZ = position.z;
    }

    public float speed() {
        return this.speed;
    }

    public void setSpeed(float blocksPerTick) {
        this.speed = blocksPerTick;
    }
}
