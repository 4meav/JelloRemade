package com.mentalfrostbyte.jello.atlas.data;

import com.google.gson.GsonBuilder;
import com.mentalfrostbyte.jello.atlas.data.store.TestTerrain;
import com.mentalfrostbyte.jello.atlas.data.store.TilePack;
import com.mentalfrostbyte.jello.atlas.render.AtlasRaster;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The timeline's tile pack and compact index. */
class TimelinePackTest {
    private static final String DIM = "overworld";

    @TempDir
    Path dir;

    private static byte[] content(int seed) {
        Random random = new Random(seed);
        ChunkData[] chunks = new ChunkData[64];
        for (int i = 0; i < 64; i += 3) {
            chunks[i] = TestTerrain.chunk(random, i & 7, i >> 3, true);
        }
        return TilePack.content(chunks, TestTerrain::biomeName);
    }

    @Test
    void theSameTileIsStoredOnce() throws Exception {
        TilePack pack = new TilePack(this.dir.resolve("tiles.jatp"));
        List<String> first = pack.putAll(Arrays.asList(content(1), content(2), null, content(1)));
        assertEquals(first.get(0), first.get(3));
        assertEquals(TilePack.EMPTY, first.get(2));
        assertEquals(2, pack.size());
        long bytes = pack.bytes();
        List<String> again = pack.putAll(List.of(content(2), content(1)));
        assertEquals(bytes, pack.bytes(), "stored again");
        assertEquals(first.get(1), again.get(0));
        // and it reads back after a reload
        TilePack reopened = new TilePack(pack.file());
        assertArrayEquals(content(1), reopened.get(first.get(0)));
        assertArrayEquals(content(2), reopened.get(first.get(1)));
    }

    @Test
    void compactionKeepsOnlyLiveTiles() throws Exception {
        TilePack pack = new TilePack(this.dir.resolve("tiles.jatp"));
        List<String> keys = pack.putAll(List.of(content(1), content(2), content(3), content(4)));
        long before = pack.bytes();
        assertTrue(pack.compact(Set.of(keys.get(0))) > 0);
        assertTrue(pack.bytes() < before / 2);
        TilePack reopened = new TilePack(pack.file());
        assertArrayEquals(content(1), reopened.get(keys.get(0)));
        assertNull(reopened.get(keys.get(1)));
        assertEquals(0, reopened.compact(Set.of(keys.get(0))), "nothing to drop");
    }

    @Test
    void aCutOffEntryIsIgnoredAndOverwritten() throws Exception {
        Path file = this.dir.resolve("tiles.jatp");
        TilePack pack = new TilePack(file);
        List<String> keys = pack.putAll(List.of(content(1)));
        Files.write(file, new byte[] {0, 0, 1, 0, 9, 9}, StandardOpenOption.APPEND); // a crash while appending
        TilePack reopened = new TilePack(file);
        assertEquals(1, reopened.size());
        List<String> more = reopened.putAll(List.of(content(2)));
        TilePack third = new TilePack(file);
        assertArrayEquals(content(1), third.get(keys.get(0)));
        assertArrayEquals(content(2), third.get(more.get(0)));
    }

