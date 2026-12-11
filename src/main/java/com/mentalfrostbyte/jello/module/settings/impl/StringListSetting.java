package com.mentalfrostbyte.jello.module.settings.impl;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.SettingType;

import java.util.ArrayList;
import java.util.List;

/**
 * An editable list of free-text strings. Saved as {@code "value": ["a", "b"]}.
 */
public class StringListSetting extends Setting<List<String>> {
    public StringListSetting(String name, String description, String... defaults) {
        super(name, description, SettingType.STRING_LIST, List.of(defaults));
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
        if (values != null) {
            this.currentValue = values;
        }
        return jsonObject;
    }

    @Override
    public void resetToDefault() {
        this.currentValue = new ArrayList<>(this.defaultValue);
    }
}
