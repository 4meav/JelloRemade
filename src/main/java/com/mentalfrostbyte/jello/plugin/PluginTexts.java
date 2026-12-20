package com.mentalfrostbyte.jello.plugin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.i18n.JelloLanguage;
import com.mentalfrostbyte.jello.i18n.JelloText;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** A plugin's translations, {@code assets/<plugin id>/i18n/<tag>.json} in its jar, each read once when first needed. */
final class PluginTexts {
    private final String pluginId;
    /** A file in the plugin's jar, by its path. */
    private final Function<String, Optional<Path>> files;
    private final Map<JelloLanguage, Map<String, String>> tables = new ConcurrentHashMap<>();

    PluginTexts(String pluginId, Function<String, Optional<Path>> files) {
        this.pluginId = pluginId;
        this.files = files;
    }

    String text(JelloLanguage language, String key, String english, Object... args) {
        String text = language == JelloLanguage.ENGLISH ? null : this.tables.computeIfAbsent(language, this::read).get(key);
        return JelloText.format(text != null ? text : english, args);
    }

    private Map<String, String> read(JelloLanguage language) {
        String name = "assets/" + this.pluginId + "/i18n/" + language.tag() + ".json";
        Map<String, String> table = new ConcurrentHashMap<>();
        Optional<Path> file = this.files.apply(name);
        if (file.isEmpty()) {
            return table;
        }
        try (InputStream in = Files.newInputStream(file.get())) {
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
                if (entry.getValue().isJsonPrimitive()) {
                    table.put(entry.getKey(), entry.getValue().getAsString());
                }
            }
        } catch (IOException | RuntimeException exception) {
            PluginManager.LOGGER.warn("Plugin {}: could not read {}", this.pluginId, name, exception);
        }
        return table;
    }
}
