package com.mentalfrostbyte.jello.atlas.data;

import com.mentalfrostbyte.jello.atlas.data.store.RegionBuilder;
import com.mentalfrostbyte.jello.atlas.data.store.RegionFile;
import com.mentalfrostbyte.jello.atlas.data.store.StoreManifest;
import com.mentalfrostbyte.jello.atlas.data.store.TestTerrain;
import com.mentalfrostbyte.jello.atlas.data.store.WorldMaps;
import com.mentalfrostbyte.jello.atlas.render.OverviewRaster;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the Storage panel does: forget the caves, clear a map, and list every world's map. */
class StorageActionsTest {
    private static final String DIM = "overworld";

    @TempDir
    Path dir;

    /** A 2×1-region world (format 2) with caves; returns its chunks by key. */
    private static Map<Long, ChunkData> world(Path world) throws Exception {
        Map<Long, ChunkData> all = new HashMap<>();
        for (int rx = -1; rx <= 0; rx++) {
            ChunkData[] region = TestTerrain.region(rx * 17L + 5, rx, 0, 0.5, false);
            RegionBuilder.build(rx, 0, region, TestTerrain::biomeName, null, OverviewRaster.VERSION)
                    .write(RegionFile.file(StoreTesting.dim(world), rx, 0), 1000);
            for (int i = 0; i < 1024; i++) {
                if (region[i] != null) {
                    all.put((long) (rx * 32 + (i & 31)) << 32 | (i >> 5) & 0xFFFFFFFFL, region[i]);
                }
            }
        }
        return all;
    }

    private static int x(long key) {
        return (int) (key >> 32);
    }

    private static int z(long key) {
        return (int) key;
    }

    @Test
    void forgettingCavesKeepsTheSurface() throws Exception {
        Path world = this.dir.resolve("world");
        Map<Long, ChunkData> original = world(world);
        assertTrue(original.values().stream().anyMatch(ChunkData::hasSlices), "the test world has caves");
        TerrainStore store = TerrainStore.open(world);
        for (String biome : TestTerrain.BIOMES) {
            store.biomeId(biome);
        }
        StoreTesting.awaitIdle(store);
        long before = store.stats().caves();
        assertTrue(before > 0, "caves are counted");
        // a few chunks are loaded (and cached) before the caves go
        Map.Entry<Long, ChunkData> first = original.entrySet().iterator().next();
        assertNotNull(store.chunkWithSlices(DIM, x(first.getKey()), z(first.getKey())));

        store.forgetCaves();
        StoreTesting.awaitIdle(store);
        ChunkData cached = store.chunkWithSlices(DIM, x(first.getKey()), z(first.getKey()));
        assertNotNull(cached);
        assertFalse(cached.hasSlices(), "the cached chunk lost its caves");
        StoreTesting.saveAndClose(store);

        TerrainStore again = TerrainStore.open(world);
        StoreTesting.awaitIdle(again);
        again.refreshStats();
        StoreTesting.awaitIdle(again);
        assertEquals(0, again.stats().caves(), "no caves are left on disk");
        assertTrue(again.stats().map() > 0, "the map is still there");
        for (Map.Entry<Long, ChunkData> e : original.entrySet()) {
            ChunkData stored = again.chunkWithSlices(DIM, x(e.getKey()), z(e.getKey()));
            assertNotNull(stored, "chunk " + x(e.getKey()) + "," + z(e.getKey()) + " is missing");
            assertFalse(stored.hasSlices());
            ChunkData expected = StoreTesting.inStoreIds(e.getValue(), again).withSlices(new byte[0]);
            TestTerrain.assertSameChunk(expected, stored.withSlices(new byte[0]), "chunk " + x(e.getKey()) + "," + z(e.getKey()));
        }
        StoreTesting.saveAndClose(again);
    }

    @Test
    void newCavesAreKeptAgainAfterForgetting() throws Exception {
        Path world = this.dir.resolve("world");
        Map<Long, ChunkData> original = world(world);
        TerrainStore store = TerrainStore.open(world);
        for (String biome : TestTerrain.BIOMES) {
            store.biomeId(biome);
        }
        StoreTesting.awaitIdle(store);
        store.forgetCaves();
        StoreTesting.awaitIdle(store);
        Map.Entry<Long, ChunkData> withCaves = original.entrySet().stream().filter(e -> e.getValue().hasSlices()).findFirst().orElseThrow();
        ChunkData put = StoreTesting.inStoreIds(withCaves.getValue(), store);
        store.put(DIM, x(withCaves.getKey()), z(withCaves.getKey()), put);
        StoreTesting.saveAndClose(store);

        TerrainStore again = TerrainStore.open(world);
        StoreTesting.awaitIdle(again);
        StoreTesting.assertStored(withCaves.getValue(), again, DIM, x(withCaves.getKey()), z(withCaves.getKey()));
        StoreTesting.saveAndClose(again);
    }

    @Test
    void clearingRemovesTheWholeMap() throws Exception {
        Path world = this.dir.resolve("world");
        world(world);
        TerrainStore store = TerrainStore.open(world);
        StoreTesting.awaitIdle(store);
        store.saveAndWait();
        CountDownLatch done = new CountDownLatch(1);
        store.clear(done::countDown);
        assertTrue(done.await(30, TimeUnit.SECONDS), "the clear did not finish");
        assertFalse(Files.exists(world), "the world's folder is gone");
    }

    @Test
    void deletingAnotherWorldLeavesTheRest() throws Exception {
        Path root = this.dir.resolve("atlas");
        Path keep = root.resolve("server_keep");
        Path gone = root.resolve("server_gone");
        world(keep);
        world(gone);
        CountDownLatch done = new CountDownLatch(1);
        TerrainStore.deleteWorld(gone, done::countDown);
        assertTrue(done.await(30, TimeUnit.SECONDS), "the delete did not finish");
        assertFalse(Files.exists(gone));
        assertTrue(Files.exists(RegionFile.file(StoreTesting.dim(keep), 0, 0)));
    }

    @Test
    void theWorldListReadsSummariesAndFallsBackToTheFiles() throws Exception {
        Path root = this.dir.resolve("atlas");
        Map<Long, ChunkData> big = world(root.resolve("server_play.example.net"));
        // a summary written by the store as the world was left
        Path named = root.resolve("local_Old_Survival");
        Files.createDirectories(named);
        StoreManifest m = StoreManifest.load(named);
        m.describe("Old Survival", 1_000L);
        m.summary(4096, 123_000L);
        m.save();

        List<WorldMaps.Entry> list = WorldMaps.list(root);
        assertEquals(2, list.size());
        WorldMaps.Entry server = list.stream().filter(WorldMaps.Entry::server).findFirst().orElseThrow();
        assertEquals("play.example.net", server.name());
        assertEquals(big.size(), server.chunks(), "chunks counted from the files");
        assertTrue(server.bytes() > 0);
        WorldMaps.Entry local = list.stream().filter(e -> !e.server()).findFirst().orElseThrow();
        assertEquals("Old Survival", local.name());
        assertEquals(4096, local.chunks());
        assertEquals(1_000L, local.played());
        assertEquals(4096 * 256 / 1.0E6, local.km2(), 1e-9);
        assertEquals(list.get(0).bytes() >= list.get(1).bytes(), true, "biggest first");
    }
}
