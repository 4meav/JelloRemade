package com.mentalfrostbyte.jello.ai.mine;

import com.mentalfrostbyte.jello.ai.plan.MoveKind;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import it.unimi.dsi.fastutil.longs.LongArrayList;

/** Step building shared by the patterns. Facing is a unit (fx, fz) on one axis; right is (-fz, fx). */
final class Dig {
    /** Rough ticks for the route look: a block walked, a block broken (stone with an iron pickaxe). */
    static final double WALK_TICKS = 4.6;
    static final double BREAK_TICKS = 8;

    private Dig() {
    }

    static PathStep step(long from, long to, MoveKind kind, LongArrayList breaks, LongArrayList places) {
        double cost = (from == to ? 0 : WALK_TICKS) + BREAK_TICKS * breaks.size() + WALK_TICKS * places.size();
        return new PathStep(from, to, kind, breaks.toLongArray(), places.toLongArray(), cost);
    }

    static PathStep walk(long from, long to) {
        return new PathStep(from, to, MoveKind.WALK, new long[0], new long[0], WALK_TICKS);
    }

    /** Lateral offsets of a {@code width}-wide tunnel, the middle first: 0, 1, -1, 2, -2. */
    static int[] laterals(int width) {
        int lo = -(width - 1) / 2;
        int hi = width / 2;
        int[] out = new int[width];
        int n = 0;
        out[n++] = 0;
        for (int d = 1; n < width; d++) {
            if (d <= hi) {
                out[n++] = d;
            }
            if (-d >= lo && n < width) {
                out[n++] = -d;
            }
        }
        return out;
    }

    /**
     * The cross-section at {@code cell} (feet level) of a tunnel facing (fx, fz): each column top-down, so gravel above
     * goes first and nothing falls into a cleared block; the middle column first.
     */
    static LongArrayList crossSection(long cell, int fx, int fz, int width, int height) {
        LongArrayList out = new LongArrayList(width * height);
        int rx = -fz;
        int rz = fx;
        for (int l : laterals(width)) {
            for (int dy = height - 1; dy >= 0; dy--) {
                out.add(Pos.offset(cell, rx * l, dy, rz * l));
            }
        }
        return out;
    }

    static long ahead(long pos, int fx, int fz, int n) {
        return Pos.offset(pos, fx * n, 0, fz * n);
    }

    static long min(long a, long b) {
        return Pos.pack(Math.min(Pos.x(a), Pos.x(b)), Math.min(Pos.y(a), Pos.y(b)), Math.min(Pos.z(a), Pos.z(b)));
    }

    static long max(long a, long b) {
        return Pos.pack(Math.max(Pos.x(a), Pos.x(b)), Math.max(Pos.y(a), Pos.y(b)), Math.max(Pos.z(a), Pos.z(b)));
    }
}
