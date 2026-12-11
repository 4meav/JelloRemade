package com.mentalfrostbyte.jello.module.settings.impl;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.SettingType;
import org.jetbrains.annotations.NotNull;

import java.awt.Color;

/**
 * An ARGB colour; with {@link #rainbow} the hue cycles every 4 seconds.
 */
public class ColorSetting extends Setting<Integer> {
    public boolean rainbow = false;

    public ColorSetting(String name, String description, int defaultColor, boolean rainbow) {
        super(name, description, SettingType.COLOR, defaultColor);
        this.rainbow = rainbow;
    }

    public ColorSetting(String name, String description, int defaultColor) {
        super(name, description, SettingType.COLOR, defaultColor);
    }

    @Override
    public JsonObject loadCurrentValueFromJSONObject(JsonObject jsonObject) {
        this.currentValue = getInt(jsonObject, "value", this.getDefaultColor());
        this.rainbow = getBoolean(jsonObject, "rainbow", false);
        return jsonObject;
    }

    @Override
    public JsonObject buildUpSettingData(JsonObject jsonObject) {
        jsonObject.addProperty("name", this.getName());
        jsonObject.addProperty("value", this.currentValue);
        jsonObject.addProperty("rainbow", this.rainbow);
        return jsonObject;
    }

    @Override
    public @NotNull Integer getCurrentValue() {
        if (!this.rainbow) {
            return this.currentValue;
        } else {
            Color color = new Color(this.currentValue);
            float[] hsb = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
            return Color.getHSBColor((float) (System.currentTimeMillis() % 4000L) / 4000.0F, hsb[1], hsb[2]).getRGB();
        }
    }

    public Integer getDefaultColor() {
        return this.defaultValue;
    }
}
