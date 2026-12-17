package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import team.sdhq.eventBus.EventBus;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Owns the module instances of the current {@link ClientMode}, their event-bus registration, and the module part of
 * the config ({@code "mods"}) and keybinds.
 * <p>
 * Module state lives in {@code "mods"}: {@code [{"name", "enabled", "allowed", "options": [...], "sub-options": {...}}]},
 * matched by exact display name. The same shape is used by {@code sigma5/config.json} and by profile files
 * ({@code sigma5/profiles/*.profile}, {@link ProfileManager}); the current profile wins, as in the old client.
 */
public class ModuleManager {
    public static final String DEFAULT_PROFILE = "Default";
    public static final String CLASSIC_PROFILE = "Classic";

    private final Map<Class<? extends Module>, Module> moduleMap = new LinkedHashMap<>();
    private final Map<String, Module> modulesByName = new LinkedHashMap<>();
    /** Old names of renamed modules ({@link Module#getLegacyNames()}); a current name always wins. */
    private final Map<String, Module> modulesByLegacyName = new LinkedHashMap<>();
    private final List<Module> modules = new ArrayList<>();
    private KeyManager keyManager = new KeyManager(false);
    private final Supplier<ProfileManager> profileFactory;
    private ProfileManager profile;

    public ModuleManager() {
        this(ProfileManager::new);
    }

    /** For tests: profiles come from {@code profileFactory} instead of {@code sigma5/profiles}. */
    ModuleManager(Supplier<ProfileManager> profileFactory) {
        this.profileFactory = profileFactory;
    }

    /**
     * Turns every module off ({@link #retire}), unregisters it (and every mode of a {@link ModuleWithModuleSettings})
     * from the event bus and forgets them. Safe to call before {@link #register(ClientMode)} again, for a mode switch:
     * the old instances stop drawing and ticking, and the new list's {@link ModuleRegistry#create} drops the HUD
     * elements of modules the new mode lacks.
     */
    public void reset() {
        for (Module module : this.modules) {
            retire(module);
            unregisterFromBus(module);
        }

        this.modules.clear();
        this.moduleMap.clear();
        this.modulesByName.clear();
        this.modulesByLegacyName.clear();
    }

    /**
     * Creates the modules for {@code clientMode} from {@link ModuleRegistry#create(ClientMode)} and sorts them by name.
     * A second instance of an already registered class is ignored (the old client registered GamePlay twice). Modules
     * go on the event bus when they are enabled ({@link #load(JsonObject)} or a toggle), not here.
     */
    public void register(ClientMode clientMode) {
        this.registerModules(ModuleRegistry.create(clientMode));
    }

    /** {@link #register(ClientMode)} with an explicit module list (tests). */
    void registerModules(List<Module> modules) {
        this.reset();

        List<Module> created = new ArrayList<>();
        for (Module module : modules) {
            if (module != null && created.stream().noneMatch(other -> other.getClass() == module.getClass())) {
                created.add(module);
            }
        }

        created.sort(Comparator.comparing(Module::getFormattedName));
        for (Module module : created) {
            if (this.modulesByName.containsKey(module.getName())) {
                Client.logger.warn("Two modules are named {}: {} and {}; config entries match the first",
                        module.getName(), this.modulesByName.get(module.getName()).getClass().getName(), module.getClass().getName());
            } else {
                this.modulesByName.put(module.getName(), module);
            }

            this.moduleMap.put(module.getClass(), module);
            this.modules.add(module);
        }

        for (Module module : this.modules) {
            for (String legacyName : module.getLegacyNames()) {
                if (this.modulesByName.containsKey(legacyName)) {
                    Client.logger.warn("Ignoring legacy name {} of {}: a current module has that name", legacyName, module.getName());
                } else if (this.modulesByLegacyName.putIfAbsent(legacyName, module) != null) {
                    Client.logger.warn("Ignoring legacy name {} of {}: {} already claims it",
                            legacyName, module.getName(), this.modulesByLegacyName.get(legacyName).getName());
                }
            }
        }
    }

    public Map<Class<? extends Module>, Module> getModuleMap() {
        return this.moduleMap;
    }

    /** The modules, sorted by name. */
    public List<Module> getModules() {
        return Collections.unmodifiableList(this.modules);
    }

    public KeyManager getKeyManager() {
        return this.keyManager;
    }

    @SuppressWarnings("unchecked")
    public <T extends Module> T getModuleByClass(Class<T> module) {
        return (T) this.moduleMap.get(module);
    }

    /** The module with this exact display name, else the one that had it as a legacy name, else null. */
    public Module getModuleByName(String name) {
        Module module = this.modulesByName.get(name);
        return module != null ? module : this.modulesByLegacyName.get(name);
    }

    public List<Module> getModulesByCategory(ModuleCategory category) {
        List<Module> moduleList = new ArrayList<>();

        for (Module module : this.moduleMap.values()) {
            if (module.getCategoryBasedOnMode().equals(category)) {
                moduleList.add(module);
            }
        }

        return moduleList;
    }

    /**
     * Resets every module to defaults, then applies the {@code "mods"} array of {@code json} (a profile's
     * {@code modConfig} or {@code config.json}), then puts exactly the enabled modules (and their active modes) on
     * the event bus and calls {@link Module#initialize()}.
     */
    public JsonObject load(JsonObject json) {
        // Quiet: each module's setting observers run once, after its entry is applied (CR-C2-2).
        for (Module module : this.moduleMap.values()) {
            module.resetModuleState(false);
        }

        JsonElement mods = json == null ? null : json.get("mods");
        if (mods != null && mods.isJsonArray()) {
            Set<String> currentNames = new HashSet<>();
            for (JsonElement element : mods.getAsJsonArray()) {
                String name = entryName(element);
                if (name != null && this.modulesByName.containsKey(name)) {
                    currentNames.add(name);
                }
            }

            for (JsonElement element : mods.getAsJsonArray()) {
                String name = entryName(element);
                Module module = name != null ? this.getModuleByName(name) : null;
                // An entry under an old name is skipped when the same array also has one under the current name.
                if (module == null || !name.equals(module.getName()) && currentNames.contains(module.getName())) {
                    continue;
                }

                JsonObject moduleObject = element.getAsJsonObject();

                try {
                    module.initialize(moduleObject);
                } catch (RuntimeException exception) {
                    Client.logger.warn("Could not initialize mod {} from config. Its settings were reset.", module.getName(), exception);
                    module.resetModuleState();
                }
            }
        } else {
            Client.logger.warn("Mods array does not exist in config. Assuming a blank profile...");
        }

        for (Module module : this.moduleMap.values()) {
            // Modules without an entry (or whose entry skipped Module.initialize) keep their defaults: notify them too.
            if (!module.areSettingObserversNotified()) {
                module.notifySettingObservers();
            }

            if (module.isEnabled()) {
                EventBus.register(module);
                if (module instanceof ModuleWithModuleSettings withModes && withModes.parentModule != null) {
                    EventBus.register(withModes.parentModule);
                }
            } else {
                unregisterFromBus(module);
            }

            module.initialize();
        }

        return json;
    }

    /**
     * Writes the {@code "mods"} array (every module's state and settings) into {@code obj}.
     */
    public JsonObject writeModules(JsonObject obj) {
        JsonArray array = new JsonArray();

        for (Module module : this.moduleMap.values()) {
            array.add(module.buildUpModuleData(new JsonObject()));
        }

        // Entries for modules this mode does not have are kept: Jello Legit registers a subset of Jello's modules
        // and saves into the same config and profiles, which must not wipe the full client's settings.
        JsonElement previous = obj.get("mods");
        if (previous != null && previous.isJsonArray()) {
            for (JsonElement element : previous.getAsJsonArray()) {
                String name = entryName(element);
                if (name != null && this.getModuleByName(name) == null) {
                    array.add(element.deepCopy());
                }
            }
        }

        obj.add("mods", array);
        return obj;
    }

    /**
     * A "modules only" profile load: every module's current entry (settings as they are now) with {@code "enabled"}
     * taken from {@code profileConfig}'s entry for that module (matched by name, then legacy name). A module the
     * profile has no entry for is turned off.
     */
    public JsonObject withEnabledFrom(JsonObject profileConfig) {
        Map<Module, Boolean> enabled = new HashMap<>();
        JsonElement mods = profileConfig == null ? null : profileConfig.get("mods");
        if (mods != null && mods.isJsonArray()) {
            for (JsonElement element : mods.getAsJsonArray()) {
                String name = entryName(element);
                Module module = name != null ? this.getModuleByName(name) : null;
                JsonElement value = module != null ? element.getAsJsonObject().get("enabled") : null;
                // An entry under the current name wins over one under a legacy name.
                if (module != null && (name.equals(module.getName()) || !enabled.containsKey(module))) {
                    enabled.put(module, value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean() && value.getAsBoolean());
                }
            }
        }

        JsonObject merged = new JsonObject();
        JsonArray array = new JsonArray();
        for (Module module : this.moduleMap.values()) {
            JsonObject entry = module.buildUpModuleData(new JsonObject());
            entry.addProperty("enabled", enabled.getOrDefault(module, false));
            array.add(entry);
        }
        merged.add("mods", array);
        return merged;
    }

    /** {@link #writeModules} into a new object that keeps {@code previous}'s entries for modules this mode lacks. */
    public JsonObject writeModulesOver(JsonObject previous) {
        JsonObject obj = new JsonObject();
        if (previous != null && previous.has("mods")) {
            obj.add("mods", previous.get("mods"));
        }
        return this.writeModules(obj);
    }

    /**
     * Loads module state and keybinds at startup, like the old client: the profile named by the config's
     * {@code "profile"} key ({@code "Classic"} in Classic mode) supplies the modules. A profile without a
     * {@code "mods"} array (a new or unreadable one) falls back to the config's own {@code "mods"}. Keybinds come from
     * the config. With {@code freshConfig}, Right Shift opens the Click GUI.
     */
    public void loadProfileFromJSON(JsonObject json, boolean freshConfig) {
        this.keyManager = new KeyManager(freshConfig);

        String profileName = Client.getInstance().clientMode == ClientMode.CLASSIC ? CLASSIC_PROFILE : readProfileName(json);
        JsonObject modules = json;
        try {
            this.profile = this.profileFactory.get();
            this.profile.loadProfile(profileName);
            Profile current = this.profile.getCurrentConfig();
            if (current != null && current.moduleConfig != null && current.moduleConfig.has("mods")) {
                modules = current.moduleConfig;
            }
        } catch (IOException | RuntimeException exception) {
            Client.logger.warn("Could not load profiles!", exception);
        }

        this.load(modules);
        this.keyManager.load(json, this::getModuleByName);
    }

    /**
     * Saves module state into the current profile (written through {@link ProfileManager}, which no longer deletes
     * every profile first) and into the config, plus the {@code "profile"} name and keybinds (was
     * {@code method14660}).
     */
    public void saveAll(JsonObject json) {
        this.writeModules(json);

        ProfileManager profiles = this.profile;
        Profile current = profiles != null ? profiles.getCurrentConfig() : null;
        if (current != null) {
            json.addProperty("profile", current.profileName);
            current.moduleConfig = this.writeModulesOver(current.moduleConfig);
            try {
                profiles.saveAndReplaceConfigs();
            } catch (IOException | RuntimeException exception) {
                Client.logger.warn("Unable to save mod profiles...", exception);
            }
        }

        JsonElement previousBinds = json.get("keybinds");
        this.keyManager.getKeybindsJSONObject(json);
        this.keepForeignModuleBinds(previousBinds, json.getAsJsonArray("keybinds"));
    }

    /**
     * Keeps binds of modules this mode does not have (Jello's KillAura while in Jello Legit), so switching flavours
     * does not drop them, unless their key is now bound to something else.
     */
    private void keepForeignModuleBinds(JsonElement previous, JsonArray keybinds) {
        if (previous == null || !previous.isJsonArray() || keybinds == null) {
            return;
        }

        Set<String> usedKeys = new HashSet<>();
        for (JsonElement element : keybinds) {
            if (element.isJsonObject() && element.getAsJsonObject().has("keyName")) {
                usedKeys.add(element.getAsJsonObject().get("keyName").getAsString());
            }
        }

        for (JsonElement element : previous.getAsJsonArray()) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject bind = element.getAsJsonObject();
            JsonElement type = bind.get("type");
            JsonElement target = bind.get("target");
            JsonElement key = bind.get("keyName");
            if (type != null && "mod".equals(type.getAsString()) && target != null && key != null
                    && this.getModuleByName(target.getAsString()) == null && usedKeys.add(key.getAsString())) {
                keybinds.add(bind.deepCopy());
            }
        }
    }

    /** The profile manager; null until {@link #loadProfileFromJSON(JsonObject, boolean)}. */
    public ProfileManager getConfigurationManager() {
        return this.profile;
    }

    private static String entryName(JsonElement element) {
        if (element == null || !element.isJsonObject()) {
            return null;
        }
        JsonElement name = element.getAsJsonObject().get("name");
        return name != null && name.isJsonPrimitive() ? name.getAsString() : null;
    }

    private static String readProfileName(JsonObject json) {
        JsonElement name = json == null ? null : json.get("profile");
        if (name != null && name.isJsonPrimitive() && !name.getAsString().isBlank()) {
            return name.getAsString();
        }
        return DEFAULT_PROFILE;
    }

    /**
     * Turns off a module that is being dropped (a mode switch or rebuild), with its {@code onDisable} but no toggle
     * sound: modes first, so the parent's {@code onDisable} finds them off. Whatever still holds the old instance (a HUD
     * element, a Fabric callback, a static field) now sees {@code isEnabled()} false. Nothing is saved: the config keeps
     * the module as it was.
     */
    private static void retire(Module module) {
        if (module instanceof ModuleWithModuleSettings withModes) {
            for (Module mode : withModes.moduleArray) {
                turnOff(mode);
            }
        }
        turnOff(module);
    }

    private static void turnOff(Module module) {
        try {
            module.setState(false);
        } catch (RuntimeException exception) {
            // setState clears the flag before onDisable runs, so the module is off even when onDisable throws (no world).
            Client.logger.warn("{} threw while turning off for a mode switch: {}", module.getName(), exception.toString());
        }
    }

    private static void unregisterFromBus(Module module) {
        EventBus.unregister(module);
        if (module instanceof ModuleWithModuleSettings withModes) {
            for (Module mode : withModes.moduleArray) {
                EventBus.unregister(mode);
            }
        }
    }
}
