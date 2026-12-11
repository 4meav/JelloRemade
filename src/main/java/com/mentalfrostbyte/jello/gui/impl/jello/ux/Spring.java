package com.mentalfrostbyte.jello.gui.impl.jello.ux;

/**
 * Lane UX's spring handle: a thin wrapper over lane C1's shared {@link com.mentalfrostbyte.jello.gui.base.animations.Spring}
 * (interruptible, timed by SigmaClock), so UX moves exactly like the rest of the client. UX code keeps this small API
 * (target/snap/get/peek); the presets map to C1's: {@link #DEFAULT_OMEGA} SNAPPY, {@link #SOFT_OMEGA} GENTLE,
 * {@link #FAST_OMEGA} QUICK, {@link #BOUNCY_OMEGA} BOUNCY. The values are only tags: {@code params} matches them exactly.
 */
public final class Spring {
    /** No overshoot, about 245 ms: selections, highlights. */
    public static final float DEFAULT_OMEGA = 24.0F;
    /** No overshoot, about 310 ms: panels and the pill's size. */
    public static final float SOFT_OMEGA = 20.0F;
    /** No overshoot, about 135 ms: hover and toggle feedback. */
    public static final float FAST_OMEGA = 33.0F;
    /** A little overshoot (about 7 %), for things that pop in. */
    public static final float BOUNCY_OMEGA = 1.0F;

    private final com.mentalfrostbyte.jello.gui.base.animations.Spring spring;

    public Spring(float initial) {
        this(initial, DEFAULT_OMEGA);
    }

    public Spring(float initial, float preset) {
        this.spring = new com.mentalfrostbyte.jello.gui.base.animations.Spring(params(preset), initial);
    }

    private static com.mentalfrostbyte.jello.gui.base.animations.Spring.Params params(float preset) {
        if (preset == SOFT_OMEGA) {
            return com.mentalfrostbyte.jello.gui.base.animations.Spring.GENTLE;
        } else if (preset == BOUNCY_OMEGA) {
            return com.mentalfrostbyte.jello.gui.base.animations.Spring.BOUNCY;
        } else if (preset == FAST_OMEGA) {
            return com.mentalfrostbyte.jello.gui.base.animations.Spring.QUICK;
        }
        return com.mentalfrostbyte.jello.gui.base.animations.Spring.SNAPPY;
    }

    /** Sets where the spring goes; the current motion carries over. */
    public Spring target(float target) {
        this.spring.setTarget(target);
        return this;
    }

    /** Sets where the spring goes and how it moves there (a preset above); the current motion carries over. */
    public Spring target(float target, float preset) {
        this.spring.setTarget(target, params(preset));
        return this;
    }

    /** Jumps to {@code value} with no motion. */
    public Spring snap(float value) {
        this.spring.snapTo(value);
        return this;
    }

    public float target() {
        return this.spring.getTarget();
    }

    /** The position now. */
    public float get() {
        return this.spring.get();
    }

    /** Same as {@link #get()}: the shared spring is driven by its clock, not by calls. */
    public float peek() {
        return this.spring.get();
    }

    public boolean settled() {
        return this.spring.isSettled();
    }
}
