package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.atlas.Atlas;
import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.data.store.IoScheduler;
import com.mentalfrostbyte.jello.atlas.data.store.RegionFile;
import com.mentalfrostbyte.jello.atlas.data.store.StoreManifest;
import com.mentalfrostbyte.jello.atlas.data.store.StoreStats;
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
    private static volatile boolean busy;
    private static long waitSince;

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
                if (busy) {
                    return false;
                }
                atlas.reopen();
            }
            case "wait" -> {
                TerrainStore store = atlas.store();
                long now = System.currentTimeMillis();
                if (waitSince == 0) {
                    waitSince = now;
                }
                if (now - waitSince < 60_000 && (busy || store == null || store.converting())) {
                    return false;
                }
                waitSince = 0;
            }
            case "fake-world" -> fakeWorld(atlas, a[2], a[3].replace('_', ' '), Integer.parseInt(a[4]), Integer.parseInt(a[5]));
            case "worlds" -> StorageView.of(screen(mc)).showWorlds();
            case "sheet" -> {
                return StorageView.of(screen(mc)).showSheet(a[2], a.length > 3 ? a[3] : null);
            }
            default -> throw new UnsupportedOperationException("atlas storage " + a[1]);
        }
        return true;
    }

    private static AtlasScreen screen(Minecraft mc) {
        if (mc.gui.screen() instanceof AtlasScreen screen) {
            return screen;
        }
        throw new IllegalStateException("the Atlas is not open");
    }

    private static void makeOld(TerrainStore store) throws IOException {
        int maxBiome = 0;
        for (StoreStats.Dimension d : store.stats().dimensions()) {
            int[] b = store.bounds(d.id());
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
                        if (store.has(d.id(), cx, cz)) {
                            chunks[i] = store.chunkWithSlices(d.id(), cx, cz);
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
                        Path file = V1Reader.file(store.dir().resolve(d.id()), rx, rz);
                        writeV1(file, chunks);
                        Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis() + 60_000));
                    }
                }
            }
        }
        List<String> names = new ArrayList<>();
        for (int i = 0; i <= maxBiome; i++) {
            names.add(store.biomeName(i));
        }
        Files.write(store.dir().resolve("biomes.txt"), names, StandardCharsets.UTF_8);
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

    /** Another world's map for the list: the first {@code regions} files of this world's Overworld, played days ago. */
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
            StoreManifest m = StoreManifest.load(dir);
            m.describe(name, System.currentTimeMillis() - daysAgo * 86_400_000L);
            m.summary(chunks, bytes);
            m.save();
        } catch (IOException e) {
            LogManager.getLogger("Jello").warn("Atlas dev: could not make the world {}", folder, e);
        }
    }
}
