package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.atlas.Atlas;
import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.data.store.IoScheduler;
import com.mentalfrostbyte.jello.atlas.data.store.RegionFile;
import com.mentalfrostbyte.jello.atlas.data.store.StoreManifest;
import com.mentalfrostbyte.jello.atlas.data.store.V1Reader;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.DeflaterOutputStream;

/**
 * The {@code atlas storage …} commands of the screenshot scenarios: old-format files and other worlds' maps for the
 * Storage panel to show, and its pages and sheets. Development only.
 */
final class StorageDev {
    /** Where {@link ChunkData#write} puts the biomes: after heights, colours, depth, light and flags. */
    private static final int BIOMES_AT = 256 * (2 + 3 + 1 + 1 + 1);
    private static volatile boolean busy;
    /** A marker write: null when none is queued, then false until the writer reaches it. */
    private static volatile @org.jspecify.annotations.Nullable Boolean flushed;
    private static long waitSince;
    private static java.util.Map<String, Long> before = java.util.Map.of();

    private StorageDev() {
    }

    /** @return false to be asked again next frame */
    static boolean run(Minecraft mc, String[] a) {
        Atlas atlas = Atlas.get();
        switch (a[1]) {
            case "make-old" -> {
                // the map as beta 4 would have kept it, written next to the new files: the store then moves it over again
                TerrainStore store = atlas.store();
                if (store == null) {
                    return true;
                }
                store.save();
                busy = true;
                IoScheduler.write(() -> {
                    try {
                        makeOld(store);
                    } catch (IOException | RuntimeException e) {
                        LogManager.getLogger("Jello").warn("Atlas dev: could not write old map files", e);
                    } finally {
                        busy = false;
                    }
                });
            }
            case "reopen" -> {
                // reopen [old-only]: old-only leaves just beta 4's files, as a world that has never been moved over
                if (busy) {
                    return false;
                }
                TerrainStore store = atlas.store();
                Path dir = store == null ? null : store.dir();
                boolean oldOnly = a.length > 2 && a[2].equals("old-only");
                atlas.reopen(() -> {
                    if (oldOnly && dir != null) {
                        dropNew(dir);
                    }
                });
            }
            case "wait" -> {
                // until the old files have moved over and every write is done (at most 2 min)
                TerrainStore store = atlas.store();
                long now = System.currentTimeMillis();
                if (waitSince == 0) {
                    waitSince = now;
                }
                boolean late = now - waitSince >= 120_000;
                if (now - waitSince < 1500) {
                    return false;
                }
                if (!late && (busy || store == null || store.converting())) {
                    flushed = null;
                    return false;
                }
                if (!late && !writesDone()) {
                    return false;
                }
                flushed = null;
                if (store != null) {
                    store.refreshStats();
                }
                LogManager.getLogger("Jello").info("[atlas] storage wait: {} ms, converting={}", now - waitSince,
                        store != null && store.converting());
                waitSince = 0;
            }
            case "hold-sampling" -> atlas.holdSampling(a[2].equals("on"));
            case "checksum" -> {
                // checksum before|after: every chunk of the map (caves too); "after" logs how many differ from "before"
                TerrainStore store = atlas.store();
                if (store == null || busy) {
                    return store == null;
                }
                store.save();
                busy = true;
                String label = a[2];
                IoScheduler.write(() -> {
                    try {
                        java.util.Map<String, Long> sums = checksums(store);
                        if (label.equals("before")) {
                            before = sums;
                        } else {
                            compare(before, sums);
                        }
                    } catch (IOException | RuntimeException e) {
                        LogManager.getLogger("Jello").warn("Atlas dev: checksum failed", e);
                    } finally {
                        busy = false;
                    }
                });
            }
            case "fake-world" -> fakeWorld(atlas, a[2], a[3].replace('_', ' '), Integer.parseInt(a[4]), Integer.parseInt(a[5]));
            case "worlds" -> StorageView.of(screen(mc)).showWorlds();
            case "sheet" -> {
                // sheet clear <folder> (board 02), or sheet forget | off | old (board 03)
                if (a[2].equals("clear")) {
                    return StorageView.of(screen(mc)).showClearSheet(a[3]);
                }
                StorageView.of(screen(mc)).showSheet(a[2]);
            }
            case "close-sheet" -> StorageView.of(screen(mc)).closeSheet();
            default -> throw new UnsupportedOperationException("atlas storage " + a[1]);
        }
        return true;
    }

