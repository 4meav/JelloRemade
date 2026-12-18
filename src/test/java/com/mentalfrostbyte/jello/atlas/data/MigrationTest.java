package com.mentalfrostbyte.jello.atlas.data;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.atlas.data.store.RegionFile;
import com.mentalfrostbyte.jello.atlas.data.store.StoreManifest;
import com.mentalfrostbyte.jello.atlas.data.store.TestTerrain;
import com.mentalfrostbyte.jello.atlas.data.store.V1Reader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Moving an old (format 1) map to format 2: same chunks, old files untouched, kept for the grace period. */
class MigrationTest {
    private static final String DIM = "overworld";
    /** The old world's biome table in another order than the test's ids, as a real one would be. */
    private static final List<String> V1_BIOMES = List.of("minecraft:river", "minecraft:plains", "minecraft:forest",
            "minecraft:swamp", "minecraft:ocean", "minecraft:desert", "minecraft:taiga", "minecraft:jagged_peaks");

    @TempDir
    Path dir;

    @AfterEach
    void reset() {
        TerrainStore.diskHook = null;
    }

    /** The chunks as an old file stores them: biomes as lines of {@link #V1_BIOMES}. */
    private static ChunkData[] asV1(ChunkData[] region) {
        ChunkData[] out = new ChunkData[region.length];
        for (int i = 0; i < region.length; i++) {
            if (region[i] != null) {
                ChunkData c = StoreTesting.copy(region[i]);
                for (int b = 0; b < c.biome.length; b++) {
                    c.biome[b] = (short) V1_BIOMES.indexOf(TestTerrain.biomeName(region[i].biome[b]));
                }
                out[i] = c;
            }
        }
        return out;
    }

    /** A 3×2-region old world; returns the chunks (test biome ids) by region. */
    private Map<String, ChunkData[]> oldWorld(Path world) throws Exception {
        Map<String, ChunkData[]> regions = new HashMap<>();
        TestTerrain.writeV1Biomes(world, V1_BIOMES);
        for (int rx = -1; rx <= 1; rx++) {
            for (int rz = -1; rz <= 0; rz++) {
                ChunkData[] region = TestTerrain.region(rx * 7L + rz * 13L, rx, rz, 0.5, false);
                TestTerrain.writeV1(V1Reader.file(StoreTesting.dim(world), rx, rz), asV1(region));
                regions.put(rx + "," + rz, region);
            }
        }
        return regions;
    }

    private static String hash(Path file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    }

    private static Map<Path, String> hashes(Path folder) throws Exception {
        Map<Path, String> out = new HashMap<>();
        try (var files = Files.list(folder)) {
            for (Path p : files.filter(f -> f.getFileName().toString().endsWith(".bin")).toList()) {
                out.put(p, hash(p) + Files.getLastModifiedTime(p));
            }
        }
        return out;
    }

    private static void assertWorld(Map<String, ChunkData[]> regions, TerrainStore store) {
        regions.forEach((key, region) -> {
            String[] parts = key.split(",");
            int rx = Integer.parseInt(parts[0]);
            int rz = Integer.parseInt(parts[1]);
            for (int i = 0; i < 1024; i++) {
                int x = rx * 32 + (i & 31);
                int z = rz * 32 + (i >> 5);
                if (region[i] == null) {
                    assertNull(store.chunk(DIM, x, z), "chunk " + x + "," + z + " should be unexplored");
                } else {
                    StoreTesting.assertStored(region[i], store, DIM, x, z);
                }
            }
        });
    }

