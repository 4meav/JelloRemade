package com.mentalfrostbyte.jello.gui.base.animations;

import com.mentalfrostbyte.jello.gui.host.SigmaClock;

/**
 * A damped spring: the shared motion helper for Sigma's GUI.
 *
 * <p>Unlike {@link Animation}, which plays a fixed-length curve, a spring holds a value, a velocity and a target.
 * {@link #setTarget} changes only the target, so an animation reversed or retargeted mid-flight carries its velocity
 * and never jumps. Time comes from {@link SigmaClock}, so capture mode (lane V) gets the same motion for the same clock
 * steps.
 *
 * <p>Usage: keep one spring per animated property, call {@link #setTarget} when the state changes (opened, hovered,
 * selected) and read {@link #get} while drawing. Values are unbounded: a bouncy spring overshoots its target, so clamp
 * with {@link #get01} where a value must stay in 0..1 (alpha).
 *
 * <p>The presets settle (stay within 1% of the travel) in 245 to 310 ms and come to rest on the target by 350 ms.
 */
public final class Spring {
    /**
     * @param response seconds for one undamped oscillation; smaller is faster
     * @param damping  damping ratio: 1 is critically damped (no overshoot), below 1 overshoots
     */
    public record Params(float response, float damping) {
    }

    /** No overshoot; settles in about 245 ms, at rest by 280 ms. Fades, heights, hover and closing motion. */
    public static final Params SNAPPY = new Params(0.22F, 1.0F);
    /** About 7% overshoot; settles in about 265 ms, at rest by 320 ms. Opening motion (replaces easeOutBack and elastic curves). */
    public static final Params BOUNCY = new Params(0.27F, 0.62F);
    /** No overshoot; settles in about 310 ms, at rest by 350 ms. Large moves such as shared-element transitions. */
    public static final Params GENTLE = new Params(0.28F, 1.0F);
    /** No overshoot; settles in about 135 ms, at rest by 155 ms. Hover and toggle feedback. */
    public static final Params QUICK = new Params(0.12F, 1.0F);

    /** Fixed integration step (240 Hz), so the motion does not depend on the frame rate. */
    private static final float STEP_SECONDS = 1.0F / 240.0F;
    /** Longest gap replayed after the spring was not read for a while (every preset has settled by then). */
    private static final float MAX_GAP_SECONDS = 1.0F;

    private float omega;
    private float dampingCoefficient;
    private float value;
    private float velocity;
    private float target;
    private float precision = 0.005F;
    private boolean settled = true;
    private long lastMillis = SigmaClock.millis();
    private float pendingSeconds;

    public Spring(Params params) {
        this(params, 0.0F);
    }

    public Spring(Params params, float initial) {
        this.setParams(params);
        this.value = initial;
        this.target = initial;
    }

    /** Changes stiffness and damping, keeping the value and velocity. */
    public Spring setParams(Params params) {
        this.omega = (float) (Math.PI * 2.0 / params.response());
        this.dampingCoefficient = 2.0F * params.damping() * this.omega;
        return this;
    }

    /**
     * How close to the target counts as settled; a settled spring snaps exactly onto its target. The default (0.005)
     * suits 0..1 values; use about 0.25 for pixel values.
     */
    public Spring precision(float precision) {
        this.precision = precision;
        return this;
    }

    /** Moves toward a new target from the current value and velocity. */
    public Spring setTarget(float target) {
        this.advance();
        if (target != this.target) {
            this.target = target;
            this.settled = false;
        }
        return this;
    }

    /** {@link #setTarget(float)} with new stiffness and damping (for example bouncy to open, snappy to close). */
    public Spring setTarget(float target, Params params) {
        this.advance();
        this.setParams(params);
        return this.setTarget(target);
    }

    /** Jumps to a value and stops there. */
    public void snapTo(float value) {
        this.value = value;
        this.target = value;
        this.velocity = 0.0F;
        this.settled = true;
        this.pendingSeconds = 0.0F;
        this.lastMillis = SigmaClock.millis();
    }

    /** Adds velocity (units per second), e.g. a scroll fling. */
    public void addVelocity(float unitsPerSecond) {
        this.advance();
        this.velocity += unitsPerSecond;
        this.settled = false;
    }

    /** Current value; may overshoot the target. */
    public float get() {
        this.advance();
        return this.value;
    }

    /** Current value clamped to 0..1. */
    public float get01() {
        return Math.max(0.0F, Math.min(1.0F, this.get()));
    }

    public float getTarget() {
        return this.target;
    }

    public float getVelocity() {
        this.advance();
        return this.velocity;
    }

    public boolean isSettled() {
        this.advance();
        return this.settled;
    }

    /** True once the spring has come to rest on {@code target}. */
    public boolean isAt(float target) {
        return this.isSettled() && this.value == target;
    }

    private void advance() {
        long now = SigmaClock.millis();
        long elapsed = now - this.lastMillis;
        this.lastMillis = now;
        if (this.settled || elapsed <= 0L) {
            return;
        }

        this.pendingSeconds = Math.min(MAX_GAP_SECONDS, this.pendingSeconds + elapsed / 1000.0F);
        while (this.pendingSeconds >= STEP_SECONDS) {
            this.pendingSeconds -= STEP_SECONDS;
            // Semi-implicit Euler: stable for these stiffnesses at 240 Hz.
            float acceleration = -this.omega * this.omega * (this.value - this.target) - this.dampingCoefficient * this.velocity;
            this.velocity += acceleration * STEP_SECONDS;
            this.value += this.velocity * STEP_SECONDS;
            if (Math.abs(this.value - this.target) < this.precision && Math.abs(this.velocity) < this.precision * this.omega) {
                this.snapTo(this.target);
                return;
            }
        }
    }
}
