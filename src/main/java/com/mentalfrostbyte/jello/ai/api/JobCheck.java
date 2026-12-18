package com.mentalfrostbyte.jello.ai.api;

import com.mentalfrostbyte.jello.i18n.JelloText;

/**
 * What {@link JelloAi#check} found for a job without starting it (Tell Jello checks each request first).
 *
 * @param verdict    what {@link JelloAi#start} would answer now, with job id 0: STARTED or GUIDING when it would run,
 *                   NEEDS_ANSWER when the player has to answer {@link StartResult#ask()} first, REFUSED with a reason
 * @param permission this server's rules for {@link JobSpec#activity()}
 * @param estimate   {@link JelloAi#estimate} for the job
 */
public record JobCheck(StartResult verdict, Permission permission, Estimate estimate) {

    /** True when it would start, or run as a guide line, without a question. */
    public boolean runs() {
        return this.verdict.accepted();
    }

    /** The check every engine shares: availability, then the server's rules. */
    public static JobCheck of(JelloAi ai, JobSpec spec) {
        Permission permission = ai.permission(spec.activity());
        return new JobCheck(verdict(ai, permission), permission, ai.estimate(spec));
    }

    private static StartResult verdict(JelloAi ai, Permission permission) {
        if (!ai.available()) {
            String reason = ai.unavailableReason();
            return StartResult.refused(reason != null ? reason : JelloText.t("ai.engine.notRunning", "Jello AI is not running"));
        }
        return switch (permission.value()) {
            case ALLOWED, AGAINST_RULES -> new StartResult(StartResult.Outcome.STARTED, 0, null, null);
            case GUIDE_ONLY -> new StartResult(StartResult.Outcome.GUIDING, 0, null, null);
            case ASK, WARN -> StartResult.needsAnswer(permission.value());
            case OFF -> StartResult.refused(JelloText.t("ai.rules.off", "This server's rules don't allow that"));
        };
    }
}
