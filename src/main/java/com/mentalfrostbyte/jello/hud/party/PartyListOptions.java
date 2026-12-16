package com.mentalfrostbyte.jello.hud.party;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;

/**
 * The party list's options card, kept in {@code sigma5/config.json} as {@code "partyList"}: Size, Order, Direction arrows,
 * Distances, Away and offline members, and Party on the compass.
 */
public final class PartyListOptions {
    private static final String KEY = "partyList";

    private PartyListOptions() {
    }

    private static boolean get(String name, boolean fallback) {
        JsonObject config = Client.getInstance().config;
        JsonObject o = config == null || !config.has(KEY) || !config.get(KEY).isJsonObject() ? null
                : config.getAsJsonObject(KEY);
        return o == null || !o.has(name) ? fallback : o.get(name).getAsBoolean();
    }

    private static void set(String name, boolean value) {
        JsonObject config = Client.getInstance().config;
        if (config == null) {
            return;
        }

        if (!config.has(KEY) || !config.get(KEY).isJsonObject()) {
            config.add(KEY, new JsonObject());
        }

        config.getAsJsonObject(KEY).addProperty(name, value);
    }

    /** Compact: one line a member, no header. Expanded is the default. */
    public static boolean compact() {
        return get("compact", false);
    }

    public static void setCompact(boolean value) {
        set("compact", value);
    }

    /** Nearest first (the default), else the party's own order. */
    public static boolean nearestFirst() {
        return get("nearestFirst", true);
    }

    public static void setNearestFirst(boolean value) {
        set("nearestFirst", value);
    }

    public static boolean arrows() {
        return get("arrows", true);
    }

    public static void setArrows(boolean value) {
        set("arrows", value);
    }

    public static boolean distances() {
        return get("distances", true);
    }

    public static void setDistances(boolean value) {
        set("distances", value);
    }

    public static boolean awayAndOffline() {
        return get("awayAndOffline", true);
    }

    public static void setAwayAndOffline(boolean value) {
        set("awayAndOffline", value);
    }

    /** Party heads on the compass strip as well, while the list is shown. Off by default. */
    public static boolean compass() {
        return get("compass", false);
    }

    public static void setCompass(boolean value) {
        set("compass", value);
    }

    /** For dev shots. */
    public static void reset() {
        JsonObject config = Client.getInstance().config;
        if (config != null) {
            config.remove(KEY);
        }
    }
}
