package com.mentalfrostbyte.jello.preview;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The player's ender chest as last seen, one file per server or world: {@code <gameDir>/sigma5/echest/<key>.json}
 * with {@code {"key", "savedAt": epoch ms, "slots": [{"slot", "item": <ItemStack codec>}]}}. The key is
 * {@code mp_<server address>} in multiplayer and {@code sp_<save folder>} in singleplayer. Filled by
 * {@link ContainerWatcher} whenever the ender chest screen is open; read lazily once per key.
 */
public final class EnderChestCache {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final int SLOTS = 27;

    public record Entry(long savedAt, List<ItemStack> slots) {
    }

    /** Loaded entries; a key mapped to null was looked up and has no file. */
    private static final Map<String, @Nullable Entry> LOADED = new HashMap<>();

    private EnderChestCache() {
    }

    public static Path directory() {
        return FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("echest");
    }

    /** The file key of the current server or world, or null when not in one. */
    public static @Nullable String currentKey() {
        Minecraft minecraft = Minecraft.getInstance();
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server != null) {
            Path root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            Path folder = root.getFileName();
            return "sp_" + sanitize(folder != null ? folder.toString() : server.getWorldData().getLevelName());
        }

        ServerData data = minecraft.getCurrentServer();
        if (data != null && data.ip != null && !data.ip.isBlank()) {
            return "mp_" + sanitize(data.ip.toLowerCase(Locale.ROOT));
        }
        return null;
    }

    static String sanitize(String text) {
        String clean = text.replaceAll("[^A-Za-z0-9._-]", "_");
        return clean.isEmpty() ? "_" : clean;
    }

    public static List<ItemStack> emptySlots() {
        return NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    }

    /** The cached ender chest of the current server or world, or null if never seen. */
    public static @Nullable Entry current() {
        String key = currentKey();
        if (key == null) {
            return null;
        }
        if (!LOADED.containsKey(key)) {
            if (Minecraft.getInstance().level == null) {
                return null;
            }
            LOADED.put(key, read(key));
        }
        return LOADED.get(key);
    }

    /** Records the ender chest as it is now; {@code save} also writes the file. */
    public static void store(List<ItemStack> slots, boolean save) {
        String key = currentKey();
        if (key == null) {
            return;
        }

        List<ItemStack> copy = new ArrayList<>(SLOTS);
        for (int i = 0; i < SLOTS; i++) {
            copy.add(i < slots.size() ? slots.get(i).copy() : ItemStack.EMPTY);
        }
        Entry entry = new Entry(System.currentTimeMillis(), copy);
        LOADED.put(key, entry);
        if (save) {
            write(key, entry);
        }
    }

    /** Forgets what was read (on disconnect: the next world may share no key with this one). */
    public static void clearLoaded() {
        LOADED.clear();
    }

    private static @Nullable RegistryOps<JsonElement> ops() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null ? minecraft.level.registryAccess().createSerializationContext(JsonOps.INSTANCE) : null;
    }

    private static @Nullable Entry read(String key) {
        Path file = directory().resolve(key + ".json");
        RegistryOps<JsonElement> ops = ops();
        if (ops == null || !Files.isRegularFile(file)) {
            return null;
        }

        try {
            JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            List<ItemStack> slots = new ArrayList<>(emptySlots());
            JsonArray array = root.has("slots") ? root.getAsJsonArray("slots") : new JsonArray();
            for (JsonElement element : array) {
                JsonObject slot = element.getAsJsonObject();
                int index = slot.get("slot").getAsInt();
                if (index >= 0 && index < SLOTS) {
                    slots.set(index, ItemStack.CODEC.parse(ops, slot.get("item")).result().orElse(ItemStack.EMPTY));
                }
            }
            return new Entry(root.has("savedAt") ? root.get("savedAt").getAsLong() : 0L, slots);
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("[InventoryPreview] could not read {}", file, exception);
            return null;
        }
    }

    private static void write(String key, Entry entry) {
        RegistryOps<JsonElement> ops = ops();
        if (ops == null) {
            return;
        }

        JsonObject root = new JsonObject();
        root.addProperty("key", key);
        root.addProperty("savedAt", entry.savedAt());
        JsonArray array = new JsonArray();
        for (int i = 0; i < entry.slots().size(); i++) {
            ItemStack stack = entry.slots().get(i);
            if (stack.isEmpty()) {
                continue;
            }
            int index = i;
            ItemStack.CODEC.encodeStart(ops, stack).result().ifPresent(item -> {
                JsonObject slot = new JsonObject();
                slot.addProperty("slot", index);
                slot.add("item", item);
                array.add(slot);
            });
        }
        root.add("slots", array);

        Path file = directory().resolve(key + ".json");
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(root), StandardCharsets.UTF_8);
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            LOGGER.warn("[InventoryPreview] could not save {}", file, exception);
        }
    }
}
