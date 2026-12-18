package com.mentalfrostbyte.jello.atlas.data.store;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * {@code store.json}: which old-format (1) map files have been converted, as they were then (size and time), and when
 * they may go. Old files are only ever removed when the grace period is over and they are still exactly as converted.
 *
 * <pre>
 * {"format":2,
 *  "converted":{"from":1, "done":ms, "keepOldUntil":ms, "opens":n, "v1":{"overworld/r.0.0.bin":[size, mtime]}},
 *  "removedOld":ms}
 * </pre>
 */
public final class StoreManifest {
    public static final String FILE = "store.json";
    public static final long GRACE_MS = 14L * 24 * 60 * 60 * 1000;
    public static final int GRACE_OPENS = 3;

    private final Path file;
    private final Map<String, long[]> v1 = new HashMap<>();
    private long done;
    private long keepOldUntil;
    private int opens;
    private long removedOld;
    private boolean changed;

    private StoreManifest(Path file) {
        this.file = file;
    }

    /** Reads {@code store.json} in a world folder; a missing or unreadable one starts empty (it is never deleted). */
    public static StoreManifest load(Path worldDir) {
        StoreManifest m = new StoreManifest(worldDir.resolve(FILE));
        try {
            JsonObject root = JsonParser.parseString(Files.readString(m.file, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject converted = root.has("converted") ? root.getAsJsonObject("converted") : null;
            if (converted != null) {
                m.done = longOf(converted, "done");
                m.keepOldUntil = longOf(converted, "keepOldUntil");
                m.opens = (int) longOf(converted, "opens");
                if (converted.has("v1")) {
                    for (Map.Entry<String, JsonElement> e : converted.getAsJsonObject("v1").entrySet()) {
                        JsonArray a = e.getValue().getAsJsonArray();
                        m.v1.put(e.getKey(), new long[]{a.get(0).getAsLong(), a.get(1).getAsLong()});
                    }
                }
            }
            m.removedOld = longOf(root, "removedOld");
        } catch (NoSuchFileException e) {
            // a new world, or never converted
        } catch (IOException | RuntimeException e) {
            // unreadable: start empty; old files are then never removed for being "converted"
            m.v1.clear();
            m.done = 0;
            m.keepOldUntil = 0;
        }
        return m;
    }

    private static long longOf(JsonObject o, String key) {
        return o.has(key) ? o.get(key).getAsLong() : 0;
    }

    /** The key of an old file: {@code <dimension>/<file name>}. */
    public static String key(String dimension, String fileName) {
        return dimension + "/" + fileName;
    }

    /** True when the old file was converted and hasn't changed since (same size and time). */
    public synchronized boolean isConverted(String key, long size, long modified) {
        long[] stamp = this.v1.get(key);
        return stamp != null && stamp[0] == size && stamp[1] == modified;
    }

    public synchronized boolean knows(String key) {
        return this.v1.containsKey(key);
    }

    public synchronized void markConverted(String key, long size, long modified) {
        this.v1.put(key, new long[]{size, modified});
        this.changed = true;
    }

    /** Every old file is converted: the grace period starts now (once). */
    public synchronized void allConverted(long now) {
        if (this.done == 0 && !this.v1.isEmpty()) {
            this.done = now;
            this.keepOldUntil = now + GRACE_MS;
            this.opens = 0;
            this.changed = true;
        }
    }

    /** A world open; counts toward the grace period once conversion is done. */
    public synchronized void opened() {
        if (this.done != 0 && this.opens < GRACE_OPENS) {
            this.opens++;
            this.changed = true;
        }
    }

    /** When the old files may go (0 when there are none). */
    public synchronized long keepOldUntil() {
        return this.keepOldUntil;
    }

    public synchronized boolean converting() {
        return !this.v1.isEmpty() && this.done == 0;
    }

    /** True when the grace period is over: 14 days and 3 opens since conversion finished. */
    public synchronized boolean oldFilesDue(long now) {
        return this.done != 0 && now >= this.keepOldUntil && this.opens >= GRACE_OPENS;
    }

    /** The converted old files, keyed as {@link #key}, with their [size, time]. */
    public synchronized Map<String, long[]> converted() {
        return new HashMap<>(this.v1);
    }

    /** The old files are gone: forget them, so files a downgrade writes later count as new. */
    public synchronized void removedOld(long now) {
        this.v1.clear();
        this.done = 0;
        this.keepOldUntil = 0;
        this.opens = 0;
        this.removedOld = now;
        this.changed = true;
    }

    /** Writes the file when something changed (crash-safe). */
    public synchronized void save() throws IOException {
        if (!this.changed) {
            return;
        }
        JsonObject root = new JsonObject();
        root.addProperty("format", RegionFile.FORMAT);
        if (!this.v1.isEmpty() || this.done != 0) {
            JsonObject converted = new JsonObject();
            converted.addProperty("from", 1);
            converted.addProperty("done", this.done);
            converted.addProperty("keepOldUntil", this.keepOldUntil);
            converted.addProperty("opens", this.opens);
            JsonObject files = new JsonObject();
            this.v1.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
                JsonArray a = new JsonArray();
                a.add(e.getValue()[0]);
                a.add(e.getValue()[1]);
                files.add(e.getKey(), a);
            });
            converted.add("v1", files);
            root.add("converted", converted);
        }
        if (this.removedOld != 0) {
            root.addProperty("removedOld", this.removedOld);
        }
        AtomicFiles.write(this.file, root.toString().getBytes(StandardCharsets.UTF_8));
        this.changed = false;
    }
}
