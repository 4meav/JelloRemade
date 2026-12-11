package com.mentalfrostbyte.jello.module.settings.impl;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.SettingType;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * A key, stored by its key <b>name</b> (for example {@code "key.keyboard.r"} or {@code "key.mouse.middle"}), the same
 * as {@code KeyManager}. {@code "key.keyboard.unknown"} means unbound.
 */
public class KeybindSetting extends Setting<String> {
    public static final String UNBOUND = "key.keyboard.unknown";

    public KeybindSetting(String name, String description, String defaultKeyName) {
        super(name, description, SettingType.KEYBIND, defaultKeyName == null ? UNBOUND : defaultKeyName);
    }

    public KeybindSetting(String name, String description) {
        this(name, description, UNBOUND);
    }

    public boolean isBound() {
        return !UNBOUND.equals(this.currentValue);
    }

    /**
     * The bound key, or {@link InputConstants#UNKNOWN} if the name is unbound or not a valid key name.
     */
    public InputConstants.Key getKey() {
        try {
            return InputConstants.getKey(this.currentValue);
        } catch (IllegalArgumentException exception) {
            return InputConstants.UNKNOWN;
        }
    }

    public void setKey(InputConstants.Key key) {
        this.setCurrentValue(key == null ? UNBOUND : key.getName());
    }

    @Override
    public JsonObject loadCurrentValueFromJSONObject(JsonObject jsonObject) {
        this.currentValue = getString(jsonObject, "value", this.getDefaultValue());
        return jsonObject;
    }
}
