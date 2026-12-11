package com.mentalfrostbyte.jello.module.settings.impl;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.SettingType;

/**
 * A slider value, always stored as a float. The type parameter is unused; it is kept so ported code that writes
 * {@code new NumberSetting<Float>(...)} still compiles.
 */
public class NumberSetting<T extends Number> extends Setting<Float> {
    private float minValue;
    private float maxValue;
    private float step;

    public NumberSetting(String name, String description, float defaultValue, float minimum, float maximum, float increment) {
        super(name, description, SettingType.NUMBER, defaultValue);
        this.minValue = minimum;
        this.maxValue = maximum;
        this.step = increment;
    }

    public int getDecimalPlaces() {
        if (this.step != 1.0F) {
            String stepString = Float.toString(Math.abs(this.step));
            int decimalPointIndex = stepString.indexOf('.');
            return stepString.length() - decimalPointIndex - 1;
        } else {
            return 0;
        }
    }

    @Override
    public JsonObject loadCurrentValueFromJSONObject(JsonObject jsonObject) {
        this.currentValue = getFloat(jsonObject, "value", this.getDefaultValue());
        return jsonObject;
    }

    public float getMin() {
        return this.minValue;
    }

    public void setMin(float min) {
        this.minValue = min;
    }

    public float getMax() {
        return this.maxValue;
    }

    public void setMax(float max) {
        this.maxValue = max;
    }

    public float getStep() {
        return this.step;
    }

    public void setStep(float step) {
        this.step = step;
    }
}
