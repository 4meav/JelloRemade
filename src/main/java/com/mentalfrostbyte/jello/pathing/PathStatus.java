package com.mentalfrostbyte.jello.pathing;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Pathing snapshot, cheap enough to read every frame (C5; research 07 §D.1 screen 1). Shape from lane W2's proposal.
 *
 * @param state         GotoSession state
 * @param process       Baritone's {@code mostRecentInControl().displayName0()}, Jello AI's ("Jello AI", "Jello AI · Mining"),
 *                      "Guide", or "" when idle
 * @param goal          goal text, e.g. "Home (120, 64, -30)"; null when idle
 * @param goalPos       null when idle or when the goal has no single position (mine, follow)
 * @param goalDimension dimension of {@code goalPos}
 * @param etaTicks      estimated ticks to the goal, -1 when unknown (guide mode: from the current speed)
 * @param segmentTicks  ticks remaining in the current path segment, -1 when unknown
 * @param distance      straight-line blocks to the goal, -1 when unknown
 * @param progress      0..1 ({@code 1 - distance / distance at start}), -1 when unknown (mine forever, follow)
 * @param pathLength    positions in the current path segment, 0 when none
 * @param pathIndex     executor position in that segment
 * @param leg           1-based leg of a cross-dimension route, 0 when not routed
 * @param legs          total legs, 0 when not routed
 * @param message       last notable event ("Recalculating", "Retry 2/3", a failure reason), or null. A PAUSED status whose
 *                      message starts "Safety stop:" is Jello AI held by a safety stop (lava, low health...), not
 *                      the player's pause
 * @param startedAtMs   {@code Util.getMillis()} when this goto started, 0 when idle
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
	public static final PathStatus IDLE = new PathStatus(State.IDLE, "", null, null, null, -1, -1, -1, -1, 0, 0, 0, 0, null, 0L);

	/**
	 * Research 07 §D: Idle → Planning → Pathing ⇄ Paused → PortalTransit → Arrived | Failed | Cancelled; GUIDING is
	 * the no-Baritone guide mode (arrow and distance).
	 */
	public enum State {
		IDLE,
		PLANNING,
		PATHING,
		PAUSED,
		PORTAL_TRANSIT,
		ARRIVED,
		FAILED,
		CANCELLED,
		GUIDING
	}

	public boolean isActive() {
		return this.state == State.PLANNING || this.state == State.PATHING || this.state == State.PAUSED
				|| this.state == State.PORTAL_TRANSIT || this.state == State.GUIDING;
	}

	/** One entry of the recent-goals list. */
	public record RecentGoal(String label, BlockPos pos, ResourceKey<Level> dimension, boolean yKnown, long atMs) {
	}
}
