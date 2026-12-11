package com.mentalfrostbyte.jello.pathing;

import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * C5: one goto started by {@link PathingService#goTo}. Lives until ARRIVED, FAILED or CANCELLED.
 */
public interface GotoHandle {

    GotoTarget target();

    GotoOptions options();

    GotoState state();

    /** Why it failed, worded for a notification ("No known portal to the Nether"). Null unless FAILED. */
    @Nullable String failureReason();

    /** 1-based leg number and the total (2 for Overworld → portal → Nether). */
    int leg();

    int legCount();

    /** {@code System.currentTimeMillis()} at start, for "Arrived at Home (3m 12s)". */
    long startedAtMillis();

    /** Cancels this goto if it is still running (it ends CANCELLED). */
    void cancel();

    /** Completes on the client thread with the final state. */
    CompletableFuture<GotoState> completion();

    default boolean isFinished() {
        return this.state().isFinished();
    }
}
