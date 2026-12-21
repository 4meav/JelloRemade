package com.mentalfrostbyte.jello.ai.world;

/**
 * Feeds Jello Legit's {@link SeenMap} (plan 3.1): a fan of eye rays spread over the view, a few hundred a tick, walked
 * block by block through the nav cache. Every block a ray passes is seen; the first block it cannot see through is
 * seen and stops it. No Minecraft types, so tests drive it on ASCII worlds; the world cache runs it on its worker.
 * <p>Rays continue a low-discrepancy sequence across calls, so a still view is covered evenly within a second.
 */
public final class SeenRays {
    /** How far a ray sees through water. */
    public static final int WATER_SIGHT = 12;
    private static final double G = 1.32471795724474602596; // plastic number: the R2 sequence
    private static final double A1 = 1 / G;
    private static final double A2 = 1 / (G * G);
    /** No section has this key (it would be 33 million blocks out). */
    private static final long NO_KEY = Long.MIN_VALUE;

    private final SeenMap seen;
    private long next;
    /**
     * During one {@link #cast}: the sections its rays went through and their seen words, direct-mapped over 16 x 16 x 16
     * sections (the reach of a ray from one eye). Each map lookup boxes its key, and the rays of a cast share most of
     * their sections. Only for the nav cache itself; a wrapper such as SeenView may answer differently from its
     * sections. Same entries, same bits.
     */
    private final long[] cacheKeys = new long[4096];
    private final NavSection[] cacheSections = new NavSection[4096];
    private final long[][] cacheWords = new long[4096][];

    public SeenRays(SeenMap seen) {
        this.seen = seen;
    }

    /**
     * Casts {@code rays} rays from the eye over the view.
     *
     * @param yaw     degrees, Minecraft convention (0 = +Z, 90 = -X)
     * @param pitch   degrees, positive looks down
     * @param fov     vertical field of view in degrees
     * @param aspect  width / height
     */
    public void cast(NavWorld world, double ex, double ey, double ez, float yaw, float pitch, float fov, float aspect,
                     int rays, int maxDistance) {
        double yr = Math.toRadians(yaw);
        double pr = Math.toRadians(pitch);
        // Forward, right and up in world space (Minecraft: look = (-sin yaw cos pitch, -sin pitch, cos yaw cos pitch)).
        double fx = -Math.sin(yr) * Math.cos(pr);
        double fy = -Math.sin(pr);
        double fz = Math.cos(yr) * Math.cos(pr);
        double rx = -Math.cos(yr);
        double rz = -Math.sin(yr);
        // up = right x forward
        double ux = -rz * fy;
        double uy = rz * fx - rx * fz;
        double uz = rx * fy;
        double tanV = Math.tan(Math.toRadians(Math.min(170, fov)) / 2) * 1.1; // a little past the edges
        double tanH = tanV * aspect;
        java.util.Arrays.fill(this.cacheKeys, NO_KEY);
        java.util.Arrays.fill(this.cacheSections, null);
        java.util.Arrays.fill(this.cacheWords, null);
        for (int i = 0; i < rays; i++) {
            long n = this.next++;
            double sx = ((0.5 + A1 * n) % 1) * 2 - 1;
            double sy = ((0.5 + A2 * n) % 1) * 2 - 1;
            double dx = fx + rx * sx * tanH + ux * sy * tanV;
            double dy = fy + uy * sy * tanV;
            double dz = fz + rz * sx * tanH + uz * sy * tanV;
            this.ray(world, ex, ey, ez, dx, dy, dz, maxDistance);
        }
    }

