package com.mentalfrostbyte.jello.atlas.render;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;

import java.awt.image.BufferedImage;

/** The heights and colours of a rectangle of terrain in square cells, for the 3D relief. Built off the render thread. */
public final class ReliefField {
    public final String dimension;
    public final int x0;
    public final int z0;
    /** Blocks a cell is wide. */
    public final int cell;
    public final int width;
    public final int depth;
    public final float[] height;
    /** Height of the bottom under water, else the same as {@link #height}. */
    public final float[] bed;
    public final boolean[] known;
    public final boolean[] water;
    public final int[] color;
    public final float minY;
    public final float maxY;
    public final float meanY;
    /**
     * The colours at one pixel a block, for the tops, followed by {@link #PATCH} white rows: sample one of those to draw
     * a plain colour with the same texture, so the whole relief is one mesh.
     */
    public final BufferedImage surface;
    public static final int PATCH = 16;
    /** Grey heights with water dark, one pixel a cell. */
    public final BufferedImage preview;

    private ReliefField(String dimension, int x0, int z0, int cell, int width, int depth, TerrainStore store) {
        this.dimension = dimension;
        this.x0 = x0;
        this.z0 = z0;
        this.cell = cell;
        this.width = width;
        this.depth = depth;
        this.height = new float[width * depth];
        this.bed = new float[width * depth];
        this.known = new boolean[width * depth];
        this.water = new boolean[width * depth];
        this.color = new int[width * depth];
        int[] pixels = AtlasRaster.blocks(store, AtlasRaster.Request.surface(dimension), x0, z0, width * cell, depth * cell);
        int[] withPatch = java.util.Arrays.copyOf(pixels, width * cell * (depth * cell + PATCH));
        java.util.Arrays.fill(withPatch, pixels.length, withPatch.length, 0xFFFFFFFF);
        this.surface = AtlasRaster.image(withPatch, width * cell, depth * cell + PATCH);
        boolean[] foliage = new boolean[width * depth];
        boolean[] built = new boolean[width * depth];
        for (int j = 0; j < depth; j++) {
            for (int i = 0; i < width; i++) {
                int x = x0 + i * cell + cell / 2;
                int z = z0 + j * cell + cell / 2;
                ChunkData chunk = store.chunk(dimension, x >> 4, z >> 4);
                if (chunk == null) {
                    continue;
                }
                int column = (x & 15) + (z & 15) * 16;
                int n = i + j * width;
                this.known[n] = true;
                this.height[n] = chunk.height[column];
                this.water[n] = (chunk.flags[column] & ChunkData.WATER) != 0;
                foliage[n] = (chunk.flags[column] & ChunkData.FOLIAGE) != 0;
                built[n] = (chunk.flags[column] & ChunkData.BUILT) != 0;
                this.bed[n] = this.height[n] - (this.water[n] ? (chunk.depth[column] & 0xFF) : 0);
                this.color[n] = pixels[(i * cell + cell / 2) + (j * cell + cell / 2) * width * cell] & 0xFFFFFF;
            }
        }
        this.settle(foliage, built);
        float[] sorted = new float[width * depth];
        int count = 0;
        for (int n = 0; n < sorted.length; n++) {
            if (this.known[n]) {
                sorted[count++] = this.height[n];
            }
        }
        java.util.Arrays.sort(sorted, 0, count);
        // one deep ravine must not turn the whole model into a tall block: the lowest percent is flattened
        this.minY = count == 0 ? 60 : sorted[count / 100];
        this.maxY = count == 0 ? 70 : sorted[count - 1];
        float total = 0;
        for (int n = 0; n < sorted.length; n++) {
            if (this.known[n]) {
                this.height[n] = Math.max(this.minY, this.height[n]);
                this.bed[n] = Math.max(this.minY, this.bed[n]);
                total += this.height[n];
            }
        }
        this.meanY = count == 0 ? this.minY : total / count;
        int[] grey = new int[width * depth];
        float range = Math.max(8, this.maxY - this.minY);
        for (int n = 0; n < grey.length; n++) {
            if (this.known[n]) {
                int v = this.water[n] ? 12 : 30 + Math.round((this.height[n] - this.minY) / range * 205);
                v = Math.max(0, Math.min(255, v));
                grey[n] = 0xFF000000 | v << 16 | v << 8 | v;
            } else {
                grey[n] = 0xFF14161C;
            }
        }
        this.preview = AtlasRaster.image(grey, width, depth);
    }

