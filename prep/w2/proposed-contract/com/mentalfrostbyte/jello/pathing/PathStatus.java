package com.mentalfrostbyte.jello.pathing;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Snapshot read by the Hub every frame (07 section D.1 screen 1).
 *
 * @param state          GotoSession state
 * @param process        Baritone's {@code mostRecentInControl().displayName0()}, or "Guide", or "" when idle
 * @param goal           goal text, e.g. "Home (120, 64, -30)"; null when idle
 * @param goalPos        null when idle or when the goal has no single position (mine, follow)
 * @param goalDimension  dimension of goalPos
 * @param etaTicks       estimatedTicksToGoal, or -1 when unknown (Guide mode: from current speed)
 * @param segmentTicks   ticksRemainingInSegment, or -1
 * @param distance       straight-line blocks to the goal, or -1
 * @param progress       0..1, 1 - distance / distance at start; -1 when unknown (mine forever, follow)
 * @param pathLength     positions in the current path segment, 0 when none
 * @param pathIndex      executor position in that segment
 * @param leg            1-based leg of a cross-dimension route, 0 when not routed
 * @param legs           total legs, 0 when not routed
 * @param message        last notable event ("Recalculating", "Retry 2/3", failure reason), or null
 * @param startedAtMs    Util.getMillis() when this goto started, 0 when idle
 */
public record PathStatus(
        State state,
        String process,
        @Nullable String goal,
        @Nullable BlockPos goalPos,
        @Nullable ResourceKey<Level> goalDimension,
        double etaTicks,
        double segmentTicks,
        double distance,
        float progress,
        int pathLength,
        int pathIndex,
        int leg,
        int legs,
        @Nullable String message,
        long startedAtMs
) {
    /** 07 section D: Idle → Planning → Pathing ⇄ Paused → PortalTransit → Arrived | Failed | Cancelled. */
    public enum State { IDLE, PLANNING, PATHING, PAUSED, PORTAL_TRANSIT, ARRIVED, FAILED, CANCELLED, GUIDING }

    public boolean isActive() {
        return this.state == State.PLANNING || this.state == State.PATHING || this.state == State.PAUSED
                || this.state == State.PORTAL_TRANSIT || this.state == State.GUIDING;
    }

    public static final PathStatus IDLE = new PathStatus(State.IDLE, "", null, null, null, -1, -1, -1, -1, 0, 0, 0, 0, null, 0L);

    /** One entry of the recent-goals list. */
    public record RecentGoal(String label, BlockPos pos, ResourceKey<Level> dimension, boolean yKnown, long atMs) {
    }
}
