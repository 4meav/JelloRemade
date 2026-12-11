package com.mentalfrostbyte.jello.pathing;

/**
 * C5: lifecycle of one goto (07 §D: Idle → Planning → Pathing ⇄ Paused → PortalTransit → Arrived | Failed | Cancelled).
 */
public enum GotoState {
    /** Nothing running. Only {@link PathStatus#state()} reports this; a handle never does. */
    IDLE,
    /** Choosing the route and goal; Baritone is calculating. */
    PLANNING,
    /** Walking a calculated path. */
    PATHING,
    /** Held by {@link PathingService#pause} (manual input, damage, the Hub, a module). */
    PAUSED,
    /** Walking into a portal and waiting for the dimension change. */
    PORTAL_TRANSIT,
    /** Guide mode: no pathfinder; arrow and distance only, or straight-line auto-walk. */
    GUIDING,
    ARRIVED,
    FAILED,
    CANCELLED;

    public boolean isFinished() {
        return this == ARRIVED || this == FAILED || this == CANCELLED;
    }
}
