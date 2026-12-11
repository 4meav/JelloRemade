package com.mentalfrostbyte.jello.pathing;

/**
 * How a goto ends and moves (C5).
 *
 * @param precision  how close counts as arrived
 * @param nearRadius the radius for {@link Precision#NEAR}
 * @param walkOnly   never break or place blocks on the way
 * @param useElytra  fly with an elytra when the service can
 */
public record GotoOptions(Precision precision, int nearRadius, boolean walkOnly, boolean useElytra) {
	/** Next to the target block (Baritone {@code GoalGetToBlock}), breaking and placing allowed, no elytra. */
	public static final GotoOptions DEFAULT = new GotoOptions(Precision.ADJACENT, 0, false, false);

	public enum Precision {
		/** Feet exactly on the target. */
		EXACT,
		/** Within one block of the target. */
		ADJACENT,
		/** Within {@code nearRadius} blocks. */
		NEAR,
		/** The target column at any height; used when the target's Y is unknown. */
		XZ
	}
}
