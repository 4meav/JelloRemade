package com.mentalfrostbyte.jello.plugin;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.config.ConfigIO;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * {@code sigma5/plugins-state.json}: what each plugin is doing, for the launcher (which reads it without running Jello
 * code). Written after discovery and whenever a plugin starts, stops or fails; not rewritten when the game closes, so
 * after a session it says how that session left each plugin ("Failed last time").
 * <p>
 * Shape: {@code {"pluginApi": 1, "plugins": {"<id>": {"state": "running"|"off"|"failed"|"incompatible", "error":
 * "<one line>"}}}}, with {@code "error"} only for failed and incompatible plugins. The launcher builds against this
 * shape: keep it stable.
 */
final class PluginStateFile {
    static final String FILE_NAME = "plugins-state.json";
    private static final int MAX_ERROR = 300;

    record Entry(String id, String state, String error) {
    }

    private static Path lastFile;
    private static String lastText;

    private PluginStateFile() {
    }

    /** The launcher's name for a plugin's state: only failed and incompatible are told apart from running and off. */
    static String stateName(LoadedPlugin.State state, boolean running) {
        return switch (state) {
            case FAILED -> "failed";
            case INCOMPATIBLE -> "incompatible";
            default -> running ? "running" : "off";
        };
    }

    /** "IllegalStateException: boom (while starting)", on one line and at most 300 characters. */
    static String errorLine(Throwable error, String phase) {
        String message = error.getMessage();
        String text = error.getClass().getSimpleName() + (message == null || message.isBlank() ? "" : ": " + message);
        if (phase != null && !phase.isBlank()) {
            text += " (while " + phase + ")";
        }
        return oneLine(text);
    }

    static String oneLine(String text) {
        String line = text.replaceAll("\\s+", " ").strip();
        return line.length() <= MAX_ERROR ? line : line.substring(0, MAX_ERROR - 1) + "…";
    }

    static JsonObject toJson(int pluginApi, List<Entry> entries) {
        JsonObject plugins = new JsonObject();
        for (Entry entry : entries) {
            JsonObject own = new JsonObject();
            own.addProperty("state", entry.state());
            if (entry.error() != null && ("failed".equals(entry.state()) || "incompatible".equals(entry.state()))) {
                own.addProperty("error", oneLine(entry.error()));
            }
            plugins.add(entry.id(), own);
        }
        JsonObject root = new JsonObject();
        root.addProperty("pluginApi", pluginApi);
        root.add("plugins", plugins);
        return root;
    }

    /**
     * Writes {@code json} to {@code file} through a temp file and a rename; skips it when nothing changed. True when it
     * wrote.
     */
    static synchronized boolean write(Path file, JsonObject json) throws IOException {
        String text = json.toString();
        if (file.equals(lastFile) && text.equals(lastText)) {
            return false;
        }
        ConfigIO.write(file, json);
        lastFile = file;
        lastText = text;
        return true;
    }
}
