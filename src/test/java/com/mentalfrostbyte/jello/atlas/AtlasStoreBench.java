package com.mentalfrostbyte.jello.atlas;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.data.Snapshots;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.data.store.IoScheduler;
import com.mentalfrostbyte.jello.atlas.data.store.OverviewCodec;
import com.mentalfrostbyte.jello.atlas.data.store.RegionBuilder;
import com.mentalfrostbyte.jello.atlas.data.store.RegionCodec;
import com.mentalfrostbyte.jello.atlas.data.store.RegionFile;
import com.mentalfrostbyte.jello.atlas.data.store.SliceCodec;
import com.mentalfrostbyte.jello.atlas.data.store.StoreStats;
import com.mentalfrostbyte.jello.atlas.data.store.TestTerrain;
import com.mentalfrostbyte.jello.atlas.data.store.V1Reader;
import com.mentalfrostbyte.jello.atlas.render.AtlasRaster;
import com.mentalfrostbyte.jello.atlas.render.OverviewRaster;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.DeflaterOutputStream;

/**
 * Dev-only benchmark of the Atlas map store, v1 against v2. Not part of CI.
 * <ul>
 *   <li>{@code main(world dirs...)}, or no argument for a synthetic 4 km² world;</li>
 *   <li>through Gradle: {@code ATLAS_BENCH="synthetic;<world dir>;..." ATLAS_BENCH_OUT=<file> gradlew test --tests *AtlasStoreBench}.</li>
 * </ul>
 * World dirs are only read; converted files go to a temporary folder that is removed afterwards.
 */
public final class AtlasStoreBench {
    private static final int RUNS = 3;
    private static boolean warm;

    @Test
    @EnabledIfEnvironmentVariable(named = "ATLAS_BENCH", matches = ".+")
    void bench() throws IOException {
        String spec = System.getenv("ATLAS_BENCH");
        String out = System.getenv("ATLAS_BENCH_OUT");
        PrintStream print = out == null ? System.out : new PrintStream(Files.newOutputStream(Path.of(out)), true, StandardCharsets.UTF_8);
        run(spec.split(";"), print);
        print.flush();
    }

    public static void main(String[] args) throws IOException {
        run(args, System.out);
    }

