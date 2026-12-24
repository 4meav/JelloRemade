package com.mentalfrostbyte.jello.ai.api;

/** Jello AI events, always on the client thread. Screens poll {@link JelloAi#status()} for numbers. */
public interface AiListener {
    /** A job started (from the queue too). */
    default void jobStarted(long id, JobSpec spec) {
    }

    /** The phase, job, safety stop or stuck state changed (not every number change). */
    default void statusChanged(AiStatus previous, AiStatus current) {
    }

    /** A job ended and went into history (done toasts, board 24). */
    default void jobFinished(JobRecord record) {
    }

    /** A stash trip put {@code items} items into the chest at {@code place}. */
    default void stashed(int items, JobSpec.Place place) {
    }

    /**
     * Jello AI answered an asking job by itself (CR-B5-AI-FARM: keep farming's Skip them after 30 s stuck).
     *
     * @param why one sentence for the toast
     */
    default void autoAnswered(long jobId, AiChoice choice, String why) {
    }

    /**
     * The player died while a job ran (CR-B5-AI-REPORT). A goal that goes back for its things carries on; every other
     * job ends right after this.
     *
     * @param at where, or null when unknown
     */
    default void died(long jobId, net.minecraft.core.@org.jspecify.annotations.Nullable BlockPos at) {
    }

    /** A safety stop or a stuck job got {@code choice} as its answer, from the player or from Jello AI itself. */
    default void answered(long jobId, AiChoice choice) {
    }

    /** The preview was planned, failed, or was dropped. */
    default void previewChanged(RouteView preview) {
    }

    /** The queue changed. */
    default void queueChanged() {
    }
}
