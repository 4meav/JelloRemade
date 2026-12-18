package com.mentalfrostbyte.jello.cosmetics;

/**
 * How one player's wings move, stepped once a frame from what the player is doing and read as a {@link WingPose}:
 * <ul>
 *   <li>standing: folded, breathing slowly, with a short stretch now and then (every 6 to 9 seconds);</li>
 *   <li>walking: folded; sprinting: folded, swept back and lifted; sneaking: pressed tight and low;</li>
 *   <li>jumping: open with one strong downstroke; falling: held open in a glide, trembling slightly;</li>
 *   <li>flying (creative, or hovering in the air): steady flaps a little over once a second, a quick downstroke and a
 *   slower upstroke, the tips trailing each stroke;</li>
 *   <li>in water or climbing: folded.</li>
 * </ul>
 * Everything eases, so switching states never jumps. Pure Java, no allocation.
 */
final class WingMotion {
    /** What the wings look like now. */
    final WingPose pose = new WingPose();

    private float spread;
    private float sweep;
    private float tuck;
    private float flap;
    private float lag;
    private float lastFlap;
    /** Flight stroke phase, 0..1 a stroke. */
    private float phase;
    /** Seconds since take-off (the jump's downstroke), or a large number. */
    private float sinceJump = 99.0F;
    /** Seconds in the air with little vertical speed: hovering, so it flaps. */
    private float hover;
    private boolean wasAir;
    /** Standing still: seconds until the next stretch, and the stretch's own clock (negative when none). */
    private float untilStretch = 4.0F;
    private float stretch = -1.0F;
    private int stretches;

    /**
     * Steps the motion by {@code dt} seconds.
     *
     * @param air    off the ground (and not in water or on a ladder)
     * @param flying flying in creative (the local player; others are guessed from hovering)
     * @param vy     vertical speed, blocks a tick
     * @param moving moving across the ground
     */
    void update(float dt, float time, boolean air, boolean flying, boolean water, boolean sprint, boolean sneak, float vy, boolean moving) {
        dt = Math.max(0.0F, Math.min(dt, 0.1F));
        if (air && !this.wasAir && vy > 0.05F) {
            this.sinceJump = 0.0F;
        }
        this.wasAir = air;
        this.sinceJump += dt;
        this.hover = air && Math.abs(vy) < 0.06F ? this.hover + dt : 0.0F;
        boolean flaps = air && (flying || this.hover > 0.6F);

        // stretches: only standing still on the ground
        boolean idle = !air && !water && !moving && !sneak;
        if (idle && this.stretch < 0.0F) {
            this.untilStretch -= dt;
            if (this.untilStretch <= 0.0F) {
                this.stretch = 0.0F;
                this.stretches++;
                this.untilStretch = 6.0F + 3.0F * CosmeticAtlas.hash(this.stretches, 7);
            }
        } else if (!idle) {
            this.stretch = -1.0F;
            this.untilStretch = Math.max(this.untilStretch, 2.0F);
        }
        float stretchOpen = 0.0F;
        float stretchFlap = 0.0F;
        if (this.stretch >= 0.0F) {
            this.stretch += dt;
            float t = this.stretch / STRETCH_SECONDS;
            if (t >= 1.0F) {
                this.stretch = -1.0F;
            } else {
                // open part way, give one slow beat, fold again
                stretchOpen = 0.42F * (float) Math.sin(Math.PI * t);
                stretchFlap = 0.16F * (float) Math.sin(Math.PI * 2.0 * t);
            }
        }

        float target = air ? 1.0F : stretchOpen;
        this.spread = approach(this.spread, target, dt * (air ? 4.5F : 3.0F));
        this.sweep = approach(this.sweep, sprint && !air && !water ? 1.0F : 0.0F, dt * 4.0F);
        this.tuck = approach(this.tuck, sneak ? 1.0F : water ? 0.5F : 0.0F, dt * 5.0F);

        // the stroke
        float wanted;
        if (flaps) {
            this.phase = (this.phase + dt * 1.25F) % 1.0F;
            wanted = stroke(this.phase) * 0.46F;
        } else if (air && this.sinceJump < JUMP_SECONDS) {
            // one beat from raised to low
            float t = this.sinceJump / JUMP_SECONDS;
            wanted = 0.5F * (float) Math.cos(Math.PI * t);
        } else if (air) {
            // gliding: held a little low, trembling in the wind
            wanted = -0.06F + 0.025F * (float) Math.sin(time * 23.0F) + 0.015F * (float) Math.sin(time * 37.0F);
        } else {
            // folded: a slow breath
            wanted = 0.03F * (float) Math.sin(time * 1.6F) + stretchFlap;
        }
        this.flap = flaps || air && this.sinceJump < JUMP_SECONDS ? wanted : approach(this.flap, wanted, dt * 3.0F);
        // the tips trail the stroke: they lag behind its speed
        float speed = dt > 0.0F ? (this.flap - this.lastFlap) / dt : 0.0F;
        this.lastFlap = this.flap;
        this.lag = approach(this.lag, clamp(speed * 0.09F, -0.32F, 0.32F), dt * 10.0F);

        this.pose.spread = smooth(clamp(this.spread, 0.0F, 1.0F));
        this.pose.flap = this.flap * Math.max(this.pose.spread, 0.25F);
        this.pose.lag = this.lag * this.pose.spread;
        this.pose.sweep = smooth(this.sweep);
        this.pose.tuck = smooth(this.tuck);
        this.pose.time = time;
    }

    /** The Wardrobe preview: held open (or folded) and beating gently. */
    void preview(float time, float spread) {
        float flap = 0.22F * (float) Math.sin(time * 2.4F);
        this.pose.spread = spread;
        this.pose.flap = spread * flap;
        this.pose.lag = spread * 0.12F * (float) Math.cos(time * 2.4F);
        this.pose.sweep = 0.0F;
        this.pose.tuck = 0.0F;
        this.pose.time = time;
    }

    static final float STRETCH_SECONDS = 1.6F;
    static final float JUMP_SECONDS = 0.45F;

    /** One flight stroke over phase 0..1: down fast (0..0.4), up slower (0.4..1); +1 raised, -1 low. */
    static float stroke(float phase) {
        if (phase < 0.4F) {
            return (float) Math.cos(Math.PI * phase / 0.4F);
        }
        return -(float) Math.cos(Math.PI * (phase - 0.4F) / 0.6F);
    }

    private static float approach(float from, float to, float step) {
        return from < to ? Math.min(to, from + step) : Math.max(to, from - step);
    }

    private static float smooth(float x) {
        return x * x * (3.0F - 2.0F * x);
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    float spread() {
        return this.pose.spread;
    }
}
