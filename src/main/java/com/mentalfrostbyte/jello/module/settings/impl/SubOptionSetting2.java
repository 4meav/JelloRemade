package com.mentalfrostbyte.jello.module.settings.impl;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.SettingType;

import java.util.Arrays;
import java.util.List;

/**
 * A boolean with child settings. Saved as {@code {"name", "value", "children": [setting...]}}.
 */
public abstract class SubOptionSetting2 extends Setting<Boolean> {
    public List<Setting<?>> subSettings;

    public SubOptionSetting2(String name, String description, SettingType type, boolean defaultValue, List<Setting<?>> subSettings) {
        super(name, description, type, defaultValue);
        this.subSettings = subSettings;
    }

    public SubOptionSetting2(String name, String description, SettingType type, boolean defaultValue, Setting<?>... subSettings) {
        this(name, description, type, defaultValue, Arrays.asList(subSettings));
    }

    @Override
    public JsonObject loadCurrentValueFromJSONObject(JsonObject jsonObject) throws JsonParseException {
        // The old client wrote "children" but read the children from a key named after the setting, so they never
        // loaded. Read "children", and the old key as a fallback.
        JsonArray array = getArray(jsonObject, "children");
        if (array == null) {
            array = getArray(jsonObject, this.getName());
        }

        if (array != null) {
            for (JsonElement element : array) {
                if (element == null || !element.isJsonObject()) {
                    continue;
                }

                JsonObject settingObject = element.getAsJsonObject();
                String settingName = getString(settingObject, "name", null);
                for (Setting<?> setting : this.getSubSettings()) {
                    if (setting.getName().equals(settingName)) {
                        setting.loadCurrentValueFromJSONObject(settingObject);
                        break;
                    }
                }
            }
        }

        this.currentValue = getBoolean(jsonObject, "value", this.getDefaultValue());
        return jsonObject;
    }

    @Override
    public JsonObject buildUpSettingData(JsonObject jsonObject) {
        JsonArray children = new JsonArray();
        for (Setting<?> setting : this.getSubSettings()) {
            children.add(setting.buildUpSettingData(new JsonObject()));
        }

        jsonObject.add("children", children);
        return super.buildUpSettingData(jsonObject);
    }

    @Override
    public void resetToDefault() {
        super.resetToDefault();
        for (Setting<?> setting : this.getSubSettings()) {
            setting.resetToDefault();
        }
    }

    public List<Setting<?>> getSubSettings() {
        return this.subSettings;
    }
}
