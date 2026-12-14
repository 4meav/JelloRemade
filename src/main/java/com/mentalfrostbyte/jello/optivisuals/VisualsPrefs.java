package com.mentalfrostbyte.jello.optivisuals;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;

/**
 * The Visuals page's options (lane M3), kept in {@code sigma5/config.json} under {@code "visuals"}. Every option starts
 * as vanilla has it: the OptiFine-style extras off, every animation on.
 * <p>The values the chunk builder reads (Natural textures, Better grass, Clear water, Dynamic lights) are volatile,
 * since meshes are built on worker threads. Changing one of those rebuilds the loaded chunks.
 * <p>The options of the bundled mods (Continuity, ETF, Nuit) live in those mods' own config files; this only remembers
 * which of them already had their features turned off once, as vanilla has them ({@link VisualsMods}).
 */
public final class VisualsPrefs {
    public static final String KEY = "visuals";

    public static final int OFF = 0;
    public static final int FAST = 1;
    public static final int FANCY = 2;

    // Animated textures, one bit each, in the page's chip order.
    public static final int ANIM_WATER = 1;
    public static final int ANIM_LAVA = 1 << 1;
    public static final int ANIM_FIRE = 1 << 2;
    public static final int ANIM_PORTAL = 1 << 3;
    public static final int ANIM_REDSTONE = 1 << 4;
    public static final int ANIM_EXPLOSIONS = 1 << 5;
    public static final int ANIM_PARTICLES = 1 << 6;
    public static final int ANIM_SPAWNERS = 1 << 7;
    public static final int ANIM_ALL = (1 << 8) - 1;

    private static boolean loaded;

    static volatile boolean naturalTextures;
    static volatile int betterGrass = OFF;
    static volatile boolean clearWater;
    static volatile int dynamicLights = OFF;
    static volatile int animations = ANIM_ALL;
    /** Bundled mods whose features were turned off once, on the first start with them. */
    private static final Set<String> modDefaults = new LinkedHashSet<>();

    private VisualsPrefs() {
    }

    public static boolean naturalTextures() {
        load();
        return naturalTextures;
    }

    public static void setNaturalTextures(boolean on) {
        load();
        if (naturalTextures != on) {
            naturalTextures = on;
            store();
            rebuildChunks();
        }
    }

    /** {@link #OFF}, {@link #FAST} (every side) or {@link #FANCY} (sides that continue a slope). */
    public static int betterGrass() {
        load();
        return betterGrass;
    }

    public static void setBetterGrass(int mode) {
        load();
        mode = clampMode(mode);
        if (betterGrass != mode) {
            betterGrass = mode;
            store();
            rebuildChunks();
        }
    }

    public static boolean clearWater() {
        load();
        return clearWater;
    }

    public static void setClearWater(boolean on) {
        load();
        if (clearWater != on) {
            clearWater = on;
            store();
            rebuildChunks();
        }
    }

    /** {@link #OFF}, {@link #FAST} (lit blocks refresh every 500 ms) or {@link #FANCY} (every tick). */
    public static int dynamicLights() {
        load();
        return dynamicLights;
    }

    public static void setDynamicLights(int mode) {
        load();
        mode = clampMode(mode);
        if (dynamicLights != mode) {
            dynamicLights = mode;
            store();
            DynamicLights.modeChanged();
        }
    }

    public static boolean animated(int bit) {
        load();
        return (animations & bit) != 0;
    }

    public static void setAnimated(int bit, boolean on) {
        load();
        int next = on ? animations | bit : animations & ~bit;
        if (next != animations) {
            animations = next;
            store();
        }
    }

    /** Reads the config the first time an option is asked for; until the client has loaded it, the defaults hold. */
    static void load() {
        if (loaded) {
            return;
        }
        Client client = Client.getInstance();
        if (client == null || client.config == null) {
            return;
        }
        loaded = true;
        JsonElement element = client.config.get(KEY);
        if (element == null || !element.isJsonObject()) {
            return;
        }
        JsonObject json = element.getAsJsonObject();
        try {
            if (json.has("naturalTextures")) {
                naturalTextures = json.get("naturalTextures").getAsBoolean();
            }
            if (json.has("betterGrass")) {
                betterGrass = clampMode(json.get("betterGrass").getAsInt());
            }
            if (json.has("clearWater")) {
                clearWater = json.get("clearWater").getAsBoolean();
            }
            if (json.has("dynamicLights")) {
                dynamicLights = clampMode(json.get("dynamicLights").getAsInt());
            }
            if (json.has("animations")) {
                animations = json.get("animations").getAsInt() & ANIM_ALL;
            }
            if (json.has("modDefaults")) {
                for (JsonElement id : json.getAsJsonArray("modDefaults")) {
                    modDefaults.add(id.getAsString());
                }
            }
        } catch (RuntimeException ignored) {
            // A hand-edited value of the wrong type: keep the defaults.
        }
    }

    private static void store() {
        Client client = Client.getInstance();
        if (client == null || client.config == null) {
            return;
        }
        JsonObject json = new JsonObject();
        json.addProperty("naturalTextures", naturalTextures);
        json.addProperty("betterGrass", betterGrass);
        json.addProperty("clearWater", clearWater);
        json.addProperty("dynamicLights", dynamicLights);
        json.addProperty("animations", animations);
        JsonArray ids = new JsonArray();
        modDefaults.forEach(ids::add);
        json.add("modDefaults", ids);
        client.config.add(KEY, json);
    }

    /** True once the config is read (the bundled mods' defaults wait for it). */
    static boolean loaded() {
        load();
        return loaded;
    }

    /** Whether a bundled mod's features were already turned off once. */
    static boolean modDefaultsDone(String modId) {
        load();
        return modDefaults.contains(modId);
    }

    static void markModDefaultsDone(String modId) {
        if (modDefaults.add(modId)) {
            store();
        }
    }

    private static int clampMode(int mode) {
        return Math.max(OFF, Math.min(FANCY, mode));
    }

    /** The meshes keep the old look until rebuilt: rebuilds every loaded section. */
    static void rebuildChunks() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.level != null && mc.levelExtractor != null) {
            mc.levelExtractor.allChanged();
        }
    }
}
