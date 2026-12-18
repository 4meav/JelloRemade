package com.mentalfrostbyte.jello.atlas.render;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.data.ChunkSource;
import com.mentalfrostbyte.jello.atlas.data.store.OverviewCodec;
import com.mentalfrostbyte.jello.atlas.data.store.RegionCodec;

/**
 * Draws a region's overview (1:8, 64×64 cells): the same shading and averaging as the zoomed-out map, so a level-2 map
 * tile can be put together from 16 stored overviews instead of shading 4 million pixels. Pure Java; any thread.
 */
public final class OverviewRaster {
    /**
     * The version of the shading rules baked into stored overviews. Raise it when {@link AtlasRaster}'s surface shading
     * or {@link AtlasRaster#average} changes, and stored overviews are drawn again as they are read.
     */
    public static final int VERSION = 1;
    private static final int CELLS_PER_TILE = RegionCodec.TILE_BLOCKS / OverviewCodec.SCALE;

    private OverviewRaster() {
    }

    /** The whole overview of region ({@code rx}, {@code rz}). */
    public static OverviewCodec.Overview region(ChunkSource source, String dimension, int rx, int rz) {
        OverviewCodec.Overview out = OverviewCodec.Overview.empty();
        for (int tile = 0; tile < RegionCodec.TILES; tile++) {
            tile(source, dimension, rx, rz, tile, out);
        }
        return out;
    }

    /** Draws the 16×16 cells of one tile into {@code out}, as level 2 of the map draws its 128-block steps. */
    public static void tile(ChunkSource source, String dimension, int rx, int rz, int tile, OverviewCodec.Overview out) {
        int tileX = tile % RegionCodec.TILES_ACROSS;
        int tileZ = tile / RegionCodec.TILES_ACROSS;
        int x0 = rx * 512 + tileX * RegionCodec.TILE_BLOCKS;
        int z0 = rz * 512 + tileZ * RegionCodec.TILE_BLOCKS;
        int step = RegionCodec.TILE_BLOCKS;
        int[] pixels = AtlasRaster.blocks(source, AtlasRaster.Request.surface(dimension), x0, z0, step, step);
        int scale = OverviewCodec.SCALE;
        for (int cz = 0; cz < CELLS_PER_TILE; cz++) {
            for (int cx = 0; cx < CELLS_PER_TILE; cx++) {
                int cell = tileX * CELLS_PER_TILE + cx + (tileZ * CELLS_PER_TILE + cz) * OverviewCodec.SIZE;
                int argb = AtlasRaster.average(pixels, step, cx * scale, cz * scale, scale);
                out.argb()[cell] = argb;
                out.height()[cell] = argb >>> 24 == 0 ? 0 : meanHeight(source, dimension, x0 + cx * scale, z0 + cz * scale);
            }
        }
    }

    /** The mean surface height of the explored columns of an 8×8-block cell. */
    private static short meanHeight(ChunkSource source, String dimension, int x0, int z0) {
        ChunkData chunk = source.chunk(dimension, x0 >> 4, z0 >> 4);
        if (chunk == null) {
            return 0;
        }
        int sum = 0;
        int scale = OverviewCodec.SCALE;
        for (int z = z0; z < z0 + scale; z++) {
            for (int x = x0; x < x0 + scale; x++) {
                sum += chunk.height[(x & 15) + (z & 15) * 16];
            }
        }
        return (short) Math.floorDiv(sum, scale * scale);
    }
}
