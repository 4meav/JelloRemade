package com.mentalfrostbyte.jello.ai.world;

/**
 * What the planner reads (plan 3.8): nav ids by block position, from any thread, never blocking. Implementations are
 * {@link NavGrid} (the live cache), {@link SeenView} (Jello Legit) and the tests' ASCII worlds.
 */
public interface NavWorld {
    NavTable table();

    /** The section at section coordinates, or null when not loaded or outside the world. */
    NavSection section(int sx, int sy, int sz);

    /** Lowest block Y (inclusive). Below it everything is {@link Nav#UNKNOWN}. */
    int minY();

    /** Highest block Y (exclusive). Above it, loaded columns are air. */
    int maxY();

    /** True when the chunk column holding block {@code x, z} is in the cache. */
    boolean columnLoaded(int x, int z);

    /** The nav id at a block. Slow path for callers without a cache. */
    default int id(int x, int y, int z) {
        if (y < this.minY()) {
            return NavTable.ID_UNKNOWN;
        }
        if (y >= this.maxY()) {
            return this.columnLoaded(x, z) ? NavTable.ID_AIR : NavTable.ID_UNKNOWN;
        }
        NavSection section = this.section(x >> 4, y >> 4, z >> 4);
        return section == null ? NavTable.ID_UNKNOWN : section.get(x & 15, y & 15, z & 15);
    }

    /** The nav entry at a block. */
    default int entry(int x, int y, int z) {
        return this.table().entry(this.id(x, y, z));
    }

    /** Packs section coordinates into one key (x and z 22 bits, y 20 bits). */
    static long sectionKey(int sx, int sy, int sz) {
        return ((long) sx & 0x3FFFFF) << 42 | ((long) sz & 0x3FFFFF) << 20 | (long) sy & 0xFFFFF;
    }

    /** Packs chunk coordinates into one key. */
    static long columnKey(int cx, int cz) {
        return (long) cx << 32 | cz & 0xFFFFFFFFL;
    }
}