    @Test
    void convertsEveryRegionWithTheSameChunksAndLeavesOldFilesAlone() throws Exception {
        Path world = this.dir.resolve("world");
        Map<String, ChunkData[]> regions = this.oldWorld(world);
        Map<Path, String> before = hashes(StoreTesting.dim(world));
        TerrainStore store = TerrainStore.open(world);
        StoreTesting.awaitIdle(store);
        for (String key : regions.keySet()) {
            String[] parts = key.split(",");
            assertTrue(Files.exists(RegionFile.file(StoreTesting.dim(world), Integer.parseInt(parts[0]), Integer.parseInt(parts[1]))));
        }
        assertEquals(before, hashes(StoreTesting.dim(world)), "old files changed");
        assertWorld(regions, store);
        assertTrue(store.stats().old() > 0, "old files counted");
        assertTrue(store.stats().keepOldUntil() > System.currentTimeMillis(), "grace period started");
        StoreTesting.saveAndClose(store);

        // a second open does nothing: no writes, new files untouched
        Map<Path, FileTime> times = new HashMap<>();
        try (var files = Files.list(StoreTesting.dim(world))) {
            for (Path p : files.filter(f -> f.toString().endsWith(RegionFile.SUFFIX)).toList()) {
                times.put(p, Files.getLastModifiedTime(p));
            }
        }
        AtomicInteger writes = new AtomicInteger();
        TerrainStore.diskHook = (what, file) -> {
            if (what.equals("write")) {
                writes.incrementAndGet();
            }
        };
        TerrainStore again = TerrainStore.open(world);
        StoreTesting.awaitIdle(again);
        assertWorld(regions, again);
        StoreTesting.saveAndClose(again);
        assertEquals(0, writes.get(), "a second open wrote");
        for (Map.Entry<Path, FileTime> e : times.entrySet()) {
            assertEquals(e.getValue(), Files.getLastModifiedTime(e.getKey()));
        }
        assertEquals(before, hashes(StoreTesting.dim(world)));
    }

    @Test
    void aChunkAskedForBeforeTheSweeperGetsThereIsReadFromTheOldFile() throws Exception {
        Path world = this.dir.resolve("world");
        Map<String, ChunkData[]> regions = this.oldWorld(world);
        TerrainStore store = TerrainStore.open(world);
        ChunkData[] region = regions.get("1,0");
        for (int i = 0; i < 1024; i++) {
            if (region[i] != null) {
                StoreTesting.assertStored(region[i], store, DIM, 32 + (i & 31), i >> 5);
                break;
            }
        }
        StoreTesting.awaitIdle(store);
        assertWorld(regions, store);
        StoreTesting.saveAndClose(store);
    }

