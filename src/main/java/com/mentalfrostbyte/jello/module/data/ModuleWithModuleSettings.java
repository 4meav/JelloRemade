package com.mentalfrostbyte.jello.module.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;

import java.util.ArrayList;
import java.util.List;

/**
 * A module with sub-modes. Each mode is a full {@link Module} (its name is the mode label, it has its own settings and
 * handlers). A {@link ModeSetting} named {@link #customModeName} (default "Type") selects the active mode, which is
 * enabled while this module is enabled. In configs, the modes' settings are saved under {@code "sub-options"}.
 * <p>
 * Unlike the old client, modes are not put on the event bus in the constructor: a mode's handlers run only while it is
 * the active mode of an enabled parent.
 */
public class ModuleWithModuleSettings extends Module {
    private final List<ModuleStateListener> moduleStateListeners = new ArrayList<>();
    public Module[] moduleArray;
    /** The active mode (misnamed upstream). */
    public Module parentModule;
    public ModeSetting modeSetting;
    public String customModeName;

    public ModuleWithModuleSettings(ModuleCategory category, String type, String description, Module... modules) {
        this(category, type, description, "Type", modules);
    }

    public ModuleWithModuleSettings(ModuleCategory category, String type, String description, String customModeName, Module... modules) {
        super(category, type, description);
        this.moduleArray = modules;

        List<String> modeNames = new ArrayList<>();
        for (Module mode : this.moduleArray) {
            modeNames.add(mode.getName());
            mode.setSomeMod(this);
        }

        this.customModeName = customModeName;
        this.registerSetting(this.modeSetting = new ModeSetting(customModeName, type + " mode", 0, modeNames.toArray(new String[0])));
        this.modeSetting.addObserver(setting -> this.calledOnEnable());
        this.calledOnEnable();
    }

    /**
     * Activates the selected mode (if this module is enabled) and deactivates the others.
     */
    public void calledOnEnable() {
        this.isTypeSetToThisModName();
        String selected = this.getStringSettingValueByName(this.customModeName);

        for (Module module : this.moduleArray) {
            boolean isActive = module.name.equals(selected);
            if (this.isEnabled() && mc != null && mc.player != null) {
                module.setState(isActive);
                if (isActive) {
                    this.parentModule = module;
                }
            } else if (this.isEnabled()) {
                module.setEnabledBasic(isActive);
                if (isActive) {
                    this.parentModule = module;
                }
            }

            this.setModuleEnabled(module, isActive);
        }
    }

    private void isTypeSetToThisModName() {
        String selected = this.getStringSettingValueByName(this.customModeName);
        for (Module module : this.moduleArray) {
            if (module.name.equals(selected)) {
                return;
            }
        }

        if (this.moduleArray.length > 0) {
            this.setSetting(this.customModeName, this.moduleArray[0].name);
        }
    }

    /**
     * The mode selected by the mode setting.
     */
    public Module getModWithTypeSetToName() {
        this.isTypeSetToThisModName();
        String selected = this.getStringSettingValueByName(this.customModeName);

        for (Module mod : this.moduleArray) {
            if (mod.name.equals(selected)) {
                return mod;
            }
        }

        return null;
    }

    @Override
    public boolean isEnabled2() {
        if (this.parentModule == null) {
            this.calledOnEnable();
        }

        return this.parentModule != null ? this.parentModule.isEnabled2() : this.isEnabled();
    }

    @Override
    public JsonObject initialize(JsonObject config) throws JsonParseException {
        JsonElement subOptionsElement = config.get("sub-options");
        if (subOptionsElement != null && subOptionsElement.isJsonObject()) {
            JsonObject subOptions = subOptionsElement.getAsJsonObject();
            for (Module module : this.moduleArray) {
                JsonElement modeOptions = subOptions.get(module.getName());
                if (modeOptions == null || !modeOptions.isJsonArray()) {
                    continue;
                }

                JsonArray modeOptionArray = modeOptions.getAsJsonArray();
                for (JsonElement element : modeOptionArray) {
                    if (element == null || !element.isJsonObject()) {
                        continue;
                    }

                    JsonObject settingCfg = element.getAsJsonObject();
                    JsonElement settingName = settingCfg.get("name");
                    Setting<?> setting = settingName != null && settingName.isJsonPrimitive()
                            ? module.getSettingForSavedName(settingName.getAsString(), modeOptionArray)
                            : null;
                    if (setting != null) {
                        try {
                            setting.loadCurrentValueFromJSONObject(settingCfg);
                        } catch (RuntimeException exception) {
                            Client.logger.warn("Could not load setting {}.{}.{} from config", this.getName(), module.getName(), setting.getName(), exception);
                        }
                    }
                }
            }
        }

        JsonObject result = super.initialize(config);
        if (this.enabled) {
            this.calledOnEnable();
        }

        return result;
    }

    @Override
    public JsonObject buildUpModuleData(JsonObject obj) {
        JsonObject subOptionsObj = new JsonObject();

        for (Module mod : this.moduleArray) {
            JsonArray arr = new JsonArray();

            for (Setting<?> setting : mod.settingMap.values()) {
                arr.add(setting.buildUpSettingData(new JsonObject()));
            }

            subOptionsObj.add(mod.getName(), arr);
        }

        obj.add("sub-options", subOptionsObj);
        return super.buildUpModuleData(obj);
    }

    @Override
    public void onEnable() {
        this.calledOnEnable();
    }

    @Override
    public void onDisable() {
        for (Module mode : this.moduleArray) {
            mode.setEnabled(false);
        }
    }

    @Override
    public void resetModuleState(boolean notify) {
        for (Module mode : this.moduleArray) {
            mode.setState(false);
            mode.resetModuleState(false);
        }

        // Notifies the modes too (notifySettingObservers below), once.
        super.resetModuleState(notify);
        this.parentModule = null;
    }

    /** The modes' settings are loaded with this module's entry ("sub-options"), so they are notified with it. */
    @Override
    public void notifySettingObservers() {
        for (Module mode : this.moduleArray) {
            mode.notifySettingObservers();
        }
        super.notifySettingObservers();
    }

    public final void addModuleStateListener(ModuleStateListener listener) {
        this.moduleStateListeners.add(listener);
    }

    public final void setModuleEnabled(Module module, boolean enabled) {
        for (ModuleStateListener listener : this.moduleStateListeners) {
            listener.onModuleEnabled(this, module, enabled);
        }
    }

    @Override
    public void initialize() {
        super.initialize();

        for (Module mod : this.moduleArray) {
            mod.initialize();
        }
    }
}
