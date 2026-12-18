package com.mentalfrostbyte.jello.ai.api;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * A planned route for drawing and for the numbers next to it: the running job's ({@link JelloAi#route()}) or a
 * preview's ({@link JelloAi#previewRoute()}). Immutable; positions are feet blocks, in order from the player.
 *
 * @param state        see {@link State}
 * @param dimension    dimension of every position, null for {@link #NONE}
 * @param path         planned block by block (the fine part)
 * @param rough        past loaded chunks: a coarse line planned on the way (drawn dashed / lighter)
 * @param index        how far along {@code path} the player is (0 for a preview)
 * @param toBreak      blocks the route breaks (red marks)
 * @param toPlace      blocks the route places (green ghost blocks: bridges, pillars, seals)
 * @param goal         the goal block (beam), or null (follow, explore, mining)
 * @param nextDig      mining: the next blocks to dig (dashed)
 * @param seenOres     mining: target ores known to the job (marked)
 * @param blockedAt    stuck: where it gave up (red), else null
 * @param withBreaking stuck on a walk-only trip: the way it would take with breaking (dashed), else empty
 * @param distance     length of the route in blocks (fine + rough), -1 when unknown
 * @param etaTicks     ticks to walk it, -1 when unknown
 * @param climb        blocks climbed in total
 * @param maxDrop      highest drop on the route
 * @param swims        the route swims somewhere
 * @param lavaNear     lava within 4 blocks of the route
 * @param planMillis   how long planning took
 * @param note         one engine line about the route ("crosses water at 120 -40; no drops over 3"), or null
 * @param failure      why planning failed ({@link State#FAILED}), else null
 * @param detail       per-node moves and times, parts, hazards and the dig plan for {@code path};
 *                     {@link RouteDetail#NONE} when the engine gives none
 */
public record RouteView(
        State state,
        @Nullable ResourceKey<Level> dimension,
        List<BlockPos> path,
        List<BlockPos> rough,
        int index,
        List<BlockPos> toBreak,
        List<BlockPos> toPlace,
        @Nullable BlockPos goal,
        List<BlockPos> nextDig,
        List<BlockPos> seenOres,
        @Nullable BlockPos blockedAt,
        List<BlockPos> withBreaking,
        double distance,
        double etaTicks,
        int climb,
        int maxDrop,
        boolean swims,
        boolean lavaNear,
        long planMillis,
        @Nullable String note,
        @Nullable String failure,
        RouteDetail detail
) {
    public static final RouteView NONE = new RouteView(State.NONE, null, List.of(), List.of(), 0, List.of(), List.of(),
            null, List.of(), List.of(), null, List.of(), -1, -1, 0, 0, false, false, 0, null, null);

    public RouteView {
        java.util.Objects.requireNonNull(detail);
    }

    /** A route without detail ({@link RouteDetail#NONE}). */
    public RouteView(State state, @Nullable ResourceKey<Level> dimension, List<BlockPos> path, List<BlockPos> rough,
                     int index, List<BlockPos> toBreak, List<BlockPos> toPlace, @Nullable BlockPos goal,
                     List<BlockPos> nextDig, List<BlockPos> seenOres, @Nullable BlockPos blockedAt,
                     List<BlockPos> withBreaking, double distance, double etaTicks, int climb, int maxDrop,
                     boolean swims, boolean lavaNear, long planMillis, @Nullable String note,
                     @Nullable String failure) {
        this(state, dimension, path, rough, index, toBreak, toPlace, goal, nextDig, seenOres, blockedAt, withBreaking,
                distance, etaTicks, climb, maxDrop, swims, lavaNear, planMillis, note, failure, RouteDetail.NONE);
    }

    public enum State {
        /** Nothing to show. */
        NONE,
        /** Planning; earlier geometry may still be shown. */
        PLANNING,
        /** Planned: fine part ready, rough part when the goal is past loaded chunks. */
        READY,
        /** No way found; see {@code failure}. */
        FAILED
    }

    public boolean isEmpty() {
        return this.path.isEmpty() && this.rough.isEmpty();
    }
}
