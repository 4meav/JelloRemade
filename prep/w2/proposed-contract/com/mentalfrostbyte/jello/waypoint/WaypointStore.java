package com.mentalfrostbyte.jello.waypoint;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

/**
 * C6 store for the current server/world (W1). Methods W2 calls; NEW marks additions to the plan's sketch.
 * All calls on the client thread; every mutation saves and notifies listeners.
 */
public interface WaypointStore {

    /** All waypoints in user order (the Maps list is drag-reorderable, as in the old client). */
    List<Waypoint> all();

    void add(Waypoint waypoint);

    /** Replaces the waypoint with the same id. */
    void update(Waypoint waypoint);

    void remove(UUID id);

    /** NEW. Persists a drag reorder from the Maps list. Ids not in the list keep their relative order at the end. */
    void reorder(List<UUID> order);

    /** NEW. "server - play.example.net" / "local - My World", the Maps screen subtitle (old WaypointsManager.method29998). */
    String contextName();

    /** NEW. Dimension the store treats as current (the player's), for the default filter. */
    ResourceKey<Level> currentDimension();

    void addListener(Runnable onChange);

    void removeListener(Runnable onChange);
}
