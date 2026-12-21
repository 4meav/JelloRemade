package com.mentalfrostbyte.jello.module;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.SubOptionSetting2;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import team.sdhq.eventBus.EventBus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import com.mentalfrostbyte.compat.SoundCompat;

/**
 * Base class of every Sigma module. Settings are registered in the constructor with {@link #registerSetting} and read
 * back by exact name. {@code @EventTarget} handlers are on the event bus only while the module is enabled.
 */
public class Module {
    public static Minecraft mc = Minecraft.getInstance();
    private static final Set<String> WARNED_SETTINGS = ConcurrentHashMap.newKeySet();
    /** Names this instance looked up and did not have; see {@link #getSettingValueBySettingName}. */
    private volatile Set<String> missingSettings;

    public String name;
    public String descriptor;
    public ModuleCategory category;
    public boolean enabled;
    public boolean allowed;
    private boolean availableOnClassic = true;
    private Module someMod = null;

    public Map<String, Setting> settingMap = new LinkedHashMap<>();
    private final List<String> legacyNames = new ArrayList<>();
    private final Map<String, String> legacySettingNames = new LinkedHashMap<>();
    private int randomAssOffset = 0;
    /** False from a quiet reset ({@link #resetModuleState(boolean)}) until the setting observers ran again. */
    private boolean settingObserversNotified = true;

    public Module(ModuleCategory category, String name, String description) {
        this.category = category;
        this.name = name;
        this.descriptor = description;
        this.allowed = true;
    }

    public void registerSetting(Setting setting) {
        if (!this.settingMap.containsKey(setting.getName())) {
            this.settingMap.put(setting.getName(), setting);
        } else {
            throw new IllegalArgumentException("Attempted to add an option with the same name: " + this.name + "." + setting.getName());
        }
    }

    public void registerSetting(Setting... settings) {
        for (Setting setting : settings) {
            this.registerSetting(setting);
        }
    }

    /**
     * The current value of the named setting, or null (with a one-time warning) if this module has no such setting.
     */
    public Object getSettingValueBySettingName(String settingName) {
        Setting setting = this.settingMap.get(settingName);
        if (setting == null) {
            // WARNED_SETTINGS (per class) decides the one warning; this instance's set only skips building its key on
            // every later read, since some modules read a missing setting every frame.
            Set<String> missing = this.missingSettings;
            if (missing == null) {
                this.missingSettings = missing = ConcurrentHashMap.newKeySet();
            }
            if (missing.add(settingName) && WARNED_SETTINGS.add(this.getClass().getName() + "." + settingName)) {
                Client.logger.warn("Module {} has no setting named \"{}\"", this.name, settingName);
            }
            return null;
        }
        return setting.getCurrentValue();
    }

    public boolean getBooleanValueFromSettingName(String settingName) {
        Object value = this.getSettingValueBySettingName(settingName);
        if (value instanceof Boolean bool) {
            return bool;
        }
        return value != null && Boolean.parseBoolean(value.toString());
    }

