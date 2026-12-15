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
    public record Feature(String kind, String label, int x, int z, int size, List<Part> parts) {
    }

    /** One chunk's share of a feature: how many blocks, and the sums of their positions. */
    public record Part(long chunk, int blocks, int sumX, int sumZ) {
    }

    private static final String[] KINDS = {"farm", "building", "path", "pen", "smithy", "storage", "tower"};
    /** The fewest blocks of each kind in a chunk that are worth naming. */
    private static final int[] LEAST = {3, 8, 4, 4, 1, 2, 4};
    /** Which name wins when one structure reads as several kinds, most telling first. */
    private static final List<String> TELLING = List.of("smithy", "storage", "farm", "pen", "tower", "building");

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
        List<Feature> added = previous == null ? onePerPlace(features) : added(previous.features(), features);
        added.sort((x, y) -> y.size() - x.size());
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

    public static List<Feature> features(TerrainStore store, String dimension, int x0, int z0, int width, int height) {
        List<Map<Long, Part>> parts = new ArrayList<>();
        for (int i = 0; i < KINDS.length; i++) {
            parts.add(new HashMap<>());
        }
        for (int cx = x0 >> 4; cx <= x0 + width >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z0 + height >> 4; cz++) {
                ChunkData chunk = store.chunk(dimension, cx, cz);
                if (chunk == null) {
                    continue;
                }
                put(parts.get(0), chunk, cx, cz, LEAST[0], ChunkData.KIND_FARM);
                put(parts.get(1), chunk, cx, cz, LEAST[1], ChunkData.KIND_WOOD, ChunkData.KIND_STONE);
                put(parts.get(2), chunk, cx, cz, LEAST[2], ChunkData.KIND_PATH);
                put(parts.get(3), chunk, cx, cz, LEAST[3], ChunkData.KIND_PEN);
                put(parts.get(4), chunk, cx, cz, LEAST[4], ChunkData.KIND_SMITHY);
                put(parts.get(5), chunk, cx, cz, LEAST[5], ChunkData.KIND_STORAGE);
                put(parts.get(6), chunk, cx, cz, LEAST[6], ChunkData.KIND_TOWER);
            }
        }
        List<Feature> out = new ArrayList<>();
        for (int i = 0; i < KINDS.length; i++) {
            out.addAll(group(KINDS[i], parts.get(i)));
        }
        return out;
    }

    /** What {@code now} holds that {@code before} did not, chunk by chunk, so a new house beside an old one counts. */
    public static List<Feature> added(List<Feature> before, List<Feature> now) {
        Map<String, Part> known = new HashMap<>();
        for (Feature feature : before) {
            for (Part part : feature.parts()) {
                known.put(feature.kind() + part.chunk(), part);
            }
        }
        List<Feature> out = new ArrayList<>();
        for (int i = 0; i < KINDS.length; i++) {
            Map<Long, Part> grown = new HashMap<>();
            for (Feature feature : now) {
                if (!feature.kind().equals(KINDS[i])) {
                    continue;
                }
                for (Part part : feature.parts()) {
                    Part old = known.get(feature.kind() + part.chunk());
                    if (old == null) {
                        grown.put(part.chunk(), part);
                        continue;
                    }
                    int blocks = part.blocks() - old.blocks();
                    if (blocks < LEAST[i]) {
                        continue;
                    }
                    int sumX = part.sumX() - old.sumX();
                    int sumZ = part.sumZ() - old.sumZ();
                    // old blocks that vanished can throw the middle out of the chunk: use the chunk's own then
                    boolean inside = Math.floorDiv(sumX, blocks) >> 4 == TerrainStore.unpackX(part.chunk())
                            && Math.floorDiv(sumZ, blocks) >> 4 == TerrainStore.unpackZ(part.chunk());
                    grown.put(part.chunk(), new Part(part.chunk(), blocks,
                            inside ? sumX : Math.floorDiv(part.sumX(), part.blocks()) * blocks,
                            inside ? sumZ : Math.floorDiv(part.sumZ(), part.blocks()) * blocks));
                }
            }
            out.addAll(group(KINDS[i], grown));
        }
        out = onePerPlace(out);
        out.sort((a, b) -> b.size() - a.size());
        return out;
    }

    /** Keeps one name for each spot: a smithy is also a building, and may stand tall enough to be a tower. Paths stay. */
    private static List<Feature> onePerPlace(List<Feature> features) {
        List<Feature> out = new ArrayList<>(features.stream().filter(f -> !TELLING.contains(f.kind())).toList());
        for (String kind : TELLING) {
            for (Feature feature : features) {
                if (feature.kind().equals(kind) && out.stream().noneMatch(o -> TELLING.contains(o.kind())
                        && !o.kind().equals(kind) && Math.abs(o.x() - feature.x()) <= 6 && Math.abs(o.z() - feature.z()) <= 6)) {
                    out.add(feature);
                }
            }
        }
        return out;
    }

    /** Joins touching chunks of one kind into features. */
    private static List<Feature> group(String kind, Map<Long, Part> map) {
        List<Feature> out = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (Long start : map.keySet().stream().sorted().toList()) {
            if (!seen.add(start)) {
                continue;
            }
            ArrayDeque<Long> queue = new ArrayDeque<>(List.of(start));
            List<Part> parts = new ArrayList<>();
            int blocks = 0;
            long sumX = 0;
            long sumZ = 0;
            while (!queue.isEmpty()) {
                long key = queue.poll();
                Part part = map.get(key);
                parts.add(part);
                blocks += part.blocks();
                sumX += part.sumX();
                sumZ += part.sumZ();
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
            out.add(new Feature(kind, label(kind, parts.size(), blocks), (int) Math.floorDiv(sumX, blocks),
                    (int) Math.floorDiv(sumZ, blocks), blocks, parts));
        }
        return out;
    }

    private static void put(Map<Long, Part> map, ChunkData chunk, int cx, int cz, int least, int... kinds) {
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
            long key = (long) cx << 32 | cz & 0xFFFFFFFFL;
            map.put(key, new Part(key, blocks, sumX, sumZ));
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
