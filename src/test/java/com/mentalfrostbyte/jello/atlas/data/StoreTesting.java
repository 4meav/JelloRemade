package com.mentalfrostbyte.jello.atlas.data;

import com.mentalfrostbyte.jello.atlas.data.store.IoScheduler;
import com.mentalfrostbyte.jello.atlas.data.store.TestTerrain;

import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Shared helpers for the store tests. */
final class StoreTesting {
    private StoreTesting() {
    }

    /** A copy with its own arrays. */
    static ChunkData copy(ChunkData expected) {
        ChunkData out = new ChunkData(expected.sliceBlob());
        System.arraycopy(expected.height, 0, out.height, 0, out.height.length);
        System.arraycopy(expected.color, 0, out.color, 0, out.color.length);
        System.arraycopy(expected.depth, 0, out.depth, 0, out.depth.length);
        System.arraycopy(expected.light, 0, out.light, 0, out.light.length);
        System.arraycopy(expected.flags, 0, out.flags, 0, out.flags.length);
        System.arraycopy(expected.biome, 0, out.biome, 0, out.biome.length);
        System.arraycopy(expected.kindCount, 0, out.kindCount, 0, out.kindCount.length);
        System.arraycopy(expected.kindX, 0, out.kindX, 0, out.kindX.length);
        System.arraycopy(expected.kindZ, 0, out.kindZ, 0, out.kindZ.length);
        return out;
    }

    /** {@code expected} (biomes as {@link TestTerrain#BIOMES} indices) with its biomes as the store's ids. */
    static ChunkData inStoreIds(ChunkData expected, TerrainStore store) {
        ChunkData out = new ChunkData(expected.sliceBlob());
        System.arraycopy(expected.height, 0, out.height, 0, out.height.length);
        System.arraycopy(expected.color, 0, out.color, 0, out.color.length);
        System.arraycopy(expected.depth, 0, out.depth, 0, out.depth.length);
        System.arraycopy(expected.light, 0, out.light, 0, out.light.length);
        System.arraycopy(expected.flags, 0, out.flags, 0, out.flags.length);
        System.arraycopy(expected.kindCount, 0, out.kindCount, 0, out.kindCount.length);
        System.arraycopy(expected.kindX, 0, out.kindX, 0, out.kindX.length);
        System.arraycopy(expected.kindZ, 0, out.kindZ, 0, out.kindZ.length);
        for (int b = 0; b < out.biome.length; b++) {
            out.biome[b] = (short) store.biomeId(TestTerrain.biomeName(expected.biome[b]));
        }
        return out;
    }

    static void assertStored(ChunkData expected, TerrainStore store, String dimension, int chunkX, int chunkZ) {
        ChunkData actual = store.chunkWithSlices(dimension, chunkX, chunkZ);
        assertNotNull(actual, "chunk " + chunkX + "," + chunkZ + " is missing");
        TestTerrain.assertSameChunk(inStoreIds(expected, store), actual, "chunk " + chunkX + "," + chunkZ);
    }

    static void awaitIdle(TerrainStore store) {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (store.converting() && System.nanoTime() < end) {
            sleep(5);
        }
        assertTrue(IoScheduler.awaitReads(30, TimeUnit.SECONDS), "reads did not finish");
        assertTrue(IoScheduler.awaitWrites(30, TimeUnit.SECONDS), "writes did not finish");
        assertEquals(false, store.converting(), "old files still moving");
    }

    static void saveAndClose(TerrainStore store) {
        store.close();
        assertTrue(IoScheduler.awaitWrites(30, TimeUnit.SECONDS), "the save did not finish");
    }

    static Path dim(Path world) {
        return world.resolve("overworld");
    }

    static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
