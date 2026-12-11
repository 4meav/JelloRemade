package com.mentalfrostbyte.jello.module.impl.world.seed;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.config.ConfigIO;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.levelgen.WorldOptions;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The world seed the seed tools (OreSim, SlimeChunks, {@code .locate}) work from. New in the port.
 * <p>Singleplayer always uses the integrated server's seed. On a server, the seed comes from {@code .seed <seed>},
 * one per server address, saved in {@code sigma5/seeds.json}.
 */
public final class SeedStore {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FILE = "seeds.json";
    private static final Map<String, Long> SEEDS = new ConcurrentHashMap<>();
    private static boolean loaded;

    private SeedStore() {
    }

    /** The seed of the world being played, if known. */
    public static OptionalLong current() {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();
        if (server != null) {
            return OptionalLong.of(server.getWorldGenSettings().options().seed());
        }
        String key = serverKey();
        if (key == null) {
            return OptionalLong.empty();
        }
        load();
        Long seed = SEEDS.get(key);
        return seed != null ? OptionalLong.of(seed) : OptionalLong.empty();
    }

    /** True in singleplayer, where the seed always comes from the integrated server. */
    public static boolean isSingleplayer() {
        return Minecraft.getInstance().getSingleplayerServer() != null;
    }

    /** The address the seed of the current server is saved under, or null when not on a server. */
    public static @Nullable String serverKey() {
        ServerData data = Minecraft.getInstance().getCurrentServer();
        return data == null || data.ip == null ? null : data.ip.trim().toLowerCase(Locale.ROOT);
    }

    /** Saves {@code seed} for the current server. Does nothing when not on a server. */
    public static void set(long seed) {
        String key = serverKey();
        if (key == null) {
            return;
        }
        load();
        SEEDS.put(key, seed);
        save();
    }

    /** Forgets the current server's seed. */
    public static boolean clear() {
        String key = serverKey();
        if (key == null) {
            return false;
        }
        load();
        boolean removed = SEEDS.remove(key) != null;
        save();
        return removed;
    }

    /** Parses a seed as the create-world screen does: a number, or else the text's hash code. */
    public static OptionalLong parse(String text) {
        return WorldOptions.parseSeed(text);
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
                    SEEDS.put(key, root.get(key).getAsLong());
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
        SEEDS.forEach(root::addProperty);
        try {
            ConfigIO.write(path(), root);
        } catch (IOException e) {
            LOGGER.warn("Could not write {}", path(), e);
        }
    }
}
