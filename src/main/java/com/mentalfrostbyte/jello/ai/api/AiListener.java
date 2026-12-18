package com.mentalfrostbyte.jello.ai.api;

/** Jello AI events, always on the client thread. Screens poll {@link JelloAi#status()} for numbers. */
public interface AiListener {
    /** The phase, job, safety stop or stuck state changed (not every number change). */
    default void statusChanged(AiStatus previous, AiStatus current) {
    }

    /** A job ended and went into history (done toasts, board 24). */
    default void jobFinished(JobRecord record) {
    }

    /** The preview was planned, failed, or was dropped. */
    default void previewChanged(RouteView preview) {
    }

    /** The queue changed. */
    default void queueChanged() {
    }
}
