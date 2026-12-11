package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import team.sdhq.eventBus.EventBus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Owns the module instances of the current {@link ClientMode}, their event-bus registration, and the module part of
 * the config ({@code "mods"}) and keybinds.
 * <p>
 * Module state lives in {@code "mods"}: {@code [{"name", "enabled", "allowed", "options": [...], "sub-options": {...}}]},
 * matched by exact display name. The same shape is used by {@code sigma5/config.json} and by profile files.
 */
public class ModuleManager {
    private final Map<Class<? extends Module>, Module> moduleMap = new LinkedHashMap<>();
    private final Map<String, Module> modulesByName = new LinkedHashMap<>();
    private final List<Module> modules = new ArrayList<>();
    private KeyManager keyManager = new KeyManager(false);

    /**
     * Unregisters every module (and every mode of a {@link ModuleWithModuleSettings}) from the event bus and forgets
     * them. Safe to call before {@link #register(ClientMode)} again, for a mode switch.
     */
    public void reset() {
        for (Module module : this.modules) {
            unregisterFromBus(module);
        }

        this.modules.clear();
        this.moduleMap.clear();
        this.modulesByName.clear();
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

    /** The module with this exact display name, or null. */
    public Module getModuleByName(String name) {
        return this.modulesByName.get(name);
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
        for (Module module : this.moduleMap.values()) {
            module.resetModuleState();
        }

        JsonElement mods = json == null ? null : json.get("mods");
        if (mods != null && mods.isJsonArray()) {
            for (JsonElement element : mods.getAsJsonArray()) {
                if (element == null || !element.isJsonObject()) {
                    continue;
                }

                JsonObject moduleObject = element.getAsJsonObject();
                JsonElement name = moduleObject.get("name");
                Module module = name != null && name.isJsonPrimitive() ? this.modulesByName.get(name.getAsString()) : null;
                if (module == null) {
                    continue;
                }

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

        obj.add("mods", array);
        return obj;
    }

    /**
     * Loads module state and keybinds from the client config at startup: the {@code "mods"} array, then
     * {@code "keybinds"}. With {@code freshConfig}, Right Shift opens the Click GUI.
     */
    public void loadProfileFromJSON(JsonObject json, boolean freshConfig) {
        this.keyManager = new KeyManager(freshConfig);

        // TODO(merge): with F3's ProfileManager on main, load the active profile here like the old client
        // ("profile" key, forced to "Classic" in CLASSIC mode); the profile's modConfig then overrides "mods".
        this.load(json);
        this.keyManager.load(json, this::getModuleByName);
    }

    /**
     * Saves module state and keybinds into the client config (was {@code method14660}).
     */
    public void saveAll(JsonObject json) {
        this.writeModules(json);
        this.keyManager.getKeybindsJSONObject(json);
        // TODO(merge): also save the current profile through F3's ProfileManager (write only that profile; the old
        // client deleted every profile first).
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
