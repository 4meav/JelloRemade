package com.mentalfrostbyte.jello.ai.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.preview.EnderChestCache;
import com.mentalfrostbyte.jello.util.JelloFolder;
import com.mentalfrostbyte.jello.util.system.FileUtil;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What the player set up for storage in one world or server: a room for each dimension, what to keep on them, and whether
 * jobs restock first. Kept in {@code jello/ai/storage/<key>.json}, the key being the one remembered containers have.
 */
public final class StorageStore {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** Most of one item that can be kept: the whole bag full of it. */
    public static final int MOST = 36 * 64;

    private final Path file;
    private final Map<String, StorageRoom> rooms = new TreeMap<>();
    private final Map<String, Integer> keep = new LinkedHashMap<>();
    private final Set<StorageSwitch> on = EnumSet.noneOf(StorageSwitch.class);

    private StorageStore(Path file) {
        this.file = file;
        for (StorageSwitch s : StorageSwitch.values()) {
            this.flip(s, s.first);
        }
    }

    private static @Nullable String loadedKey;
    private static @Nullable StorageStore loaded;

    /** This world's, or null when in none. */
    public static @Nullable StorageStore current() {
        String key = EnderChestCache.currentKey();
        if (key == null) {
            return null;
        }
        if (loaded == null || !key.equals(loadedKey)) {
            loaded = load(JelloFolder.dir().resolve("ai").resolve("storage").resolve(key + ".json"));
            loadedKey = key;
        }
        return loaded;
    }

    /** Reads {@code file}; an unreadable or missing one is an empty store. */
    static StorageStore load(Path file) {
        StorageStore out = new StorageStore(file);
        if (!Files.isRegularFile(file)) {
            return out;
        }
        try {
            JsonObject o = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            if (o.get("rooms") instanceof JsonObject rooms) {
                for (Map.Entry<String, JsonElement> e : rooms.entrySet()) {
                    out.rooms.put(e.getKey(), room(e.getValue().getAsJsonObject()));
                }
            }
            if (o.get("keep") instanceof JsonObject keep) {
                for (Map.Entry<String, JsonElement> e : keep.entrySet()) {
                    out.keep.put(e.getKey(), Math.clamp(e.getValue().getAsInt(), 1, MOST));
                }
            }
            for (StorageSwitch s : StorageSwitch.values()) {
                out.flip(s, o.has(s.key) ? o.get(s.key).getAsBoolean() : s.first);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[jello-ai] can't read {}", file.getFileName(), e);
        }
        return out;
    }

    private static StorageRoom room(JsonObject o) {
        Set<BlockPos> leftOut = new LinkedHashSet<>();
        o.getAsJsonArray("left_out").forEach(p -> leftOut.add(pos(p)));
        Map<String, BlockPos> rules = new LinkedHashMap<>();
        o.getAsJsonObject("rules").entrySet().forEach(e -> rules.put(e.getKey(), pos(e.getValue())));
        return new StorageRoom(o.get("name").getAsString(), pos(o.get("min")), pos(o.get("max")), leftOut, rules);
    }

    private static BlockPos pos(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
    }

    private static JsonArray json(BlockPos p) {
        JsonArray a = new JsonArray();
        a.add(p.getX());
        a.add(p.getY());
        a.add(p.getZ());
        return a;
    }

    private void save() {
        JsonObject rooms = new JsonObject();
        this.rooms.forEach((dimension, r) -> {
            JsonObject o = new JsonObject();
            o.addProperty("name", r.name());
            o.add("min", json(r.min()));
            o.add("max", json(r.max()));
            JsonArray out = new JsonArray();
            r.leftOut().stream().sorted().forEach(p -> out.add(json(p)));
            o.add("left_out", out);
            JsonObject rules = new JsonObject();
            new TreeMap<>(r.rules()).forEach((what, p) -> rules.add(what, json(p)));
            o.add("rules", rules);
            rooms.add(dimension, o);
        });
        JsonObject keep = new JsonObject();
        this.keep.forEach(keep::addProperty);
        JsonObject o = new JsonObject();
        o.add("rooms", rooms);
        o.add("keep", keep);
        for (StorageSwitch s : StorageSwitch.values()) {
            o.addProperty(s.key, this.on.contains(s));
        }
        try {
            FileUtil.writeAtomically(this.file, GSON.toJson(o));
        } catch (IOException e) {
            LOGGER.warn("[jello-ai] can't write {}", this.file.getFileName(), e);
        }
    }

    /** The room of {@code dimension} ("minecraft:overworld"), or null. */
    public @Nullable StorageRoom room(String dimension) {
        return this.rooms.get(dimension);
    }

    /** Null forgets it. */
    public void setRoom(String dimension, @Nullable StorageRoom room) {
        if (room == null) {
            this.rooms.remove(dimension);
        } else {
            this.rooms.put(dimension, room);
        }
        this.save();
    }

    /** Item id to how many the player wants on them, in the order they were set. */
    public Map<String, Integer> keep() {
        return Collections.unmodifiableMap(this.keep);
    }

    /** 0 takes it off the list. */
    public void setKeep(String item, int count) {
        if (count <= 0) {
            this.keep.remove(item);
        } else {
            this.keep.put(item, Math.min(count, MOST));
        }
        this.save();
    }

    /** Each of these too, the others staying as they are. */
    public void addKeep(Map<String, Integer> more) {
        more.forEach((item, n) -> {
            if (n > 0) {
                this.keep.put(item, Math.min(n, MOST));
            }
        });
        this.save();
    }

    /** Jobs fetch what is missing before they start. Off until the player switches it on. */
    public boolean restockFirst() {
        return this.is(StorageSwitch.RESTOCK_FIRST);
    }

    public void setRestockFirst(boolean on) {
        this.set(StorageSwitch.RESTOCK_FIRST, on);
    }

    public boolean is(StorageSwitch what) {
        return this.on.contains(what);
    }

    /** All that are on. */
    public Set<StorageSwitch> switches() {
        return Set.copyOf(this.on);
    }

    public void set(StorageSwitch what, boolean on) {
        this.flip(what, on);
        this.save();
    }

    private void flip(StorageSwitch what, boolean on) {
        if (on) {
            this.on.add(what);
        } else {
            this.on.remove(what);
        }
    }
}
