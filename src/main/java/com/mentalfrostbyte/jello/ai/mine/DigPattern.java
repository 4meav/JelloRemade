package com.mentalfrostbyte.jello.ai.mine;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * A mining pattern (plan 4.1) as a series of {@link DigLeg legs}: walk to a spot, then dig steps the runner walks like
 * any path. Pure: positions are {@code Pos} longs and nothing reads the world; the job checks the world as it walks
 * (blocks already gone are skipped, falling gravel is broken again) and tells the pattern when a leg can't go on.
 */
public interface DigPattern {

    /** The next leg, or null when the pattern has nothing more to dig. */
    @Nullable DigLeg next();

    /** The leg handed out last again (after an ore detour or a pause); null when there was none. */
    @Nullable DigLeg again();

    /**
     * The last leg can't go on near {@code at} (a block it must not or can't break, no way to its spot). The pattern
     * gives up that part: a branch goes back to the main tunnel, a tunnel turns, an area skips the row.
     */
    void blocked(long at);

    /** 1-based progress for the status (branch 6, layer 5, block 40); 0 before the first leg. */
    int step();

    /** Total of {@link #step()}, 0 when open-ended. */
    int steps();

    /** True for blocks the pattern must leave (an area's staircase). */
    boolean keep(long pos);

    /** What is still planned, for the route look ({@code RouteDetail.DigBox}). */
    List<Box> boxes();

    /** A planned box, corners inclusive. */
    record Box(Kind kind, long min, long max) {
        public enum Kind {
            TUNNEL, AREA
        }
    }
}
