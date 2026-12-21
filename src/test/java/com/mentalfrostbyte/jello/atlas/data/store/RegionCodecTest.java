package com.mentalfrostbyte.jello.atlas.data.store;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Random;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionCodecTest {
    private static final IntUnaryOperator SAME = IntUnaryOperator.identity();

    private static ChunkData[] tile(long seed, double fill, boolean ceiling) {
        Random random = new Random(seed);
        ChunkData[] out = new ChunkData[RegionCodec.CHUNKS_PER_TILE];
        for (int i = 0; i < out.length; i++) {
            if (random.nextDouble() < fill) {
                out[i] = TestTerrain.chunk(random, 40 + (i & 7), -16 + (i >> 3), ceiling);
            }
        }
        return out;
    }

    private static ChunkData[] roundTrip(ChunkData[] chunks) throws IOException {
        byte[] raw = RegionCodec.encodeSurface(chunks, SAME);
        byte[] stored = RegionCodec.deflate(raw, RegionCodec.LEVEL);
        return RegionCodec.decodeSurface(RegionCodec.inflate(stored, RegionCodec.maxSurfaceBytes()), SAME);
    }

    private static void assertSurfaces(ChunkData[] expected, ChunkData[] actual) {
        for (int i = 0; i < expected.length; i++) {
            if (expected[i] == null) {
                assertNull(actual[i], "chunk " + i);
            } else {
                assertTrue(expected[i].sameSurfaceAs(actual[i]), "chunk " + i + " surface");
            }
        }
    }

    @Test
    void fullTileRoundTrips() throws IOException {
        ChunkData[] chunks = tile(1, 1.0, false);
        assertSurfaces(chunks, roundTrip(chunks));
    }

    @Test
    void noisyTerrainRoundTrips() throws IOException {
        Random random = new Random(7);
        ChunkData[] chunks = new ChunkData[64];
        for (int i = 0; i < 64; i++) {
            ChunkData c = new ChunkData(null);
            for (int col = 0; col < 256; col++) {
                c.height[col] = (short) (random.nextInt(200) - 20);
                c.color[col] = random.nextInt(40) * 0x050301;
                c.depth[col] = (byte) random.nextInt(41);
                c.light[col] = (byte) random.nextInt(16);
                c.flags[col] = (byte) random.nextInt(64);
            }
            for (int b = 0; b < 16; b++) {
                c.biome[b] = (short) random.nextInt(60);
            }
            for (int k = 0; k < ChunkData.KINDS; k++) {
                c.kindCount[k] = (short) random.nextInt(Short.MAX_VALUE);
                c.kindX[k] = (short) (random.nextInt(65536) - 32768);
                c.kindZ[k] = (short) (random.nextInt(65536) - 32768);
            }
            chunks[i] = c;
        }
        assertSurfaces(chunks, roundTrip(chunks));
    }

    @Test
    void emptyTileRoundTrips() throws IOException {
        ChunkData[] chunks = new ChunkData[64];
        ChunkData[] back = roundTrip(chunks);
        for (ChunkData c : back) {
            assertNull(c);
        }
        assertEquals(0L, RegionCodec.surfacePresence(RegionCodec.encodeSurface(chunks, SAME)));
    }

    @Test
    void partialPresenceRoundTrips() throws IOException {
        ChunkData[] chunks = tile(3, 0.3, false);
        chunks[0] = null;
        chunks[63] = TestTerrain.chunk(new Random(9), 47, -9, false);
        long expected = 0;
        for (int i = 0; i < 64; i++) {
            expected |= chunks[i] == null ? 0 : 1L << i;
        }
        assertEquals(expected, RegionCodec.surfacePresence(RegionCodec.encodeSurface(chunks, SAME)));
        assertSurfaces(chunks, roundTrip(chunks));
    }

    @Test
    void paletteOver255UsesWideIndex() throws IOException {
        ChunkData[] chunks = tile(4, 1.0, false);
        for (int i = 0; i < 64; i++) {
            for (int col = 0; col < 256; col++) {
                chunks[i].color[col] = (i * 256 + col) * 37 & 0xFFFFFF; // 16k distinct colours
            }
        }
        byte[] raw = RegionCodec.encodeSurface(chunks, SAME);
        assertEquals(1, raw[1] & 1, "wide index flag");
        assertSurfaces(chunks, roundTrip(chunks));
    }

    @Test
    void heightRangeOver255UsesRawHeights() throws IOException {
        ChunkData[] chunks = tile(5, 1.0, false);
        chunks[0].height[0] = -64;
        chunks[63].height[255] = 319;
        byte[] raw = RegionCodec.encodeSurface(chunks, SAME);
        // mode byte follows version, flags, presence, the palette and the base
        int k = (raw[10] & 0xFF) << 8 | raw[11] & 0xFF;
        assertEquals(1, raw[12 + k * 4 + 2], "height mode");
        assertSurfaces(chunks, roundTrip(chunks));
    }

    @Test
    void negativeHeightsRoundTripInMode0() throws IOException {
        ChunkData[] chunks = tile(6, 0.5, true);
        for (ChunkData c : chunks) {
            if (c != null) {
                for (int col = 0; col < 256; col++) {
                    c.height[col] = (short) (-60 + (col % 50));
                }
            }
        }
        assertSurfaces(chunks, roundTrip(chunks));
    }

    @Test
    void biomeTableOver255UsesWideGrid() throws IOException {
        ChunkData[] chunks = tile(8, 1.0, false);
        for (int i = 0; i < 64; i++) {
            for (int b = 0; b < 16; b++) {
                chunks[i].biome[b] = (short) (i * 16 + b); // 1024 different biomes
            }
        }
        byte[] raw = RegionCodec.encodeSurface(chunks, SAME);
        assertEquals(2, raw[1] & 2, "wide biome flag");
        assertSurfaces(chunks, roundTrip(chunks));
    }

    @Test
    void biomesMapThroughTheRegionTable() throws IOException {
        ChunkData[] chunks = tile(10, 1.0, false);
        byte[] raw = RegionCodec.encodeSurface(chunks, id -> id + 100);
        ChunkData[] back = RegionCodec.decodeSurface(raw, local -> local - 100);
        assertSurfaces(chunks, back);
    }

    @Test
    void cutRecordsFailCleanly() {
        byte[] raw = RegionCodec.encodeSurface(tile(11, 1.0, false), SAME);
        Random random = new Random(12);
        for (int n = 0; n < 50; n++) {
            byte[] cut = java.util.Arrays.copyOf(raw, random.nextInt(raw.length - 1));
            assertThrows(IOException.class, () -> RegionCodec.decodeSurface(cut, SAME));
        }
    }

    @Test
    void medRoundTrips() {
        Random random = new Random(13);
        int[] grid = new int[128 * 128];
        for (int i = 0; i < grid.length; i++) {
            grid[i] = random.nextInt(256);
        }
        assertArrayEquals(grid, RegionCodec.medDecode(RegionCodec.medEncode(grid, 128, 128), 128, 128));
    }

    @Test
    void tileGeometryIsConsistent() {
        for (int c = 0; c < 1024; c++) {
            assertEquals(c, RegionCodec.regionChunk(RegionCodec.tileOf(c), RegionCodec.inTile(c)));
        }
    }

    // ------------------------------------------------------------------------------------------------ slices

    @Test
    void slicesRoundTripVoxelForVoxel() throws IOException {
        Random random = new Random(20);
        long[][] masks = new long[64][];
        for (int i = 0; i < 64; i++) {
            if (random.nextInt(5) != 0) {
                masks[i] = TestTerrain.masks(random, i & 7, i >> 3);
            }
        }
        long[][] back = SliceCodec.decode(RegionCodec.inflate(RegionCodec.deflate(SliceCodec.encode(masks), 6), SliceCodec.maxBytes()));
        for (int i = 0; i < 64; i++) {
            assertArrayEquals(masks[i], back[i], "chunk " + i);
        }
    }

    /**
     * Encoding and unpacking use buffers kept per thread: a big record, then a small one, then the big one again give
     * the same bytes as the first time, and unpacking after another chunk (or a cut stream) leaves nothing behind.
     */
    @Test
    void buffersUsedAgainChangeNothing() throws IOException {
        Random random = new Random(22);
        long[][] full = new long[64][];
        for (int i = 0; i < 64; i++) {
            full[i] = TestTerrain.masks(random, i & 7, i >> 3);
        }
        long[][] one = new long[64][];
        one[5] = ChunkData.newMasks();
        byte[] first = SliceCodec.encode(full);
        byte[] small = SliceCodec.encode(one);
        assertArrayEquals(first, SliceCodec.encode(full));
        assertArrayEquals(one[5], SliceCodec.decode(small)[5]);
        assertEquals(1, Long.bitCount(SliceCodec.presence(small)));

        ChunkData plain = TestTerrain.chunk(random, 0, 0, false);
        ChunkData busy = plain.withSlices(ChunkData.packSlices(full[3]));
        ChunkData empty = plain.withSlices(ChunkData.packSlices(ChunkData.newMasks()));
        assertArrayEquals(full[3], busy.unpackSlices());
        assertArrayEquals(ChunkData.newMasks(), empty.unpackSlices(), "nothing left from the chunk before");
        byte[] packed = ChunkData.packSlices(full[3]);
        long[] cut = plain.withSlices(java.util.Arrays.copyOf(packed, packed.length / 2)).unpackSlices();
        busy.unpackSlices();
        long[] cutAgain = plain.withSlices(java.util.Arrays.copyOf(packed, packed.length / 2)).unpackSlices();
        assertArrayEquals(cut, cutAgain, "a cut stream reads the same whatever came before");
        assertArrayEquals(full[3], busy.unpackSlices());
    }

    @Test
    void randomExclusiveVoxelsRoundTrip() throws IOException {
        Random random = new Random(21);
        long[][] masks = new long[64][];
        for (int i = 0; i < 64; i += 3) {
            long[] m = ChunkData.newMasks();
            for (int y = ChunkData.SLICE_MIN_Y; y <= ChunkData.SLICE_MAX_Y; y++) {
                for (int col = 0; col < 256; col++) {
                    int code = random.nextInt(4);
                    if (code > 0) {
                        ChunkData.setSliceBit(m, code - 1, y, col);
                    }
                }
            }
            masks[i] = m;
        }
        long[][] back = SliceCodec.decode(SliceCodec.encode(masks));
        for (int i = 0; i < 64; i++) {
            assertArrayEquals(masks[i], back[i], "chunk " + i);
        }
    }

    @Test
    void uniformSectionsTakeOneByte() throws IOException {
        long[][] masks = new long[64][];
        long[] m = ChunkData.newMasks();
        for (int y = 0; y <= ChunkData.SLICE_MAX_Y; y++) {
            for (int col = 0; col < 256; col++) {
                ChunkData.setSliceBit(m, 0, y, col); // air from 0 up, rock below
            }
        }
        masks[17] = m;
        byte[] raw = SliceCodec.encode(masks);
        assertEquals(9 + 8, raw.length);
        assertArrayEquals(m, SliceCodec.decode(raw)[17]);
    }

    @Test
    void overlappingMasksStayLossless() throws IOException {
        long[][] masks = new long[64][];
        long[] m = TestTerrain.masks(new Random(22), 0, 0);
        ChunkData.setSliceBit(m, 0, -30, 5);
        ChunkData.setSliceBit(m, 1, -30, 5); // air and fluid at once: not something the sampler makes
        masks[0] = m;
        assertArrayEquals(m, SliceCodec.decode(SliceCodec.encode(masks))[0]);
    }

    @Test
    void ceilingDimensionHasNoSliceRecord() {
        ChunkData[] chunks = tile(23, 1.0, true);
        long[][] masks = new long[64][];
        for (int i = 0; i < 64; i++) {
            masks[i] = RegionBuilder.masks(chunks[i]);
        }
        assertEquals(0L, SliceCodec.presence(masks));
    }

    @Test
    void cutSliceRecordsFailCleanly() {
        long[][] masks = new long[64][];
        masks[3] = TestTerrain.masks(new Random(24), 3, 0);
        byte[] raw = SliceCodec.encode(masks);
        for (int len = 0; len < raw.length; len += 97) {
            byte[] cut = java.util.Arrays.copyOf(raw, len);
            assertThrows(IOException.class, () -> SliceCodec.decode(cut));
        }
    }

    // ------------------------------------------------------------------------------------------------ overview

    @Test
    void overviewRoundTrips() throws IOException {
        Random random = new Random(30);
        OverviewCodec.Overview o = OverviewCodec.Overview.empty();
        for (int i = 0; i < OverviewCodec.CELLS; i++) {
            if (random.nextInt(3) != 0) {
                o.argb()[i] = 0xFF000000 | random.nextInt(0x1000000);
                o.height()[i] = (short) (60 + random.nextInt(30));
            }
        }
        o.argb()[5] = 0xFF000000; // black is still covered
        OverviewCodec.Overview back = OverviewCodec.decode(OverviewCodec.encode(o));
        assertArrayEquals(o.argb(), back.argb());
        assertArrayEquals(o.height(), back.height());

        o.height()[9] = -64;
        o.argb()[9] = 0xFF123456;
        o.height()[10] = 300;
        o.argb()[10] = 0xFF654321;
        back = OverviewCodec.decode(OverviewCodec.encode(o));
        assertArrayEquals(o.height(), back.height(), "raw heights when the range passes 255");
    }
}
