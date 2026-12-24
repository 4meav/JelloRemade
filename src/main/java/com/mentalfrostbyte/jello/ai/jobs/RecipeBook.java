package com.mentalfrostbyte.jello.ai.jobs;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The game's own recipes for the things a schematic takes, read from the recipe and tag files the game ships: one per
 * item, the one named after it. A server doesn't send its recipes to the client, so one that changed them shows up only
 * when a craft fails. Client thread.
 */
final class RecipeBook {
    /**
     * @param cells  the grid row by row: the items that fit each cell, best known first; empty for an empty cell. Smelted:
     *               one cell, what goes into the furnace
     */
    record Entry(String output, int makes, int width, int height, List<List<String>> cells, boolean smelted) {
    }

    static final RecipeBook GAME = new RecipeBook();

    private final Map<String, Entry> entries = new HashMap<>();
    private final Map<String, List<String>> tags = new HashMap<>();

    /** How {@code item} is crafted or smelted, or null when it isn't. */
    @Nullable Entry get(String item) {
        if (this.entries.containsKey(item)) {
            return this.entries.get(item);
        }
        Entry entry = null;
        try {
            JsonObject json = read("recipe/" + path(item));
            entry = json == null ? null : this.entry(item, json);
        } catch (RuntimeException e) {
            // A shape this doesn't know: the same as none.
        }
        this.entries.put(item, entry);
        return entry;
    }

    private @Nullable Entry entry(String item, JsonObject json) {
        JsonElement result = json.get("result");
        String output = result == null ? "" : result.isJsonObject() ? id(result.getAsJsonObject().get("id").getAsString()) : id(result.getAsString());
        if (!output.equals(item)) {
            return null;
        }
        int makes = result.isJsonObject() && result.getAsJsonObject().has("count") ? result.getAsJsonObject().get("count").getAsInt() : 1;
        List<List<String>> cells = new ArrayList<>();
        switch (path(json.get("type").getAsString())) {
            case "crafting_shaped" -> {
                JsonArray rows = json.getAsJsonArray("pattern");
                JsonObject key = json.getAsJsonObject("key");
                int width = rows.get(0).getAsString().length();
                for (JsonElement row : rows) {
                    for (char c : row.getAsString().toCharArray()) {
                        cells.add(c == ' ' ? List.of() : this.fits(key.get(String.valueOf(c))));
                    }
                }
                return new Entry(item, makes, width, rows.size(), List.copyOf(cells), false);
            }
            case "crafting_shapeless" -> {
                for (JsonElement e : json.getAsJsonArray("ingredients")) {
                    cells.add(this.fits(e));
                }
                int width = cells.size() == 1 ? 1 : cells.size() <= 4 ? 2 : 3;
                while (cells.size() % width != 0) {
                    cells.add(List.of());
                }
                return new Entry(item, makes, width, cells.size() / width, List.copyOf(cells), false);
            }
            case "smelting" -> {
                return new Entry(item, makes, 1, 1, List.of(this.fits(json.get("ingredient"))), true);
            }
            default -> {
                return null;
            }
        }
    }

    /** The items an ingredient takes: an id, a tag or a list of them. */
    private List<String> fits(JsonElement ingredient) {
        Set<String> out = new LinkedHashSet<>();
        if (ingredient.isJsonArray()) {
            ingredient.getAsJsonArray().forEach(e -> out.addAll(this.fits(e)));
        } else {
            String text = ingredient.getAsString();
            if (text.startsWith("#")) {
                out.addAll(this.tag(id(text.substring(1))));
            } else {
                out.add(id(text));
            }
        }
        return List.copyOf(out);
    }

    /** The items of an item tag, those of the tags in it too. */
    List<String> tag(String id) {
        List<String> known = this.tags.get(id);
        if (known != null) {
            return known;
        }
        this.tags.put(id, List.of()); // a tag inside itself ends here
        Set<String> out = new LinkedHashSet<>();
        JsonObject json = read("tags/item/" + path(id));
        if (json != null) {
            for (JsonElement e : json.getAsJsonArray("values")) {
                String text = e.isJsonObject() ? e.getAsJsonObject().get("id").getAsString() : e.getAsString();
                if (text.startsWith("#")) {
                    out.addAll(this.tag(id(text.substring(1))));
                } else {
                    out.add(id(text));
                }
            }
        }
        List<String> items = List.copyOf(out);
        this.tags.put(id, items);
        return items;
    }

    private static @Nullable JsonObject read(String file) {
        try (InputStream in = net.minecraft.world.item.Item.class.getResourceAsStream("/data/minecraft/" + file + ".json")) {
            return in == null ? null : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static String id(String text) {
        return text.contains(":") ? text : "minecraft:" + text;
    }

    private static String path(String id) {
        return id.substring(id.indexOf(':') + 1);
    }
}
