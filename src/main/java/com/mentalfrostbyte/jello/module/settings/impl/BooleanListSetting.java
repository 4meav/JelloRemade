package com.mentalfrostbyte.jello.module.settings.impl;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.SettingType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A list of strings (Search and Nuker block ids). Saved as {@code "value": ["a", "b"]}.
 */
public class BooleanListSetting extends Setting<List<String>> {
    public boolean enabled;

    public BooleanListSetting(String name, String description, boolean enabled, String... values) {
        super(name, description, SettingType.BOOLEAN2, Arrays.asList(values));
        this.enabled = enabled;
        this.currentValue = new ArrayList<>(this.defaultValue);
    }

    @Override
    public JsonObject buildUpSettingData(JsonObject jsonObject) {
        jsonObject.addProperty("name", this.getName());
        jsonObject.add("value", toJsonArray(this.currentValue));
        return jsonObject;
    }

    @Override
    public JsonObject loadCurrentValueFromJSONObject(JsonObject jsonObject) {
        List<String> values = getStringList(jsonObject, "value");
        this.currentValue = values != null ? values : new ArrayList<>();
        return jsonObject;
    }

    @Override
    public void resetToDefault() {
        this.currentValue = new ArrayList<>(this.defaultValue);
    }
}
