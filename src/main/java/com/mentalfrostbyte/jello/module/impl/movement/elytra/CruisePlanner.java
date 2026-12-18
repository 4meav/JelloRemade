package com.mentalfrostbyte.jello.module.impl.movement.elytra;

/**
 * The cruise height: the highest ground in a corridor along the course, plus the cruise height setting, with a margin
 * when the chunks ahead aren't loaded yet. Only loaded chunks count; unknown ground is never guessed.
 */
public final class CruisePlanner {
    /** How far ahead the corridor reaches. */
    public static final int LOOK_AHEAD = 256;
    public static final int STEP = 8;
    /** Half the corridor's width. */
    public static final int HALF_WIDTH = 12;
    /** Loaded ground reaching less than this far ahead: climb by {@link #UNKNOWN_MARGIN} and fly slower. */
    public static final int SLOW_WITHIN = 160;
    /** Loaded ground reaching less than this far ahead: circle until chunks arrive. */
    public static final int HOLD_WITHIN = 64;
    public static final int UNKNOWN_MARGIN = 24;
    /** Room kept over the ground when working out {@link Plan#climbNeeded()}. */
    public static final int CLEARANCE = 6;

    private CruisePlanner() {
    }

    /**
     * @param targetY     the height to cruise at
     * @param slow        chunks ahead aren't loaded: climb, fly slower
     * @param hold        too little is loaded ahead to go on: circle
     * @param highest     the highest ground seen in the corridor, or {@link TerrainView#UNKNOWN}
     * @param loadedAhead how far ahead the ground is known (the corridor's length when all of it is)
     * @param climbNeeded the steepest climb, in blocks up per block ahead, that passes every known column of the corridor
     *                    with {@link #CLEARANCE} to spare (negative: it can sink that much and still pass; -1 at most)
     */
    public record Plan(int targetY, boolean slow, boolean hold, int highest, int loadedAhead, double climbNeeded) {
    }

    /**
     * Plans along the course from {@code (x, z)} towards {@code (toX, toZ)}; the corridor stops a little past the target.
     *
     * @param cruiseHeight blocks above the highest ground ahead
     */
    public static Plan plan(TerrainView terrain, double x, double y, double z, double toX, double toZ, int cruiseHeight) {
        double dx = toX - x;
        double dz = toZ - z;
        double remaining = Math.sqrt(dx * dx + dz * dz);
        double hx = remaining > 1.0E-3 ? dx / remaining : 0.0;
        double hz = remaining > 1.0E-3 ? dz / remaining : 1.0;
        int reach = (int) Math.min(LOOK_AHEAD, remaining + 2 * STEP);
        int highest = TerrainView.UNKNOWN;
        int loadedAhead = reach;
        double climbNeeded = -1.0;
        for (int d = 0; d <= reach; d += STEP) {
            for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w += HALF_WIDTH / 2) {
                int px = (int) Math.floor(x + hx * d - hz * w);
                int pz = (int) Math.floor(z + hz * d + hx * w);
                int ground = terrain.ground(px, pz);
                if (ground == TerrainView.UNKNOWN) {
                    loadedAhead = Math.min(loadedAhead, d);
                } else if (ground != TerrainView.VOID) {
                    highest = Math.max(highest, ground);
                    double away = Math.sqrt((double) d * d + (double) w * w);
                    if (away > 0.0) {
                        climbNeeded = Math.max(climbNeeded, (ground + CLEARANCE - y) / away);
                    }
                }
            }
        }
        int target = highest == TerrainView.UNKNOWN ? (int) Math.floor(y) : highest + cruiseHeight;
        boolean partial = loadedAhead < reach;
        boolean slow = partial && loadedAhead < SLOW_WITHIN;
        if (slow) {
            target += UNKNOWN_MARGIN;
        }
        return new Plan(target, slow, partial && loadedAhead < HOLD_WITHIN, highest, loadedAhead, climbNeeded);
    }
}
