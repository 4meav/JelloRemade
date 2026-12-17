package com.mentalfrostbyte.jello.module.impl.render.legit;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.config.ConfigIO;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The build limits {@link HeightLimit} has learned, one per server address and dimension, saved in
 * {@code sigma5/height-limits.json}. In singleplayer they are kept for the session only (the world top is the limit
 * there anyway).
 */
final class HeightLimitStore {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FILE = "height-limits.json";
    private static final Map<String, Integer> SAVED = new ConcurrentHashMap<>();
    private static final Map<String, Integer> SESSION = new ConcurrentHashMap<>();
    private static boolean loaded;

    private HeightLimitStore() {
    }

    /** The key of the world being played, or null outside a world. */
    static @Nullable String key() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return null;
        }
        String dimension = mc.level.dimension().identifier().toString();
        ServerData data = mc.getCurrentServer();
        if (data == null || data.ip == null || mc.getSingleplayerServer() != null) {
            return "local|" + dimension;
        }
        return data.ip.trim().toLowerCase(Locale.ROOT) + "|" + dimension;
    }

    private static boolean saved(String key) {
        return !key.startsWith("local|");
    }

    static @Nullable Integer get(@Nullable String key) {
        if (key == null) {
            return null;
        }
        if (!saved(key)) {
            return SESSION.get(key);
        }
        load();
        return SAVED.get(key);
    }

    static void set(@Nullable String key, @Nullable Integer limit) {
        if (key == null) {
            return;
        }
        Map<String, Integer> map = saved(key) ? SAVED : SESSION;
        if (saved(key)) {
            load();
        }
        if (limit == null) {
            map.remove(key);
        } else {
            map.put(key, limit);
        }
        if (saved(key)) {
            save();
        }
    }

    private static Path path() {
        return Client.getInstance().file.toPath().resolve(FILE);
    }

    private static synchronized void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path file = path();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            JsonObject root = ConfigIO.read(file);
            for (String key : root.keySet()) {
                try {
                    SAVED.put(key, root.get(key).getAsInt());
                } catch (RuntimeException ignored) {
                    // a hand-edited entry that is not a number
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read {}", file, e);
        }
    }

    private static synchronized void save() {
        JsonObject root = new JsonObject();
        SAVED.forEach(root::addProperty);
        try {
            ConfigIO.write(path(), root);
        } catch (IOException e) {
            LOGGER.warn("Could not write {}", path(), e);
        }
    }
}
