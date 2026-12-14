package com.mentalfrostbyte.jello.cosmetics;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What the player wears and which emotes sit on the wheel, saved in {@code sigma5/cosmetics.json} as it changes.
 * A fresh install has nothing equipped and an empty wheel, so nothing differs from before until the player picks
 * something in the Wardrobe (the emote key then does nothing and passes through to any other bind on it).
 * Read and written on the client main thread.
 */
public final class CosmeticStore {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/Cosmetics");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final String FILE_NAME = "cosmetics.json";
    /** Two pages of eight. */
    public static final int WHEEL_SIZE = 16;
    public static final int PAGE_SIZE = 8;

    private static final Map<CosmeticCategory, String> EQUIPPED = new EnumMap<>(CosmeticCategory.class);
    private static final List<Emote> WHEEL = new ArrayList<>();
    private static boolean loaded;
    /** Bumped on every change, for anything that caches what is worn. */
    private static int revision;

    private CosmeticStore() {
    }

    public static @Nullable Cosmetic equipped(CosmeticCategory category) {
        load();
        return Cosmetic.byId(category, EQUIPPED.get(category));
    }

    public static boolean isEquipped(Cosmetic cosmetic) {
        return cosmetic.id().equals(EQUIPPED.get(cosmetic.category()));
    }

    /** Equips {@code cosmetic}, or takes it off when it is already on (one per category). */
    public static void toggle(Cosmetic cosmetic) {
        load();
        if (isEquipped(cosmetic)) {
            EQUIPPED.remove(cosmetic.category());
        } else {
            EQUIPPED.put(cosmetic.category(), cosmetic.id());
        }
        changed();
    }

    public static void unequip(CosmeticCategory category) {
        load();
        if (EQUIPPED.remove(category) != null) {
            changed();
        }
    }

    /** The emotes on the wheel, in order: page 1 is the first eight. */
    public static List<Emote> wheel() {
        load();
        return Collections.unmodifiableList(WHEEL);
    }

    public static boolean onWheel(Emote emote) {
        load();
        return WHEEL.contains(emote);
    }

    /** Adds the emote to the wheel's first free slot or takes it off; false when the wheel is full. */
    public static boolean toggleWheel(Emote emote) {
        load();
        if (WHEEL.remove(emote)) {
            changed();
            return true;
        }
        if (WHEEL.size() >= WHEEL_SIZE) {
            return false;
        }
        WHEEL.add(emote);
        changed();
        return true;
    }

    /** For the dev harness: replaces the wheel. */
    public static void setWheel(List<Emote> emotes) {
        load();
        WHEEL.clear();
        for (Emote emote : emotes) {
            if (!WHEEL.contains(emote) && WHEEL.size() < WHEEL_SIZE) {
                WHEEL.add(emote);
            }
        }
        changed();
    }

    /** Cosmetics worn, one per category at most (the Wardrobe's "n equipped"). */
    public static int equippedCount() {
        load();
        return EQUIPPED.size();
    }

    public static int revision() {
        return revision;
    }

    private static void changed() {
        revision++;
        CosmeticsClient.applyCape();
        save();
    }

    // ---- file ----

    private static @Nullable Path file() {
        File folder = Client.getInstance().file;
        return folder == null ? null : folder.toPath().resolve(FILE_NAME);
    }

    /** Reads the file once; a missing or broken file leaves everything off. */
    public static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path path = file();
        if (path == null || !Files.isRegularFile(path)) {
            return;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("equipped") && root.get("equipped").isJsonObject()) {
                JsonObject equipped = root.getAsJsonObject("equipped");
                for (CosmeticCategory category : CosmeticCategory.values()) {
                    JsonElement id = equipped.get(category.key());
                    if (id != null && id.isJsonPrimitive() && Cosmetic.byId(category, id.getAsString()) != null) {
                        EQUIPPED.put(category, id.getAsString());
                    }
                }
            }
            if (root.has("wheel") && root.get("wheel").isJsonArray()) {
                for (JsonElement element : root.getAsJsonArray("wheel")) {
                    Emote emote = element.isJsonPrimitive() ? Emote.byKey(element.getAsString()) : null;
                    if (emote != null && !WHEEL.contains(emote) && WHEEL.size() < WHEEL_SIZE) {
                        WHEEL.add(emote);
                    }
                }
            }
            revision++;
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read {}; starting with nothing equipped", path, e);
        }
    }

    public static void save() {
        Path path = file();
        if (path == null) {
            return;
        }
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        JsonObject equipped = new JsonObject();
        for (Map.Entry<CosmeticCategory, String> entry : EQUIPPED.entrySet()) {
            equipped.addProperty(entry.getKey().key(), entry.getValue());
        }
        root.add("equipped", equipped);
        JsonArray wheel = new JsonArray();
        for (Emote emote : WHEEL) {
            wheel.add(emote.key());
        }
        root.add("wheel", wheel);
        try {
            Files.createDirectories(path.getParent());
            Path temp = path.resolveSibling(FILE_NAME + ".tmp");
            Files.writeString(temp, GSON.toJson(root), StandardCharsets.UTF_8);
            try {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.warn("Could not save {}", path, e);
        }
    }
}
