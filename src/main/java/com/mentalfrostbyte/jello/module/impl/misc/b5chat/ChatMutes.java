package com.mentalfrostbyte.jello.module.impl.misc.b5chat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Your own list of players whose chat you do not want to see (Player Menu's "Mute in chat", Chat Tabs' mute), kept in
 * {@code sigma5/chat-mutes.json}. Names, case ignored. Nothing is sent anywhere: the messages are only left out of the
 * chat on this screen.
 */
public final class ChatMutes {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Set<String> names;

    private ChatMutes() {
    }

    public static boolean none() {
        return names().isEmpty();
    }

    public static boolean isMuted(String name) {
        return !name.isEmpty() && names().contains(name.toLowerCase(Locale.ROOT));
    }

    /** Mutes the player, or unmutes one already muted; true when the player is muted afterwards. */
    public static boolean toggle(String name) {
        String key = name.toLowerCase(Locale.ROOT);
        boolean muted = !names().remove(key);
        if (muted) {
            names().add(key);
        }
        save();
        ChatTabs.refresh();
        return muted;
    }

    public static Set<String> all() {
        return Set.copyOf(names());
    }

    static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("chat-mutes.json");
    }

    private static Set<String> names() {
        if (names == null) {
            names = new TreeSet<>();
            Path file = file();
            if (Files.isRegularFile(file)) {
                try {
                    JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                    for (JsonElement element : root.getAsJsonArray("muted")) {
                        names.add(element.getAsString().toLowerCase(Locale.ROOT));
                    }
                } catch (IOException | RuntimeException exception) {
                    LOGGER.warn("[ChatTabs] could not read {}", file, exception);
                }
            }
        }
        return names;
    }

    private static void save() {
        JsonObject root = new JsonObject();
        JsonArray muted = new JsonArray();
        names().forEach(muted::add);
        root.add("muted", muted);
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            LOGGER.warn("[ChatTabs] could not save {}", file, exception);
        }
    }
}
