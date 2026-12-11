package com.mentalfrostbyte.jello.hud;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.config.ConfigIO;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Saved HUD placements, keyed by {@link SigmaHudElement#id()}, in {@code sigma5/hud.json}. An element with no entry
 * uses its defaults; for the ported Sigma modules that means the exact 1.16 position and stacking. An entry may also
 * carry an element's text (the Text element's format), kept when the placement is reset.
 * M6-internal (not part of C8).
 */
public final class HudLayoutStore {
    public static final String FILE = "hud.json";
    private static final Map<String, HudLayout> LAYOUTS = new ConcurrentHashMap<>();
    private static final Map<String, String> TEXTS = new ConcurrentHashMap<>();

    private HudLayoutStore() {
    }

    /** The user's layout, or null when the element was never moved, hidden or reordered. */
    public static HudLayout getOverride(String id) {
        return LAYOUTS.get(id);
    }

    public static HudLayout get(SigmaHudElement element) {
        HudLayout layout = LAYOUTS.get(element.id());
        return layout != null ? layout : HudLayout.defaultsOf(element);
    }

    public static void set(String id, HudLayout layout) {
        LAYOUTS.put(id, layout);
    }

    /** Back to the default (1.16) placement. */
    public static void reset(String id) {
        LAYOUTS.remove(id);
    }

    public static void resetAll() {
        LAYOUTS.clear();
    }

    /** The element's saved text, or null. */
    public static String getText(String id) {
        return TEXTS.get(id);
    }

    public static void setText(String id, String text) {
        TEXTS.put(id, text);
    }

    private static Path path() {
        return Client.getInstance().file.toPath().resolve(FILE);
    }

    public static void load() {
        Path file = path();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            JsonObject root = ConfigIO.read(file);
            for (String id : root.keySet()) {
                JsonObject entry = root.getAsJsonObject(id);
                try {
                    if (entry.has("text")) {
                        TEXTS.put(id, entry.get("text").getAsString());
                    }
                    if (!entry.has("anchor")) {
                        continue;
                    }
                    LAYOUTS.put(id, new HudLayout(
                            SigmaHudElement.Anchor.valueOf(entry.get("anchor").getAsString()),
                            entry.get("x").getAsInt(),
                            entry.get("y").getAsInt(),
                            entry.has("layer") ? entry.get("layer").getAsInt() : 0,
                            !entry.has("shown") || entry.get("shown").getAsBoolean()));
                } catch (RuntimeException e) {
                    Client.logger.warn("Skipping bad HUD layout entry {}", id, e);
                }
            }
        } catch (IOException | RuntimeException e) {
            Client.logger.warn("Could not read {}", file, e);
        }
    }

    public static void save() {
        JsonObject root = new JsonObject();
        LAYOUTS.forEach((id, layout) -> {
            JsonObject entry = new JsonObject();
            entry.addProperty("anchor", layout.anchor().name());
            entry.addProperty("x", layout.offsetX());
            entry.addProperty("y", layout.offsetY());
            entry.addProperty("layer", layout.layer());
            entry.addProperty("shown", layout.shown());
            root.add(id, entry);
        });
        TEXTS.forEach((id, text) -> {
            JsonObject entry = root.has(id) ? root.getAsJsonObject(id) : new JsonObject();
            entry.addProperty("text", text);
            root.add(id, entry);
        });
        try {
            ConfigIO.write(path(), root);
        } catch (IOException e) {
            Client.logger.warn("Could not write {}", FILE, e);
        }
    }
}
