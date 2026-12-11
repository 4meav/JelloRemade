package com.mentalfrostbyte.jello.macro;

import java.util.List;

/**
 * One run of a macro: works through a snapshot of its steps, pausing at each {@code wait}. Driven by
 * {@link MacroManager#tick(long)}; holds no game state, so it is unit-testable with a fake clock.
 */
final class MacroRunner {
    private final String name;
    private final List<MacroStep> steps;
    private int next;
    private long resumeAt;

    MacroRunner(String name, List<MacroStep> steps) {
        this.name = name;
        this.steps = List.copyOf(steps);
    }

    String name() {
        return this.name;
    }

    /**
     * Runs every step that is due at {@code now}: steps run back to back until a {@code wait}, which sets when the
     * next one is due. Returns true when the run has finished (all steps done, or a step failed).
     *
     * @throws MacroException when a step fails; the run is over
     */
    boolean tick(long now, MacroExecutor executor) throws MacroException {
        if (now < this.resumeAt) {
            return false;
        }
        while (this.next < this.steps.size()) {
            MacroStep step = this.steps.get(this.next++);
            if (step instanceof MacroStep.Wait wait) {
                if (wait.millis() > 0) {
                    this.resumeAt = now + wait.millis();
                    return this.next >= this.steps.size();
                }
                continue;
            }
            executor.execute(step);
        }
        return true;
    }
}
