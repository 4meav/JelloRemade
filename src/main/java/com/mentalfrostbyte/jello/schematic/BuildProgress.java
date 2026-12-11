package com.mentalfrostbyte.jello.schematic;

/**
 * How far a placement is built, from one scan of the visible layers against the client's world.
 *
 * @param total    cells that should hold a block (not air, not structure void)
 * @param correct  of those, cells whose block {@link BlockMatch#matches matches}
 * @param missing  of those, cells that are still air or replaceable (grass, water ...)
 * @param wrong    of those, cells holding a different block or orientation
 * @param extra    cells that should be air but hold a block
 * @param unloaded cells in chunks the client has not loaded (counted as not built)
 * @param complete true when a full scan finished; false for the partial numbers of a first scan
 */
public record BuildProgress(long total, long correct, long missing, long wrong, long extra, long unloaded, boolean complete) {
    public static final BuildProgress EMPTY = new BuildProgress(0L, 0L, 0L, 0L, 0L, 0L, false);

    /** Built fraction, 0..1 (1 for an empty schematic). */
    public float fraction() {
        return this.total == 0L ? 1.0F : (float) ((double) this.correct / (double) this.total);
    }

    public boolean done() {
        return this.complete && this.correct == this.total;
    }
}
