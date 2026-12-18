package com.mentalfrostbyte.jello.atlas.data.store;

import java.util.List;

/**
 * What one world's Atlas map takes on this computer, for the Storage panel and the footer. Bytes are on disk (with what
 * is waiting to be saved counted as it was last written).
 *
 * @param dimensions   per dimension, largest first
 * @param timeline     the timeline: index, tile pack and old pictures
 * @param old          old-format map files kept for the grace period (0 when gone)
 * @param keepOldUntil when the old files go (ms since the epoch), 0 when there are none
 * @param newer        regions made by a newer Jello: read here, never written
 * @param damaged      regions that could not be read and were set aside
 * @param ready        false while the store is still reading its file list
 */
public record StoreStats(List<Dimension> dimensions, long timeline, long old, long keepOldUntil, int newer, int damaged,
                         boolean ready) {
    /**
     * @param id       the dimension id as stored ({@code overworld}, {@code the_nether}, ...)
     * @param map      surface records and file headers
     * @param caves    cave (slice) records
     * @param overview the far-zoom pictures
     * @param chunks   explored chunks
     */
    public record Dimension(String id, long map, long caves, long overview, int chunks) {
        public long total() {
            return this.map + this.caves + this.overview;
        }

        public double km2() {
            return this.chunks * 256.0 / 1.0E6;
        }
    }

    public static final StoreStats EMPTY = new StoreStats(List.of(), 0, 0, 0, 0, 0, false);

    /** The map without caves, over every dimension (far-zoom pictures included). */
    public long map() {
        long n = 0;
        for (Dimension d : this.dimensions) {
            n += d.map + d.overview;
        }
        return n;
    }

    public long caves() {
        long n = 0;
        for (Dimension d : this.dimensions) {
            n += d.caves;
        }
        return n;
    }

    /** Everything this world's map takes, old files included. */
    public long total() {
        return this.map() + this.caves() + this.timeline + this.old;
    }

    public int chunks() {
        int n = 0;
        for (Dimension d : this.dimensions) {
            n += d.chunks;
        }
        return n;
    }

    public double km2() {
        return this.chunks() * 256.0 / 1.0E6;
    }
}
