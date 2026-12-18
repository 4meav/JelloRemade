package com.mentalfrostbyte.jello.module.legacy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import org.jspecify.annotations.Nullable;

import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Config entries of a module that another one took in (beta 5: BossBarStack into BossBar, Scoreboard Restyle into
 * Scoreboard, Titles Restyle into Titles, LightOverlay into SpawnProofing, ChatCleaner into Chat).
 * <p>The old name is a legacy name of the module that took it in, so an entry saved only under it loads there. But a
 * profile saved before the merge has an entry under each name, and {@code ModuleManager.load} then skips the old one.
 * {@link #merge} lays an enabled old entry over the current one instead, so a profile that had, say, Scoreboard
 * Restyle on loads with Scoreboard on in its Jello style. The next save writes only the current name (a legacy name
 * resolves to a module, so its entry is not kept), so this happens once per profile.
 */
public final class LegacyEntry {
    private LegacyEntry() {
    }

    /**
     * The entry to load into a module named {@code currentName} that took in the module once called {@code legacyName}:
     * <ul>
     *   <li>{@code config} is the old module's entry (the config has none under the current name): an entry under the
     *       current name, on when the old one was, with {@code translate}'s options (none, so the defaults, when the
     *       old one was off);</li>
     *   <li>else, when the config being loaded also has an enabled entry under the old name: {@code config} turned on,
     *       with {@code translate}'s options laid over its own;</li>
     *   <li>else {@code config} unchanged.</li>
     * </ul>
     * {@code translate} turns the old entry into options of the current module (the style it stands for, and its
     * settings under their new names).
     */
    public static JsonObject merge(JsonObject config, String currentName, String legacyName, Function<JsonObject, JsonArray> translate) {
        return merge(config, currentName, legacyName, (legacy, currentOn) -> translate.apply(legacy));
    }

    /**
     * {@link #merge(JsonObject, String, String, Function)} where {@code translate} also learns whether the current
     * module's own entry was on (false when there is none): a module whose old part did less than all of it can then
     * turn its other parts off for a profile that only had the old module on.
     */
    public static JsonObject merge(JsonObject config, String currentName, String legacyName, BiFunction<JsonObject, Boolean, JsonArray> translate) {
        if (legacyName.equals(name(config))) {
            JsonObject entry = new JsonObject();
            entry.addProperty("name", currentName);
            entry.addProperty("enabled", enabled(config));
            if (config.has("allowed")) {
                entry.add("allowed", config.get("allowed"));
            }
            entry.add("options", enabled(config) ? translate.apply(config, false) : new JsonArray());
            return entry;
        }

        JsonObject legacy = sibling(legacyName);
        if (legacy == null || !enabled(legacy)) {
            return config;
        }
        JsonObject entry = config.deepCopy();
        boolean currentOn = enabled(config);
        entry.addProperty("enabled", true);
        JsonArray options = entry.get("options") instanceof JsonArray array ? array : new JsonArray();
        for (JsonElement option : translate.apply(legacy, currentOn)) {
            String optionName = name(option.getAsJsonObject());
            for (int i = options.size() - 1; i >= 0; i--) {
                if (options.get(i).isJsonObject() && optionName != null && optionName.equals(name(options.get(i).getAsJsonObject()))) {
                    options.remove(i);
                }
            }
            options.add(option);
        }
        entry.add("options", options);
        return entry;
    }

    /**
     * The entry under {@code name} in the module config being loaded: the current profile's, else (a profile without
     * modules) the client config's. Null when there is none, or outside the game (tests).
     */
    static @Nullable JsonObject sibling(String name) {
        Client client = Client.getInstance();
        ModuleManager modules = client == null ? null : client.moduleManager;
        ProfileManager profiles = modules == null ? null : modules.getConfigurationManager();
        Profile current = profiles == null ? null : profiles.getCurrentConfig();
        JsonObject config = current != null && current.moduleConfig != null && current.moduleConfig.has("mods")
                ? current.moduleConfig : client == null ? null : client.config;
        JsonElement mods = config == null ? null : config.get("mods");
        if (mods == null || !mods.isJsonArray()) {
            return null;
        }
        for (JsonElement element : mods.getAsJsonArray()) {
            if (element != null && element.isJsonObject() && name.equals(name(element.getAsJsonObject()))) {
                return element.getAsJsonObject();
            }
        }
        return null;
    }

    /** The {@code "name"} of an entry or option, or null. */
    public static @Nullable String name(JsonObject object) {
        JsonElement name = object.get("name");
        return name != null && name.isJsonPrimitive() ? name.getAsString() : null;
    }

    /** True when the entry is on: {@code "enabled"} true, or the string "true". */
    public static boolean enabled(JsonObject entry) {
        JsonElement enabled = entry.get("enabled");
        return enabled != null && enabled.isJsonPrimitive() && Boolean.parseBoolean(enabled.getAsString());
    }

    /** The saved value of option {@code name} of an entry, or null. */
    public static @Nullable JsonElement value(JsonObject entry, String name) {
        JsonElement options = entry.get("options");
        if (options == null || !options.isJsonArray()) {
            return null;
        }
        for (JsonElement option : options.getAsJsonArray()) {
            if (option != null && option.isJsonObject() && name.equals(name(option.getAsJsonObject()))) {
                return option.getAsJsonObject().get("value");
            }
        }
        return null;
    }

    /** Adds the option {@code name} = {@code value} to {@code options}; nothing when {@code value} is null. */
    public static JsonArray put(JsonArray options, String name, @Nullable JsonElement value) {
        if (value != null) {
            JsonObject option = new JsonObject();
            option.addProperty("name", name);
            option.add("value", value);
            options.add(option);
        }
        return options;
    }

    /** {@link #put} with a string value. */
    public static JsonArray put(JsonArray options, String name, String value) {
        return put(options, name, new JsonPrimitive(value));
    }

    /** Copies the old entry's option {@code from} into {@code options} as {@code to}, when it has one. */
    public static JsonArray copy(JsonObject legacy, String from, JsonArray options, String to) {
        return put(options, to, value(legacy, from));
    }
}
