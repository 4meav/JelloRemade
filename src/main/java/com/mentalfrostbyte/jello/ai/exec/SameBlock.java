package com.mentalfrostbyte.jello.ai.exec;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

/**
 * How often one block was broken lately (CR-B5-AI-RECHECK): a block the server puts back each time must not hold a job
 * up for good. Counts outlast a replan or a second try of a leg, and run out after a while, so a crop that grew again
 * is a new block. Pure.
 */
final class SameBlock {
    /** Times the same block is broken; after that the server means it. */
    static final int TIMES = 3;
    /** A block not broken for this long starts again: 30 s. */
    static final int WINDOW = 600;
    private static final int PRUNE = 256;

    private final Long2IntOpenHashMap times = new Long2IntOpenHashMap();
    private final Long2IntOpenHashMap last = new Long2IntOpenHashMap();

    void broke(long pos, int now) {
        if (this.last.size() > PRUNE) {
            this.last.long2IntEntrySet().removeIf(e -> now - e.getIntValue() > WINDOW);
            this.times.keySet().retainAll(this.last.keySet());
        }
        this.times.put(pos, this.old(pos, now) ? 1 : this.times.get(pos) + 1);
        this.last.put(pos, now);
    }

    /** The player put a block there: no wonder it is back. A pillar often stands where the one before it did. */
    void placed(long pos) {
        this.times.remove(pos);
        this.last.remove(pos);
    }

    /** {@code pos} is there again after {@link #TIMES} breaks. */
    boolean tooOften(long pos, int now) {
        return !this.old(pos, now) && this.times.get(pos) >= TIMES;
    }

    private boolean old(long pos, int now) {
        return !this.last.containsKey(pos) || now - this.last.get(pos) > WINDOW;
    }

    void forget() {
        this.times.clear();
        this.last.clear();
    }
}
