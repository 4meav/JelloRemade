package com.mentalfrostbyte.jello.pathing;

/**
 * Options for one goto (07 section D.1 screen 2 and D.2 (2)).
 *
 * @param precision  EXACT = GoalBlock, NEAR = GoalNear(pos, nearRadius), XZ_ONLY = GoalXZ
 * @param nearRadius radius for NEAR, default 2
 * @param walkOnly   temporarily sets allowBreak/allowPlace false, restored afterwards
 * @param elytra     use Baritone's elytra process when the D.2 (5) conditions hold; ignored otherwise
 * @param label      what the Hub and notifications call the target ("Home", "Diamond ore", "x 100 z -40")
 */
public record GotoOptions(Precision precision, int nearRadius, boolean walkOnly, boolean elytra, String label) {

    public enum Precision { EXACT, NEAR, XZ_ONLY }

    public static GotoOptions defaults(String label) {
        return new GotoOptions(Precision.NEAR, 2, false, false, label);
    }
}
