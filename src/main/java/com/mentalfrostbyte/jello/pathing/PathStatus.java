package com.mentalfrostbyte.jello.pathing;

import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/**
 * A snapshot of the pathing state (C5).
 *
 * @param state           what the service is doing
 * @param goal            the current target, null when idle
 * @param etaTicks        estimated ticks to the goal, -1 if unknown
 * @param distance        straight-line distance to the goal in blocks, -1 if unknown
 * @param segmentEtaTicks estimated ticks left in the current path segment (Baritone plans long trips in segments),
 *                        -1 if unknown
 * @param process         short status text for the UI, such as "Mining diamond_ore" or "Guide mode"
 */
public record PathStatus(State state, @Nullable BlockPos goal, long etaTicks, double distance, long segmentEtaTicks, String process) {
	public static final PathStatus IDLE = new PathStatus(State.IDLE, null, -1, -1, -1, "");

	/** The {@code GotoSession} states of research 07 §D. ARRIVED, FAILED and CANCELLED are terminal. */
	public enum State {
		IDLE,
		PLANNING,
		PATHING,
		PAUSED,
		PORTAL_TRANSIT,
		ARRIVED,
		FAILED,
		CANCELLED;

		public boolean isTerminal() {
			return this == ARRIVED || this == FAILED || this == CANCELLED;
		}
	}
}
