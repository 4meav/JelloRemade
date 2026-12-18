package com.mentalfrostbyte.jello.module.impl.item.kits;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * The saved kits, in {@code sigma5/kits.json}: {@code {"selected": 0, "kits": [{"name", "slots": [{"slot", "item",
 * "count", "locked"}]}]}}. Client thread.
 */
public final class KitStore {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private final List<Kit> kits = new ArrayList<>();
    private int selected;

    public KitStore(Path file) {
        this.file = file;
    }

    public static Path defaultFile() {
        return FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("kits.json");
    }

    public List<Kit> kits() {
        return List.copyOf(this.kits);
    }

    public @Nullable Kit selected() {
        return this.kits.isEmpty() ? null : this.kits.get(Math.min(this.selected, this.kits.size() - 1));
    }

    public int selectedIndex() {
        return this.kits.isEmpty() ? -1 : Math.min(this.selected, this.kits.size() - 1);
    }

    public void select(int index) {
        this.selected = Math.max(0, Math.min(index, this.kits.size() - 1));
        this.save();
    }

    /** Adds a kit (named "Kit 1", "Kit 2", ... when {@code name} is null), selects it and saves. */
    public Kit add(@Nullable String name) {
        String base = name;
        if (base == null) {
            int n = this.kits.size() + 1;
            while (this.named("Kit " + n) != null) {
                n++;
            }
            base = "Kit " + n;
        }
        Kit kit = new Kit(base, new KitSlot[KitPlanner.SLOTS]);
        this.kits.add(kit);
        this.selected = this.kits.size() - 1;
        this.save();
        return kit;
    }

    public void remove(Kit kit) {
        this.kits.remove(kit);
        this.selected = Math.max(0, Math.min(this.selected, this.kits.size() - 1));
        this.save();
    }

    public @Nullable Kit named(String name) {
        for (Kit kit : this.kits) {
            if (kit.name().equalsIgnoreCase(name)) {
                return kit;
            }
        }
        return null;
    }

    public void load() {
        this.kits.clear();
        this.selected = 0;
        if (!Files.isRegularFile(this.file)) {
            return;
        }
        try {
            this.read(JsonParser.parseString(Files.readString(this.file, StandardCharsets.UTF_8)));
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Kits: could not read {}", this.file.getFileName(), e);
        }
    }

    void read(JsonElement root) {
        if (!root.isJsonObject()) {
            return;
        }
        JsonObject json = root.getAsJsonObject();
        JsonArray kits = json.has("kits") && json.get("kits").isJsonArray() ? json.getAsJsonArray("kits") : new JsonArray();
        for (JsonElement element : kits) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject kitJson = element.getAsJsonObject();
            KitSlot[] slots = new KitSlot[KitPlanner.SLOTS];
            JsonArray slotsJson = kitJson.has("slots") && kitJson.get("slots").isJsonArray() ? kitJson.getAsJsonArray("slots") : new JsonArray();
            for (JsonElement slotElement : slotsJson) {
                if (!slotElement.isJsonObject()) {
                    continue;
                }
                JsonObject slot = slotElement.getAsJsonObject();
                int index = slot.has("slot") ? slot.get("slot").getAsInt() : -1;
                if (index < 0 || index >= KitPlanner.SLOTS || !slot.has("item")) {
                    continue;
                }
                slots[index] = new KitSlot(slot.get("item").getAsString(), Math.max(1, slot.has("count") ? slot.get("count").getAsInt() : 1),
                        slot.has("locked") && slot.get("locked").getAsBoolean());
            }
            String name = kitJson.has("name") ? kitJson.get("name").getAsString() : "Kit " + (this.kits.size() + 1);
            this.kits.add(new Kit(name, slots));
        }
        this.selected = json.has("selected") ? Math.max(0, json.get("selected").getAsInt()) : 0;
    }

    JsonObject write() {
        JsonObject json = new JsonObject();
        json.addProperty("selected", this.selectedIndex());
        JsonArray kits = new JsonArray();
        for (Kit kit : this.kits) {
            JsonObject kitJson = new JsonObject();
            kitJson.addProperty("name", kit.name());
            JsonArray slots = new JsonArray();
            for (int i = 0; i < KitPlanner.SLOTS; i++) {
                KitSlot slot = kit.slot(i);
                if (slot == null) {
                    continue;
                }
                JsonObject slotJson = new JsonObject();
                slotJson.addProperty("slot", i);
                slotJson.addProperty("item", slot.key());
                slotJson.addProperty("count", slot.count());
                slotJson.addProperty("locked", slot.locked());
                slots.add(slotJson);
            }
            kitJson.add("slots", slots);
            kits.add(kitJson);
        }
        json.add("kits", kits);
        return json;
    }

    public void save() {
        try {
            Files.createDirectories(this.file.getParent());
            Path tmp = this.file.resolveSibling(this.file.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(this.write()), StandardCharsets.UTF_8);
            Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOGGER.warn("Kits: could not save {}", this.file.getFileName(), e);
        }
    }
}