    /**
     * The setting's value as an int: an Integer as it is, anything else through its text ("5.0" is not an int, so a
     * number setting gives -1). Called every tick or frame by many modules, so the Integer case skips the text.
     */
    public int parseSettingValueToIntBySettingName(String settingName) {
        Object value = this.getSettingValueBySettingName(settingName);
        if (value instanceof Integer integer) {
            return integer;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    /**
     * The setting's value as a float. A Float (every number setting) or an Integer is read directly, which gives exactly
     * what parsing its text gave; anything else still goes through its text.
     */
    public float getNumberValueBySettingName(String settingName) {
        Object value = this.getSettingValueBySettingName(settingName);
        if (value instanceof Float number) {
            return number;
        }
        if (value instanceof Integer integer) {
            return (float) integer;
        }
        try {
            return Float.parseFloat(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return -1.0F;
        }
    }

    public String getStringSettingValueByName(String settingName) {
        return this.getSettingValueBySettingName(settingName) instanceof String value ? value : null;
    }

    @SuppressWarnings("unchecked")
    public void setSetting(String settingName, String value) {
        Setting setting = this.settingMap.get(settingName);
        if (setting != null) {
            setting.setCurrentValue(value);
        }
    }

    /** Disables the module and resets every setting to its default, then notifies the settings' observers. */
    public void resetModuleState() {
        this.resetModuleState(true);
    }

    /**
     * Disables the module and resets every setting to its default.
     *
     * @param notify false when a config is applied right afterwards ({@link ModuleManager#load}): the load then
     *               notifies each setting once, with its final value (CR-C2-2)
     */
    public void resetModuleState(boolean notify) {
        if (this.enabled) {
            this.onDisable();
        }

        this.enabled = false;
        this.allowed = true;
        ServerLocks.release(this);

        for (Setting setting : this.settingMap.values()) {
            setting.resetToDefault();
        }

        this.settingObserversNotified = false;
        if (notify) {
            this.notifySettingObservers();
        }
    }

    /**
     * CR-C2-2: runs the observers of every setting once (a group's sub-settings before the group), whether or not the
     * value changed, so caches derived from settings (often built in the constructor) and open editors follow a load.
     * Loads set values without {@code setCurrentValue}, which alone notifies; {@link #initialize(JsonObject)} calls
     * this after applying the options and before {@code onEnable()}.
     */
    public void notifySettingObservers() {
        this.settingObserversNotified = true;
        for (Setting<?> setting : this.settingMap.values()) {
            notifyWithSubSettings(setting);
        }
    }

    /** False between a quiet reset and the next {@link #notifySettingObservers()}. */
    public boolean areSettingObserversNotified() {
        return this.settingObserversNotified;
    }

    private static void notifyWithSubSettings(Setting<?> setting) {
        if (setting instanceof SubOptionSetting2 group) {
            for (Setting<?> subSetting : group.getSubSettings()) {
                notifyWithSubSettings(subSetting);
            }
        }
        setting.notifyObservers();
    }

    /**
     * Applies one module entry of a config: {@code {"name", "enabled", "allowed", "options": [{"name", "value"}...]}}.
     * {@code enabled} may be a boolean or the string "false"; unknown options are ignored and missing ones keep their
     * defaults. Then every setting's observers run once ({@link #notifySettingObservers()}), with the module not yet
     * enabled, and then {@code onEnable()}. Does not touch the event bus: {@link ModuleManager#load} does that.
     */
    public JsonObject initialize(JsonObject config) throws JsonParseException {
        boolean enabled = readBoolean(config, "enabled", false) && !this.isInDevelopment();
        ServerLocks.release(this);
        if (enabled && ServerLocks.hold(this)) {
            // Jello Legit on a server whose rules ban it: off while here, kept as on for the profile.
            enabled = false;
        }
        this.allowed = readBoolean(config, "allowed", true);

        JsonElement optionsElement = config.get("options");
        if (optionsElement != null && optionsElement.isJsonArray()) {
            JsonArray options = optionsElement.getAsJsonArray();
            for (JsonElement option : options) {
                if (option == null || !option.isJsonObject()) {
                    continue;
                }

                JsonObject settingCfg = option.getAsJsonObject();
                JsonElement optName = settingCfg.get("name");
                if (optName == null || !optName.isJsonPrimitive()) {
                    continue;
                }

                Setting<?> setting = this.getSettingForSavedName(optName.getAsString(), options);
                if (setting != null) {
                    try {
                        setting.loadCurrentValueFromJSONObject(settingCfg);
                    } catch (RuntimeException exception) {
                        Client.logger.warn("Could not load setting {}.{} from config", this.getName(), setting.getName(), exception);
                    }
                }
            }
        }

        // Before `enabled` is set (ModuleManager.load reset the module to disabled), so observers that only act on an
        // enabled module (apply, reload chunks) leave that to onEnable().
        this.notifySettingObservers();
        this.enabled = enabled;
        if (this.enabled && mc != null && mc.level != null) {
            this.onEnable();
        }

        return config;
    }

    public JsonObject buildUpModuleData(JsonObject obj) {
        obj.addProperty("name", this.getName());
        obj.addProperty("enabled", this.enabled || ServerLocks.wanted(this));
        obj.addProperty("allowed", this.isAllowed());
        JsonArray jsonArray = new JsonArray();

        for (Setting<?> s : this.settingMap.values()) {
            jsonArray.add(s.buildUpSettingData(new JsonObject()));
        }

        obj.add("options", jsonArray);
        return obj;
    }

    public String getFormattedName() {
        return this.name;
    }

    public String getName() {
        return this.name;
    }

    /**
     * Text shown after the name in ActiveMods (both modes), such as a builder's progress, or null for none. Read every
     * frame on the render thread, so keep it cheap; override in the module (CR-A-1).
     */
    public String getSuffix() {
        return null;
    }

    public String getDescription() {
        return this.descriptor;
    }

    /**
     * Records a name this module had in an older client (for a renamed module: {@code addLegacyName("AutoSprint")}
     * on Sprint). Config and profile entries and keybinds saved under that name then load into this module. Call it
     * from the constructor, before the module is registered.
     */
    public void addLegacyName(String legacyName) {
        if (legacyName != null && !legacyName.isBlank() && !legacyName.equals(this.name) && !this.legacyNames.contains(legacyName)) {
            this.legacyNames.add(legacyName);
        }
    }

    /** Older names of this module, oldest first; empty for a module that was never renamed. */
    public List<String> getLegacyNames() {
        return Collections.unmodifiableList(this.legacyNames);
    }

    /**
     * Records a name one of this module's settings had in an older client (for a renamed setting:
     * {@code addLegacySettingName("Sigma GUIs", "Jello GUIs")} on InvMove). Config and profile entries saved under that
     * name then load into the setting, so a rename keeps everyone's value; an entry under the current name wins. Call it
     * from the constructor.
     */
    public void addLegacySettingName(String legacyName, String currentName) {
        if (legacyName != null && !legacyName.isBlank() && !legacyName.equals(currentName)) {
            this.legacySettingNames.put(legacyName, currentName);
        }
    }

    /**
     * The setting a saved option entry loads into: the one with that name, else the one that had it as an older name
     * ({@link #addLegacySettingName}), unless {@code savedOptions} also has an entry under the current name. Null when
     * no setting matches.
     */
    public Setting<?> getSettingForSavedName(String savedName, JsonArray savedOptions) {
        Setting<?> setting = this.settingMap.get(savedName);
        if (setting != null) {
            return setting;
        }

        String currentName = this.legacySettingNames.get(savedName);
        if (currentName == null || hasOptionNamed(savedOptions, currentName)) {
            return null;
        }

        return this.settingMap.get(currentName);
    }

    private static boolean hasOptionNamed(JsonArray options, String name) {
        for (JsonElement option : options) {
            if (option != null && option.isJsonObject()) {
                JsonElement optName = option.getAsJsonObject().get("name");
                if (optName != null && optName.isJsonPrimitive() && name.equals(optName.getAsString())) {
                    return true;
                }
            }
        }

        return false;
    }

    public void onEnable() {
    }

    public void onDisable() {
    }

    /**
     * True when the class is annotated {@link InDevelopment}: the UI shows "WIP" and the module cannot be enabled.
     */
    public boolean isInDevelopment() {
        return this.getClass().isAnnotationPresent(InDevelopment.class);
    }

    public ModuleCategory getCategoryBasedOnMode() {
        ClientMode mode = Client.getInstance().clientMode;
        if (mode == ClientMode.CLASSIC && this.category.equals(ModuleCategory.ITEM)) {
            return ModuleCategory.PLAYER;
        } else {
            return mode == ClientMode.CLASSIC && this.category.equals(ModuleCategory.EXPLOIT) ? ModuleCategory.MISC : this.category;
        }
    }

    public int getRandomAssOffset() {
        return this.randomAssOffset;
    }

    public ModuleCategory getCategory() {
        return this.category;
    }

    public boolean isEnabled() {
        ClientMode mode = Client.getInstance().clientMode;
        if (mode != ClientMode.NOADDONS) {
            return (mode != ClientMode.CLASSIC || this.isAvailableOnClassic()) && this.enabled;
        } else {
            return false;
        }
    }

    /**
     * Enables or disables with callbacks and bus registration, but without the toggle sound.
     */
    public void setState(boolean enabled) {
        if (enabled && this.isInDevelopment() || this.heldByServer(enabled)) {
            return;
        }

        if (this.enabled != enabled) {
            if (!(this.enabled = enabled)) {
                EventBus.unregister(this);
                this.onDisable();
            } else {
                EventBus.register(this);
                this.onEnable();
            }
        }
    }

    /**
     * Sets the flag and bus registration only; no callbacks, no sound.
     */
    public void setEnabledBasic(boolean enabled) {
        if (enabled && this.isInDevelopment() || this.heldByServer(enabled)) {
            return;
        }

        this.enabled = enabled;
        if (!this.enabled) {
            EventBus.unregister(this);
        } else {
            EventBus.register(this);
        }
    }

    /**
     * Enables or disables with bus registration, the toggle sound and {@link #onEnable()}/{@link #onDisable()}.
     */
    public void setEnabled(boolean newEnabled) {
        if (newEnabled && this.isInDevelopment() || this.heldByServer(newEnabled)) {
            return;
        }

        if (this.enabled != newEnabled) {
            if (!(this.enabled = newEnabled)) {
                EventBus.unregister(this);
                if (!(this instanceof ModuleWithModuleSettings)) {
                    this.playToggleSound(false);
                }

                this.onDisable();
            } else {
                EventBus.register(this);
                this.playToggleSound(true);
                this.onEnable();
                this.randomAssOffset++;
            }
        }
    }

    private void playToggleSound(boolean enabled) {
        Client client = Client.getInstance();
        ModuleManager moduleManager = client.moduleManager;
        if (moduleManager == null) {
            return;
        }

        // Both the Jello and the Classic ActiveMods are named "ActiveMods"; only the one for the current mode is registered.
        Module activeMods = moduleManager.getModuleByName("ActiveMods");
        if (activeMods == null || !activeMods.getBooleanValueFromSettingName("Sound")) {
            return;
        }

        if (client.clientMode.isJello()) {
            if (client.soundManager != null) {
                client.soundManager.play(enabled ? "activate" : "deactivate");
            }
        } else if (client.clientMode == ClientMode.CLASSIC && mc != null) {
            mc.getSoundManager().play(SoundCompat.ui(SoundEvents.STONE_BUTTON_CLICK_ON, enabled ? 0.7F : 0.6F));
        }
    }

    /**
     * Jello Legit on a server whose rules ban this module ({@link ServerLocks}): turning it on is held (it comes on as you
     * leave); turning it off means it stays off after leaving too.
     */
    private boolean heldByServer(boolean enabled) {
        if (!enabled) {
            ServerLocks.release(this);
            return false;
        }
        return ServerLocks.hold(this);
    }

    public void toggle() {
        this.setEnabled(!this.isEnabled());
    }

    public boolean isAllowed() {
        return this.allowed;
    }

    public void setAllowed(boolean allowed) {
        this.allowed = allowed;
    }

    public void setSomeMod(Module mod) {
        this.someMod = mod;
    }

    /**
     * The parent {@link ModuleWithModuleSettings} of a mode, or this module itself.
     */
    public Module access() {
        return this.someMod != null ? this.someMod : this;
    }

    public void setAvailableOnClassic(boolean availableOnClassic) {
        this.availableOnClassic = availableOnClassic;
    }

    public boolean isAvailableOnClassic() {
        return this.availableOnClassic;
    }

    /**
     * Called after a config load.
     */
    public void initialize() {
    }

    /**
     * Cross-module enabled check; {@link ModuleWithModuleSettings} delegates to its active mode.
     */
    public boolean isEnabled2() {
        return this.isEnabled();
    }

    public Map<String, Setting> getSettingMap() {
        return this.settingMap;
    }

    /** Reads a boolean that may be stored as a JSON boolean or as the string "true"/"false". */
    protected static boolean readBoolean(JsonObject object, String key, boolean fallback) {
        JsonElement element = object.get(key);
        if (element == null || !element.isJsonPrimitive()) {
            return fallback;
        }
        if (element.getAsJsonPrimitive().isBoolean()) {
            return element.getAsBoolean();
        }
        String text = element.getAsString().trim();
        return text.equalsIgnoreCase("true") || (!text.equalsIgnoreCase("false") && fallback);
    }
}
