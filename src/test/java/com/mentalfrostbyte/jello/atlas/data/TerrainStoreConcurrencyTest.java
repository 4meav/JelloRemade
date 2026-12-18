package com.mentalfrostbyte.jello.atlas.data;

import com.mentalfrostbyte.jello.atlas.data.store.IoScheduler;
import com.mentalfrostbyte.jello.atlas.data.store.RegionBuilder;
import com.mentalfrostbyte.jello.atlas.data.store.RegionFile;
import com.mentalfrostbyte.jello.atlas.data.store.TestTerrain;
import com.mentalfrostbyte.jello.atlas.render.OverviewRaster;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The store under load: many threads putting, peeking and reading at once over a disk made slow on purpose. Nothing is
 * lost, memory stays near its budget, and the "game" threads never touch the disk.
 */
class TerrainStoreConcurrencyTest {
    private static final String DIM = "overworld";
    private static final ThreadLocal<Boolean> GAME = ThreadLocal.withInitial(() -> false);

    @TempDir
    Path dir;

    @AfterEach
    void reset() {
        TerrainStore.diskHook = null;
        TerrainStore.watchGameThread(() -> false, false);
    }

    /** Writes a 2×2-region world (format 2) and returns its chunks by key. */
    private Map<Long, ChunkData> world(Path world) throws Exception {
        Map<Long, ChunkData> all = new HashMap<>();
        for (int rx = -1; rx <= 0; rx++) {
            for (int rz = -1; rz <= 0; rz++) {
                ChunkData[] region = TestTerrain.region(rx * 31L + rz, rx, rz, 0.6, false);
                RegionBuilder.build(rx, rz, region, TestTerrain::biomeName, null, OverviewRaster.VERSION)
                        .write(RegionFile.file(StoreTesting.dim(world), rx, rz), 1000);
                for (int i = 0; i < 1024; i++) {
                    if (region[i] != null) {
                        all.put(key(rx * 32 + (i & 31), rz * 32 + (i >> 5)), region[i]);
                    }
                }
            }
        }
        return all;
    }

    private static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    @Test
    void tenThousandMixedOperationsLoseNothing() throws Exception {
        Path world = this.dir.resolve("world");
        Map<Long, ChunkData> original = this.world(world);
        Set<String> ioThreads = ConcurrentHashMap.newKeySet();
        AtomicInteger gameIo = new AtomicInteger();
        TerrainStore.diskHook = (what, file) -> {
            ioThreads.add(Thread.currentThread().getName());
            if (GAME.get()) {
                gameIo.incrementAndGet();
            }
            StoreTesting.sleep(2); // a slow disk
        };
        TerrainStore.watchGameThread(GAME::get, false);
        long budget = 3L << 20;
        TerrainStore store = TerrainStore.open(world, budget);
        for (String biome : TestTerrain.BIOMES) {
            store.biomeId(biome);
        }
        int threads = 8;
        int ops = 10_000;
        AtomicLong maxMemory = new AtomicLong();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        // each thread owns the chunks with (x + z) % threads == its number, so "the last put" is well defined
        List<Map<Long, ChunkData>> lastPut = new ArrayList<>();
        CountDownLatch done = new CountDownLatch(threads);
        for (int t = 0; t < threads; t++) {
            Map<Long, ChunkData> mine = new HashMap<>();
            lastPut.add(mine);
            int id = t;
            boolean game = t < 4; // half the threads act as the game thread
            Thread thread = new Thread(() -> {
                GAME.set(game);
                Random random = new Random(id * 977L);
                try {
                    for (int n = 0; n < ops / threads; n++) {
                        int x = random.nextInt(64) - 32;
                        int z = random.nextInt(64) - 32;
                        x += Math.floorMod(id - Math.floorMod(x + z, threads), threads);
                        int op = random.nextInt(10);
                        if (op < 3 && game) {
                            ChunkData data = StoreTesting.inStoreIds(TestTerrain.chunk(random, x, z, false), store);
                            store.put(DIM, x, z, data);
                            mine.put(key(x, z), data);
                        } else if (op < 6) {
                            store.peek(DIM, x, z);
                        } else if (op < 7) {
                            store.peekWithSlices(DIM, x, z);
                        } else if (op < 9) {
                            store.chunk(DIM, x, z);
                        } else if (random.nextInt(40) == 0) {
                            store.save();
                        } else {
                            store.chunkWithSlices(DIM, x, z);
                        }
                        maxMemory.accumulateAndGet(store.memoryBytes(), Math::max);
                    }
                } catch (Throwable e) {
                    failure.compareAndSet(null, e);
                } finally {
                    done.countDown();
                }
            }, "test-" + (game ? "game-" : "worker-") + t);
            thread.start();
        }
        assertTrue(done.await(120, TimeUnit.SECONDS), "the threads did not finish");
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        assertEquals(0, gameIo.get(), "a game thread touched the disk");
        for (String name : ioThreads) {
            assertTrue(name.startsWith("atlas-read") || name.startsWith("atlas-write"), "disk work on " + name);
        }
        StoreTesting.awaitIdle(store);
        // memory went back under the budget once the puts were saved
        store.save();
        assertTrue(IoScheduler.awaitWrites(30, TimeUnit.SECONDS));
        store.chunk(DIM, 0, 0); // any read lets the cache trim
        assertTrue(IoScheduler.awaitReads(30, TimeUnit.SECONDS));
        StoreTesting.sleep(50);
        assertTrue(IoScheduler.awaitReads(30, TimeUnit.SECONDS));
        assertTrue(store.memoryBytes() <= budget * 11 / 10 + (1 << 20),
                "memory " + store.memoryBytes() + " over budget " + budget);
        StoreTesting.saveAndClose(store);

        // a fresh store sees the last put of every chunk, and the original elsewhere
        TerrainStore.diskHook = null;
        TerrainStore again = TerrainStore.open(world);
        for (String biome : TestTerrain.BIOMES) {
            again.biomeId(biome);
        }
        Map<Long, ChunkData> expected = new HashMap<>();
        original.forEach((k, v) -> expected.put(k, StoreTesting.inStoreIds(v, again)));
        for (Map<Long, ChunkData> mine : lastPut) {
            expected.putAll(mine);
        }
        int checked = 0;
        for (Map.Entry<Long, ChunkData> e : expected.entrySet()) {
            int x = TerrainStore.unpackX(e.getKey());
            int z = TerrainStore.unpackZ(e.getKey());
            ChunkData actual = again.chunkWithSlices(DIM, x, z);
            assertNotNull(actual, "lost chunk " + x + "," + z);
            TestTerrain.assertSameChunk(e.getValue(), actual, "chunk " + x + "," + z);
            checked++;
        }
        assertTrue(checked > 2000, "checked " + checked);
        assertNull(again.chunk(DIM, 200, 200));
        again.close();
    }

