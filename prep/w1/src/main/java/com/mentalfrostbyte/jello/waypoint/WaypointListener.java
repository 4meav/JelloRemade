package com.mentalfrostbyte.jello.waypoint;

import org.jspecify.annotations.Nullable;

/**
 * C6: store change callback, on the client thread.
 */
@FunctionalInterface
public interface WaypointListener {

    enum Change {
        ADDED, UPDATED, REMOVED, MOVED,
        /** Another world was loaded, or the store was cleared on disconnect. {@code waypoint} is null. */
        RELOADED
    }

    void onWaypointsChanged(WaypointStore store, Change change, @Nullable Waypoint waypoint);
}
