package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Server Profiles' "turn modules off when" lists, by module name, kept in their own file under the Jello folder (not in a
 * profile, so a profile switch never changes them): {@code {"death": [...], "world": [...], "pullBack": [...]}}.
 */
public final class OffLists {
    private static final Logger LOGGER = LoggerFactory.getLogger("Jello/ServerProfiles");

    public enum When {
        DEATH("death"), WORLD("world"), PULL_BACK("pullBack");

        final String key;

        When(String key) {
            this.key = key;
        }
    }

    private final Path file;
    private final Map<When, List<String>> lists = new EnumMap<>(When.class);

    public OffLists(Path file) {
        this.file = file;
        for (When when : When.values()) {
            this.lists.put(when, new ArrayList<>());
        }
    }

    public static Path defaultFile() {
        return FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("server-profiles.json");
    }

    public List<String> get(When when) {
        return List.copyOf(this.lists.get(when));
    }

    public boolean add(When when, String module) {
        List<String> list = this.lists.get(when);
        if (list.contains(module)) {
            return false;
        }
        list.add(module);
        return true;
    }

    public boolean remove(When when, String module) {
        return this.lists.get(when).remove(module);
    }

    public boolean isEmpty() {
        return this.lists.values().stream().allMatch(List::isEmpty);
    }

    public void load() {
        if (!Files.isRegularFile(this.file)) {
            return;
        }
        try {
            this.read(JsonParser.parseString(Files.readString(this.file, StandardCharsets.UTF_8)));
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("Could not read {}", this.file.getFileName(), exception);
        }
    }

    void read(JsonElement json) {
        if (!json.isJsonObject()) {
            return;
        }
        JsonObject object = json.getAsJsonObject();
        for (When when : When.values()) {
            List<String> list = this.lists.get(when);
            list.clear();
            JsonElement names = object.get(when.key);
            if (names != null && names.isJsonArray()) {
                for (JsonElement name : names.getAsJsonArray()) {
                    if (name.isJsonPrimitive() && !name.getAsString().isBlank() && !list.contains(name.getAsString())) {
                        list.add(name.getAsString());
                    }
                }
            }
        }
    }

    JsonObject write() {
        JsonObject json = new JsonObject();
        for (When when : When.values()) {
            JsonArray names = new JsonArray();
            this.lists.get(when).forEach(names::add);
            json.add(when.key, names);
        }
        return json;
    }

    public void save() {
        try {
            Files.createDirectories(this.file.getParent());
            Path tmp = this.file.resolveSibling(this.file.getFileName() + ".tmp");
            Files.writeString(tmp, new GsonBuilder().setPrettyPrinting().create().toJson(this.write()), StandardCharsets.UTF_8);
            Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            LOGGER.warn("Could not save {}", this.file.getFileName(), exception);
        }
    }

    /**
     * Whether a server teleport is a pull-back (an anticheat setback) rather than a /tp, a respawn or a join: a short
     * move, at least a little way, well after the world loaded and the player last respawned.
     */
    public static boolean isPullBack(double distance, int ticksSinceReset) {
        return distance >= 0.05 && distance <= 16.0 && ticksSinceReset >= 60;
    }
}
