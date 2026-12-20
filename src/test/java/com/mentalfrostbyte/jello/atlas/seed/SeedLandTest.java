package com.mentalfrostbyte.jello.atlas.seed;

import com.mentalfrostbyte.jello.atlas.data.AtlasSettings;
import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.data.store.IoScheduler;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedWorld;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The predictor and the fit check on a real map file, which neither may change. */
class SeedLandTest {
    private static final String DIMENSION = "overworld";
    private static LandPredictor right;
    private static LandPredictor wrong;

    @BeforeAll
    static void load() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        SeedWorld.preload().join();
        right = LandPredictor.of(SeedWorld.dimension(4242, Level.OVERWORLD).orElseThrow(), SeedVersion.V26_3);
        wrong = LandPredictor.of(SeedWorld.dimension(99, Level.OVERWORLD).orElseThrow(), SeedVersion.V26_3);
    }

    /** {@code count}² chunks around a corner, as the map would keep them once explored. */
    private static List<int[]> explore(TerrainStore store, LandPredictor land, int corner, int count) {
        List<int[]> out = new ArrayList<>();
        for (int x = corner; x < corner + count; x++) {
            for (int z = corner; z < corner + count; z++) {
                ChunkData chunk = land.chunk(x, z);
                for (int b = 0; b < 16; b++) {
                    chunk.biome[b] = (short) store.biomeId(land.biomeName(chunk.biome[b]));
                }
                store.put(DIMENSION, x, z, chunk);
                out.add(new int[] {x, z});
            }
        }
        return out;
    }

    private static Map<String, byte[]> files(Path dir) throws IOException {
        Map<String, byte[]> out = new HashMap<>();
        try (Stream<Path> files = Files.walk(dir)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                out.put(dir.relativize(file).toString(), Files.readAllBytes(file));
            }
        }
        return out;
    }

    private static ExploredLand explored(TerrainStore store) {
        return ExploredLand.of(store, DIMENSION);
    }

    @Test
    void checkingTheFitLeavesTheSavedMapAlone(@TempDir Path dir) throws IOException {
        TerrainStore store = TerrainStore.open(dir);
        explore(store, right, 0, 7);
        store.saveAndWait();
        assertTrue(IoScheduler.awaitWrites(30, TimeUnit.SECONDS));
        int chunks = store.chunkCount(DIMENSION);
        long revision = store.revision();
        Map<String, byte[]> before = files(dir);
        assertEquals(49, chunks);

        ExploredLand explored = explored(store);
        assertEquals(49, explored.count());
        SeedFit.Result fits = SeedFit.start(right, store, DIMENSION, explored, Runnable::run).result();
        assertEquals(new SeedFit.Result(SeedFit.Verdict.FITS, fits.checked(), fits.checked(), true), fits);
        assertTrue(fits.checked() >= SeedFit.LEAST);
        SeedFit.Result not = SeedFit.start(wrong, store, DIMENSION, explored, Runnable::run).result();
        assertEquals(SeedFit.Verdict.WRONG, not.verdict(), not.toString());
        right.chunk(40, 40); // and the land around it

        store.saveAndWait();
        assertTrue(IoScheduler.awaitWrites(30, TimeUnit.SECONDS));
        assertEquals(chunks, store.chunkCount(DIMENSION));
        assertEquals(revision, store.revision());
        assertFalse(store.has(DIMENSION, 40, 40));
        Map<String, byte[]> after = files(dir);
        assertEquals(before.keySet(), after.keySet());
        before.forEach((name, bytes) -> assertArrayEquals(bytes, after.get(name), name));
        store.close();
        assertTrue(IoScheduler.awaitWrites(30, TimeUnit.SECONDS));
    }

    @Test
    void verdicts() {
        assertEquals(SeedFit.Verdict.TOO_LITTLE, SeedFit.verdict(23, 23));
        assertEquals(SeedFit.Verdict.FITS, SeedFit.verdict(390, 392));
        assertEquals(SeedFit.Verdict.FITS, SeedFit.verdict(90, 100));
        assertEquals(SeedFit.Verdict.PART, SeedFit.verdict(89, 100));
        assertEquals(SeedFit.Verdict.PART, SeedFit.verdict(268, 392));
        assertEquals(SeedFit.Verdict.WRONG, SeedFit.verdict(25, 100));
        assertEquals(SeedFit.Verdict.WRONG, SeedFit.verdict(3, 392));
    }

    @Test
    void sameLandEveryTime() {
        ChunkData a = right.chunk(-3, 12);
        ChunkData b = right.chunk(-3, 12);
        assertArrayEquals(a.height, b.height);
        assertArrayEquals(a.color, b.color);
        assertArrayEquals(a.biome, b.biome);
    }

    @Test
    void choicesAreKeptForEachWorld(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("settings.json");
        AtlasSettings settings = AtlasSettings.load(file);
        assertFalse(settings.predicted("a").land, "off until it is switched on");
        assertTrue(settings.predicted("a").structures);
        assertNull(settings.predicted("a").version);
        settings.predicted("a").land = true;
        settings.predicted("a").version = SeedVersion.V1_18.name();
        settings.save(file);
        AtlasSettings again = AtlasSettings.load(file);
        assertTrue(again.predicted("a").land);
        assertEquals(SeedVersion.V1_18, SeedVersion.byName(again.predicted("a").version));
        assertFalse(again.predicted("b").land);
        assertFalse(Files.readString(file).contains("\"seed\""), "the seed isn't in this file");
        Files.writeString(file, "{\"biomes\": true}"); // as beta 4 wrote it
        assertFalse(AtlasSettings.load(file).predicted("a").land);
    }
}
