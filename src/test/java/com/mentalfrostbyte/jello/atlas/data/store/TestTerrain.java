package com.mentalfrostbyte.jello.atlas.data.store;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.data.ChunkSource;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.zip.DeflaterOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Synthetic Atlas terrain for the store tests and benchmark, and the v1 region writer of beta 4 as a helper. */
public final class TestTerrain {
    public static final List<String> BIOMES = List.of("minecraft:plains", "minecraft:forest", "minecraft:river",
            "minecraft:ocean", "minecraft:taiga", "minecraft:desert", "minecraft:swamp", "minecraft:jagged_peaks");
    private static final int[] COLOURS = {0x7FB238, 0x6B8F2C, 0x40FF40, 0x707070, 0x8F7748, 0x4040FF, 0xF7E9A3,
            0x976D4D, 0xA0A0FF, 0xFFFFFF, 0x007C00, 0x5A5A5A, 0xD87F33, 0x664C33, 0x9AC4F2};

    private TestTerrain() {
    }

    /** A chunk of rolling land with water, trees, some buildings, and caves (unless {@code ceiling}). */
    public static ChunkData chunk(Random random, int chunkX, int chunkZ, boolean ceiling) {
        ChunkData c = new ChunkData(ceiling ? null : ChunkData.packSlices(masks(random, chunkX, chunkZ)));
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int col = x + z * 16;
                int wx = chunkX * 16 + x;
                int wz = chunkZ * 16 + z;
                double n = Math.sin(wx * 0.031) * 14 + Math.cos(wz * 0.027) * 11 + Math.sin((wx + wz) * 0.11) * 3;
                int h = 64 + (int) Math.round(n) + (random.nextInt(10) == 0 ? random.nextInt(3) : 0);
                int flags = 0;
                int colour;
                if (h < 60) {
                    flags |= ChunkData.WATER;
                    c.depth[col] = (byte) Math.min(40, 60 - h);
                    h = 62;
                    colour = 0x4040FF;
                } else {
                    colour = COLOURS[Math.floorMod(wx / 7 + wz / 5 + (int) n, COLOURS.length)];
                    if (random.nextInt(9) == 0) {
                        flags |= ChunkData.FOLIAGE;
                    }
                    if (random.nextInt(60) == 0) {
                        flags |= ChunkData.BUILT;
                        h += 4;
                    }
                }
                c.height[col] = (short) h;
                c.color[col] = colour;
                c.flags[col] = (byte) flags;
                c.light[col] = (byte) (random.nextInt(25) == 0 ? random.nextInt(16) : 0);
            }
        }
        for (int b = 0; b < 16; b++) {
            c.biome[b] = (short) Math.floorMod(chunkX / 3 + chunkZ / 4 + (b == 5 ? 1 : 0), BIOMES.size());
        }
        for (int k = 0; k < ChunkData.KINDS; k++) {
            if (random.nextInt(5) == 0) {
                c.kindCount[k] = (short) random.nextInt(40);
                c.kindX[k] = (short) random.nextInt(600);
                c.kindZ[k] = (short) random.nextInt(600);
            }
        }
        return c;
    }

    /** Exclusive cave masks: air above ground and in a few tunnels, water pockets, a torch-lit tunnel. */
    public static long[] masks(Random random, int chunkX, int chunkZ) {
        long[] m = ChunkData.newMasks();
        for (int y = ChunkData.SLICE_MIN_Y; y <= ChunkData.SLICE_MAX_Y; y++) {
            for (int col = 0; col < 256; col++) {
                int x = chunkX * 16 + (col & 15);
                int z = chunkZ * 16 + (col >> 4);
                if (y > 58) {
                    ChunkData.setSliceBit(m, 0, y, col);
                } else if (Math.abs(Math.sin(x * 0.2 + y * 0.3) * Math.cos(z * 0.17)) > 0.93) {
                    ChunkData.setSliceBit(m, y < -40 && random.nextInt(4) == 0 ? 1 : 0, y, col);
                } else if (y == 12 && (col & 15) == 3) {
                    ChunkData.setSliceBit(m, 2, y, col);
                }
            }
        }
        return m;
    }

    /** A region (region order) with chunks where {@code fill} of the time, in a blob around the middle. */
    public static ChunkData[] region(long seed, int rx, int rz, double fill, boolean ceiling) {
        Random random = new Random(seed);
        ChunkData[] out = new ChunkData[1024];
        for (int i = 0; i < 1024; i++) {
            if (random.nextDouble() < fill) {
                out[i] = chunk(random, rx * 32 + (i & 31), rz * 32 + (i >> 5), ceiling);
            }
        }
        return out;
    }

    public static String biomeName(int id) {
        return id >= 0 && id < BIOMES.size() ? BIOMES.get(id) : "";
    }

    public static int biomeId(String name) {
        return BIOMES.indexOf(name);
    }

    /** Fields and slices of two chunks are the same, voxel for voxel. */
    public static void assertSameChunk(ChunkData expected, ChunkData actual, String where) {
        assertNotNull(actual, where + ": missing");
        assertArrayEquals(expected.height, actual.height, where + " height");
        assertArrayEquals(expected.color, actual.color, where + " color");
        assertArrayEquals(expected.depth, actual.depth, where + " depth");
        assertArrayEquals(expected.light, actual.light, where + " light");
        assertArrayEquals(expected.flags, actual.flags, where + " flags");
        assertArrayEquals(expected.biome, actual.biome, where + " biome");
        assertArrayEquals(expected.kindCount, actual.kindCount, where + " kindCount");
        assertArrayEquals(expected.kindX, actual.kindX, where + " kindX");
        assertArrayEquals(expected.kindZ, actual.kindZ, where + " kindZ");
        assertEquals(expected.hasSlices(), actual.hasSlices(), where + " has slices");
        if (expected.hasSlices()) {
            assertArrayEquals(expected.unpackSlices(), actual.unpackSlices(), where + " slices");
        }
    }

    public static void assertSameRegion(ChunkData[] expected, ChunkData[] actual) {
        for (int i = 0; i < 1024; i++) {
            if (expected[i] == null) {
                assertNull(actual[i], "chunk " + i + " should be unexplored");
            } else {
                assertSameChunk(expected[i], actual[i], "chunk " + i);
            }
        }
    }

    /** A fixed set of chunks as a {@link ChunkSource}. */
    public static final class Source implements ChunkSource {
        private final Map<Long, ChunkData> chunks = new HashMap<>();

        public void put(int chunkX, int chunkZ, ChunkData data) {
            this.chunks.put((long) chunkX << 32 | chunkZ & 0xFFFFFFFFL, data);
        }

        public void putRegion(int rx, int rz, ChunkData[] region) {
            for (int i = 0; i < 1024; i++) {
                if (region[i] != null) {
                    this.put(rx * 32 + (i & 31), rz * 32 + (i >> 5), region[i]);
                }
            }
        }

        @Override
        public ChunkData chunk(String dimension, int chunkX, int chunkZ) {
            return this.chunks.get((long) chunkX << 32 | chunkZ & 0xFFFFFFFFL);
        }
    }

    // ------------------------------------------------------------------------------------------------ v1 writer

    /** Writes a v1 region exactly as beta 4's {@code TerrainStore.write} did (without its temp file). */
    public static void writeV1(Path file, ChunkData[] chunks) throws IOException {
        long[] bits = new long[16];
        for (int i = 0; i < 1024; i++) {
            if (chunks[i] != null) {
                bits[i >>> 6] |= 1L << (i & 63);
            }
        }
        Files.createDirectories(file.getParent());
        try (OutputStream raw = new BufferedOutputStream(Files.newOutputStream(file))) {
            DataOutputStream header = new DataOutputStream(raw);
            header.writeInt(0x4A41544C);
            header.writeInt(1);
            for (long word : bits) {
                header.writeLong(word);
            }
            header.flush();
            DeflaterOutputStream deflate = new DeflaterOutputStream(raw);
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(deflate));
            for (ChunkData chunk : chunks) {
                if (chunk != null) {
                    chunk.write(out);
                }
            }
            out.flush();
            deflate.finish();
        }
    }

    /** Writes the v1 {@code biomes.txt}. */
    public static void writeV1Biomes(Path worldDir, List<String> names) throws IOException {
        Files.createDirectories(worldDir);
        Files.write(worldDir.resolve("biomes.txt"), new ArrayList<>(names), StandardCharsets.UTF_8);
    }
}
