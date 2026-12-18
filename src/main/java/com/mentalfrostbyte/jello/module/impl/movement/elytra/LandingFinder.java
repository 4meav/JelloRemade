package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import org.jspecify.annotations.Nullable;

/**
 * Finds where to come down near a point: the nearest column, ring by ring outwards, that is solid (or, when there is no
 * land within the radius, still water: you'd sink there and have to swim), with no higher column in the 3×3 around it, nothing more than a block higher or {@link #WALL} lower within {@link #CLEAR}, and nothing within
 * {@link #OPEN} blocks that sticks up more than {@link #WALL}, so the slow landing circle meets no tree or wall. When no
 * such spot exists it settles for {@link #CLEAR} blocks of room. Only loaded columns count.
 */
public final class LandingFinder {
    public static final int CLEAR = 3;
    /** Room the landing circle ({@link FlightPilot#LAND_CIRCLE}) and its drift want. */
    public static final int OPEN = 9;
    public static final int WALL = 2;

    private LandingFinder() {
    }

    /** A place to land: feet at {@code y}, with {@code room} blocks around it clear of walls (0 for a last resort). */
    public record Spot(int x, int y, int z, TerrainView.Surface surface, int room) {
        public double distanceTo(double px, double pz) {
            double dx = this.x + 0.5 - px;
            double dz = this.z + 0.5 - pz;
            return Math.sqrt(dx * dx + dz * dz);
        }
    }

    /** The nearest good spot within {@code radius} of {@code (cx, cz)}, land before water, or null. */
    public static @Nullable Spot find(TerrainView terrain, int cx, int cz, int radius) {
        Cache cache = new Cache(terrain, cx, cz, radius + OPEN);
        for (TerrainView.Surface surface : LANDING_SURFACES) {
            Spot open = find(terrain, cache, cx, cz, radius, OPEN, surface);
            Spot spot = open != null ? open : find(terrain, cache, cx, cz, radius, CLEAR, surface);
            if (spot != null) {
                return spot;
            }
        }
        return null;
    }

    private static final TerrainView.Surface[] LANDING_SURFACES = {TerrainView.Surface.SOLID, TerrainView.Surface.WATER};

    private static @Nullable Spot find(TerrainView terrain, Cache cache, int cx, int cz, int radius, int room,
                                       TerrainView.Surface surface) {
        for (int r = 0; r <= radius; r++) {
            Spot best = null;
            double bestDistance = Double.MAX_VALUE;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                        continue;
                    }
                    double distance = Math.sqrt((double) dx * dx + (double) dz * dz);
                    if (distance >= bestDistance) {
                        continue;
                    }
                    Spot spot = check(terrain, cache, cx + dx, cz + dz, room);
                    if (spot != null && spot.surface() == surface) {
                        best = spot;
                        bestDistance = distance;
                    }
                }
            }
            if (best != null) {
                return best;
            }
        }
        return null;
    }

    /**
     * The nearest column that is at least not a hazard (solid, water or leaves, any slope), for when no good spot exists:
     * the last resort is to come down somewhere that won't burn you. Null if none is loaded.
     */
    public static @Nullable Spot findAny(TerrainView terrain, int cx, int cz, int radius) {
        for (int r = 0; r <= radius; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                        continue;
                    }
                    int x = cx + dx;
                    int z = cz + dz;
                    int ground = terrain.ground(x, z);
                    TerrainView.Surface surface = terrain.surface(x, z);
                    if (TerrainView.known(ground) && surface != TerrainView.Surface.HAZARD && surface != TerrainView.Surface.NONE) {
                        return new Spot(x, ground, z, surface, 0);
                    }
                }
            }
        }
        return null;
    }

    /** True when the column at {@code (x, z)} is a good spot. */
    public static boolean landable(TerrainView terrain, int x, int z) {
        return check(terrain, new Cache(terrain, x, z, CLEAR), x, z, CLEAR) != null;
    }

    private static @Nullable Spot check(TerrainView terrain, Cache cache, int x, int z, int room) {
        int ground = cache.ground(x, z);
        if (!TerrainView.known(ground)) {
            return null;
        }
        TerrainView.Surface surface = terrain.surface(x, z);
        if (surface != TerrainView.Surface.SOLID && surface != TerrainView.Surface.WATER) {
            return null;
        }
        for (int dx = -room; dx <= room; dx++) {
            for (int dz = -room; dz <= room; dz++) {
                int around = cache.ground(x + dx, z + dz);
                if (!TerrainView.known(around)) {
                    return null;
                }
                int ring = Math.max(Math.abs(dx), Math.abs(dz));
                // the touchdown: nothing higher right around it (a step there is a bump), at most a block lower; a
                // little further out no drop either, so the spot is no pillar or ledge the last turn could pass under
                boolean bad = ring <= 1 ? around > ground || around < ground - 1
                        : ring <= CLEAR ? around > ground + 1 || around < ground - WALL
                        : around > ground + WALL;
                if (bad) {
                    return null;
                }
            }
        }
        return new Spot(x, ground, z, surface, room);
    }

    /** The ground of a square around the search, read once per column. */
    private static final class Cache {
        private final TerrainView terrain;
        private final int minX;
        private final int minZ;
        private final int size;
        private final int[] ground;
        private final boolean[] read;

        Cache(TerrainView terrain, int cx, int cz, int radius) {
            this.terrain = terrain;
            this.minX = cx - radius;
            this.minZ = cz - radius;
            this.size = radius * 2 + 1;
            this.ground = new int[this.size * this.size];
            this.read = new boolean[this.size * this.size];
        }

        int ground(int x, int z) {
            int ix = x - this.minX;
            int iz = z - this.minZ;
            if (ix < 0 || iz < 0 || ix >= this.size || iz >= this.size) {
                return this.terrain.ground(x, z);
            }
            int index = ix * this.size + iz;
            if (!this.read[index]) {
                this.ground[index] = this.terrain.ground(x, z);
                this.read[index] = true;
            }
            return this.ground[index];
        }
    }
}
