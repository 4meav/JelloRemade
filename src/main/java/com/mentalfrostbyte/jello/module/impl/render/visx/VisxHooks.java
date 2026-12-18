package com.mentalfrostbyte.jello.module.impl.render.visx;

/**
 * Switches read by the lane VISX mixins ({@code com.mentalfrostbyte.mixin.visx}). Client thread only, vanilla by
 * default.
 */
public final class VisxHooks {
    private VisxHooks() {
    }

    /**
     * TimeChanger "Lock moon phase": the {@code MoonPhase} index (0 full .. 7 waxing gibbous) the client clocks report
     * as the day number, or a negative value for the real day.
     */
    public static int moonPhase = -1;

    /** BossBar's Stacked style is on: the mixin draws the boss bars itself (merged, scaled or hidden). BossBar keeps
     * the scale at 1 and never hides here: it scales and hides around the whole overlay. */
    public static boolean bossBars;
    /** BossBar Stacked: merge bars with the same name, colour and style into one with a "×N" count. */
    public static boolean bossStack = true;
    /** Hide every boss bar. */
    public static boolean bossHide;
    /** Size of the bars and names (1 = vanilla). */
    public static float bossScale = 1.0F;
}
