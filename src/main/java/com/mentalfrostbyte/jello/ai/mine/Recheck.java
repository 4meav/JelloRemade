package com.mentalfrostbyte.jello.ai.mine;

import com.mentalfrostbyte.jello.ai.plan.Pos;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.util.function.LongPredicate;

/**
 * The blocks an area job broke, looked at again before it says done (CR-B5-AI-RECHECK; the user: "Yes, re-check"):
 * after lag the server puts back blocks the client already broke. Where it puts them back on purpose (a protected area)
 * digging again is no use, so the rounds are few and end early. Pure: the job says what is solid.
 */
public final class Recheck {
    /** Times the blocks that came back are dug again. */
    public static final int ROUNDS = 3;
    /** More than this many to dig, and no fewer than last time: no use. */
    static final int FEW = 8;
    /** Blocks that came back each time, with most of what was dug back too: the whole area is protected. */
    static final int STUBBORN = 5;

    private final LongOpenHashSet dug = new LongOpenHashSet();
    /** Not dug: they lie behind a block that kept coming back. */
    private final LongOpenHashSet skipped = new LongOpenHashSet();
    private final LongOpenHashSet stubborn = new LongOpenHashSet();
    private final LongOpenHashSet todo = new LongOpenHashSet();
    private int rounds;
    private boolean cameBack;
    private int todoBefore = Integer.MAX_VALUE;
    private int backBefore = Integer.MAX_VALUE;

    public void dug(long pos) {
        this.dug.add(pos);
        this.skipped.remove(pos);
        this.todo.remove(pos);
    }

    /** {@code pos} came back every time it was broken; false when that was known. */
    public boolean stubborn(long pos) {
        return this.stubborn.add(pos);
    }

    /** The blocks that came back every time: walks go around them. */
    public long[] stubborn() {
        return this.stubborn.toLongArray();
    }

    /** The job went on without digging {@code pos}. */
    public void skipped(long pos) {
        if (!this.dug.contains(pos)) {
            this.skipped.add(pos);
        }
    }

    /** Blocks broken, each counted once. */
    public int count() {
        return this.dug.size();
    }

    /** Nothing stays gone here: digging the rest of the area is no use either. */
    public boolean hopeless(LongPredicate solid) {
        return this.stubborn.size() >= STUBBORN && this.mostBack(this.back(solid));
    }

    private boolean mostBack(int back) {
        return back * 2 > this.dug.size();
    }

    private int back(LongPredicate solid) {
        int n = 0;
        for (LongIterator it = this.dug.iterator(); it.hasNext(); ) {
            if (solid.test(it.nextLong())) {
                n++;
            }
        }
        return n;
    }

    /** Looks at every broken block again; true when there is something worth digging ({@link #next}). */
    public boolean look(LongPredicate solid) {
        this.todo.clear();
        this.add(this.dug, solid);
        int back = this.todo.size();
        boolean most = this.mostBack(back);
        this.cameBack = back > 0;
        if (!most) {
            this.add(this.skipped, solid);
        }
        int n = this.todo.size();
        if (n == 0 || this.rounds >= ROUNDS || n > FEW && n >= this.todoBefore
                || this.rounds > 0 && most && back >= this.backBefore && this.dug.size() > 1) {
            this.todo.clear();
            return false;
        }
        this.rounds++;
        this.todoBefore = n;
        this.backBefore = back;
        return true;
    }

    /** The last look found blocks that were dug before. */
    public boolean cameBack() {
        return this.cameBack;
    }

    private void add(LongOpenHashSet from, LongPredicate solid) {
        for (LongIterator it = from.iterator(); it.hasNext(); ) {
            long pos = it.nextLong();
            if (solid.test(pos)) {
                this.todo.add(pos);
            }
        }
    }

    /** The nearest block still to dig in this round, highest first at the same distance; {@link Long#MIN_VALUE} when none. */
    public long next(long feet) {
        long best = Long.MIN_VALUE;
        double nearest = Double.MAX_VALUE;
        for (LongIterator it = this.todo.iterator(); it.hasNext(); ) {
            long pos = it.nextLong();
            double d = Pos.dist(feet, pos);
            if (d < nearest || d == nearest && Pos.y(pos) > Pos.y(best)) {
                best = pos;
                nearest = d;
            }
        }
        return best;
    }

    /** Tried in this round, whatever came of it. */
    public void drop(long pos) {
        this.todo.remove(pos);
    }
}
