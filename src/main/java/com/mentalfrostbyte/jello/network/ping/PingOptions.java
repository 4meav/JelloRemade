package com.mentalfrostbyte.jello.network.ping;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;

/**
 * Orbit › Pings, kept in {@code jello/config.json} as {@code "orbitPings"} (the same pattern as {@code partyList}). The
 * key itself is a Minecraft key binding and is saved with the game's options.
 */
public final class PingOptions {
    private static final String KEY = "orbitPings";

    /** How far a ping can land, in blocks. Past render distance it lands on the Atlas map (Jello only). */
    public static final int[] REACHES = {256, 512, 1024};

    public enum Arrows {
        CROSSHAIR, EDGE, OFF
    }

    public enum Size {
        SMALL(0.8F), NORMAL(1.0F), LARGE(1.25F);

        public final float scale;

        Size(float scale) {
            this.scale = scale;
        }
    }

    private PingOptions() {
    }

    /** What {@link #read} gives when nothing is saved: only ever read, never written to. */
    private static final JsonObject NONE = new JsonObject();

    private static JsonObject read() {
        JsonObject config = Client.getInstance() == null ? null : Client.getInstance().config;
        return config == null || !config.has(KEY) || !config.get(KEY).isJsonObject() ? NONE
                : config.getAsJsonObject(KEY);
    }

    private static boolean get(String name, boolean fallback) {
        JsonObject o = read();
        try {
            return o.has(name) ? o.get(name).getAsBoolean() : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static String get(String name, String fallback) {
        JsonObject o = read();
        try {
            return o.has(name) ? o.get(name).getAsString() : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static JsonObject write() {
        JsonObject config = Client.getInstance() == null ? null : Client.getInstance().config;
        if (config == null) {
            return new JsonObject();
        }
        if (!config.has(KEY) || !config.get(KEY).isJsonObject()) {
            config.add(KEY, new JsonObject());
        }
        return config.getAsJsonObject(KEY);
    }

    /** Hold the key for the wheel. On by default. */
    public static boolean wheel() {
        return get("wheel", true);
    }

    public static void setWheel(boolean value) {
        write().addProperty("wheel", value);
    }

    /** Tap twice for Danger. On by default. */
    public static boolean doubleTap() {
        return get("doubleTap", true);
    }

    public static void setDoubleTap(boolean value) {
        write().addProperty("doubleTap", value);
    }

    /** 256, 512 (default) or 1024 blocks. */
    public static int reach() {
        JsonObject o = read();
        try {
            int value = o.has("reach") ? o.get("reach").getAsInt() : 512;
            for (int reach : REACHES) {
                if (reach == value) {
                    return reach;
                }
            }
        } catch (RuntimeException ignored) {
            // a hand-edited value: the default
        }
        return 512;
    }

    public static void setReach(int value) {
        write().addProperty("reach", value);
    }

    /** Party pings show in the world, the compass, MiniMap 2 and the Atlas. On by default. */
    public static boolean partyPings() {
        return get("partyPings", true);
    }

    public static void setPartyPings(boolean value) {
        write().addProperty("partyPings", value);
    }

    public static Arrows arrows() {
        try {
            return Arrows.valueOf(get("arrows", Arrows.CROSSHAIR.name()));
        } catch (IllegalArgumentException e) {
            return Arrows.CROSSHAIR;
        }
    }

    public static void setArrows(Arrows value) {
        write().addProperty("arrows", value.name());
    }

    public static boolean sound() {
        return get("sound", true);
    }

    public static void setSound(boolean value) {
        write().addProperty("sound", value);
    }

    /** 0 to 1; 0.6 by default. */
    public static float volume() {
        JsonObject o = read();
        try {
            return o.has("volume") ? Math.max(0.0F, Math.min(1.0F, o.get("volume").getAsFloat())) : 0.6F;
        } catch (RuntimeException e) {
            return 0.6F;
        }
    }

    public static void setVolume(float value) {
        write().addProperty("volume", Math.max(0.0F, Math.min(1.0F, value)));
    }

    /** The Okabe and Ito palette in place of the party colours. */
    public static boolean colourBlind() {
        return get("colourBlind", false);
    }

    public static void setColourBlind(boolean value) {
        write().addProperty("colourBlind", value);
    }

    public static Size size() {
        try {
            return Size.valueOf(get("size", Size.NORMAL.name()));
        } catch (IllegalArgumentException e) {
            return Size.NORMAL;
        }
    }

    public static void setSize(Size value) {
        write().addProperty("size", value.name());
    }

    /** No pulsing rings. */
    public static boolean calm() {
        return get("calm", false);
    }

    public static void setCalm(boolean value) {
        write().addProperty("calm", value);
    }

    /** The ping feed under the party list. On by default. */
    public static boolean feed() {
        return get("feed", true);
    }

    public static void setFeed(boolean value) {
        write().addProperty("feed", value);
    }

    /** For dev shots. */
    public static void reset() {
        JsonObject config = Client.getInstance() == null ? null : Client.getInstance().config;
        if (config != null) {
            config.remove(KEY);
        }
    }
}