    @Test
    void putIntoAnUnloadedTileWaitsInMemoryAndIsSaved() throws Exception {
        Path world = this.dir.resolve("world");
        Map<Long, ChunkData> original = this.world(world);
        TerrainStore.diskHook = (what, file) -> StoreTesting.sleep(30);
        TerrainStore store = TerrainStore.open(world);
        for (String biome : TestTerrain.BIOMES) {
            store.biomeId(biome);
        }
        // the same data as on disk: nothing to save, once compared
        long sameKey = original.keySet().iterator().next();
        int sx = TerrainStore.unpackX(sameKey);
        int sz = TerrainStore.unpackZ(sameKey);
        store.put(DIM, sx, sz, StoreTesting.inStoreIds(original.get(sameKey), store));
        // new data in an unloaded tile
        ChunkData fresh = StoreTesting.inStoreIds(TestTerrain.chunk(new Random(5), 3, 3, false), store);
        store.put(DIM, 3, 3, fresh);
        assertTrue(store.has(DIM, 3, 3));
        assertEquals(fresh, store.peek(DIM, 3, 3), "the put is visible at once");
        StoreTesting.saveAndClose(store);
        TerrainStore.diskHook = null;
        TerrainStore again = TerrainStore.open(world);
        StoreTesting.assertStored(TestTerrain.chunk(new Random(5), 3, 3, false), again, DIM, 3, 3);
        StoreTesting.assertStored(original.get(sameKey), again, DIM, sx, sz);
        again.close();
    }

    @Test
    void savingATileKeepsTheCavesOfItsOtherChunks() throws Exception {
        Path world = this.dir.resolve("world");
        Map<Long, ChunkData> original = this.world(world);
        TerrainStore store = TerrainStore.open(world);
        for (String biome : TestTerrain.BIOMES) {
            store.biomeId(biome);
        }
        // load only the surface of the tile, then put one chunk without caves (caves off)
        store.chunk(DIM, 1, 1);
        ChunkData surfaceOnly = StoreTesting.inStoreIds(TestTerrain.chunk(new Random(9), 1, 1, true), store);
        store.put(DIM, 1, 1, surfaceOnly);
        StoreTesting.saveAndClose(store);
        TerrainStore again = TerrainStore.open(world);
        for (Map.Entry<Long, ChunkData> e : original.entrySet()) {
            int x = TerrainStore.unpackX(e.getKey());
            int z = TerrainStore.unpackZ(e.getKey());
            if (x >> 3 == 0 && z >> 3 == 0 && !(x == 1 && z == 1)) {
                StoreTesting.assertStored(e.getValue(), again, DIM, x, z);
            }
        }
        ChunkData put = again.chunkWithSlices(DIM, 1, 1);
        assertNotNull(put);
        ChunkData before = original.get(key(1, 1));
        if (before != null) {
            // the chunk had caves: a put without caves keeps them
            assertTrue(put.hasSlices());
            org.junit.jupiter.api.Assertions.assertArrayEquals(before.unpackSlices(), put.unpackSlices());
        }
        again.close();
    }

    @Test
    void openReturnsAtOnceAndHasFillsInWhenReady() throws Exception {
        Path world = this.dir.resolve("world");
        Map<Long, ChunkData> original = this.world(world);
        TerrainStore.diskHook = (what, file) -> StoreTesting.sleep(20);
        long start = System.nanoTime();
        TerrainStore store = TerrainStore.open(world);
        long micros = TimeUnit.NANOSECONDS.toMicros(System.nanoTime() - start);
        assertTrue(micros < 20_000, "open took " + micros + " µs");
        long anyKey = original.keySet().iterator().next();
        // a worker's chunk() waits for the file list
        assertNotNull(store.chunk(DIM, TerrainStore.unpackX(anyKey), TerrainStore.unpackZ(anyKey)));
        assertTrue(store.ready());
        assertEquals(original.size(), store.chunkCount(DIM));
        StoreTesting.saveAndClose(store);
    }
}
