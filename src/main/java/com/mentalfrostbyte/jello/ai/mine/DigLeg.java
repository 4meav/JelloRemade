package com.mentalfrostbyte.jello.ai.mine;

import com.mentalfrostbyte.jello.ai.plan.PathStep;

import java.util.List;

/**
 * One leg of a pattern: be at {@code stand} (the job plans a way there when the player is elsewhere), then walk
 * {@code steps}, which start at {@code stand}. Empty steps: only go to {@code stand}.
 */
public record DigLeg(long stand, List<PathStep> steps) {
    public DigLeg {
        steps = List.copyOf(steps);
        if (!steps.isEmpty() && steps.get(0).from() != stand) {
            throw new IllegalArgumentException("A leg's steps start at its stand");
        }
    }

    public int breakCount() {
        int n = 0;
        for (PathStep step : this.steps) {
            n += step.breaks().length;
        }
        return n;
    }
}
