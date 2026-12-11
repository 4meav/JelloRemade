package com.mentalfrostbyte.jello.pathing;

/**
 * C5: pathing callbacks, on the client thread. Every method has a default.
 */
public interface PathListener {

    /** A goto changed state (including the final ARRIVED / FAILED / CANCELLED). */
    default void onGotoStateChanged(GotoHandle handle, GotoState from, GotoState to) {
    }

    /** A new path (or segment) started executing. */
    default void onPathCalculated(PathSnapshot path) {
    }

    /** The service switched backend, e.g. Baritone was found unusable at world join. */
    default void onAvailabilityChanged(boolean available) {
    }
}
