package com.mentalfrostbyte.jello.waypoint;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * C6: the waypoints of the current world or server. Get it with
 * {@code Client.getInstance().waypointsManager.store()}.
 * <p>
 * One file per server address or singleplayer world: {@code sigma5/waypoints/<worldKey>.json}. Switching worlds
 * reloads it (listeners get {@link WaypointListener.Change#RELOADED}). Outside a world the store is empty and
 * writes are ignored. On first load of a world, the old client's {@code jello/maps/<key>/waypoints.json} is
 * imported once (X/Z only, Overworld, {@code yKnown=false}).
 * <p>
 * Client thread only. Reads return snapshots, so iterating while editing is safe.
 */
public interface WaypointStore {

    /** e.g. {@code "server/play.example.net_25565"} or {@code "local/New World"}; null outside a world. */
    @Nullable String worldKey();

    /** All waypoints, in user order (the Maps screen list order). */
    List<Waypoint> all();

    /** Waypoints whose own dimension is {@code dimension}. */
    List<Waypoint> inDimension(ResourceKey<Level> dimension);

    Optional<Waypoint> byId(UUID id);

    /** First waypoint with this name, ignoring case. */
    Optional<Waypoint> byName(String name);

    /**
     * Nearest waypoint to {@code from} (a position in {@code viewDimension}) that passes {@code filter}, comparing
     * converted positions; waypoints with no position in {@code viewDimension} are skipped.
     */
    Optional<Waypoint> nearest(Vec3 from, ResourceKey<Level> viewDimension, Predicate<Waypoint> filter);

    /** Adds (or replaces, by id) and saves. Returns the stored waypoint. */
    Waypoint add(Waypoint waypoint);

    /** Replaces the waypoint with the same id and saves. False when no such id. */
    boolean update(Waypoint waypoint);

    boolean remove(UUID id);

    /** Moves a waypoint to {@code index} in user order (list drag-reorder). */
    void move(UUID id, int index);

    void addListener(WaypointListener listener);

    void removeListener(WaypointListener listener);

    /** Writes the file now. Edits already save themselves; this is for shutdown. */
    void save();
}