    @Test
    void anOldFileChangedAfterConversionIsReadAgainAndTheNewerWins() throws Exception {
        Path world = this.dir.resolve("world");
        Map<String, ChunkData[]> regions = this.oldWorld(world);
        TerrainStore store = TerrainStore.open(world);
        StoreTesting.awaitIdle(store);
        StoreTesting.saveAndClose(store);
        // "downgrade": an old Jello explores more and rewrites one old file
        ChunkData[] edited = TestTerrain.region(4242, 0, 0, 0.7, false);
        Path file = V1Reader.file(StoreTesting.dim(world), 0, 0);
        TestTerrain.writeV1(file, asV1(edited));
        Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis() + 60_000));
        TerrainStore again = TerrainStore.open(world);
        StoreTesting.awaitIdle(again);
        ChunkData[] expected = new ChunkData[1024];
        ChunkData[] old = regions.get("0,0");
        for (int i = 0; i < 1024; i++) {
            expected[i] = edited[i] != null ? edited[i] : old[i];
        }
        regions.put("0,0", expected);
        assertWorld(regions, again);
        StoreTesting.saveAndClose(again);
        // and it is recorded: a third open converts nothing
        AtomicInteger writes = new AtomicInteger();
        TerrainStore.diskHook = (what, f) -> {
            if (what.equals("write")) {
                writes.incrementAndGet();
            }
        };
        TerrainStore third = TerrainStore.open(world);
        StoreTesting.awaitIdle(third);
        StoreTesting.saveAndClose(third);
        assertEquals(0, writes.get());
    }

    @Test
    void aDamagedOldFileIsSkippedAndKept() throws Exception {
        Path world = this.dir.resolve("world");
        Map<String, ChunkData[]> regions = this.oldWorld(world);
        Path broken = V1Reader.file(StoreTesting.dim(world), 1, -1);
        byte[] bytes = Files.readAllBytes(broken);
        byte[] cut = java.util.Arrays.copyOf(bytes, bytes.length / 2);
        Files.write(broken, cut);
        String brokenHash = hash(broken);
        TerrainStore store = TerrainStore.open(world);
        StoreTesting.awaitIdle(store);
        regions.remove("1,-1");
        assertWorld(regions, store);
        StoreTesting.saveAndClose(store);
        assertEquals(brokenHash, hash(broken), "the damaged file changed");
        StoreManifest m = StoreManifest.load(world);
        assertFalse(m.knows(StoreManifest.key(DIM, broken.getFileName().toString())), "a damaged file counts as converted");
    }

    @Test
    void oldFilesGoAfterTheGracePeriodButChangedOnesStay() throws Exception {
        Path world = this.dir.resolve("world");
        this.oldWorld(world);
        TerrainStore store = TerrainStore.open(world);
        StoreTesting.awaitIdle(store);
        StoreTesting.saveAndClose(store);
        // not yet due: 14 days and 3 opens
        TerrainStore second = TerrainStore.open(world);
        StoreTesting.awaitIdle(second);
        StoreTesting.saveAndClose(second);
        assertTrue(Files.exists(V1Reader.file(StoreTesting.dim(world), 0, 0)));
        // move the clock: the grace period ended yesterday, and the world was opened 3 times
        Path manifest = world.resolve(StoreManifest.FILE);
        JsonObject root = JsonParser.parseString(Files.readString(manifest)).getAsJsonObject();
        JsonObject converted = root.getAsJsonObject("converted");
        converted.addProperty("keepOldUntil", System.currentTimeMillis() - 86_400_000L);
        converted.addProperty("opens", 3);
        Files.writeString(manifest, root.toString(), StandardCharsets.UTF_8);
        // one old file changed since conversion (a downgrade played on): it must stay
        Path changed = V1Reader.file(StoreTesting.dim(world), -1, 0);
        Files.setLastModifiedTime(changed, FileTime.fromMillis(System.currentTimeMillis() + 120_000));
        TerrainStore third = TerrainStore.open(world);
        StoreTesting.awaitIdle(third);
        StoreTesting.saveAndClose(third);
        assertFalse(Files.exists(V1Reader.file(StoreTesting.dim(world), 0, 0)), "a converted old file was kept");
        assertFalse(Files.exists(V1Reader.file(StoreTesting.dim(world), 1, -1)));
        assertTrue(Files.exists(changed), "a changed old file was removed");
        assertTrue(Files.exists(world.resolve("biomes.txt")), "the biome table goes only with the last old file");
    }

    @Test
    void removeNowRemovesConvertedFiles() throws Exception {
        Path world = this.dir.resolve("world");
        Map<String, ChunkData[]> regions = this.oldWorld(world);
        TerrainStore store = TerrainStore.open(world);
        StoreTesting.awaitIdle(store);
        assertNotEquals(0, store.stats().old());
        store.removeOldFilesNow();
        StoreTesting.awaitIdle(store);
        assertEquals(0, store.stats().old());
        try (var files = Files.list(StoreTesting.dim(world))) {
            assertTrue(files.noneMatch(f -> f.toString().endsWith(V1Reader.SUFFIX)));
        }
        assertFalse(Files.exists(world.resolve("biomes.txt")));
        assertWorld(regions, store);
        StoreTesting.saveAndClose(store);
        TerrainStore again = TerrainStore.open(world);
        StoreTesting.awaitIdle(again);
        assertWorld(regions, again);
        again.close();
    }

    @Test
    void aDamagedNewFileIsSetAsideAndTheOldOneStillReads() throws Exception {
        Path world = this.dir.resolve("world");
        Map<String, ChunkData[]> regions = this.oldWorld(world);
        Path garbage = RegionFile.file(StoreTesting.dim(world), 0, 0);
        Files.write(garbage, "not a map".getBytes(StandardCharsets.UTF_8));
        TerrainStore store = TerrainStore.open(world);
        StoreTesting.awaitIdle(store);
        assertWorld(regions, store);
        try (var files = Files.list(StoreTesting.dim(world))) {
            List<Path> aside = files.filter(f -> f.getFileName().toString().contains(".bad-")).toList();
            assertEquals(1, aside.size());
            assertArrayEquals("not a map".getBytes(StandardCharsets.UTF_8), Files.readAllBytes(aside.get(0)));
        }
        StoreTesting.saveAndClose(store);
    }
}
