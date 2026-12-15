package com.mentalfrostbyte.jello.atlas.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.render.AtlasRaster;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The timeline: every few in-game days the Atlas keeps a picture of the land around home and what was built on it,
 * in {@code <world>/snapshots/}.
 */
public final class Snapshots {
    public static final int EVERY_DAYS = 3;
    /** Blocks covered by a snapshot picture, centred on home, one pixel a block. */
    public static final int WIDTH = 768;
    public static final int HEIGHT = 512;
    private static final int MAX = 24;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "atlas-snapshots");
        thread.setDaemon(true);
        return thread;
    });

    /** Something built, found from the blocks on the surface. */
    public record Feature(String kind, String label, int x, int z, int size, long[] cells) {
    }

    public record Snapshot(int day, long takenAt, double km2, int homeX, int homeZ,
                           List<Feature> features, List<Feature> added, String title, String note, String image) {
    }

    private final Path dir;
    private final List<Snapshot> list = new CopyOnWriteArrayList<>();
    private volatile boolean busy;

    public Snapshots(Path dir) {
        this.dir = dir;
        Path index = dir.resolve("index.json");
        if (Files.exists(index)) {
            try {
                List<Snapshot> read = GSON.fromJson(Files.readString(index, StandardCharsets.UTF_8),
                        new TypeToken<List<Snapshot>>() { }.getType());
                if (read != null) {
                    this.list.addAll(read);
                }
            } catch (IOException | RuntimeException e) {
                Client.logger.warn("Atlas: could not read the timeline", e);
            }
        }
    }

    public List<Snapshot> all() {
        return this.list;
    }

    public @Nullable Snapshot latest() {
        return this.list.isEmpty() ? null : this.list.get(this.list.size() - 1);
    }

    public boolean busy() {
        return this.busy;
    }

    /** Whether a new snapshot is due on {@code day}. */
    public boolean due(int day) {
        Snapshot last = this.latest();
        return !this.busy && (last == null || day >= last.day() + EVERY_DAYS || day < last.day() - EVERY_DAYS);
    }

    public @Nullable BufferedImage image(Snapshot snapshot) {
        try {
            return ImageIO.read(this.dir.resolve(snapshot.image()).toFile());
        } catch (IOException e) {
            return null;
        }
    }

    /** Takes a snapshot of {@code dimension} around ({@code homeX}, {@code homeZ}) off the calling thread. */
    public void take(TerrainStore store, String dimension, int day, int homeX, int homeZ, long now, @Nullable Runnable then) {
        if (this.busy) {
            return;
        }
        this.busy = true;
        WORKER.execute(() -> {
            try {
                this.write(store, dimension, day, homeX, homeZ, now);
            } catch (IOException | RuntimeException e) {
                Client.logger.warn("Atlas: could not take a timeline snapshot", e);
            } finally {
                this.busy = false;
                if (then != null) {
                    then.run();
                }
            }
        });
    }

    private void write(TerrainStore store, String dimension, int day, int homeX, int homeZ, long now) throws IOException {
        Snapshot first = this.list.isEmpty() ? null : this.list.get(0);
        int cx = first != null ? first.homeX() : homeX;
        int cz = first != null ? first.homeZ() : homeZ;
        int x0 = cx - WIDTH / 2;
        int z0 = cz - HEIGHT / 2;
        int[] pixels = AtlasRaster.blocks(store, AtlasRaster.Request.surface(dimension), x0, z0, WIDTH, HEIGHT);
        String name = "day_" + day + ".png";
        Files.createDirectories(this.dir);
        ImageIO.write(AtlasRaster.image(pixels, WIDTH, HEIGHT), "png", this.dir.resolve(name).toFile());

        List<Feature> features = features(store, dimension, x0, z0, WIDTH, HEIGHT);
        // a snapshot taken again for the same day replaces it, and later days (a reset clock) are dropped
        this.list.removeIf(s -> s.day() >= day);
        Snapshot previous = this.latest();
        List<Feature> added = new ArrayList<>();
        Set<String> known = new HashSet<>();
        if (previous != null) {
            for (Feature feature : previous.features()) {
                for (long cell : feature.cells()) {
                    known.add(feature.kind() + cell);
                }
            }
        }
        for (Feature feature : features) {
            boolean old = false;
            for (long cell : feature.cells()) {
                old |= known.contains(feature.kind() + cell);
            }
            if (!old) {
                added.add(feature);
            }
        }
        added.sort((a, b) -> b.size() - a.size());
        double km2 = store.chunkCount(dimension) * 256.0 / 1.0E6;
        this.list.add(new Snapshot(day, now, km2, cx, cz, features, added, title(previous == null, added),
                note(previous == null, added), name));
        while (this.list.size() > MAX) {
            this.list.remove(1);
        }
        Files.writeString(this.dir.resolve("index.json"), GSON.toJson(new ArrayList<>(this.list)), StandardCharsets.UTF_8);
    }

    private static String title(boolean first, List<Feature> added) {
        if (first) {
            return "First night";
        }
        List<String> names = distinct(added);
        if (names.isEmpty()) {
            return "Further out";
        }
        if (names.size() == 1) {
            return capital(names.get(0));
        }
        return capital(names.get(0)) + " and " + names.get(1);
    }

    private static String note(boolean first, List<Feature> added) {
        List<String> names = distinct(added);
        if (names.isEmpty()) {
            return first ? "Nothing built yet" : "Nothing new built";
        }
        if (first) {
            return names.size() == 1 ? "A " + names.get(0) : "A " + names.get(0) + " and a " + names.get(1);
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < Math.min(3, names.size()); i++) {
            out.append(i == 0 ? "+ " : ", + ").append(names.get(i));
        }
        if (names.size() > 3) {
            out.append(", + ").append(names.size() - 3).append(" more");
        }
        return out.toString();
    }

    private static List<String> distinct(List<Feature> features) {
        List<String> out = new ArrayList<>();
        for (Feature feature : features) {
            String name = feature.label().toLowerCase(java.util.Locale.ROOT);
            if (!out.contains(name)) {
                out.add(name);
            }
        }
        return out;
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------------------------------------ features

    private record Cell(int blocks, int sumX, int sumZ) {
    }

    /** What is built within the rectangle: neighbouring chunks of the same kind make one feature. */
    public static List<Feature> features(TerrainStore store, String dimension, int x0, int z0, int width, int height) {
        String[] kinds = {"farm", "building", "path", "pen", "smithy", "storage", "tower"};
        List<Map<Long, Cell>> cells = new ArrayList<>();
        for (int i = 0; i < kinds.length; i++) {
            cells.add(new HashMap<>());
        }
        for (int cx = x0 >> 4; cx <= x0 + width >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z0 + height >> 4; cz++) {
                ChunkData chunk = store.chunk(dimension, cx, cz);
                if (chunk == null) {
                    continue;
                }
                put(cells.get(0), chunk, cx, cz, 3, ChunkData.KIND_FARM);
                put(cells.get(1), chunk, cx, cz, 8, ChunkData.KIND_WOOD, ChunkData.KIND_STONE);
                put(cells.get(2), chunk, cx, cz, 4, ChunkData.KIND_PATH);
                put(cells.get(3), chunk, cx, cz, 4, ChunkData.KIND_PEN);
                put(cells.get(4), chunk, cx, cz, 1, ChunkData.KIND_SMITHY);
                put(cells.get(5), chunk, cx, cz, 2, ChunkData.KIND_STORAGE);
                put(cells.get(6), chunk, cx, cz, 4, ChunkData.KIND_TOWER);
            }
        }
        List<Feature> out = new ArrayList<>();
        for (int i = 0; i < kinds.length; i++) {
            Map<Long, Cell> map = cells.get(i);
            Set<Long> seen = new HashSet<>();
            for (Long start : map.keySet().stream().sorted().toList()) {
                if (!seen.add(start)) {
                    continue;
                }
                ArrayDeque<Long> queue = new ArrayDeque<>(List.of(start));
                List<Long> group = new ArrayList<>();
                int blocks = 0;
                long sumX = 0;
                long sumZ = 0;
                while (!queue.isEmpty()) {
                    long key = queue.poll();
                    group.add(key);
                    Cell cell = map.get(key);
                    blocks += cell.blocks();
                    sumX += cell.sumX();
                    sumZ += cell.sumZ();
                    int x = TerrainStore.unpackX(key);
                    int z = TerrainStore.unpackZ(key);
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            long next = (long) (x + dx) << 32 | (z + dz) & 0xFFFFFFFFL;
                            if (map.containsKey(next) && seen.add(next)) {
                                queue.add(next);
                            }
                        }
                    }
                }
                long[] array = new long[group.size()];
                for (int k = 0; k < array.length; k++) {
                    array[k] = group.get(k);
                }
                out.add(new Feature(kinds[i], label(kinds[i], group.size(), blocks), (int) Math.floorDiv(sumX, blocks),
                        (int) Math.floorDiv(sumZ, blocks), blocks, array));
            }
        }
        return out;
    }

    private static void put(Map<Long, Cell> map, ChunkData chunk, int cx, int cz, int least, int... kinds) {
        int blocks = 0;
        int sumX = 0;
        int sumZ = 0;
        for (int kind : kinds) {
            int n = chunk.kindCount[kind];
            blocks += n;
            sumX += chunk.kindX[kind] + n * cx * 16;
            sumZ += chunk.kindZ[kind] + n * cz * 16;
        }
        if (blocks >= least) {
            map.put((long) cx << 32 | cz & 0xFFFFFFFFL, new Cell(blocks, sumX, sumZ));
        }
    }

    private static String label(String kind, int chunks, int blocks) {
        return switch (kind) {
            case "farm" -> chunks >= 2 || blocks > 60 ? "Farm" : "Wheat plot";
            case "building" -> chunks >= 5 ? "Village" : blocks > 160 ? "Barn" : blocks > 50 ? "House" : "Shed";
            case "path" -> "Path";
            case "pen" -> "Pen";
            case "smithy" -> "Smithy";
            case "storage" -> "Storage";
            default -> "Tower";
        };
    }
}
