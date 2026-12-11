package com.mentalfrostbyte.jello.pathing;

/**
 * Options for one goto (C5; research 07 §D.1 screen 2 and §D.2 (2)). Shape from lane W2's proposal.
 *
 * @param precision  EXACT = GoalBlock, NEAR = GoalNear(pos, nearRadius), XZ_ONLY = GoalXZ
 * @param nearRadius radius for NEAR, default 2
 * @param walkOnly   never break or place blocks (temporarily sets Baritone's allowBreak/allowPlace false)
 * @param elytra     use the elytra process when research 07 §D.2 (5) allows it; ignored otherwise
 * @param label      what the Hub and notifications call the target ("Home", "Diamond ore", "x 100 z -40")
 */
public record GotoOptions(Precision precision, int nearRadius, boolean walkOnly, boolean elytra, String label) {

	public enum Precision {
		EXACT,
		NEAR,
		XZ_ONLY
	}

	/** NEAR with radius 2, breaking and placing allowed, no elytra. */
	public static GotoOptions defaults(String label) {
		return new GotoOptions(Precision.NEAR, 2, false, false, label);
	}
}
