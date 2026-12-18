package com.mentalfrostbyte.jello.ai.api;

import org.jspecify.annotations.Nullable;

/**
 * What became of a start, enqueue or preview request.
 *
 * @param outcome see {@link Outcome}
 * @param jobId   the job's id when STARTED, QUEUED or GUIDING, else 0
 * @param reason  for the player when REFUSED ("Not in a world", "Needs the Baritone add-on"), else null
 * @param ask     for NEEDS_ANSWER: which question to show, else null
 */
public record StartResult(Outcome outcome, long jobId, @Nullable String reason, Permission.@Nullable Value ask) {

    public enum Outcome {
        STARTED,
        QUEUED,
        /** Started as a guide line: the rules here ban bots (Jello Legit). */
        GUIDING,
        /** Nothing started: ask {@code ask} ({@link JelloAi#answerServer} or {@link JelloAi#acknowledgeRules}), then call again. */
        NEEDS_ANSWER,
        REFUSED
    }

    public boolean accepted() {
        return this.outcome == Outcome.STARTED || this.outcome == Outcome.QUEUED || this.outcome == Outcome.GUIDING;
    }

    public static StartResult refused(String reason) {
        return new StartResult(Outcome.REFUSED, 0, reason, null);
    }

    public static StartResult needsAnswer(Permission.Value ask) {
        return new StartResult(Outcome.NEEDS_ANSWER, 0, null, ask);
    }
}
