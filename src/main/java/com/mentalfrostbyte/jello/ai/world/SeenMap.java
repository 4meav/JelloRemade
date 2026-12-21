package com.mentalfrostbyte.jello.ai.world;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Jello Legit's memory of blocks the player has really seen (plan 3.1, 4.2): a bit per block, 512 bytes per section,
 * plus a "sky floor" per column: the sky-exposed surface and everything above it count as seen. Written by the world
 * cache (eye rays on its worker, surfaces on the client thread); read by the planner. A bit appearing a moment late
 * is harmless. Memory only; cleared on world change.
 */
public final class SeenMap {
    private final Map<Long, long[]> bits = new ConcurrentHashMap<>();
    private final Map<Long, short[]> sky = new ConcurrentHashMap<>();

    public void mark(int x, int y, int z) {
        mark(this.wordsFor(NavWorld.sectionKey(x >> 4, y >> 4, z >> 4)), x, y, z);
    }

    /** One section's words for {@link #mark(long[], int, int, int)}, made when missing. */
    long[] wordsFor(long sectionKey) {
        return this.bits.computeIfAbsent(sectionKey, k -> new long[64]);
    }

    /** Marks a block in its section's words (from {@link #wordsFor}). */
    static void mark(long[] words, int x, int y, int z) {
        int i = NavSection.index(x & 15, y & 15, z & 15);
        words[i >> 6] |= 1L << (i & 63);
    }

    public boolean seen(int x, int y, int z) {
        short[] floor = this.sky.get(NavWorld.columnKey(x >> 4, z >> 4));
        if (floor != null && y >= floor[(z & 15) << 4 | x & 15]) {
            return true;
        }
        long[] words = this.bits.get(NavWorld.sectionKey(x >> 4, y >> 4, z >> 4));
        if (words == null) {
            return false;
        }
        int i = NavSection.index(x & 15, y & 15, z & 15);
        return (words[i >> 6] & 1L << (i & 63)) != 0;
    }

    /**
     * Sets a chunk column's sky floor: per {@code z << 4 | x}, the Y of the top sky-exposed block; it and everything
     * above count as seen. {@link Short#MIN_VALUE} for an empty column.
     */
    public void setSky(int cx, int cz, short[] floor) {
        this.sky.put(NavWorld.columnKey(cx, cz), floor);
    }

    /** A column's sky floor, or null when not known. */
    public short[] sky(int cx, int cz) {
        return this.sky.get(NavWorld.columnKey(cx, cz));
    }

    /** The 64 words of one section (bit {@code NavSection.index}), or null when nothing in it was seen. */
    public long[] words(long sectionKey) {
        return this.bits.get(sectionKey);
    }

    /** Drops what is far from a chunk (keeps memory bounded on long trips). */
    public void trim(int cx, int cz, int radius) {
        this.bits.keySet().removeIf(key -> {
            int sx = (int) (key >> 42);
            int sz = (int) (key << 22 >> 42);
            return Math.abs(sx - cx) > radius || Math.abs(sz - cz) > radius;
        });
        this.sky.keySet().removeIf(key -> Math.abs((int) (key >> 32) - cx) > radius || Math.abs(key.intValue() - cz) > radius);
    }

    public void clear() {
        this.bits.clear();
        this.sky.clear();
    }

    public long bytes() {
        return this.bits.size() * (512L + 48) + this.sky.size() * (512L + 48);
    }
}
