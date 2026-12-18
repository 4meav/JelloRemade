package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;

/**
 * Settings › Look and path's switches that only the Jello AI screens and HUD read (the world-overlay switches are the
 * engine's {@code AiSettings}). Kept in the client config under {@code "jelloAiLook"}, written as they change; the file
 * itself is written when the client saves its data.
 */
public final class AiLookPrefs {
    public static final String KEY = "jelloAiLook";

    private static boolean loaded;
    private static boolean previewFirst = true;
    private static boolean pathCard = true;
    private static boolean toasts = true;
    private static boolean chatLines;

    private AiLookPrefs() {
    }

    /** The Go key shows the path first, and goes on the second press. Default on. */
    public static boolean previewFirst() {
        load();
        return previewFirst;
    }

    public static void setPreviewFirst(boolean on) {
        load();
        previewFirst = on;
        store();
    }

    /** The HUD card while a job runs. Default on. */
    public static boolean pathCard() {
        load();
        return pathCard;
    }

    public static void setPathCard(boolean on) {
        load();
        pathCard = on;
        store();
    }

    /** Toasts for arrived, done, safety stops and stuck. Default on. */
    public static boolean toasts() {
        load();
        return toasts;
    }

    public static void setToasts(boolean on) {
        load();
        toasts = on;
        store();
    }

    /** The same news as a chat line. Default off. */
    public static boolean chatLines() {
        load();
        return chatLines;
    }

    public static void setChatLines(boolean on) {
        load();
        chatLines = on;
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
            previewFirst = !json.has("previewFirst") || json.get("previewFirst").getAsBoolean();
            pathCard = !json.has("pathCard") || json.get("pathCard").getAsBoolean();
            toasts = !json.has("toasts") || json.get("toasts").getAsBoolean();
            chatLines = json.has("chatLines") && json.get("chatLines").getAsBoolean();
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
        json.addProperty("previewFirst", previewFirst);
        json.addProperty("pathCard", pathCard);
        json.addProperty("toasts", toasts);
        json.addProperty("chatLines", chatLines);
        client.config.add(KEY, json);
    }
}
