package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;

/**
 * Jello Settings' own client UI preferences, kept in {@code sigma5/config.json} under {@code "jelloUi"} (lane C2).
 * Only preferences no other class stores: the main-menu switch lives in {@code GuiManager} (vanillaTitleScreen), the
 * blur switches in {@code GuiManager}, the status pill switches in {@code UxStore}; the settings screen links those.
 * <p>Written into the client config as they change; the file is written by {@link Client#saveClientData()} (the
 * settings screen calls it when it closes, and the client at shutdown).
 */
public final class JelloUiPrefs {
    public static final String KEY = "jelloUi";
    /** Multiplayer sort orders, in the dropdown's order. */
    public static final String[] SORTS = {"Last Played", "Name", "Ping", "Players", "Custom order"};

    /** The sort orders as the dropdown shows them (translated), in the order of {@link #SORTS}. */
    public static String[] sortNames() {
        return new String[]{JelloText.t("screens.multiplayer.sort.lastPlayed", "Last Played"), JelloText.t("screens.multiplayer.sort.name", "Name"), JelloText.t("screens.multiplayer.sort.ping", "Ping"), JelloText.t("screens.multiplayer.sort.players", "Players"), JelloText.t("screens.multiplayer.sort.custom", "Custom order")};
    }
    public static final int SORT_CUSTOM = 4;

    private static boolean loaded;
    private static boolean customMultiplayer = true;
    private static int multiplayerSort;

    private JelloUiPrefs() {
    }

    /** The Jello Multiplayer screen replaces vanilla's server list (Jello mode only). Default on. */
    public static boolean customMultiplayer() {
        load();
        return customMultiplayer;
    }

    public static void setCustomMultiplayer(boolean on) {
        load();
        customMultiplayer = on;
        store();
    }

    /** The Jello Multiplayer screen's sort, an index into {@link #SORTS}. */
    public static int multiplayerSort() {
        load();
        return multiplayerSort;
    }

    public static void setMultiplayerSort(int sort) {
        load();
        multiplayerSort = Math.max(0, Math.min(SORTS.length - 1, sort));
        store();
    }

    private static void load() {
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
            if (json.has("customMultiplayer")) {
                customMultiplayer = json.get("customMultiplayer").getAsBoolean();
            }
            if (json.has("multiplayerSort")) {
                multiplayerSort = Math.max(0, Math.min(SORTS.length - 1, json.get("multiplayerSort").getAsInt()));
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
        json.addProperty("customMultiplayer", customMultiplayer);
        json.addProperty("multiplayerSort", multiplayerSort);
        client.config.add(KEY, json);
    }
}
