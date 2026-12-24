package com.mentalfrostbyte.jello.ai.plan;

/**
 * How one step of a path is moved (plan 3.2). Breaking and placing ride along: a step lists the blocks it breaks and
 * places ({@link PathStep}), so WALK through a wall is a dig and WALK over a gap with a placed floor is a bridge.
 */
public enum MoveKind {
    /** Flat walk or sprint, 8 directions (diagonals need both corners clear and break nothing). */
    WALK,
    /** Up one block (a jump, or no jump onto a slab or stairs). */
    ASCEND,
    /** Down one block: a step down, or a staircase dig. */
    DESCEND,
    /** Down two or more without breaking, up to the drop limit, or any height into deep water. */
    FALL,
    /** Up a ladder, vine or scaffolding. */
    CLIMB_UP,
    CLIMB_DOWN,
    /** Up one in water (to the surface or out). */
    SWIM_UP,
    /** Down one in water (diving: only when there is no other way). */
    SWIM_DOWN,
    /** Sprint-jump over a gap of 1 to 3 (setting; never in Jello Legit). */
    PARKOUR,
    /** Jump and place a block underneath. */
    TOWER,
    /** Break the block underneath and drop into it (Jello mode with "Dig straight down"). */
    DIG_DOWN,
    /** By boat over open water; a run of these starts with getting in and ends with getting out ({@link Boats}). */
    BOAT,
    /** Down further than the drop limit, landing in water poured from a bucket just before (scooped up again after). */
    BUCKET_FALL;

    private static final MoveKind[] VALUES = values();

    public static MoveKind of(int ordinal) {
        return VALUES[ordinal];
    }
}
