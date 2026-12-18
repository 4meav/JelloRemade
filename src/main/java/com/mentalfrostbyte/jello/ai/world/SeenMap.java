package com.mentalfrostbyte.jello.ai.world;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Jello Legit's memory of blocks the player has really seen (plan 3.1, 4.2): a bit per block, 512 bytes per section.
 * Written on the client thread (eye rays, sky-exposed surface); read by the planner. A bit appearing a moment late
 * is harmless. Memory only; cleared on world change.
 */
public final class SeenMap {
    private final Map<Long, long[]> bits = new ConcurrentHashMap<>();

    public void mark(int x, int y, int z) {
        long[] words = this.bits.computeIfAbsent(NavWorld.sectionKey(x >> 4, y >> 4, z >> 4), k -> new long[64]);
        int i = NavSection.index(x & 15, y & 15, z & 15);
        words[i >> 6] |= 1L << (i & 63);
    }

    public boolean seen(int x, int y, int z) {
        long[] words = this.bits.get(NavWorld.sectionKey(x >> 4, y >> 4, z >> 4));
        if (words == null) {
            return false;
        }
        int i = NavSection.index(x & 15, y & 15, z & 15);
        return (words[i >> 6] & 1L << (i & 63)) != 0;
    }

    /** Marks a whole column from {@code fromY} up (sky-exposed space above the surface). */
    public void markAbove(int x, int fromY, int toY, int z) {
        for (int y = fromY; y < toY; y++) {
            this.mark(x, y, z);
        }
    }

    /** The 64 words of one section (bit {@code NavSection.index}), or null when nothing in it was seen. */
    public long[] words(long sectionKey) {
        return this.bits.get(sectionKey);
    }

    public void clear() {
        this.bits.clear();
    }

    public long bytes() {
        return this.bits.size() * (512L + 48);
    }
}
