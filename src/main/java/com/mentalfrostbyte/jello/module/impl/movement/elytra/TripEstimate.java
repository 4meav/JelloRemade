package com.mentalfrostbyte.jello.module.impl.movement.elytra;

/**
 * Rough numbers for a trip, from the glide table in the plan: cruise at 30 blocks a second, lose a block of height per
 * 10 blocks flown, gain about 30 blocks per rocket, come down at 6 blocks a second at the end (12 in the steep drop an
 * emergency landing starts with). An elytra wears one use per second of gliding.
 *
 * @param seconds    the whole trip
 * @param rockets    rockets it will likely burn
 * @param usesNeeded elytra uses it needs, with a margin
 */
public record TripEstimate(int seconds, int rockets, int usesNeeded) {
    public static final double CRUISE_SPEED = 30.0;
    public static final double GLIDE_RATIO = 10.0;
    public static final double ROCKET_GAIN = 30.0;
    public static final double CLIMB_SPEED = 20.0;
    public static final double LAND_SINK = 6.0;
    /** The flare at the end climbs about this much before the slow descent. */
    public static final double FLARE_GAIN = 20.0;
    /** The steep drop ({@link FlightPilot#DROP_PITCH}) sinks about 16 blocks a second; 12 leaves a margin. */
    public static final double DROP_SINK = 12.0;

    /**
     * @param distance  horizontal blocks to the target
     * @param y         the height now
     * @param cruiseY   the height it will cruise at
     * @param landY     the landing ground's height (feet), or {@link TerrainView#UNKNOWN} (taken as 64)
     */
    public static TripEstimate of(double distance, double y, double cruiseY, int landY) {
        double land = TerrainView.known(landY) ? landY : 64.0;
        double climb = Math.max(0.0, cruiseY - y);
        double glideLoss = distance / GLIDE_RATIO;
        int rockets = (int) Math.ceil((climb + glideLoss) / ROCKET_GAIN);
        double descent = Math.max(0.0, cruiseY - land) + FLARE_GAIN;
        double seconds = distance / CRUISE_SPEED + climb / CLIMB_SPEED + descent / LAND_SINK;
        int total = (int) Math.ceil(seconds);
        return new TripEstimate(total, rockets, total + 5);
    }

    /** How far a glide with no rockets gets from {@code height} blocks above the landing ground. */
    public static double glideReach(double height) {
        return Math.max(0.0, height) * (GLIDE_RATIO - 1.0);
    }

    /** Seconds a slow landing from {@code height} blocks above the ground takes (the elytra must last that long). */
    public static int secondsToLand(double height) {
        double h = Math.max(0.0, height);
        double drop = Math.max(0.0, h - FlightPilot.DROP_HEIGHT);
        return (int) Math.ceil(drop / DROP_SINK + (h - drop + FLARE_GAIN) / LAND_SINK);
    }
}
