package com.mentalfrostbyte.jello.waypoint.timeline;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/**
 * Timeline files: {@code sigma5/timeline/<world>/<dimension>.jsonl}, one JSON object per line, a position
 * {@code {"t","x","y","z"}} or an event with {@code "k"} (kind), {@code "l"} (label) and maybe {@code "d"} (detail).
 * All file work runs on one daemon thread; callers hand it snapshots, never live lists.
 */
final class TimelineFile {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Sigma timeline I/O");
        thread.setDaemon(true);
        return thread;
    });

    record Loaded(List<TimelineRecorder.Point> points, List<TimelineEvent> events) {
    }

    private TimelineFile() {
    }

    static Path root() {
        return FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("timeline");
    }

    /** {@code server/play.example.net} becomes {@code server_play.example.net}. */
    static String safe(String key) {
        return key.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    static Path file(String world, String dimension) {
        return root().resolve(safe(world)).resolve(safe(dimension) + ".jsonl");
    }

    static void run(Runnable task) {
        IO.execute(() -> {
            try {
                task.run();
            } catch (RuntimeException exception) {
                Client.logger.warn("Timeline I/O failed", exception);
            }
        });
    }

    static String line(TimelineRecorder.Point p) {
        return "{\"t\":" + p.t() + ",\"x\":" + round(p.x()) + ",\"y\":" + round(p.y()) + ",\"z\":" + round(p.z()) + "}";
    }

    static String line(TimelineEvent e) {
        JsonObject json = new JsonObject();
        json.addProperty("t", e.t());
        json.addProperty("x", round(e.x()));
        json.addProperty("y", round(e.y()));
        json.addProperty("z", round(e.z()));
        json.addProperty("k", e.kind().name());
        json.addProperty("l", e.label());
        if (e.detail() != null) {
            json.addProperty("d", e.detail());
        }
        return json.toString();
    }

    private static double round(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    static void append(Path file, List<String> lines) {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException exception) {
            Client.logger.warn("Couldn't write the timeline {}", file, exception);
        }
    }

    /** Replaces the file with {@code lines} (written beside it, then moved over it). */
    static void rewrite(Path file, List<String> lines) {
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            try (BufferedWriter writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                for (String line : lines) {
                    writer.write(line);
                    writer.write('\n');
                }
            }
            Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            Client.logger.warn("Couldn't compact the timeline {}", file, exception);
        }
    }

    /** Reads a file, dropping anything older than {@code since}; empty when there is none. */
    static Loaded read(Path file, long since) {
        List<TimelineRecorder.Point> points = new ArrayList<>();
        List<TimelineEvent> events = new ArrayList<>();
        if (!Files.isRegularFile(file)) {
            return new Loaded(points, events);
        }
        try (Stream<String> lines = Files.lines(file, StandardCharsets.UTF_8)) {
            lines.forEach(text -> {
                if (text.isBlank()) {
                    return;
                }
                try {
                    JsonObject json = JsonParser.parseString(text).getAsJsonObject();
                    long t = json.get("t").getAsLong();
                    if (t < since) {
                        return;
                    }
                    double x = json.get("x").getAsDouble(), y = json.get("y").getAsDouble(), z = json.get("z").getAsDouble();
                    if (json.has("k")) {
                        TimelineEvent.Kind kind = TimelineEvent.Kind.valueOf(json.get("k").getAsString());
                        events.add(new TimelineEvent(t, kind, x, y, z, json.get("l").getAsString(), json.has("d") ? json.get("d").getAsString() : null));
                    } else {
                        points.add(new TimelineRecorder.Point(t, (float) x, (float) y, (float) z));
                    }
                } catch (RuntimeException ignored) {
                    // a torn last line (quit mid-write) or an unknown kind: skip it
                }
            });
        } catch (IOException | java.io.UncheckedIOException exception) {
            Client.logger.warn("Couldn't read the timeline {}", file, exception);
        }
        points.sort(Comparator.comparingLong(TimelineRecorder.Point::t));
        events.sort(Comparator.comparingLong(TimelineEvent::t));
        return new Loaded(points, events);
    }

    static void deleteWorld(String world) {
        Path dir = root().resolve(safe(world));
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.toList()) {
                Files.deleteIfExists(file);
            }
            Files.deleteIfExists(dir);
        } catch (IOException exception) {
            Client.logger.warn("Couldn't clear the timeline {}", dir, exception);
        }
    }

    static List<String> readLines(Path file) {
        try {
            return Files.isRegularFile(file) ? Files.readAllLines(file, StandardCharsets.UTF_8) : new ArrayList<>();
        } catch (IOException exception) {
            return new ArrayList<>();
        }
    }

    static void writeLines(Path file, List<String> lines) {
        rewrite(file, lines);
    }

    static @Nullable String sanitizedOrNull(@Nullable String key) {
        return key == null ? null : safe(key);
    }
}
