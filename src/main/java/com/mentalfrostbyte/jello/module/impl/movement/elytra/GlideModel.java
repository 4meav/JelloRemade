package com.mentalfrostbyte.jello.module.impl.movement.elytra;

/**
 * Vanilla 26.3 elytra maths, written out from {@code LivingEntity.updateFallFlyingMovement} and
 * {@code FireworkRocketEntity.tick}, so the pilot can predict a glide and the tests can fly whole trips without a game.
 * Rotations are Minecraft's: yaw 0 faces +Z, pitch is positive looking down.
 */
public final class GlideModel {
    public static final double GRAVITY = 0.08;
    /** Vanilla clamps the fall distance to 1 every tick the player sinks slower than this, so landing then is free. */
    public static final double SAFE_SINK = 0.5;

    private GlideModel() {
    }

    /** A velocity in blocks per tick. */
    public record Motion(double x, double y, double z) {
        public double horizontal() {
            return Math.sqrt(this.x * this.x + this.z * this.z);
        }
    }

    /** {@code Entity.calculateViewVector}: the unit look vector for a yaw and pitch in degrees. */
    public static Motion look(double yaw, double pitch) {
        double p = Math.toRadians(pitch);
        double y = Math.toRadians(-yaw);
        return new Motion(Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p));
    }

    /** One gliding tick: the velocity after {@code updateFallFlyingMovement}. */
    public static Motion glide(Motion v, double yaw, double pitch) {
        Motion look = look(yaw, pitch);
        double lean = Math.toRadians(pitch);
        double lookH = Math.sqrt(look.x * look.x + look.z * look.z);
        double moveH = v.horizontal();
        double lift = Math.cos(lean) * Math.cos(lean);
        double x = v.x;
        double y = v.y + GRAVITY * (-1.0 + lift * 0.75);
        double z = v.z;
        if (y < 0.0 && lookH > 0.0) {
            double convert = y * -0.1 * lift;
            x += look.x * convert / lookH;
            y += convert;
            z += look.z * convert / lookH;
        }
        if (lean < 0.0 && lookH > 0.0) {
            double convert = moveH * -Math.sin(lean) * 0.04;
            x += -look.x * convert / lookH;
            y += convert * 3.2;
            z += -look.z * convert / lookH;
        }
        if (lookH > 0.0) {
            x += (look.x / lookH * moveH - x) * 0.1;
            z += (look.z / lookH * moveH - z) * 0.1;
        }
        return new Motion(x * 0.99, y * 0.98, z * 0.99);
    }

    /** One tick of an attached rocket's push. */
    public static Motion rocket(Motion v, double yaw, double pitch) {
        Motion look = look(yaw, pitch);
        return new Motion(v.x + look.x * 0.1 + (look.x * 1.5 - v.x) * 0.5,
                v.y + look.y * 0.1 + (look.y * 1.5 - v.y) * 0.5,
                v.z + look.z * 0.1 + (look.z * 1.5 - v.z) * 0.5);
    }

    /** The yaw (degrees) that looks along {@code (dx, dz)}. */
    public static float yawTowards(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** {@code to - from} in (-180, 180]. */
    public static float angleDiff(float from, float to) {
        float d = (to - from) % 360.0F;
        if (d > 180.0F) {
            d -= 360.0F;
        } else if (d <= -180.0F) {
            d += 360.0F;
        }
        return d;
    }
}
