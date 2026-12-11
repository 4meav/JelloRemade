package com.mentalfrostbyte.jello.util.game;

/**
 * Client tick-speed multiplier. Replaces the 73 upstream writes to {@code mc.timer.timerSpeed}.
 * <p>Contract (C4): modules call {@link #setSpeed(float)} and must call {@link #reset()} in {@code onDisable}.
 * Lane A's mixin on {@code DeltaTracker.Timer} multiplies the game-time delta by {@link #getSpeed()} and must
 * respect {@code TickRateManager} (a frozen or slowed server tick rate still applies on top).
 * <p>Upstream bug not ported: the Timer module defaulted to 0.1. Non-finite or non-positive speeds are rejected here.
 */
public final class GameTimer {
	public static final float DEFAULT_SPEED = 1.0F;

	private static volatile float speed = DEFAULT_SPEED;

	private GameTimer() {
	}

	/** {@code mc.timer.timerSpeed = x} → {@code GameTimer.setSpeed(x)}. Values ≤ 0 or NaN reset to 1. */
	public static void setSpeed(float newSpeed) {
		speed = Float.isFinite(newSpeed) && newSpeed > 0.0F ? newSpeed : DEFAULT_SPEED;
	}

	/** {@code mc.timer.timerSpeed} (read) → {@code GameTimer.getSpeed()}. */
	public static float getSpeed() {
		return speed;
	}

	/** {@code mc.timer.timerSpeed = 1.0F} → {@code GameTimer.reset()}. */
	public static void reset() {
		speed = DEFAULT_SPEED;
	}

	public static boolean isModified() {
		return speed != DEFAULT_SPEED;
	}
}
