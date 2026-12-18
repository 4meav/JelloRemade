package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiStatus.Stuck.Attempt;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The retry ladder (plan 3.5, board 05): when a trip finds no way or gets stuck, try again after a moment, then accept
 * a wider goal, then any height of the goal's column, then another way around the stuck spot, then once more after a
 * longer wait. Exhausted: the job is STUCK and the player chooses. Progress (a leg walked) resets it.
 */
final class Ladder {
    private final List<Attempt> tried = new ArrayList<>();
    private final List<Attempt> rungs = new ArrayList<>();
    private int next;

    /**
     * @param widen  the goal can be widened (a goto with a radius or a block)
     * @param column the goal can drop its height (a goto whose height is not essential)
     */
    Ladder(boolean widen, boolean column) {
        this.rungs.add(new Attempt(Attempt.Kind.AGAIN, 1));
        if (widen) {
            this.rungs.add(new Attempt(Attempt.Kind.WIDER, 4));
            this.rungs.add(new Attempt(Attempt.Kind.WIDER, 8));
        }
        if (column) {
            this.rungs.add(new Attempt(Attempt.Kind.COLUMN, 0));
        }
        this.rungs.add(new Attempt(Attempt.Kind.OTHER_WAY, 0));
        this.rungs.add(new Attempt(Attempt.Kind.AGAIN, 3));
    }

    /** The next rung to try, or null when every rung was tried. */
    @Nullable Attempt next() {
        if (this.next >= this.rungs.size()) {
            return null;
        }
        Attempt attempt = this.rungs.get(this.next++);
        this.tried.add(attempt);
        return attempt;
    }

    /** Progress was made: start from the bottom next time. */
    void reset() {
        this.next = 0;
        this.tried.clear();
    }

    List<Attempt> tried() {
        return List.copyOf(this.tried);
    }

    /** The widest radius tried so far (WIDER rungs), or 0. */
    int radius() {
        int r = 0;
        for (Attempt a : this.tried) {
            if (a.kind() == Attempt.Kind.WIDER) {
                r = Math.max(r, a.value());
            }
        }
        return r;
    }

    boolean triedColumn() {
        for (Attempt a : this.tried) {
            if (a.kind() == Attempt.Kind.COLUMN) {
                return true;
            }
        }
        return false;
    }
}
