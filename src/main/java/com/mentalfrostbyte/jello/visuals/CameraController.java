package com.mentalfrostbyte.jello.visuals;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import com.mentalfrostbyte.compat.MthCompat;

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
    /** Freecam "Smooth": the flight velocity eases towards the keys instead of jumping. */
    private boolean smooth;
    private double velocityX;
    private double velocityY;
    private double velocityZ;
    /** {@code System.nanoTime()} when the eased exit started, or -1 while the camera is in use. */
    private long returnStartNanos = -1L;
    private Vec3 returnFrom = Vec3.ZERO;
    private float returnYaw;
    private float returnPitch;

    /**
     * Freecam "Smooth": the share of the remaining velocity change made each tick, {@code 1 - exp(-15/s * 0.05 s)}.
     * The flight speed reaches 95% of the keys' speed (or 5% of it when they are released) in 4 ticks, 200 ms.
     */
    public static final double SMOOTH_VELOCITY_PER_TICK = 1.0 - Math.exp(-15.0 * 0.05);
    /** Freecam "Smooth": how long the camera takes to glide back to the player's view when Freecam turns off. */
    public static final long RETURN_NANOS = 250_000_000L;

    private CameraController(Kind kind, Vec3 position, float yaw, float pitch, float speed) {
        this.kind = kind;
        this.x = this.prevX = position.x;
        this.y = this.prevY = position.y;
        this.z = this.prevZ = position.z;
        this.yaw = yaw;
        this.pitch = MthCompat.clamp(pitch, -90.0F, 90.0F);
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

    /**
     * True when the camera has its own position (Freecam, also while it glides back), false when it follows the player
     * (FreeLook).
     */
    public boolean ownsPosition() {
        return this.kind == Kind.FREECAM;
    }

    /** True when the movement keys fly the camera and are taken away from the player (not while it glides back). */
    public boolean capturesMovement() {
        return this.kind == Kind.FREECAM && !this.isReturning();
    }

    /** True when mouse turns go to this camera instead of the player (not while a Freecam glides back). */
    public boolean capturesLook() {
        return !this.isReturning();
    }

    public void setSmooth(boolean smooth) {
        this.smooth = smooth;
    }

    /**
     * Freecam turned off with "Smooth": the camera glides from where it is now to the player's own view over
     * {@link #RETURN_NANOS}, while the player already has the keys and the mouse back. CameraMixin blends towards the
     * view vanilla computes each frame (first or third person) and drops the camera at the end.
     */
    public void startReturn(Vec3 from, float yaw, float pitch) {
        this.returnFrom = from;
        this.returnYaw = yaw;
        this.returnPitch = pitch;
        this.returnStartNanos = System.nanoTime();
        this.velocityX = this.velocityY = this.velocityZ = 0.0;
    }

    public boolean isReturning() {
        return this.returnStartNanos >= 0L;
    }

    /** Eased progress of the glide back, 0 to 1 (ease-out cubic: fast at first, settling softly on the player). */
    public float returnProgress() {
        if (!this.isReturning()) {
            return 0.0F;
        }

        float t = MthCompat.clamp((System.nanoTime() - this.returnStartNanos) / (float) RETURN_NANOS, 0.0F, 1.0F);
        float inverse = 1.0F - t;
        return 1.0F - inverse * inverse * inverse;
    }

    public Vec3 returnFrom() {
        return this.returnFrom;
    }

    public float returnYaw() {
        return this.returnYaw;
    }

    public float returnPitch() {
        return this.returnPitch;
    }

    /** Mouse look, same maths as {@code Entity.turn}. */
    public void turn(double xo, double yo) {
        this.pitch = MthCompat.clamp(this.pitch + (float) yo * 0.15F, -90.0F, 90.0F);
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
        if (this.kind != Kind.FREECAM || this.isReturning()) {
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
        double targetX = (forwardInput * cos + strafeInput * sin) * this.speed;
        double targetZ = (forwardInput * sin - strafeInput * cos) * this.speed;
        double targetY = ((up ? 1.0 : 0.0) - (down ? 1.0 : 0.0)) * this.speed;
        if (this.smooth) {
            // Ease the velocity, not the position: the camera speeds up and glides to a stop.
            this.velocityX += (targetX - this.velocityX) * SMOOTH_VELOCITY_PER_TICK;
            this.velocityY += (targetY - this.velocityY) * SMOOTH_VELOCITY_PER_TICK;
            this.velocityZ += (targetZ - this.velocityZ) * SMOOTH_VELOCITY_PER_TICK;
            if (Math.abs(this.velocityX) + Math.abs(this.velocityY) + Math.abs(this.velocityZ) < 1.0E-4) {
                this.velocityX = this.velocityY = this.velocityZ = 0.0;
            }
        } else {
            this.velocityX = targetX;
            this.velocityY = targetY;
            this.velocityZ = targetZ;
        }

        this.x += this.velocityX;
        this.y += this.velocityY;
        this.z += this.velocityZ;
    }

    /** Blocks per tick the camera moved last tick (horizontal and vertical together). */
    public double velocity() {
        return Math.sqrt(this.velocityX * this.velocityX + this.velocityY * this.velocityY + this.velocityZ * this.velocityZ);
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
        this.pitch = MthCompat.clamp(pitch, -90.0F, 90.0F);
    }

    public void setPosition(Vec3 position) {
        this.x = this.prevX = position.x;
        this.y = this.prevY = position.y;
        this.z = this.prevZ = position.z;
        this.velocityX = this.velocityY = this.velocityZ = 0.0;
    }

    public float speed() {
        return this.speed;
    }

    public void setSpeed(float blocksPerTick) {
        this.speed = blocksPerTick;
    }
}
