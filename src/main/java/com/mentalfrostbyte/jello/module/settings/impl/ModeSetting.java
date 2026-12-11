package com.mentalfrostbyte.jello.module.settings.impl;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.SettingType;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;

public class ModeSetting extends Setting<String> {
    private final List<String> modes;

    public ModeSetting(String name, String description, int index, String... modes) {
        super(name, description, SettingType.MODE, modes[index]);
        this.modes = Arrays.asList(modes);
    }

    public ModeSetting(String name, String description, String defaultValue, String... modes) {
        super(name, description, SettingType.MODE, defaultValue);
        this.modes = Arrays.asList(modes);
    }

    @Override
    public @NotNull String getCurrentValue() {
        return this.currentValue;
    }

    public int getModeIndex() {
        int index = this.modes.indexOf(this.currentValue);
        return Math.max(index, 0);
    }

    public void setModeByIndex(int index) {
        if (index >= 0 && index < this.modes.size()) {
            this.setCurrentValue(this.modes.get(index));
        }
    }

    @Override
    public JsonObject loadCurrentValueFromJSONObject(JsonObject jsonObject) {
        String value = getString(jsonObject, "value", this.getDefaultValue());
        this.currentValue = this.modes.contains(value) ? value : this.getDefaultValue();
        return jsonObject;
    }

    public List<String> getAvailableModes() {
        return this.modes;
    }
}
