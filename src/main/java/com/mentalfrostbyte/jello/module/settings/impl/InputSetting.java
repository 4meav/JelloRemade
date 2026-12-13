package com.mentalfrostbyte.jello.module.settings.impl;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.SettingType;

public class InputSetting extends Setting<String> {
    private boolean masked;

    public InputSetting(String name, String description, String defaultValue) {
        super(name, description, SettingType.INPUT, defaultValue);
    }

    /** Draws the value as dots in the ClickGUI (API keys and other secrets). The saved config is unchanged. */
    public InputSetting masked() {
        this.masked = true;
        return this;
    }

    public boolean isMasked() {
        return this.masked;
    }

    @Override
    public JsonObject loadCurrentValueFromJSONObject(JsonObject jsonObject) {
        this.currentValue = getString(jsonObject, "value", this.getDefaultValue());
        return jsonObject;
    }
}
