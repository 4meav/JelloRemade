package com.mentalfrostbyte.jello.ai.plan;

/**
 * Where a path should end (plan 3.3). Implementations are immutable and safe on the planner thread; see
 * {@link Goals} for the kinds.
 */
public interface Goal {
    /** True when feet at this block satisfy the goal. */
    boolean isAt(int x, int y, int z);

    /** Estimated blocks still to go from feet at this block (0 at the goal). */
    double heuristic(int x, int y, int z);

    /** A position to aim the coarse planner and the HUD beam at, or {@link Long#MIN_VALUE} when there is none. */
    default long anchor() {
        return Long.MIN_VALUE;
    }
}
