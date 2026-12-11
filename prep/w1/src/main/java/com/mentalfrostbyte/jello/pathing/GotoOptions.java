package com.mentalfrostbyte.jello.pathing;

/**
 * C5: per-goto options (07 §D.1 screen 2, §D.2).
 *
 * @param precision         how close counts as arrived
 * @param nearRadius        radius for {@link Precision#NEAR}; default 2
 * @param walkOnly          no breaking or placing for this goto (restored afterwards)
 * @param allowElytra       fly with elytra when Baritone can and the user accepted the elytra terms (P1)
 * @param routeViaPortals   cross Overworld/Nether through known portals; false = refuse cross-dimension targets
 * @param pauseOnInput      manual WASD/jump/sneak or taking damage pauses the goto
 * @param guideAutoWalk     in guide mode, also hold forward and steer (straight-line auto-walk, off by default)
 */
public record GotoOptions(
        Precision precision,
        int nearRadius,
        boolean walkOnly,
        boolean allowElytra,
        boolean routeViaPortals,
        boolean pauseOnInput,
        boolean guideAutoWalk
) {
    public enum Precision {
        /** Feet on the exact block (GoalBlock). */
        EXACT,
        /** Within {@code nearRadius} blocks (GoalNear); the default, robust when the block is now occupied. */
        NEAR,
        /** The X/Z column at any height (GoalXZ). */
        XZ
    }

    public static final GotoOptions DEFAULT = new GotoOptions(Precision.NEAR, 2, false, false, true, true, false);

    public GotoOptions {
        if (precision == null) {
            precision = Precision.NEAR;
        }
        nearRadius = Math.max(1, nearRadius);
    }

    public GotoOptions withPrecision(Precision value) {
        return new GotoOptions(value, this.nearRadius, this.walkOnly, this.allowElytra, this.routeViaPortals, this.pauseOnInput, this.guideAutoWalk);
    }

    public GotoOptions withNearRadius(int value) {
        return new GotoOptions(this.precision, value, this.walkOnly, this.allowElytra, this.routeViaPortals, this.pauseOnInput, this.guideAutoWalk);
    }

    public GotoOptions withWalkOnly(boolean value) {
        return new GotoOptions(this.precision, this.nearRadius, value, this.allowElytra, this.routeViaPortals, this.pauseOnInput, this.guideAutoWalk);
    }

    public GotoOptions withAllowElytra(boolean value) {
        return new GotoOptions(this.precision, this.nearRadius, this.walkOnly, value, this.routeViaPortals, this.pauseOnInput, this.guideAutoWalk);
    }

    public GotoOptions withRouteViaPortals(boolean value) {
        return new GotoOptions(this.precision, this.nearRadius, this.walkOnly, this.allowElytra, value, this.pauseOnInput, this.guideAutoWalk);
    }

    public GotoOptions withPauseOnInput(boolean value) {
        return new GotoOptions(this.precision, this.nearRadius, this.walkOnly, this.allowElytra, this.routeViaPortals, value, this.guideAutoWalk);
    }

    public GotoOptions withGuideAutoWalk(boolean value) {
        return new GotoOptions(this.precision, this.nearRadius, this.walkOnly, this.allowElytra, this.routeViaPortals, this.pauseOnInput, value);
    }
}