    /**
     * Turns block columns into terrain: tree tops drop to just above the ground beside them, and the remaining natural
     * land is smoothed once. Water and built cells keep their height.
     */
    private void settle(boolean[] foliage, boolean[] built) {
        float[] raw = this.height.clone();
        for (int j = 0; j < this.depth; j++) {
            for (int i = 0; i < this.width; i++) {
                int n = i + j * this.width;
                if (!this.known[n] || !foliage[n]) {
                    continue;
                }
                float ground = Float.MAX_VALUE;
                for (int oj = Math.max(0, j - 3); oj <= Math.min(this.depth - 1, j + 3); oj++) {
                    for (int oi = Math.max(0, i - 3); oi <= Math.min(this.width - 1, i + 3); oi++) {
                        int o = oi + oj * this.width;
                        if (this.known[o] && !foliage[o]) {
                            ground = Math.min(ground, raw[o]);
                        }
                    }
                }
                this.height[n] = Math.min(raw[n], ground == Float.MAX_VALUE ? raw[n] - 5 : ground + 2);
            }
        }
        float[] dropped = this.height.clone();
        for (int j = 0; j < this.depth; j++) {
            for (int i = 0; i < this.width; i++) {
                int n = i + j * this.width;
                if (this.known[n] && !this.water[n] && !built[n]) {
                    float sum = 0;
                    int cells = 0;
                    for (int oj = Math.max(0, j - 1); oj <= Math.min(this.depth - 1, j + 1); oj++) {
                        for (int oi = Math.max(0, i - 1); oi <= Math.min(this.width - 1, i + 1); oi++) {
                            int o = oi + oj * this.width;
                            if (this.known[o] && !built[o]) {
                                sum += dropped[o];
                                cells++;
                            }
                        }
                    }
                    this.height[n] = sum / cells;
                }
                this.bed[n] = this.water[n] ? Math.min(this.bed[n], this.height[n]) : this.height[n];
            }
        }
    }

    /** Samples around ({@code centreX}, {@code centreZ}), about {@code extent} blocks wide and 0.7 as deep. */
    public static ReliefField sample(TerrainStore store, String dimension, int centreX, int centreZ, int extent) {
        int cell = Math.max(1, (int) Math.ceil(extent / 144.0));
        int width = extent / cell;
        int depth = Math.round(width * 0.7F);
        return new ReliefField(dimension, centreX - width * cell / 2, centreZ - depth * cell / 2, cell, width, depth, store);
    }

    /** The height under a block position, or {@link #minY} outside or unexplored. */
    public float heightAt(double x, double z) {
        int i = (int) Math.floor((x - this.x0) / this.cell);
        int j = (int) Math.floor((z - this.z0) / this.cell);
        if (i < 0 || j < 0 || i >= this.width || j >= this.depth || !this.known[i + j * this.width]) {
            return this.minY;
        }
        return this.height[i + j * this.width];
    }

    public boolean contains(double x, double z) {
        return x >= this.x0 && z >= this.z0 && x < this.x0 + this.width * this.cell && z < this.z0 + this.depth * this.cell;
    }

    /**
     * Light per cell, 0..1: the slope towards a sun at ({@code sx}, {@code sy}, {@code sz}) and, when asked, the
     * shadows of higher ground.
     */
    public float[] light(float sx, float sy, float sz, boolean shadows) {
        float[] out = new float[this.width * this.depth];
        double flat = Math.hypot(sx, sz);
        float stepX = flat < 1.0E-3 ? 0 : (float) (sx / flat);
        float stepZ = flat < 1.0E-3 ? 0 : (float) (sz / flat);
        float rise = flat < 1.0E-3 ? 1000 : (float) (sy / flat) * this.cell;
        for (int j = 0; j < this.depth; j++) {
            for (int i = 0; i < this.width; i++) {
                int n = i + j * this.width;
                if (!this.known[n]) {
                    continue;
                }
                float h = this.height[n];
                float dx = this.at(i + 1, j, h) - this.at(i - 1, j, h);
                float dz = this.at(i, j + 1, h) - this.at(i, j - 1, h);
                float nx = -dx / (2.0F * this.cell);
                float nz = -dz / (2.0F * this.cell);
                float length = (float) Math.sqrt(nx * nx + 1 + nz * nz);
                float lambert = Math.max(0, (nx * sx + sy + nz * sz) / length);
                float light = 0.62F + 0.38F * Math.min(1, lambert / Math.max(0.35F, sy));
                if (lambert < sy) {
                    light = 0.55F + (light - 0.55F) * 0.8F;
                }
                if (shadows) {
                    for (int step = 1; step < 40; step++) {
                        int oi = Math.round(i + stepX * step);
                        int oj = Math.round(j + stepZ * step);
                        if (oi < 0 || oj < 0 || oi >= this.width || oj >= this.depth) {
                            break;
                        }
                        float ray = h + rise * step + 0.5F;
                        if (ray > this.maxY) {
                            break;
                        }
                        if (this.known[oi + oj * this.width] && this.height[oi + oj * this.width] > ray) {
                            light *= 0.68F;
                            break;
                        }
                    }
                }
                out[n] = Math.max(0.3F, Math.min(1, light));
            }
        }
        return out;
    }

    private float at(int i, int j, float fallback) {
        if (i < 0 || j < 0 || i >= this.width || j >= this.depth || !this.known[i + j * this.width]) {
            return fallback;
        }
        return this.height[i + j * this.width];
    }
}
