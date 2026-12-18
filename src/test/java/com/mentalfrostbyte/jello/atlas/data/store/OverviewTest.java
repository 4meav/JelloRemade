package com.mentalfrostbyte.jello.atlas.data.store;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.render.AtlasRaster;
import com.mentalfrostbyte.jello.atlas.render.OverviewRaster;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OverviewTest {
    /** Beta 4's level-2 map tile (2048 blocks at 1:8), as {@code MapTextures.picture} drew it. */
    private static int[] level2(TestTerrain.Source source, String dimension, int tx, int tz) {
        int span = 2048;
        int down = 8;
        int x0 = tx * span;
        int z0 = tz * span;
        int size = span / down;
        int[] out = new int[size * size];
        int step = 128;
        for (int bx = 0; bx < span; bx += step) {
            for (int bz = 0; bz < span; bz += step) {
                int[] pixels = AtlasRaster.blocks(source, AtlasRaster.Request.surface(dimension), x0 + bx, z0 + bz, step, step);
                int cell = step / down;
                for (int x = 0; x < cell; x++) {
                    for (int z = 0; z < cell; z++) {
                        out[bx / down + x + (bz / down + z) * size] = AtlasRaster.average(pixels, step, x * down, z * down, down);
                    }
                }
            }
        }
        return out;
    }

    @Test
    void overviewsMakeTheSameLevel2Tile() throws IOException {
        // level-2 tile (-1, 0) covers regions -4..-1 by 0..3; fill some of them, partly
        TestTerrain.Source source = new TestTerrain.Source();
        int[][] filled = {{-4, 0}, {-3, 0}, {-3, 1}, {-2, 2}, {-1, 3}, {-1, 0}};
        for (int i = 0; i < filled.length; i++) {
            source.putRegion(filled[i][0], filled[i][1], TestTerrain.region(100 + i, filled[i][0], filled[i][1], 0.6, false));
        }
        int[] expected = level2(source, "o", -1, 0);

        // the same tile put together from 16 stored (encoded, decoded) overviews
        int[] actual = new int[256 * 256];
        for (int rz = 0; rz < 4; rz++) {
            for (int rx = 0; rx < 4; rx++) {
                OverviewCodec.Overview o = OverviewRaster.region(source, "o", -4 + rx, rz);
                o = OverviewCodec.decode(OverviewCodec.encode(o));
                for (int z = 0; z < 64; z++) {
                    System.arraycopy(o.argb(), z * 64, actual, rx * 64 + (rz * 64 + z) * 256, 64);
                }
            }
        }
        assertArrayEquals(expected, actual);
        int covered = 0;
        for (int p : actual) {
            covered += p >>> 24 != 0 ? 1 : 0;
        }
        assertTrue(covered > 5000, "the test covers real pixels: " + covered);
    }

    @Test
    void meanHeightIsTheCellAverage() {
        TestTerrain.Source source = new TestTerrain.Source();
        ChunkData c = new ChunkData(null);
        for (int col = 0; col < 256; col++) {
            c.height[col] = (short) ((col & 15) < 8 ? 60 : 70);
            c.color[col] = 0x7FB238;
        }
        source.put(0, 0, c);
        OverviewCodec.Overview o = OverviewRaster.region(source, "o", 0, 0);
        assertEquals(60, o.height()[0]);
        assertEquals(70, o.height()[1]);
        assertEquals(0, o.argb()[2] >>> 24, "outside the chunk is not covered");
    }
}
