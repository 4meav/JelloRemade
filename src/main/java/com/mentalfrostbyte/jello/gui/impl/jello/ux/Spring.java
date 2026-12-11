package com.mentalfrostbyte.jello.gui.impl.jello.ux;

/**
 * A critically damped spring (no overshoot), driven by wall-clock time. Interruptible: changing the target mid-way
 * keeps the current position and velocity, so motion stays continuous. With the default stiffness it settles
 * (within 0.5 % of the distance) in about 280 ms.
 * <p>Lane UX keeps every animation behind this one class; if lane C1 exposes a shared spring, only this class changes.
 */
public final class Spring {
    /** Angular frequency: settle time is about 6.6 / omega seconds for a critically damped spring. */
    public static final float DEFAULT_OMEGA = 24.0F;
    /** A slower spring for large moves (panels, the pill's size): about 330 ms. */
    public static final float SOFT_OMEGA = 20.0F;
    /** A quick one for small hover feedback: about 200 ms. */
    public static final float FAST_OMEGA = 33.0F;

    private final float omega;
    private float value;
    private float velocity;
    private float target;
    private long lastNanos;

    public Spring(float initial) {
        this(initial, DEFAULT_OMEGA);
    }

    public Spring(float initial, float omega) {
        this.value = initial;
        this.target = initial;
        this.omega = omega;
        this.lastNanos = System.nanoTime();
    }

    /** Sets where the spring goes; the current motion carries over. */
    public Spring target(float target) {
        this.target = target;
        return this;
    }

    /** Jumps to {@code value} with no motion. */
    public Spring snap(float value) {
        this.value = value;
        this.target = value;
        this.velocity = 0.0F;
        this.lastNanos = System.nanoTime();
        return this;
    }

    public float target() {
        return this.target;
    }

    /** Advances to now and returns the position. Call once or many times per frame; time, not calls, drives it. */
    public float get() {
        long now = System.nanoTime();
        float dt = Math.min(0.1F, (now - this.lastNanos) / 1.0E9F);
        this.lastNanos = now;
        if (dt <= 0.0F) {
            return this.value;
        }
        // Exact solution of x'' = -w^2 (x - t) - 2 w x' over dt (critically damped).
        float x0 = this.value - this.target;
        float v0 = this.velocity;
        float e = (float) Math.exp(-this.omega * dt);
        float c = v0 + this.omega * x0;
        float x = (x0 + c * dt) * e;
        this.velocity = (c - this.omega * (x0 + c * dt)) * e;
        this.value = this.target + x;
        if (Math.abs(x) < 1.0E-3F && Math.abs(this.velocity) < 1.0E-2F) {
            this.value = this.target;
            this.velocity = 0.0F;
        }
        return this.value;
    }

    /** The last computed position, without advancing. */
    public float peek() {
        return this.value;
    }

    public boolean settled() {
        return this.value == this.target && this.velocity == 0.0F;
    }
}
