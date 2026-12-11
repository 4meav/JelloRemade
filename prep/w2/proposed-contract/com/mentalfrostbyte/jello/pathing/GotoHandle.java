package com.mentalfrostbyte.jello.pathing;

/** One requested goto. The Hub follows {@link PathingService#status()}; screens keep the handle only to cancel. */
public interface GotoHandle {

    /** False when the request was refused at once (no Baritone for a Block goto, End waypoint, no world). */
    boolean accepted();

    /** Why it was refused or failed, for the screen's error line; null otherwise. */
    String failureReason();

    void cancel();
}
