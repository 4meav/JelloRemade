package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.module.Module;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * What a pasted code would add, worked out before anything changes: the profile's name (made unique), what is in the
 * code, what it turns on, and which modules are skipped and why. Skipped: a module this mode does not have (Jello
 * modules in Jello Legit, or one this version does not know), and in Jello Legit a module the current server's rules
 * lock. {@link #moduleConfig} builds the new profile's config; the code is always added as a new profile, never over
 * one, and never loaded by this.
 */
public final class ConfigCodeImport {
    private ConfigCodeImport() {
    }

    public enum Reason {
        /** A Jello module, read in Jello Legit. */
        NOT_IN_MODE,
        /** A module this version does not have. */
        NOT_IN_VERSION,
        /** Locked by the current server's rules (Jello Legit). */
        LOCKED
    }

    /** A skipped module; {@code server} names the server for {@link Reason#LOCKED}. */
    public record Skip(String module, Reason reason, @Nullable String server) {
    }

    /**
     * {@code modules}, {@code settings} and {@code keybinds} count what the code holds; {@code kept} are the modules
     * that will be imported, {@code binds} their keybinds, {@code leftOut} the settings that will not be.
     */
    public record Preview(ConfigCode.Payload code, ConfigCode.Mode current, String name, boolean renamed, int modules, int settings,
                          int keybinds, List<String> turnsOn, List<Skip> skipped, int leftOut, Map<Module, ConfigCode.ModuleState> kept,
                          Map<Module, String> binds) {
        public Preview {
            turnsOn = List.copyOf(turnsOn);
            skipped = List.copyOf(skipped);
            kept = Collections.unmodifiableMap(new LinkedHashMap<>(kept));
            binds = Collections.unmodifiableMap(new LinkedHashMap<>(binds));
        }

        /** True when the code has modules and none of them can be imported here. */
        public boolean nothingWorks() {
            return this.modules > 0 && this.kept.isEmpty();
        }

        /** True when every skipped module is skipped only for this mode. */
        public boolean onlyModeSkips() {
            return this.skipped.stream().allMatch(skip -> skip.reason() == Reason.NOT_IN_MODE);
        }

        /** The new profile's {@code modConfig}: a {@code "mods"} array with an entry per kept module. */
        public JsonObject moduleConfig(boolean useKeybinds) {
            JsonArray mods = new JsonArray();
            this.kept.forEach((module, state) -> mods.add(ConfigCodeValues.importModule(module, state, useKeybinds).entry()));
            JsonObject config = new JsonObject();
            config.add("mods", mods);
            return config;
        }
    }

    /**
     * @param byName    the current mode's module by name (or old name), null when it has none
     * @param lockedOn  the name of the server whose rules lock a module, null when nothing locks it
     * @param nameTaken whether a profile name is in use (any case)
     */
    public static Preview preview(ConfigCode.Payload code, ConfigCode.Mode current, Function<String, @Nullable Module> byName,
                                  Function<Module, @Nullable String> lockedOn, Predicate<String> nameTaken) {
        List<String> turnsOn = new ArrayList<>();
        List<Skip> skipped = new ArrayList<>();
        Map<Module, ConfigCode.ModuleState> kept = new LinkedHashMap<>();
        int settings = 0;
        int leftOut = 0;
        for (Map.Entry<String, ConfigCode.ModuleState> entry : code.modules().entrySet()) {
            ConfigCode.ModuleState state = entry.getValue();
            settings += state.settingCount();
            Module module = byName.apply(entry.getKey());
            if (module == null || kept.containsKey(module)) {
                Reason reason = current == ConfigCode.Mode.LEGIT && code.mode() == ConfigCode.Mode.JELLO ? Reason.NOT_IN_MODE : Reason.NOT_IN_VERSION;
                skipped.add(new Skip(entry.getKey(), module == null ? reason : Reason.NOT_IN_VERSION, null));
                continue;
            }
            String server = current == ConfigCode.Mode.LEGIT ? lockedOn.apply(module) : null;
            if (server != null) {
                skipped.add(new Skip(module.getName(), Reason.LOCKED, server));
                continue;
            }
            kept.put(module, state);
            leftOut += ConfigCodeValues.importModule(module, state, true).leftOut();
            if (state.on()) {
                turnsOn.add(module.getName());
            }
        }

        Map<Module, String> binds = new LinkedHashMap<>();
        code.keybinds().forEach((name, key) -> {
            Module module = byName.apply(name);
            if (module != null && (kept.containsKey(module) || !code.modules().containsKey(name) && lockedOn.apply(module) == null)) {
                binds.put(module, key);
            }
        });

        String name = uniqueName(code.name(), nameTaken);
        return new Preview(code, current, name, !name.equals(code.name()), code.modules().size(), settings, code.keybinds().size(),
                turnsOn, skipped, leftOut, kept, binds);
    }

    /** {@code name}, or "name 2", "name 3", ... when it is taken; the base is shortened so it stays within 32 characters. */
    public static String uniqueName(String name, Predicate<String> nameTaken) {
        if (!nameTaken.test(name)) {
            return name;
        }
        for (int n = 2; n < 1000; n++) {
            String suffix = " " + n;
            String base = name;
            int room = ConfigCode.MAX_NAME - suffix.length();
            if (base.codePointCount(0, base.length()) > room) {
                base = base.substring(0, base.offsetByCodePoints(0, room)).trim();
            }
            if (!nameTaken.test(base + suffix)) {
                return base + suffix;
            }
        }
        return ConfigCode.DEFAULT_NAME + " " + System.currentTimeMillis();
    }
}
