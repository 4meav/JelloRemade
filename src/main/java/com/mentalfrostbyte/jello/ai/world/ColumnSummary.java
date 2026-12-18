package com.mentalfrostbyte.jello.ai.world;

/**
 * One chunk column, small (about 600 bytes), kept out to 64 chunks for long trips and Explore (plan 3.1, 3.3).
 *
 * @param surface    per {@code z << 4 | x}: Y of the block a player would stand on at the top, or {@link Short#MIN_VALUE}
 * @param water      0..255: share of the surface that is water
 * @param lava       0..255: share of the surface that is lava
 * @param loaded     the column's sections are in the cache now
 */
public record ColumnSummary(short[] surface, int water, int lava, boolean loaded) {
    public static final int BYTES = 512 + 32;

    public ColumnSummary unloaded() {
        return new ColumnSummary(this.surface, this.water, this.lava, false);
    }

    public int surfaceAt(int lx, int lz) {
        return this.surface[lz << 4 | lx & 15];
    }

    /** Mean surface height (ignoring holes), or Integer.MIN_VALUE when none. */
    public int meanSurface() {
        long sum = 0;
        int n = 0;
        for (short s : this.surface) {
            if (s != Short.MIN_VALUE) {
                sum += s;
                n++;
            }
        }
        return n == 0 ? Integer.MIN_VALUE : (int) (sum / n);
    }

    /** Mean height difference between neighbouring blocks: a rough steepness for the coarse planner. */
    public float roughness() {
        long sum = 0;
        int n = 0;
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 15; x++) {
                short a = this.surface[z << 4 | x];
                short b = this.surface[z << 4 | x + 1];
                if (a != Short.MIN_VALUE && b != Short.MIN_VALUE) {
                    sum += Math.abs(a - b);
                    n++;
                }
            }
        }
        return n == 0 ? 0 : (float) sum / n;
    }
}
