package com.mentalfrostbyte.jello.cosmetics;

/**
 * How a pair of wings is held this frame ({@link WingMotion} fills it, {@link WingRig} draws from it). Angles in
 * radians; lengths in model pixels.
 */
final class WingPose {
    /** 0 folded on the back, 1 open. */
    float spread;
    /** The stroke: positive raises the wings about the shoulders. */
    float flap;
    /** How far the tips trail behind the stroke (bends the wrist against the flap). */
    float lag;
    /** 0..1: swept back and lifted (sprinting). */
    float sweep;
    /** 0..1: pressed tight and low (sneaking). */
    float tuck;
    /** Extra lean of folded wings off the back, so they ride over a swinging cape. */
    float lift;
    /** How far behind the skin the wings attach (more over a chestplate). */
    float rootZ = 2.45F;
    /** Seconds, for flicker and flutter. */
    float time;

    WingPose set(float spread, float flap) {
        this.spread = spread;
        this.flap = flap;
        this.lag = 0.0F;
        this.sweep = 0.0F;
        this.tuck = 0.0F;
        this.lift = 0.0F;
        this.rootZ = 2.45F;
        return this;
    }

    void copy(WingPose other) {
        this.spread = other.spread;
        this.flap = other.flap;
        this.lag = other.lag;
        this.sweep = other.sweep;
        this.tuck = other.tuck;
        this.lift = other.lift;
        this.rootZ = other.rootZ;
        this.time = other.time;
    }
}
