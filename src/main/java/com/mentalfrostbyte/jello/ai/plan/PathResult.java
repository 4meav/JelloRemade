package com.mentalfrostbyte.jello.ai.plan;

import java.util.List;

/**
 * What the planner found.
 *
 * @param status   see {@link Status}
 * @param start    the start feet position
 * @param steps    the moves, in order; for NO_PATH and CANCELLED, the way to the closest point reached (for "where it
 *                 gave up"), which callers must not walk as if it reached the goal
 * @param cost     ticks of the whole path
 * @param nodes    nodes expanded
 * @param micros   time spent planning
 */
public record PathResult(Status status, long start, List<PathStep> steps, double cost, int nodes, long micros) {

    public enum Status {
        /** Reaches the goal. */
        FOUND,
        /** Out of time or nodes: the best partial path, which makes real progress toward the goal. */
        PARTIAL,
        /** No way (or no progress within the budget). */
        NO_PATH,
        /**
         * The only way found swims a sealed stretch under water longer than one bar of air: refused before starting
         * ("No way there with air to breathe"). No steps.
         */
        NO_AIR,
        /** Cancelled by the caller. */
        CANCELLED
    }

    public boolean usable() {
        return this.status == Status.FOUND || this.status == Status.PARTIAL && !this.steps.isEmpty();
    }

    /** Feet position at the end (the start when empty). */
    public long end() {
        return this.steps.isEmpty() ? this.start : this.steps.getLast().to();
    }

    public int breakCount() {
        int n = 0;
        for (PathStep step : this.steps) {
            n += step.breaks().length;
        }
        return n;
    }

    public int placeCount() {
        int n = 0;
        for (PathStep step : this.steps) {
            n += step.places().length;
        }
        return n;
    }

    /** Walked length in blocks (straight segments between nodes). */
    public double length() {
        double total = 0;
        for (PathStep step : this.steps) {
            total += Pos.dist(step.from(), step.to());
        }
        return total;
    }
}
