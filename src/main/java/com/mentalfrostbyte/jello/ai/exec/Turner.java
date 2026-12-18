package com.mentalfrostbyte.jello.ai.exec;

import java.util.Random;

/**
 * Turns the camera toward a target, one tick at a time (plan 3.5). HUMAN (always in Jello Legit) eases in, caps the
 * speed, varies it a little and adds a tiny wobble while turning: never a snap. QUICK (Jello mode, setting) turns fast
 * without the wobble, still over a few ticks for big turns. Yaw is never wrapped, so it stays continuous.
 */
public final class Turner {

    public enum Mode {
        HUMAN, QUICK
    }

    /** Share of the remaining angle a human turn covers per tick. */
    static final double HUMAN_EASE = 0.4;
    /** Slowest human turn, degrees a tick (below this the last bit is finished). */
    static final double HUMAN_MIN = 1.5;
    /** Fastest human turn, degrees a tick. */
    static final double HUMAN_MAX = 24;
    static final double QUICK_MAX = 70;
    private static final double WOBBLE = 0.12;

    private final Random random;
    private Mode mode;
    private float yaw;
    private float pitch;

    public Turner(Mode mode, Random random) {
        this.mode = mode;
        this.random = random;
    }

    public void setMode(Mode mode) {
        this.mode = mode;
    }

    public Mode mode() {
        return this.mode;
    }

    /** One tick from (yaw, pitch) toward the target; read the result from {@link #yaw()} and {@link #pitch()}. */
    public void turn(float yaw, float pitch, float targetYaw, float targetPitch) {
        float dy = Aim.wrap(targetYaw - yaw);
        float dp = Math.max(-90f, Math.min(90f, targetPitch)) - pitch;
        double distance = Math.sqrt(dy * dy + dp * dp);
        this.yaw = yaw;
        this.pitch = pitch;
        if (distance < 1e-4) {
            return;
        }
        double step;
        if (this.mode == Mode.QUICK) {
            step = Math.min(distance, QUICK_MAX);
        } else if (distance <= HUMAN_MIN) {
            step = distance;
        } else {
            double eased = Math.max(HUMAN_MIN, Math.min(HUMAN_MAX, distance * HUMAN_EASE));
            step = Math.min(distance, eased * (0.85 + 0.3 * this.random.nextDouble()));
        }
        double k = step / distance;
        float ny = yaw + (float) (dy * k);
        float np = pitch + (float) (dp * k);
        if (this.mode == Mode.HUMAN && step < distance) {
            ny += (float) ((this.random.nextDouble() - 0.5) * 2 * WOBBLE);
            np += (float) ((this.random.nextDouble() - 0.5) * 2 * WOBBLE);
        }
        this.yaw = ny;
        this.pitch = Math.max(-90f, Math.min(90f, np));
    }

    public float yaw() {
        return this.yaw;
    }

    public float pitch() {
        return this.pitch;
    }
}
