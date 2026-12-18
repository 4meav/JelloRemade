package com.mentalfrostbyte.jello.ai.api;

/** A job waiting in the queue (board 11). */
public record QueuedJob(long id, JobSpec spec, long addedAtMs) {
}
