package com.mentalfrostbyte.jello.ai.mine;

import com.mentalfrostbyte.jello.ai.plan.Pos;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

/**
 * Target blocks of a Nearest known / Seen mining job: what the last scan found, plus vein blocks found while digging
 * (those go first), minus what was dug or given up on.
 */
public final class Targets {
    private final LongOpenHashSet scanned = new LongOpenHashSet();
    private final LongLinkedOpenHashSet veins = new LongLinkedOpenHashSet();
    private final LongOpenHashSet given = new LongOpenHashSet();

    /** Replaces what the scan found (vein blocks stay). */
    public void scanned(long[] positions) {
        this.scanned.clear();
        for (long p : positions) {
            if (!this.given.contains(p)) {
                this.scanned.add(p);
            }
        }
    }

    /** A block found next to one just dug: goes first. */
    public void vein(long pos) {
        if (!this.given.contains(pos)) {
            this.veins.add(pos);
        }
    }

    /** Dug, gone, or given up on: never offered again in this job. */
    public void drop(long pos) {
        this.scanned.remove(pos);
        this.veins.remove(pos);
        this.given.add(pos);
    }

    public boolean contains(long pos) {
        return this.scanned.contains(pos) || this.veins.contains(pos);
    }

    public int size() {
        return this.scanned.size() + this.veins.size();
    }

    public boolean isEmpty() {
        return this.size() == 0;
    }

    /**
     * Up to {@code k} targets to go for from {@code from}: vein blocks first (in the order found), then scanned blocks
     * nearest first.
     */
    public long[] next(long from, int k) {
        LongArrayList out = new LongArrayList(k);
        for (long p : this.veins) {
            if (out.size() >= k) {
                return out.toLongArray();
            }
            out.add(p);
        }
        if (out.size() >= k || this.scanned.isEmpty()) {
            return out.toLongArray();
        }
        long[] all = this.scanned.toLongArray();
        double[] d = new double[all.length];
        Integer[] order = new Integer[all.length];
        for (int i = 0; i < all.length; i++) {
            d[i] = Pos.dist(from, all[i]);
            order[i] = i;
        }
        java.util.Arrays.sort(order, (a, b) -> Double.compare(d[a], d[b]));
        for (int i = 0; i < order.length && out.size() < k; i++) {
            out.add(all[order[i]]);
        }
        return out.toLongArray();
    }
}