    /** True once every write queued before the first call has run. */
    private static boolean writesDone() {
        if (flushed == null) {
            flushed = false;
            IoScheduler.write(() -> flushed = true);
            return false;
        }
        return flushed;
    }

    private static AtlasScreen screen(Minecraft mc) {
        if (mc.gui.screen() instanceof AtlasScreen screen) {
            return screen;
        }
        throw new IllegalStateException("the Atlas is not open");
    }

    private static void makeOld(TerrainStore store) throws IOException {
        int maxBiome = 0;
        List<String> dims = new ArrayList<>();
        try (DirectoryStream<Path> folders = Files.newDirectoryStream(store.dir(), Files::isDirectory)) {
            for (Path folder : folders) {
                dims.add(folder.getFileName().toString());
            }
        }
        int regions = 0;
        for (String id : dims) {
            int[] b = store.bounds(id);
            if (b == null) {
                continue;
            }
            for (int rx = b[0] >> 5; rx <= b[2] >> 5; rx++) {
                for (int rz = b[1] >> 5; rz <= b[3] >> 5; rz++) {
                    ChunkData[] chunks = new ChunkData[1024];
                    boolean any = false;
                    for (int i = 0; i < 1024; i++) {
                        int cx = rx * 32 + (i & 31);
                        int cz = rz * 32 + (i >> 5);
                        if (store.has(id, cx, cz)) {
                            chunks[i] = store.chunkWithSlices(id, cx, cz);
                            any |= chunks[i] != null;
                        }
                    }
                    if (any) {
                        for (ChunkData c : chunks) {
                            if (c != null) {
                                for (int biome : c.biome) {
                                    maxBiome = Math.max(maxBiome, biome);
                                }
                            }
                        }
                        Path file = V1Reader.file(store.dir().resolve(id), rx, rz);
                        writeV1(file, chunks);
                        Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis() + 60_000));
                        regions++;
                    }
                }
            }
        }
        List<String> names = new ArrayList<>();
        for (int i = 0; i <= maxBiome; i++) {
            names.add(store.biomeName(i));
        }
        Files.write(store.dir().resolve("biomes.txt"), names, StandardCharsets.UTF_8);
        LogManager.getLogger("Jello").info("[atlas] storage make-old: {} old region files in {}", regions, dims);
    }

    /** dimension/x/z → CRC32 of the chunk as beta 4 wrote it, with its biomes as names (ids differ between stores). */
    private static java.util.Map<String, Long> checksums(TerrainStore store) throws IOException {
        java.util.Map<String, Long> out = new java.util.TreeMap<>();
        try (DirectoryStream<Path> folders = Files.newDirectoryStream(store.dir(), Files::isDirectory)) {
            for (Path folder : folders) {
                String id = folder.getFileName().toString();
                int[] b = store.bounds(id);
                if (b == null) {
                    continue;
                }
                for (int cx = b[0]; cx <= b[2]; cx++) {
                    for (int cz = b[1]; cz <= b[3]; cz++) {
                        if (!store.has(id, cx, cz)) {
                            continue;
                        }
                        ChunkData c = store.chunkWithSlices(id, cx, cz);
                        if (c == null) {
                            continue;
                        }
                        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                        DataOutputStream data = new DataOutputStream(bytes);
                        c.write(data);
                        data.flush();
                        byte[] plain = bytes.toByteArray();
                        // a store numbers the biomes as it meets them, so after reopening the same biome can have another number
                        java.util.Arrays.fill(plain, BIOMES_AT, BIOMES_AT + c.biome.length * 2, (byte) 0);
                        bytes.reset();
                        data.write(plain);
                        for (short biome : c.biome) {
                            data.writeUTF(store.biomeName(biome));
                        }
                        data.flush();
                        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
                        crc.update(bytes.toByteArray());
                        out.put(id + "/" + cx + "/" + cz, crc.getValue());
                    }
                }
            }
        }
        LogManager.getLogger("Jello").info("[atlas] storage checksum: {} chunks", out.size());
        return out;
    }

    private static void compare(java.util.Map<String, Long> was, java.util.Map<String, Long> now) {
        int same = 0;
        int differ = 0;
        int missing = 0;
        List<String> examples = new ArrayList<>();
        for (java.util.Map.Entry<String, Long> e : was.entrySet()) {
            Long other = now.get(e.getKey());
            if (other == null) {
                missing++;
            } else if (other.equals(e.getValue())) {
                same++;
            } else {
                differ++;
                if (examples.size() < 8) {
                    examples.add(e.getKey());
                }
            }
        }
        int extra = 0;
        for (String key : now.keySet()) {
            if (!was.containsKey(key)) {
                extra++;
            }
        }
        LogManager.getLogger("Jello").info("[atlas] storage compare: {} same, {} differ, {} missing, {} new{}", same, differ,
                missing, extra, examples.isEmpty() ? "" : " e.g. " + examples);
    }

    /** Beta 4's region file: a presence bitmap, then every chunk in one deflate stream. */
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

    /** Removes the new-format files and {@code store.json}, keeping the old files and the timeline. */
    private static void dropNew(Path dir) {
        try (DirectoryStream<Path> dims = Files.newDirectoryStream(dir, Files::isDirectory)) {
            for (Path dim : dims) {
                try (DirectoryStream<Path> files = Files.newDirectoryStream(dim, "r.*" + RegionFile.SUFFIX)) {
                    for (Path file : files) {
                        Files.delete(file);
                    }
                }
            }
            Files.deleteIfExists(dir.resolve(StoreManifest.FILE));
        } catch (IOException e) {
            LogManager.getLogger("Jello").warn("Atlas dev: could not remove the new files", e);
        }
    }

    /** Another world's map for the list: the first {@code regions} files of this world's Overworld and its timeline, played days ago. */
    private static void fakeWorld(Atlas atlas, String folder, String name, int regions, int daysAgo) {
        TerrainStore store = atlas.store();
        if (store == null) {
            return;
        }
        Path from = store.dir().resolve("minecraft_overworld");
        Path dir = Atlas.directory().resolve(folder);
        Path to = dir.resolve("minecraft_overworld");
        try {
            Files.createDirectories(to);
            int chunks = 0;
            long bytes = 0;
            int copied = 0;
            try (DirectoryStream<Path> files = Files.newDirectoryStream(from, "r.*" + RegionFile.SUFFIX)) {
                for (Path file : files) {
                    if (copied++ >= regions) {
                        break;
                    }
                    Path target = to.resolve(file.getFileName().toString());
                    Files.copy(file, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    bytes += Files.size(target);
                    try (RegionFile.Reader reader = RegionFile.open(target)) {
                        if (reader.header != null) {
                            for (long b : reader.header.presence) {
                                chunks += Long.bitCount(b);
                            }
                        }
                    }
                }
            }
            Path timeline = store.dir().resolve("timeline");
            if (Files.isDirectory(timeline)) {
                Files.createDirectories(dir.resolve("timeline"));
                try (DirectoryStream<Path> files = Files.newDirectoryStream(timeline, Files::isRegularFile)) {
                    for (Path file : files) {
                        Files.copy(file, dir.resolve("timeline").resolve(file.getFileName().toString()),
                                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        bytes += Files.size(file);
                    }
                }
            }
            StoreManifest m = StoreManifest.load(dir);
            m.describe(name, System.currentTimeMillis() - daysAgo * 86_400_000L);
            m.summary(chunks, bytes);
            m.save();
        } catch (IOException e) {
            LogManager.getLogger("Jello").warn("Atlas dev: could not make the world {}", folder, e);
        }
    }
}
