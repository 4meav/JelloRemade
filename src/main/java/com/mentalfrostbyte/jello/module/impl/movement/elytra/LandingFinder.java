package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import org.jspecify.annotations.Nullable;

/**
 * Finds where to come down near a point: the nearest column, ring by ring outwards, that is solid (or, when there is no
 * land within the radius, still water: you'd sink there and have to swim), with no higher column in the 3×3 around it, nothing more than a block higher or {@link #WALL} lower within {@link #CLEAR}, and nothing within
 * {@link #OPEN} blocks that sticks up more than {@link #WALL}, so the slow landing circle meets no tree or wall. When no
 * such spot exists it settles for {@link #CLEAR} blocks of room. On land it prefers a {@link Spot#dry() dry} spot, with
 * no water or hazard within {@link #DRY} blocks (full room first, then {@link #CLEAR}), when one is at most
 * {@link #DETOUR} blocks further out than the nearest spot: the touchdown can be a few blocks off the spot and the
 * run-out slides on, and the landing circle already shrinks to fit less room. A spot on ice is never dry: the run-out
 * slides much further there. Only loaded columns count.
 */
public final class LandingFinder {
    public static final int CLEAR = 3;
    /** Room the landing circle ({@link FlightPilot#LAND_CIRCLE}) and its drift want. */
    public static final int OPEN = 9;
    public static final int WALL = 2;
    /** Blocks of land without water or hazards wanted around a spot: touchdowns land within 5 and slide a block or two. */
    public static final int DRY = 6;
    /** How much further out (in rings) a dry spot may be than the nearest spot with the same room. */
    public static final int DETOUR = 16;

    private LandingFinder() {
    }

    /**
     * A place to land: feet at {@code y}, with {@code room} blocks around it clear of walls (0 for a last resort);
     * {@code dry} when no water or hazard is within {@link #DRY} blocks.
     */
    public record Spot(int x, int y, int z, TerrainView.Surface surface, int room, boolean dry) {
        public double distanceTo(double px, double pz) {
            double dx = this.x + 0.5 - px;
            double dz = this.z + 0.5 - pz;
            return Math.sqrt(dx * dx + dz * dz);
        }
    }

    /**
     * The nearest good spot within {@code radius} of {@code (cx, cz)}, land before water, or null. On land the nearest
     * with full room, else with {@link #CLEAR}; unless it is dry, a dry spot up to {@link #DETOUR} rings further out
     * beats it (full room first, then {@link #CLEAR}).
     */
    public static @Nullable Spot find(TerrainView terrain, int cx, int cz, int radius) {
        Cache cache = new Cache(terrain, cx, cz, radius + Math.max(OPEN, DRY));
        Spot near = null;
        for (int room : ROOMS) {
            near = find(terrain, cache, cx, cz, radius, room, TerrainView.Surface.SOLID, false);
            if (near != null) {
                break;
            }
        }
        if (near != null) {
            if (near.dry()) {
                return near;
            }
            int reach = Math.min(radius, Math.max(Math.abs(near.x() - cx), Math.abs(near.z() - cz)) + DETOUR);
            for (int room : ROOMS) {
                Spot dry = find(terrain, cache, cx, cz, reach, room, TerrainView.Surface.SOLID, true);
                if (dry != null) {
                    return dry;
                }
            }
            return near;
        }
        for (int room : ROOMS) {
            Spot water = find(terrain, cache, cx, cz, radius, room, TerrainView.Surface.WATER, false);
            if (water != null) {
                return water;
            }
        }
        return null;
    }

    /** The nearest {@link Spot#dry() dry} spot on land within {@code radius} (full room first, then {@link #CLEAR}), or null. */
    public static @Nullable Spot findDry(TerrainView terrain, int cx, int cz, int radius) {
        Cache cache = new Cache(terrain, cx, cz, radius + Math.max(OPEN, DRY));
        for (int room : ROOMS) {
            Spot dry = find(terrain, cache, cx, cz, radius, room, TerrainView.Surface.SOLID, true);
            if (dry != null) {
                return dry;
            }
        }
        return null;
    }

    private static final int[] ROOMS = {OPEN, CLEAR};

    private static @Nullable Spot find(TerrainView terrain, Cache cache, int cx, int cz, int radius, int room,
                                       TerrainView.Surface surface, boolean dry) {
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
                    // the surface first: a wide search for land over the sea skips each water column's room check
                    if (cache.surface(cx + dx, cz + dz) != surface) {
                        continue;
                    }
                    Spot spot = check(cache, cx + dx, cz + dz, room);
                    if (spot != null && spot.surface() == surface && (!dry || spot.dry())) {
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
                        return new Spot(x, ground, z, surface, 0, false);
                    }
                }
            }
        }
        return null;
    }

    /** True when the column at {@code (x, z)} is a good spot. */
    public static boolean landable(TerrainView terrain, int x, int z) {
        return check(new Cache(terrain, x, z, CLEAR), x, z, CLEAR) != null;
    }

    private static @Nullable Spot check(Cache cache, int x, int z, int room) {
        int ground = cache.ground(x, z);
        if (!TerrainView.known(ground)) {
            return null;
        }
        TerrainView.Surface surface = cache.surface(x, z);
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
        return new Spot(x, ground, z, surface, room, surface == TerrainView.Surface.SOLID && !cache.slippery(x, z) && dry(cache, x, z));
    }

    /** No water or hazard within {@link #DRY} blocks of {@code (x, z)}, and all of it loaded. */
    private static boolean dry(Cache cache, int x, int z) {
        for (int dx = -DRY; dx <= DRY; dx++) {
            for (int dz = -DRY; dz <= DRY; dz++) {
                TerrainView.Surface around = cache.surface(x + dx, z + dz);
                if (around == TerrainView.Surface.WATER || around == TerrainView.Surface.HAZARD
                        || !TerrainView.known(cache.ground(x + dx, z + dz))) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The ground and surface of a square around a search, each read once per column (also for {@link TakeOffFinder}). */
    static final class Cache implements TerrainView {
        private final TerrainView terrain;
        private final int minX;
        private final int minZ;
        private final int size;
        private final int[] ground;
        private final boolean[] read;
        private final TerrainView.Surface[] surface;

        Cache(TerrainView terrain, int cx, int cz, int radius) {
            this.terrain = terrain;
            this.minX = cx - radius;
            this.minZ = cz - radius;
            this.size = radius * 2 + 1;
            this.ground = new int[this.size * this.size];
            this.read = new boolean[this.size * this.size];
            this.surface = new TerrainView.Surface[this.size * this.size];
        }

        @Override
        public TerrainView.Surface surface(int x, int z) {
            int ix = x - this.minX;
            int iz = z - this.minZ;
            if (ix < 0 || iz < 0 || ix >= this.size || iz >= this.size) {
                return this.terrain.surface(x, z);
            }
            int index = ix * this.size + iz;
            TerrainView.Surface read = this.surface[index];
            if (read == null) {
                read = this.terrain.surface(x, z);
                this.surface[index] = read;
            }
            return read;
        }

        @Override
        public boolean slippery(int x, int z) {
            return this.terrain.slippery(x, z);
        }

        @Override
        public int ground(int x, int z) {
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
