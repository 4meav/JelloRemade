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

    /** The preview was planned, failed, or was dropped. */
    default void previewChanged(RouteView preview) {
    }

    /** The queue changed. */
    default void queueChanged() {
    }
}
