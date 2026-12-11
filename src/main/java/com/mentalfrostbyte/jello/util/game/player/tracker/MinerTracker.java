package com.mentalfrostbyte.jello.util.game.player.tracker;

/**
 * Upstream's path-following driver for its own A* miner ({@code Class9510} nodes). Nothing in upstream ever set a
 * path ({@code method31739} had no callers), so it was always inactive; {@link #getAdjustedYaw()} is its only live
 * use (from {@code MovementUtil}). Kept as an inert facade so that call site ports unchanged; Baritone through
 * {@code PathingService} (C5) replaces the rest.
 * <p>Renamed: {@code method31738} → {@link #clear()}, {@code method31742} → {@link #hasPath()}.
 */
public class MinerTracker {
	public static final float NO_YAW = -999.0F;

	public float yaw = NO_YAW;
	public float pitch = NO_YAW;

	public void init() {
	}

	public void clear() {
		this.yaw = NO_YAW;
		this.pitch = NO_YAW;
	}

	public boolean hasPath() {
		return false;
	}

	/** The yaw to move along while following a path, {@link #NO_YAW} when not following one (always). */
	public float getAdjustedYaw() {
		return NO_YAW;
	}
}
