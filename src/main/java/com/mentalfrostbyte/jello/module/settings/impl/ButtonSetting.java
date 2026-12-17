package com.mentalfrostbyte.jello.module.settings.impl;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.SettingType;

/**
 * A button among a module's options: it runs an action and holds no value (configs keep a meaningless {@code false}).
 */
public class ButtonSetting extends Setting<Boolean> {
    private final String text;
    private final Runnable action;

    public ButtonSetting(String name, String description, String text, Runnable action) {
        super(name, description, SettingType.BUTTON, false);
        this.text = text;
        this.action = action;
    }

    /** What the button says. */
    public String text() {
        return this.text;
    }

    public void press() {
        this.action.run();
    }

    @Override
    public JsonObject loadCurrentValueFromJSONObject(JsonObject jsonObject) {
        return jsonObject;
    }
}
