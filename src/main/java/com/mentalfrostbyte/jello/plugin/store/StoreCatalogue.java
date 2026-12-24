package com.mentalfrostbyte.jello.plugin.store;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.data.JelloData;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * The store's list, {@code plugins.json} (schema {@code jello-plugins/1}) of the Jello data. A plugin can be in it more
 * than once: for several Minecraft versions, and an older version for older Jello releases.
 */
record StoreCatalogue(List<StoreListing> listings) {
    static final String SCHEMA = "jello-plugins/1";
    static final StoreCatalogue EMPTY = new StoreCatalogue(List.of());

    /** Reads the file; a listing that fails its checks is left out, the others stay. Null when it isn't such a file. */
    static @Nullable StoreCatalogue parse(byte[] bytes) {
        JsonObject root;
        try {
            JsonElement json = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            if (!json.isJsonObject()) {
                return null;
            }
            root = json.getAsJsonObject();
        } catch (RuntimeException e) {
            return null;
        }
        if (!SCHEMA.equals(str(root, "schema"))) {
            return null;
        }
        List<StoreListing> listings = new ArrayList<>();
        JsonElement list = root.get("plugins");
        if (list != null && list.isJsonArray()) {
            for (JsonElement element : list.getAsJsonArray()) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject o = element.getAsJsonObject();
                StoreListing listing = new StoreListing(str(o, "id"), str(o, "title"), str(o, "summary"), str(o, "author"), str(o, "version"),
                        str(o, "minecraft"), str(o, "jello_min"), (int) num(o, "plugin_api"), str(o, "file"), str(o, "url"),
                        str(o, "sha256").toLowerCase(Locale.ROOT), num(o, "size"), str(o, "license"), str(o, "page"), str(o, "notes"),
                        "true".equals(str(o, "legit_safe")), word(str(o, "kind")), word(str(o, "icon")), "true".equals(str(o, "featured")),
                        str(o, "about"), str(o, "changes"), words(o, "uses"));
                String problem = listing.problem();
                if (problem == null && listings.stream().anyMatch(l -> l.id().equals(listing.id()) && l.minecraft().equals(listing.minecraft())
                        && l.version().equals(listing.version()))) {
                    problem = "it is in the list twice";
                }
                if (problem != null) {
                    PluginManager.LOGGER.warn("Plugin store: left out \"{}\", {}", PluginStore.forLog(listing.id()), problem);
                    continue;
                }
                listings.add(listing);
            }
        }
        return new StoreCatalogue(List.copyOf(listings));
    }

    /** The ids in it, in the list's order. */
    Set<String> ids() {
        Set<String> ids = new LinkedHashSet<>();
        this.listings.forEach(l -> ids.add(l.id()));
        return ids;
    }

    /**
     * The listing to offer for {@code id}: the newest one {@code incompatible} has no reason against, else the newest
     * for this Minecraft version, else the newest. Null when the id is not in the list.
     */
    @Nullable StoreListing pick(String id, String minecraft, Function<StoreListing, @Nullable String> incompatible) {
        StoreListing best = null;
        int bestRank = -1;
        for (StoreListing listing : this.listings) {
            if (!listing.id().equals(id)) {
                continue;
            }
            int rank = incompatible.apply(listing) == null ? 2 : listing.minecraft().equals(minecraft) ? 1 : 0;
            if (rank > bestRank || rank == bestRank && newer(listing.version(), best.version())) {
                best = listing;
                bestRank = rank;
            }
        }
        return best;
    }

    /** {@code a} is a newer version than {@code b}; false when either can't be compared. */
    static boolean newer(String a, String b) {
        return StoreListing.versionOk(a) && StoreListing.versionOk(b) && JelloData.compareVersions(a, b) > 0;
    }

    static String str(JsonObject o, String name) {
        JsonElement value = o.get(name);
        return value != null && value.isJsonPrimitive() ? value.getAsString().strip() : "";
    }

    private static String word(String text) {
        return text.toLowerCase(Locale.ROOT);
    }

    /** A list of single words; anything else in it is skipped. */
    private static List<String> words(JsonObject o, String name) {
        List<String> words = new ArrayList<>();
        if (o.get(name) instanceof JsonArray array) {
            for (JsonElement element : array) {
                if (element.isJsonPrimitive() && element.getAsString().matches("[A-Za-z_]{1,20}") && !words.contains(word(element.getAsString()))) {
                    words.add(word(element.getAsString()));
                }
            }
        }
        return List.copyOf(words);
    }

    private static long num(JsonObject o, String name) {
        JsonElement value = o.get(name);
        try {
            return value != null && value.isJsonPrimitive() ? value.getAsLong() : 0L;
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
