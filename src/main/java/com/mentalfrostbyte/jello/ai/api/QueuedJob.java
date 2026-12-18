package com.mentalfrostbyte.jello.ai.api;

/**
 * A job waiting in the queue (board 11).
 *
 * @param origin who asked for it
 */
public record QueuedJob(long id, JobSpec spec, long addedAtMs, Origin origin) {

    public QueuedJob {
        java.util.Objects.requireNonNull(origin);
    }

    /** Asked for by the player. */
    public QueuedJob(long id, JobSpec spec, long addedAtMs) {
        this(id, spec, addedAtMs, Origin.PLAYER);
    }
}
