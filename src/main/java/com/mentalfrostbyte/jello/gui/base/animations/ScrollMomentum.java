package com.mentalfrostbyte.jello.gui.base.animations;

import com.mentalfrostbyte.jello.gui.host.SigmaClock;

/**
 * Momentum scrolling with rubber-band edges, for any scrolled list.
 *
 * <p>{@link #fling} adds velocity that friction bleeds off, so a wheel notch glides its distance and fast notches build
 * speed. Past either end a critically damped spring pulls the position back to the edge, so the list overshoots a
 * little and settles instead of stopping dead. Time comes from {@link SigmaClock}, like {@link Spring}.
 *
 * <p>Usage: call {@link #fling} on input, {@link #snapTo} when something else moves the list (a dragged scroll bar,
 * restored state), and read {@link #update} each frame with the current scroll range. The returned position may be
 * outside the range while rubber-banding.
 */
public final class ScrollMomentum {
    /** Fixed integration step (240 Hz), as in {@link Spring}. */
    private static final float STEP_SECONDS = 1.0F / 240.0F;
    private static final float MAX_GAP_SECONDS = 1.0F;
    /** Friction time constant: a fling of v px/s coasts v * FRICTION_SECONDS px and settles in about 0.4 s. */
    private static final float FRICTION_SECONDS = 0.12F;
    /** Edge spring, critically damped; settles in about 330 ms. */
    private static final float EDGE_OMEGA = (float) (Math.PI * 2.0 / 0.3);
    /** Farthest the list overshoots an end (px): faster flings are slowed to this on reaching the edge. */
    private static final float MAX_OVERSHOOT = 48.0F;
    /** A critically damped spring entered at speed v overshoots v / (omega * e); this is the speed for MAX_OVERSHOOT. */
    private static final float MAX_EDGE_SPEED = MAX_OVERSHOOT * EDGE_OMEGA * (float) Math.E;
    /** Below this speed (px/s) inside the range, the list stops. */
    private static final float REST_SPEED = 2.0F;

    private float position;
    private float velocity;
    private long lastMillis = SigmaClock.millis();
    private float pendingSeconds;

    /** Adds enough velocity to glide {@code distance} pixels (negative scrolls up) on top of any current motion. */
    public void fling(float distance) {
        if (this.velocity == 0.0F) {
            // At rest the clock may not have been read for a while (list hidden): start timing from now.
            this.lastMillis = SigmaClock.millis();
            this.pendingSeconds = 0.0F;
        }

        this.velocity += distance / FRICTION_SECONDS;
    }

    /** Jumps to a position and stops. */
    public void snapTo(float position) {
        this.position = position;
        this.velocity = 0.0F;
        this.pendingSeconds = 0.0F;
        this.lastMillis = SigmaClock.millis();
    }

    public boolean isMoving() {
        return this.velocity != 0.0F;
    }

    /** Where the current glide comes to rest, ignoring the range: the position plus the distance friction still allows. */
    public float restingPosition() {
        return this.position + this.velocity * FRICTION_SECONDS;
    }

    /** The position last computed by {@link #update}. */
    public float getPosition() {
        return this.position;
    }

    /** Advances to now within {@code [min, max]} (max below min counts as min) and returns the position. */
    public float update(float min, float max) {
        max = Math.max(min, max);
        long now = SigmaClock.millis();
        long elapsed = now - this.lastMillis;
        this.lastMillis = now;
        boolean outside = this.position < min || this.position > max;
        if ((this.velocity == 0.0F && !outside) || elapsed <= 0L) {
            return this.position;
        }

        this.pendingSeconds = Math.min(MAX_GAP_SECONDS, this.pendingSeconds + elapsed / 1000.0F);
        while (this.pendingSeconds >= STEP_SECONDS) {
            this.pendingSeconds -= STEP_SECONDS;
            float edge = this.position < min ? min : (this.position > max ? max : Float.NaN);
            if (!Float.isNaN(edge)) {
                float outward = Math.signum(this.position - edge);
                if (this.velocity * outward > MAX_EDGE_SPEED) {
                    this.velocity = MAX_EDGE_SPEED * outward;
                }
            }

            float acceleration = Float.isNaN(edge)
                    ? -this.velocity / FRICTION_SECONDS
                    : -EDGE_OMEGA * EDGE_OMEGA * (this.position - edge) - 2.0F * EDGE_OMEGA * this.velocity;
            this.velocity += acceleration * STEP_SECONDS;
            this.position += this.velocity * STEP_SECONDS;

            if (Float.isNaN(edge)) {
                if (Math.abs(this.velocity) < REST_SPEED) {
                    this.velocity = 0.0F;
                    this.pendingSeconds = 0.0F;
                    break;
                }
            } else if (Math.abs(this.position - edge) < 0.25F && Math.abs(this.velocity) < REST_SPEED * 4.0F) {
                this.position = edge;
                this.velocity = 0.0F;
                this.pendingSeconds = 0.0F;
                break;
            }
        }

        return this.position;
    }
}
