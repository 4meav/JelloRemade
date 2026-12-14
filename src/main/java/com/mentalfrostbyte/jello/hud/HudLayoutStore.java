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
    /** Sizes of elements the user resized but never moved: they keep their default (or stacked) place. */
    private static final Map<String, Float> SCALES = new ConcurrentHashMap<>();

    private HudLayoutStore() {
    }

    /** The user's layout, or null when the element was never moved, hidden or reordered. */
    public static HudLayout getOverride(String id) {
        return LAYOUTS.get(id);
    }

    public static HudLayout get(SigmaHudElement element) {
        HudLayout layout = LAYOUTS.get(element.id());
        return layout != null ? layout : HudLayout.defaultsOf(element).withScale(SCALES.getOrDefault(element.id(), 1.0F));
    }

    /** The user's size for the element, 1 when never resized. */
    public static float scaleOf(String id) {
        HudLayout layout = LAYOUTS.get(id);
        return layout != null ? layout.scale() : SCALES.getOrDefault(id, 1.0F);
    }

    /** Resizes without moving: a placed element keeps its placement, an unplaced one its default place. */
    public static void setScale(String id, float scale) {
        float clamped = HudLayout.clampScale(scale);
        HudLayout layout = LAYOUTS.get(id);
        if (layout != null) {
            LAYOUTS.put(id, layout.withScale(clamped));
        } else if (clamped == 1.0F) {
            SCALES.remove(id);
        } else {
            SCALES.put(id, clamped);
        }
    }

    public static void set(String id, HudLayout layout) {
        LAYOUTS.put(id, layout);
        SCALES.remove(id);
    }

    /** Back to the default (1.16) placement and size. */
    public static void reset(String id) {
        LAYOUTS.remove(id);
        SCALES.remove(id);
    }

    /** Every element back to its default place, size, layer and shown state (the Text element keeps its text). */
    public static void resetAll() {
        LAYOUTS.clear();
        SCALES.clear();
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
                        if (entry.has("scale")) {
                            setScale(id, entry.get("scale").getAsFloat());
                        }
                        continue;
                    }
                    LAYOUTS.put(id, new HudLayout(
                            SigmaHudElement.Anchor.valueOf(entry.get("anchor").getAsString()),
                            entry.get("x").getAsInt(),
                            entry.get("y").getAsInt(),
                            entry.has("layer") ? entry.get("layer").getAsInt() : 0,
                            !entry.has("shown") || entry.get("shown").getAsBoolean(),
                            entry.has("scale") ? entry.get("scale").getAsFloat() : 1.0F));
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
            if (layout.scale() != 1.0F) {
                entry.addProperty("scale", layout.scale());
            }
            root.add(id, entry);
        });
        SCALES.forEach((id, scale) -> {
            JsonObject entry = new JsonObject();
            entry.addProperty("scale", scale);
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
