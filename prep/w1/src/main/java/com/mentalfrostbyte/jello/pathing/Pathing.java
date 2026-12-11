package com.mentalfrostbyte.jello.pathing;

import java.util.Objects;

/**
 * C5 accessor: {@code Pathing.service().goTo(waypoint)}.
 * <p>
 * Phase 0 ships with {@link NoPathing}. Lane W1 installs the real service during client start
 * ({@code WaypointsManager.init()}), choosing Baritone when it is loaded and usable, else guide mode.
 */
public final class Pathing {
    private static volatile PathingService service = NoPathing.INSTANCE;

    private Pathing() {
    }

    public static PathingService service() {
        return service;
    }

    /** Lane W1 only. */
    public static void install(PathingService newService) {
        service = Objects.requireNonNull(newService, "service");
    }
}