    /** Marks the blocks touching a player standing at the given block: always known. */
    public void around(int x, int y, int z, int radius) {
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = -radius; dy <= radius + 1; dy++) {
                    this.seen.mark(x + dx, y + dy, z + dz);
                }
            }
        }
    }

    /** Walks one ray (Amanatides and Woo) and marks what it sees. */
    void ray(NavWorld world, double ox, double oy, double oz, double dx, double dy, double dz, int maxDistance) {
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-9) {
            return;
        }
        dx /= len;
        dy /= len;
        dz /= len;
        int x = (int) Math.floor(ox);
        int y = (int) Math.floor(oy);
        int z = (int) Math.floor(oz);
        int stepX = dx > 0 ? 1 : -1;
        int stepY = dy > 0 ? 1 : -1;
        int stepZ = dz > 0 ? 1 : -1;
        double tDeltaX = dx == 0 ? Double.POSITIVE_INFINITY : Math.abs(1 / dx);
        double tDeltaY = dy == 0 ? Double.POSITIVE_INFINITY : Math.abs(1 / dy);
        double tDeltaZ = dz == 0 ? Double.POSITIVE_INFINITY : Math.abs(1 / dz);
        double tMaxX = dx == 0 ? Double.POSITIVE_INFINITY : (dx > 0 ? x + 1 - ox : ox - x) * tDeltaX;
        double tMaxY = dy == 0 ? Double.POSITIVE_INFINITY : (dy > 0 ? y + 1 - oy : oy - y) * tDeltaY;
        double tMaxZ = dz == 0 ? Double.POSITIVE_INFINITY : (dz > 0 ? z + 1 - oz : oz - z) * tDeltaZ;
        int water = 0;
        double t = 0;
        // The section the ray is in, from the cast's cache (see cacheKeys) when the ray moves into another.
        NavGrid grid = world instanceof NavGrid g ? g : null;
        NavTable table = world.table();
        long sectionKey = NO_KEY;
        int slot = 0;
        NavSection section = null;
        long[] words = null;
        while (t <= maxDistance) {
            if (y < world.minY() || y >= world.maxY()) {
                return;
            }
            long key = NavWorld.sectionKey(x >> 4, y >> 4, z >> 4);
            if (key != sectionKey) {
                sectionKey = key;
                slot = (x >> 4 & 15) << 8 | (z >> 4 & 15) << 4 | y >> 4 & 15;
                if (this.cacheKeys[slot] != key) {
                    this.cacheKeys[slot] = key;
                    this.cacheSections[slot] = grid != null ? grid.section(x >> 4, y >> 4, z >> 4) : null;
                    this.cacheWords[slot] = null;
                }
                section = this.cacheSections[slot];
                words = this.cacheWords[slot];
            }
            int e = grid != null
                    ? table.entry(section == null ? NavTable.ID_UNKNOWN : section.get(x & 15, y & 15, z & 15))
                    : world.entry(x, y, z);
            if (Nav.unknown(e)) {
                return;
            }
            if (words == null) {
                words = this.seen.wordsFor(key);
                this.cacheWords[slot] = words;
            }
            SeenMap.mark(words, x, y, z);
            if (!seeThrough(e)) {
                return;
            }
            if (Nav.has(e, Nav.F_WATER) && ++water > WATER_SIGHT) {
                return;
            }
            if (tMaxX < tMaxY && tMaxX < tMaxZ) {
                x += stepX;
                t = tMaxX;
                tMaxX += tDeltaX;
            } else if (tMaxY < tMaxZ) {
                y += stepY;
                t = tMaxY;
                tMaxY += tDeltaY;
            } else {
                z += stepZ;
                t = tMaxZ;
                tMaxZ += tDeltaZ;
            }
        }
    }

    /**
     * Light passes: air, plants, water, ladders, scaffolding, panes, bars. Lava, doors, fences and walls (one entry
     * for both) and anything solid stop the eye; glass counts as solid, so Legit never knows a little less than it
     * should rather than more.
     */
    static boolean seeThrough(int e) {
        if (Nav.has(e, Nav.F_LAVA)) {
            return false;
        }
        int shape = Nav.shape(e);
        return shape == Nav.SHAPE_OPEN || shape == Nav.SHAPE_LADDER || shape == Nav.SHAPE_SCAFFOLD
                || shape == Nav.SHAPE_PARTIAL;
    }
}
