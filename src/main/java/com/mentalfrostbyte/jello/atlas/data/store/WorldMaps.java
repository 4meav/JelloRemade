package com.mentalfrostbyte.jello.atlas.data.store;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Every world's Atlas map on this computer (the folders under {@code sigma5/atlas/}), for Storage's "All worlds" and the
 * 1 GB notice. Reads each folder's {@code store.json} summary and sizes; never opens a map. Worker threads only.
 */
public final class WorldMaps {
    /**
     * One world's map.
     *
     * @param dir    its folder
     * @param name   the world's name (from {@code store.json}, or made from the folder name)
     * @param server a server (true) or a singleplayer world
     * @param bytes  everything in the folder
     * @param chunks explored chunks
     * @param played    when it was last played (ms since the epoch), 0 when unknown
     * @param snapshots its timeline snapshots
     */
    public record Entry(Path dir, String name, boolean server, long bytes, int chunks, long played, int snapshots) {
        public double km2() {
            return this.chunks * 256.0 / 1.0E6;
        }
    }

    private WorldMaps() {
    }

    /** The maps under {@code root}, biggest first. */
    public static List<Entry> list(Path root) {
        List<Entry> out = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            return out;
        }
        try (DirectoryStream<Path> dirs = Files.newDirectoryStream(root, Files::isDirectory)) {
            for (Path dir : dirs) {
                Entry entry = entry(dir);
                if (entry != null) {
                    out.add(entry);
                }
            }
        } catch (IOException | RuntimeException e) {
            // a folder that can't be listed shows as empty
        }
        out.sort(Comparator.comparingLong(Entry::bytes).reversed());
        return out;
    }

    /** The bytes of every map under {@code root}. */
    public static long total(Path root) {
        long n = 0;
        for (Entry e : list(root)) {
            n += e.bytes();
        }
        return n;
    }

    private static Entry entry(Path dir) {
        String folder = dir.getFileName().toString();
        boolean server = folder.startsWith("server_");
        long[] sizes = sizes(dir);
        if (sizes[0] == 0) {
            return null;
        }
        StoreManifest.World world = StoreManifest.load(dir).world();
        String name = world.name().isEmpty() ? nameOf(folder) : world.name();
        int chunks = world.chunks() >= 0 ? world.chunks() : count(dir);
        long played = world.played() > 0 ? world.played() : sizes[1];
        return new Entry(dir, name, server, sizes[0], chunks, played, snapshots(dir));
    }

    /** The timeline's snapshots: its index, or beta 4's where that has more (not merged in yet). */
    private static int snapshots(Path dir) {
        return Math.max(count(dir.resolve("timeline").resolve("index.json"), true),
                count(dir.resolve("snapshots").resolve("index.json"), false));
    }

    private static int count(Path index, boolean wrapped) {
        if (!Files.isRegularFile(index)) {
            return 0;
        }
        try {
            JsonElement root = JsonParser.parseString(Files.readString(index, StandardCharsets.UTF_8));
            JsonArray list = wrapped ? root.getAsJsonObject().getAsJsonArray("snapshots") : root.getAsJsonArray();
            return list == null ? 0 : list.size();
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }

    /** A readable name from a folder name: {@code server_play.example.net}, {@code local_New_World}. */
    static String nameOf(String folder) {
        if (folder.startsWith("server_")) {
            return folder.substring("server_".length());
        }
        if (folder.startsWith("local_")) {
            return folder.substring("local_".length()).replace('_', ' ');
        }
        return folder.replace('_', ' ');
    }

    /** {bytes, newest file time}. */
    private static long[] sizes(Path dir) {
        long[] out = new long[2];
        try (Stream<Path> files = Files.walk(dir)) {
            files.filter(Files::isRegularFile).forEach(p -> {
                try {
                    out[0] += Files.size(p);
                    out[1] = Math.max(out[1], Files.getLastModifiedTime(p).toMillis());
                } catch (IOException ignored) {
                    // counted as 0
                }
            });
        } catch (IOException | RuntimeException ignored) {
            // what was counted stands
        }
        return out;
    }

    /** Explored chunks, from the file headers: new-format files where there are any, else old-format ones. */
    private static int count(Path dir) {
        int v2 = 0;
        int v1 = 0;
        try (DirectoryStream<Path> dims = Files.newDirectoryStream(dir, Files::isDirectory)) {
            for (Path dim : dims) {
                try (DirectoryStream<Path> files = Files.newDirectoryStream(dim, "r.*")) {
                    for (Path file : files) {
                        String name = file.getFileName().toString();
                        if (name.endsWith(RegionFile.SUFFIX)) {
                            try (RegionFile.Reader reader = RegionFile.open(file)) {
                                if (reader.header != null) {
                                    for (long bits : reader.header.presence) {
                                        v2 += Long.bitCount(bits);
                                    }
                                }
                            }
                        } else if (name.endsWith(V1Reader.SUFFIX)) {
                            long[] bits = V1Reader.presence(file);
                            if (bits != null) {
                                for (long b : bits) {
                                    v1 += Long.bitCount(b);
                                }
                            }
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // what was counted stands
        }
        return v2 > 0 ? v2 : v1;
    }
}
