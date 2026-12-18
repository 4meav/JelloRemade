package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import org.jetbrains.annotations.Nullable;

/**
 * Where "Walk to a high spot first" takes off: a spot within {@link #RADIUS} blocks that is higher than where you stand,
 * with room to jump and nothing in the way of the climb towards the destination. Height saves climbing (and rockets);
 * the walk and a walk away from the destination cost some of it back. With no open sky where you stand (under a tree or
 * a roof) or something in the way of the climb, any good spot nearby beats staying. Only loaded columns count.
 */
public final class TakeOffFinder {
    /** How far it walks at most, in rings around you. */
    public static final int RADIUS = 32;
    /** How much higher a spot must be to be worth the walk when you could take off where you stand. */
    public static final int MIN_GAIN = 5;
    /** Height one block of walking costs. */
    static final double WALK_COST = 0.25;
    /** Extra height cost of each block the walk takes you further from the destination. */
    static final double AWAY_COST = 0.25;
    /** How far towards the destination the climb must be clear. */
    static final int AHEAD = 8;
    /** How much lower than where you stand a spot may be when you need to move anyway. */
    static final int DROP = 3;

    public record Spot(int x, int y, int z) {
        public double distanceTo(double x, double z) {
            return Math.hypot(this.x + 0.5 - x, this.z + 0.5 - z);
        }
    }

    private TakeOffFinder() {
    }

    /**
     * The best spot to walk to before taking off from {@code (px, py, pz)} for {@code (toX, toZ)}, or null when where
     * you stand is as good (or nothing nearby is better).
     */
    public static @Nullable Spot find(TerrainView terrain, double px, double py, double pz, double toX, double toZ) {
        int cx = (int) Math.floor(px);
        int cz = (int) Math.floor(pz);
        LandingFinder.Cache cache = new LandingFinder.Cache(terrain, cx, cz, RADIUS + AHEAD + 1);
        int here = (int) Math.floor(py + 1.0E-6);
        int above = cache.ground(cx, cz);
        boolean roofed = TerrainView.known(above) && above > here;
        boolean stuck = roofed || !clearAhead(cache, cx, cz, here, toX, toZ);
        double from = Math.hypot(toX - px, toZ - pz);

        Spot best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int x = cx - RADIUS; x <= cx + RADIUS; x++) {
            for (int z = cz - RADIUS; z <= cz + RADIUS; z++) {
                if (x == cx && z == cz) {
                    continue;
                }
                int y = cache.ground(x, z);
                int gain = y - here;
                if (!TerrainView.known(y) || gain < (stuck ? -DROP : MIN_GAIN)) {
                    continue;
                }
                double walk = Math.hypot(x - cx, z - cz);
                if (walk > RADIUS) {
                    continue;
                }
                double away = Math.max(0.0, Math.hypot(toX - (x + 0.5), toZ - (z + 0.5)) - from);
                double score = gain - WALK_COST * walk - AWAY_COST * away;
                if (score <= bestScore || !stuck && score <= 0.0) {
                    continue;
                }
                if (standable(cache, x, z, y) && clearAhead(cache, x, z, y, toX, toZ)) {
                    best = new Spot(x, y, z);
                    bestScore = score;
                }
            }
        }
        return best;
    }

    /** Solid to stand on, and the columns around no more than a step up and nothing that hurts. */
    private static boolean standable(TerrainView cache, int x, int z, int y) {
        if (cache.surface(x, z) != TerrainView.Surface.SOLID) {
            return false;
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                int ground = cache.ground(x + dx, z + dz);
                TerrainView.Surface surface = cache.surface(x + dx, z + dz);
                if (!TerrainView.known(ground) || ground > y + 1 || surface == TerrainView.Surface.HAZARD) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Nothing taller than the climb in the first {@link #AHEAD} blocks towards the destination. */
    private static boolean clearAhead(TerrainView cache, int x, int z, int y, double toX, double toZ) {
        double dx = toX - (x + 0.5);
        double dz = toZ - (z + 0.5);
        double length = Math.hypot(dx, dz);
        if (length < 1.0) {
            return true;
        }
        for (int step = 1; step <= AHEAD; step++) {
            int ax = (int) Math.floor(x + 0.5 + dx / length * step);
            int az = (int) Math.floor(z + 0.5 + dz / length * step);
            int ground = cache.ground(ax, az);
            if (TerrainView.known(ground) && ground > y + 1 + step * FlightCardProfile.CLIMB_SLOPE) {
                return false;
            }
        }
        return true;
    }
}
