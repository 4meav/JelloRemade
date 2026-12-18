package com.mentalfrostbyte.jello.ai.mine;

import com.mentalfrostbyte.jello.ai.plan.Pos;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.util.function.LongPredicate;

/** Vein follow (plan 4.1): the ore blocks joined to one, diagonals included, as ore veins are. */
public final class Veins {
    private Veins() {
    }

    /**
     * Target blocks connected to {@code from} through target blocks (26 neighbours), nearest first in search order,
     * {@code from} itself left out.
     *
     * @param max    at most this many
     * @param radius and at most this far from {@code from} on any axis
     */
    public static LongArrayList around(long from, LongPredicate target, int max, int radius) {
        LongArrayList out = new LongArrayList();
        LongOpenHashSet visited = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        visited.add(from);
        queue.enqueue(from);
        while (!queue.isEmpty() && out.size() < max) {
            long at = queue.dequeueLong();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) {
                            continue;
                        }
                        long p = Pos.offset(at, dx, dy, dz);
                        if (Math.abs(Pos.x(p) - Pos.x(from)) > radius || Math.abs(Pos.y(p) - Pos.y(from)) > radius
                                || Math.abs(Pos.z(p) - Pos.z(from)) > radius || !visited.add(p) || !target.test(p)) {
                            continue;
                        }
                        out.add(p);
                        queue.enqueue(p);
                        if (out.size() >= max) {
                            return out;
                        }
                    }
                }
            }
        }
        return out;
    }

    /** Target blocks touching any face of {@code cells} (what digging them opened up). */
    public static LongArrayList exposed(long[] cells, LongPredicate target) {
        LongArrayList out = new LongArrayList();
        LongOpenHashSet seen = new LongOpenHashSet();
        for (long c : cells) {
            seen.add(c);
        }
        for (long c : cells) {
            for (int face = 0; face < 6; face++) {
                long p = Pos.offset(c, FACE_X[face], FACE_Y[face], FACE_Z[face]);
                if (seen.add(p) && target.test(p)) {
                    out.add(p);
                }
            }
        }
        return out;
    }

    private static final int[] FACE_X = {0, 0, 0, 0, -1, 1};
    private static final int[] FACE_Y = {-1, 1, 0, 0, 0, 0};
    private static final int[] FACE_Z = {0, 0, -1, 1, 0, 0};
}