    static void run(String[] worlds, PrintStream out) throws IOException {
        Path build = Path.of("build");
        Path work = Files.isDirectory(build) ? Files.createTempDirectory(build, "atlas-bench") : Files.createTempDirectory("atlas-bench");
        try {
            out.printf("Atlas store benchmark, Java %s, %d cores%n", System.getProperty("java.version"),
                    Runtime.getRuntime().availableProcessors());
            if (worlds.length == 0 || Arrays.asList(worlds).contains("synthetic")) {
                Path world = work.resolve("synthetic");
                synthetic(world);
                bench("synthetic 4 km²", world, work, out);
                engine("synthetic 4 km²", world, work, out);
            }
            for (String w : worlds) {
                if (w.equals("synthetic")) {
                    continue;
                }
                Path world = Path.of(w);
                bench(world.getFileName().toString(), world, work, out);
                engine(world.getFileName().toString(), world, work, out);
            }
        } finally {
            try (Stream<Path> files = Files.walk(work)) {
                files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }

    /** 4×4 regions at 95 % fill (about 4 km²), written as beta 4 wrote them. */
    private static void synthetic(Path world) throws IOException {
        TestTerrain.writeV1Biomes(world, TestTerrain.BIOMES);
        Path dim = world.resolve("minecraft_overworld");
        for (int rz = -2; rz < 2; rz++) {
            for (int rx = -2; rx < 2; rx++) {
                TestTerrain.writeV1(V1Reader.file(dim, rx, rz), TestTerrain.region(rx * 31L + rz, rx, rz, 0.95, false));
            }
        }
    }

    private record V1Region(Path file, int rx, int rz, ChunkData[] chunks, long bytes) {
    }

    private static void bench(String label, Path world, Path work, PrintStream out) throws IOException {
        List<String> biomes = V1Reader.biomes(world);
        Map<String, Integer> biomeIds = new HashMap<>();
        for (int i = 0; i < biomes.size(); i++) {
            biomeIds.putIfAbsent(biomes.get(i), i);
        }
        List<Path> dims;
        try (Stream<Path> s = Files.list(world)) {
            dims = s.filter(Files::isDirectory).filter(p -> !p.getFileName().toString().equals("snapshots")).sorted().toList();
        }
        for (Path dim : dims) {
            List<Path> files;
            try (Stream<Path> s = Files.list(dim)) {
                files = s.filter(p -> V1Reader.coords(p.getFileName().toString()) != null).sorted().toList();
            }
            if (files.isEmpty()) {
                continue;
            }
            out.printf("%n== %s · %s: %d regions%n", label, dim.getFileName(), files.size());

            // ---- v1 read, as beta 4 does it (file to ChunkData, whole region)
            List<V1Region> regions = new ArrayList<>();
            for (int warm = 0; warm < RUNS; warm++) {
                for (Path f : files) {
                    V1Reader.read(f);
                }
            }
            List<Double> v1Read = new ArrayList<>();
            long v1Bytes = 0;
            int chunks = 0;
            for (Path f : files) {
                long t0 = System.nanoTime();
                V1Reader.Region r = V1Reader.read(f);
                v1Read.add((System.nanoTime() - t0) / 1e6);
                int[] c = V1Reader.coords(f.getFileName().toString());
                regions.add(new V1Region(f, c[0], c[1], r.chunks(), r.size()));
                v1Bytes += r.size();
                chunks += r.count();
                if (r.status() != V1Reader.Status.OK) {
                    out.printf("  %s: %s (%s)%n", f.getFileName(), r.status(), r.problem());
                }
            }
            double km2 = chunks * 256.0 / 1e6;
            out.printf("  chunks %d = %.2f km²%n", chunks, km2);
            out.printf("  v1 region read: avg %.2f ms, worst %.2f ms%n", avg(v1Read), max(v1Read));

            // ---- v1 save of a whole region (what one changed chunk costs today)
            List<Double> v1Save = new ArrayList<>();
            for (int run = 0; run < RUNS; run++) {
                for (V1Region r : regions) {
                    long t0 = System.nanoTime();
                    writeV1(work.resolve("v1save.bin"), r.chunks);
                    if (run == RUNS - 1) {
                        v1Save.add((System.nanoTime() - t0) / 1e6);
                    }
                }
            }
            out.printf("  v1 save of one region (any change): avg %.1f ms%n", avg(v1Save));

            // ---- convert every region to v2, with overviews, and check it
            TestTerrain.Source source = new TestTerrain.Source();
            for (V1Region r : regions) {
                source.putRegion(r.rx, r.rz, r.chunks);
            }
            String dimension = dim.getFileName().toString();
            Path v2Dir = work.resolve(label.replaceAll("[^A-Za-z0-9]", "_")).resolve(dimension);
            Files.createDirectories(v2Dir);
            List<Double> convert = new ArrayList<>();
            long surfaceBytes = 0;
            long sliceBytes = 0;
            long overviewBytes = 0;
            long headerBytes = 0;
            long v2Bytes = 0;
            int mismatches = 0;
            for (int run = 0; run < 2; run++) {
                for (V1Region r : regions) {
                    long t0 = System.nanoTime();
                    RegionBuilder.Built built = RegionBuilder.build(r.rx, r.rz, r.chunks,
                            id -> id >= 0 && id < biomes.size() ? biomes.get(id) : "",
                            OverviewRaster.region(source, dimension, r.rx, r.rz), OverviewRaster.VERSION);
                    Path file = RegionFile.file(v2Dir, r.rx, r.rz);
                    built.write(file, System.currentTimeMillis());
                    ChunkData[] back;
                    try (RegionFile.Reader reader = RegionFile.open(file)) {
                        back = RegionBuilder.readAll(reader, name -> biomeIds.getOrDefault(name, -1), true).chunks();
                    }
                    int diff = compare(r.chunks, back);
                    double ms = (System.nanoTime() - t0) / 1e6;
                    if (run == 1) {
                        convert.add(ms);
                        mismatches += diff;
                        long size = Files.size(file);
                        v2Bytes += size;
                        for (RegionFile.Blob b : built.surface()) {
                            surfaceBytes += b == null ? 0 : b.stored().length;
                        }
                        for (RegionFile.Blob b : built.slices()) {
                            sliceBytes += b == null ? 0 : b.stored().length;
                        }
                        overviewBytes += built.overview() == null ? 0 : built.overview().stored().length;
                        headerBytes += size - built.bytes();
                    }
                }
            }
            out.printf("  conversion (read v1 + overview + encode + write + decode-and-compare): avg %.1f ms/region, worst %.1f ms; mismatching chunks %d%n",
                    avg(convert), max(convert), mismatches);
            out.printf("  size v1 %.2f MB = %.2f MB/km² (%.0f B/chunk)%n", v1Bytes / 1e6, v1Bytes / 1e6 / km2, (double) v1Bytes / chunks);
            out.printf("  size v2 %.2f MB = %.2f MB/km² (%.0f B/chunk), %+.0f %%%n", v2Bytes / 1e6, v2Bytes / 1e6 / km2,
                    (double) v2Bytes / chunks, 100.0 * (v2Bytes - v1Bytes) / v1Bytes);
            out.printf("     surface %.0f · caves %.0f · overview %.1f · headers %.1f B/chunk; caves off: %.2f MB/km²%n",
                    (double) surfaceBytes / chunks, (double) sliceBytes / chunks, (double) overviewBytes / chunks,
                    (double) headerBytes / chunks, (v2Bytes - sliceBytes) / 1e6 / km2);

            // ---- v2 surface tile load: open, read one record, check, inflate, decode (+ draw its 128-block picture)
            List<Double> tileLoad = new ArrayList<>();
            List<Double> tilePaint = new ArrayList<>();
            List<Double> sliceLoad = new ArrayList<>();
            for (int run = 0; run < RUNS; run++) {
                for (V1Region r : regions) {
                    Path file = RegionFile.file(v2Dir, r.rx, r.rz);
                    for (int tile = 0; tile < RegionCodec.TILES; tile++) {
                        long t0 = System.nanoTime();
                        ChunkData[] tileChunks;
                        try (RegionFile.Reader reader = RegionFile.open(file)) {
                            tileChunks = reader.surface(tile, i -> i);
                            if (tileChunks == null) {
                                continue;
                            }
                            long t1 = System.nanoTime();
                            TestTerrain.Source one = new TestTerrain.Source();
                            int bx = r.rx * 32 + (tile % 4) * 8;
                            int bz = r.rz * 32 + (tile / 4) * 8;
                            for (int i = 0; i < 64; i++) {
                                if (tileChunks[i] != null) {
                                    one.put(bx + (i & 7), bz + (i >> 3), tileChunks[i]);
                                }
                            }
                            AtlasRaster.blocks(one, AtlasRaster.Request.surface(dimension), bx * 16, bz * 16, 128, 128);
                            long t2 = System.nanoTime();
                            long[][] masks = reader.slices(tile);
                            if (masks != null) {
                                for (long[] m : masks) {
                                    if (m != null) {
                                        ChunkData.packSlices(m);
                                    }
                                }
                            }
                            long t3 = System.nanoTime();
                            if (run == RUNS - 1) {
                                tileLoad.add((t1 - t0) / 1e6);
                                tilePaint.add((t2 - t0) / 1e6);
                                if (masks != null) {
                                    sliceLoad.add((t3 - t2) / 1e6);
                                }
                            }
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    }
                }
            }
            out.printf("  v2 surface tile load (from disk): p50 %.2f ms, p95 %.2f ms; with its 128-block picture: p50 %.2f ms, p95 %.2f ms%n",
                    pct(tileLoad, 50), pct(tileLoad, 95), pct(tilePaint, 50), pct(tilePaint, 95));
            if (!sliceLoad.isEmpty()) {
                out.printf("  v2 cave record load (inflate + decode + repack per chunk): p50 %.2f ms, p95 %.2f ms%n",
                        pct(sliceLoad, 50), pct(sliceLoad, 95));
            }
            out.printf("  v1 first paint of a 128-block tile = one whole region read: avg %.2f ms, worst %.2f ms%n", avg(v1Read), max(v1Read));

            // ---- level-2 map tile (2048 blocks): the tile over the most regions
            Map<Long, List<V1Region>> byL2 = new HashMap<>();
            for (V1Region r : regions) {
                byL2.computeIfAbsent((long) Math.floorDiv(r.rx, 4) << 32 | Math.floorDiv(r.rz, 4) & 0xFFFFFFFFL,
                        k -> new ArrayList<>()).add(r);
            }
            List<V1Region> l2 = byL2.values().stream().max(Comparator.comparingInt(List::size)).orElseThrow();
            int ltx = Math.floorDiv(l2.get(0).rx, 4);
            int ltz = Math.floorDiv(l2.get(0).rz, 4);
            List<Double> l2v1 = new ArrayList<>();
            List<Double> l2v2 = new ArrayList<>();
            for (int run = 0; run < RUNS; run++) {
                long t0 = System.nanoTime();
                TestTerrain.Source cold = new TestTerrain.Source();
                for (V1Region r : l2) {
                    cold.putRegion(r.rx, r.rz, V1Reader.read(r.file).chunks());
                }
                level2(cold, dimension, ltx, ltz);
                long t1 = System.nanoTime();
                int[] picture = new int[256 * 256];
                for (int rz = 0; rz < 4; rz++) {
                    for (int rx = 0; rx < 4; rx++) {
                        Path file = RegionFile.file(v2Dir, ltx * 4 + rx, ltz * 4 + rz);
                        try (RegionFile.Reader reader = RegionFile.open(file)) {
                            OverviewCodec.Overview o = reader.overview();
                            if (o != null) {
                                for (int z = 0; z < 64; z++) {
                                    System.arraycopy(o.argb(), z * 64, picture, rx * 64 + (rz * 64 + z) * 256, 64);
                                }
                            }
                        }
                    }
                }
                long t2 = System.nanoTime();
                if (run > 0) {
                    l2v1.add((t1 - t0) / 1e6);
                    l2v2.add((t2 - t1) / 1e6);
                }
            }
            out.printf("  level-2 tile (%d regions under it): v1 %.1f ms, v2 %.2f ms (%.0fx)%n", l2.size(), avg(l2v1), avg(l2v2),
                    avg(l2v1) / avg(l2v2));

            // ---- v2 save of one dirty tile: encode it (+ its overview cells), copy the other records, write
            List<Double> tileSave = new ArrayList<>();
            for (int run = 0; run < RUNS; run++) {
                for (V1Region r : regions) {
                    Path file = RegionFile.file(v2Dir, r.rx, r.rz);
                    int tile = busiestTile(r.chunks);
                    long t0 = System.nanoTime();
                    saveOneTile(file, r, tile, source, dimension, biomes);
                    if (run == RUNS - 1) {
                        tileSave.add((System.nanoTime() - t0) / 1e6);
                    }
                }
            }
            out.printf("  v2 save of one changed tile (encode + overview cells + copy-on-write + fsync + rename): avg %.1f ms, worst %.1f ms%n",
                    avg(tileSave), max(tileSave));
        }
    }

    private static void saveOneTile(Path file, V1Region r, int tile, TestTerrain.Source source, String dimension,
                                    List<String> biomes) throws IOException {
        RegionFile.Header meta;
        RegionFile.Blob[] surface = new RegionFile.Blob[16];
        RegionFile.Blob[] slices = new RegionFile.Blob[16];
        OverviewCodec.Overview overview;
        // read what is kept as it is, then close: Windows can't rename over a file that is open
        try (RegionFile.Reader reader = RegionFile.open(file)) {
            meta = reader.header;
            for (int t = 0; t < 16; t++) {
                surface[t] = reader.copy(meta.surface[t]);
                slices[t] = reader.copy(meta.slices[t]);
            }
            overview = reader.overview();
        }
        if (overview == null) {
            overview = OverviewCodec.Overview.empty();
        }
        RegionBuilder.BiomeTable table = new RegionBuilder.BiomeTable(id -> id >= 0 && id < biomes.size() ? biomes.get(id) : "", meta.biomes);
        ChunkData[] chunks = RegionBuilder.tileChunks(r.chunks, tile);
        long[][] masks = new long[64][];
        for (int i = 0; i < 64; i++) {
            masks[i] = RegionBuilder.masks(chunks[i]);
        }
        surface[tile] = RegionFile.Blob.pack(RegionCodec.encodeSurface(chunks, table::localOf));
        long slicePresence = SliceCodec.presence(masks);
        slices[tile] = slicePresence == 0 ? null : RegionFile.Blob.pack(SliceCodec.encode(masks));
        meta.slicePresence[tile] = slicePresence;
        meta.biomes.clear();
        meta.biomes.addAll(table.names());
        OverviewRaster.tile(source, dimension, r.rx, r.rz, tile, overview);
        RegionFile.write(file, meta, surface, slices, RegionFile.Blob.pack(OverviewCodec.encode(overview)), System.currentTimeMillis());
    }

    private static int busiestTile(ChunkData[] chunks) {
        int[] counts = new int[16];
        for (int i = 0; i < 1024; i++) {
            if (chunks[i] != null) {
                counts[RegionCodec.tileOf(i)]++;
            }
        }
        int best = 0;
        for (int t = 1; t < 16; t++) {
            if (counts[t] > counts[best]) {
                best = t;
            }
        }
        return best;
    }

    /** Beta 4's level-2 map tile, as {@code MapTextures.picture} drew it. */
    private static int[] level2(TestTerrain.Source source, String dimension, int tx, int tz) {
        int span = 2048;
        int[] out = new int[256 * 256];
        for (int bx = 0; bx < span; bx += 128) {
            for (int bz = 0; bz < span; bz += 128) {
                int[] pixels = AtlasRaster.blocks(source, AtlasRaster.Request.surface(dimension), tx * span + bx, tz * span + bz, 128, 128);
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        out[bx / 8 + x + (bz / 8 + z) * 256] = AtlasRaster.average(pixels, 128, x * 8, z * 8, 8);
                    }
                }
            }
        }
        return out;
    }

    private static double ms(long since) {
        return (System.nanoTime() - since) / 1e6;
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static long usedHeap() {
        Runtime rt = Runtime.getRuntime();
        for (int i = 0; i < 3; i++) {
            System.gc();
            pause(50);
        }
        return rt.totalMemory() - rt.freeMemory();
    }

    /**
     * The beta 5 store on a copy of a beta 4 world: open, conversion, reading everything under the memory budget, a
     * second open, and three timeline snapshots of an unchanged base.
     */
    private static void engine(String label, Path world, Path work, PrintStream out) throws IOException {
        Path copy = work.resolve("engine-" + label.replaceAll("[^A-Za-z0-9]", "_"));
        try (Stream<Path> files = Files.walk(world)) {
            for (Path f : files.toList()) {
                Path to = copy.resolve(world.relativize(f).toString());
                if (Files.isDirectory(f)) {
                    Files.createDirectories(to);
                } else {
                    Files.copy(f, to);
                }
            }
        }
        out.printf("%n== %s · store engine (beta 5, first open converts)%n", label);
        if (!warm) {
            // the first open in a JVM loads the store's classes (and, in a test run, starts logging): not part of open()
            Path empty = Files.createDirectories(work.resolve("empty"));
            long tw = System.nanoTime();
            TerrainStore.open(empty).close();
            out.printf("  (first open in this JVM, class loading: %.0f ms)%n", ms(tw));
            IoScheduler.awaitWrites(60, TimeUnit.SECONDS);
            warm = true;
        }
        long heap0 = usedHeap();
        long t0 = System.nanoTime();
        TerrainStore store = TerrainStore.open(copy);
        double open = ms(t0);
        while (!store.ready()) {
            pause(1);
        }
        double ready = ms(t0);
        while (store.converting()) {
            pause(5);
        }
        IoScheduler.awaitWrites(60, TimeUnit.SECONDS);
        double converted = ms(t0);
        store.refreshStats();
        StoreStats stats = store.stats();
        out.printf("  open() returned in %.2f ms; file list ready in %.1f ms; every old file converted and checked in %.0f ms%n",
                open, ready, converted);
        out.printf("  %d chunks, %.2f km²: map %.2f MB, caves %.2f MB, overviews %.2f MB; old files kept %.2f MB%n",
                stats.chunks(), stats.km2(), stats.map() / 1e6, stats.caves() / 1e6,
                stats.dimensions().stream().mapToLong(StoreStats.Dimension::overview).sum() / 1e6, stats.old() / 1e6);

        // read every chunk, with caves, as the slice view and the sampler would: the cache stays in its budget
        long t1 = System.nanoTime();
        int read = 0;
        for (StoreStats.Dimension d : stats.dimensions()) {
            int[] b = store.bounds(d.id());
            if (b == null) {
                continue;
            }
            for (int x = b[0]; x <= b[2]; x++) {
                for (int z = b[1]; z <= b[3]; z++) {
                    if (store.has(d.id(), x, z) && store.chunkWithSlices(d.id(), x, z) != null) {
                        read++;
                    }
                }
            }
        }
        double readAll = ms(t1);
        long heap = usedHeap() - heap0;
        out.printf("  read all %d chunks with caves: %.0f ms (%.3f ms/chunk); cache %.1f of %.1f MB budget; heap +%.1f MB%n",
                read, readAll, readAll / Math.max(1, read), store.memoryBytes() / 1e6, store.memoryBudget() / 1e6, heap / 1e6);

        // three snapshots of an unchanged base: the second and third add only the index lines
        String overworld = stats.dimensions().isEmpty() ? null : stats.dimensions().get(0).id();
        if (overworld != null) {
            int[] b = store.bounds(overworld);
            int hx = (b[0] + b[2]) * 8;
            int hz = (b[1] + b[3]) * 8;
            Snapshots snapshots = new Snapshots(copy);
            while (!snapshots.loaded()) {
                pause(1);
            }
            long[] sizes = new long[3];
            double[] took = new double[3];
            for (int i = 0; i < 3; i++) {
                CountDownLatch done = new CountDownLatch(1);
                long t2 = System.nanoTime();
                snapshots.take(store, overworld, 1000 + i * Snapshots.EVERY_DAYS, hx, hz, System.currentTimeMillis(), done::countDown);
                try {
                    done.await(60, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                took[i] = ms(t2);
                sizes[i] = snapshots.bytes();
            }
            Snapshots.Snapshot last = snapshots.latest();
            long t3 = System.nanoTime();
            java.awt.image.BufferedImage picture = snapshots.image(last);
            double draw = ms(t3);
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(picture, "png", png);
            out.printf("  timeline: 3 snapshots take %.0f / %.0f / %.0f ms; on disk %.1f / %.1f / %.1f KB "
                            + "(a beta 4 snapshot is one %.1f KB PNG each); picture drawn from tiles in %.0f ms%n",
                    took[0], took[1], took[2], sizes[0] / 1e3, sizes[1] / 1e3, sizes[2] / 1e3, png.size() / 1e3, draw);
        }
        store.close();
        IoScheduler.awaitWrites(60, TimeUnit.SECONDS);

        // a second open: already converted, nothing to write
        long t4 = System.nanoTime();
        TerrainStore again = TerrainStore.open(copy);
        double open2 = ms(t4);
        while (!again.ready()) {
            pause(1);
        }
        out.printf("  second open: open() %.2f ms, file list ready in %.1f ms%n", open2, ms(t4));
        again.close();
        IoScheduler.awaitWrites(60, TimeUnit.SECONDS);
    }

    /** Beta 4's region save: every chunk re-deflated into one stream. */
    private static void writeV1(Path file, ChunkData[] chunks) throws IOException {
        long[] bits = new long[16];
        for (int i = 0; i < 1024; i++) {
            if (chunks[i] != null) {
                bits[i >>> 6] |= 1L << (i & 63);
            }
        }
        try (DataOutputStream header = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file)))) {
            header.writeInt(0x4A41544C);
            header.writeInt(1);
            for (long word : bits) {
                header.writeLong(word);
            }
            header.flush();
            DeflaterOutputStream deflate = new DeflaterOutputStream(header);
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

    /** Chunks that differ in any field or any slice voxel. */
    private static int compare(ChunkData[] a, ChunkData[] b) {
        int diff = 0;
        for (int i = 0; i < 1024; i++) {
            if (a[i] == null || b[i] == null) {
                diff += a[i] == b[i] ? 0 : 1;
                continue;
            }
            boolean same = a[i].sameSurfaceAs(b[i]) && a[i].hasSlices() == b[i].hasSlices()
                    && (!a[i].hasSlices() || Arrays.equals(a[i].unpackSlices(), b[i].unpackSlices()));
            diff += same ? 0 : 1;
        }
        return diff;
    }

    private static double avg(List<Double> v) {
        return v.stream().mapToDouble(Double::doubleValue).average().orElse(0);
    }

    private static double max(List<Double> v) {
        return v.stream().mapToDouble(Double::doubleValue).max().orElse(0);
    }

    private static double pct(List<Double> v, int p) {
        if (v.isEmpty()) {
            return 0;
        }
        List<Double> s = new ArrayList<>(v);
        s.sort(null);
        return s.get(Math.min(s.size() - 1, (int) Math.ceil(p / 100.0 * s.size()) - 1));
    }
}