    private static void await(Snapshots snapshots) {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!snapshots.loaded() && System.nanoTime() < end) {
            StoreTesting.sleep(5);
        }
        assertTrue(snapshots.loaded());
    }

    private static void take(Snapshots snapshots, TerrainStore store, int day) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        snapshots.take(store, DIM, day, 40, 24, 1_000_000L + day, done::countDown);
        assertTrue(done.await(60, TimeUnit.SECONDS));
    }

    private static void putArea(TerrainStore store, long seed, int x0, int z0, int x1, int z1) {
        Random random = new Random(seed);
        for (int cx = x0; cx <= x1; cx++) {
            for (int cz = z0; cz <= z1; cz++) {
                store.put(DIM, cx, cz, StoreTesting.inStoreIds(TestTerrain.chunk(random, cx, cz, false), store));
            }
        }
    }

    @Test
    void snapshotsShareTilesAndDrawTheSamePicture() throws Exception {
        Path world = this.dir.resolve("world");
        TerrainStore store = TerrainStore.open(world);
        putArea(store, 1, -26, -18, 28, 20);
        Snapshots snapshots = new Snapshots(world);
        await(snapshots);
        take(snapshots, store, 1);
        int[] expected1 = AtlasRaster.blocks(store, AtlasRaster.Request.surface(DIM), 40 - 384, 24 - 256, 768, 512);
        TilePack pack = new TilePack(world.resolve("timeline").resolve("tiles.jatp"));
        int afterFirst = pack.size();
        List<Snapshots.Feature> features1 = snapshots.latest().features();
        // a little is built near home; most tiles stay the same
        putArea(store, 2, 0, 0, 3, 3);
        take(snapshots, store, 4);
        int[] expected2 = AtlasRaster.blocks(store, AtlasRaster.Request.surface(DIM), 40 - 384, 24 - 256, 768, 512);
        List<Snapshots.Feature> features2 = snapshots.latest().features();
        TilePack reread = new TilePack(pack.file());
        assertTrue(reread.size() - afterFirst <= 4, "unchanged tiles stored again: " + (reread.size() - afterFirst));

        List<Snapshots.Snapshot> all = snapshots.all();
        assertEquals(2, all.size());
        assertPicture(expected1, snapshots.image(all.get(0)));
        assertPicture(expected2, snapshots.image(all.get(1)));
        // what was added is worked out as before
        assertEquals(Snapshots.added(features1, features2).toString(), all.get(1).added().toString());

        // the compact index reads back the same
        Snapshots again = new Snapshots(world);
        await(again);
        assertEquals(2, again.all().size());
        for (int i = 0; i < 2; i++) {
            assertEquals(all.get(i).tiles(), again.all().get(i).tiles());
            assertEquals(all.get(i).title(), again.all().get(i).title());
            assertEquals(all.get(i).added().toString(), again.all().get(i).added().toString());
        }
        assertPicture(expected2, again.image(again.all().get(1)));
        String index = Files.readString(world.resolve("timeline").resolve("index.json"));
        assertEquals(4, index.split("\n").length, "one line a snapshot");
        StoreTesting.saveAndClose(store);
    }

    @Test
    void onlyTheLatestTwoKeepTheirFeatures() throws Exception {
        Path world = this.dir.resolve("world");
        TerrainStore store = TerrainStore.open(world);
        putArea(store, 1, -26, -18, 28, 20);
        Snapshots snapshots = new Snapshots(world);
        await(snapshots);
        for (int day = 1; day <= 4 * 3; day += 3) {
            putArea(store, day, -26 + day, -18, -20 + day, 20); // something changes every time
            take(snapshots, store, day);
        }
        List<Snapshots.Snapshot> all = snapshots.all();
        for (int i = 0; i < all.size() - 2; i++) {
            assertTrue(all.get(i).features().isEmpty(), "snapshot " + i + " kept its features");
        }
        assertTrue(!all.get(all.size() - 1).features().isEmpty());
        StoreTesting.saveAndClose(store);
    }

    @Test
    void olderPngSnapshotsStillLoad() throws Exception {
        Path world = this.dir.resolve("world");
        Path old = world.resolve("snapshots");
        Files.createDirectories(old);
        BufferedImage picture = new BufferedImage(768, 512, BufferedImage.TYPE_INT_ARGB);
        picture.setRGB(10, 20, 0xFF336699);
        ImageIO.write(picture, "png", old.resolve("day_3.png").toFile());
        List<Snapshots.Snapshot> v1 = new ArrayList<>();
        List<Snapshots.Feature> features = List.of(new Snapshots.Feature("farm", "Farm", 4, 5, 30,
                List.of(new Snapshots.Part(1L, 30, 120, 150))));
        v1.add(new Snapshots.Snapshot(3, 123, 0.5, 40, 24, features, features, "First night", "A farm", "day_3.png", null));
        String json = new GsonBuilder().setPrettyPrinting().create().toJson(v1);
        Files.writeString(old.resolve("index.json"), json, StandardCharsets.UTF_8);

        Snapshots snapshots = new Snapshots(world);
        await(snapshots);
        assertEquals(1, snapshots.all().size());
        Snapshots.Snapshot entry = snapshots.all().get(0);
        assertEquals("day_3.png", entry.image());
        BufferedImage read = snapshots.image(entry);
        assertNotNull(read);
        assertEquals(0xFF336699, read.getRGB(10, 20));
        assertEquals(json, Files.readString(old.resolve("index.json")), "the old index changed");
        assertTrue(Files.exists(world.resolve("timeline").resolve("index.json")));
        // and the next open reads it from the new index, once
        Snapshots again = new Snapshots(world);
        await(again);
        assertEquals(1, again.all().size());
        assertEquals("Farm", again.all().get(0).features().get(0).label());
    }

    private static void assertPicture(int[] expected, BufferedImage actual) {
        assertNotNull(actual);
        int[] pixels = actual.getRGB(0, 0, 768, 512, null, 0, 768);
        int differ = 0;
        for (int i = 0; i < pixels.length; i++) {
            if ((expected[i] >>> 24 == 0 ? 0 : expected[i]) != (pixels[i] >>> 24 == 0 ? 0 : pixels[i])) {
                differ++;
            }
        }
        assertEquals(0, differ, "pixels differ");
    }
}
