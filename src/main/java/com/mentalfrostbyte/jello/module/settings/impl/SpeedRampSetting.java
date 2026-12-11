package com.mentalfrostbyte.jello.module.settings.impl;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.SettingType;
import org.jetbrains.annotations.NotNull;

/**
 * Four floats (start, middle, end, max). Saved as {@code "value": [start, middle, end, max]}.
 */
public class SpeedRampSetting extends Setting<SpeedRampSetting.SpeedRamp> {
    public SpeedRampSetting(String name, String description, float start, float middle, float end, float max) {
        super(name, description, SettingType.SPEEDRAMP, new SpeedRamp(start, middle, end, max));
    }

    @Override
    public JsonObject loadCurrentValueFromJSONObject(JsonObject jsonObject) {
        JsonArray array = getArray(jsonObject, "value");
        if (array != null && array.size() >= 4) {
            try {
                this.currentValue = new SpeedRamp(array);
            } catch (RuntimeException ignored) {
                this.currentValue = this.defaultValue;
            }
        }
        return jsonObject;
    }

    @Override
    public JsonObject buildUpSettingData(JsonObject jsonObject) {
        jsonObject.addProperty("name", this.getName());
        SpeedRamp currentRamp = this.getCurrentValue();
        JsonArray jsonArray = new JsonArray();
        jsonArray.add(currentRamp.startValue);
        jsonArray.add(currentRamp.middleValue);
        jsonArray.add(currentRamp.endValue);
        jsonArray.add(currentRamp.maxValue);
        jsonObject.add("value", jsonArray);
        return jsonObject;
    }

    @Override
    public @NotNull SpeedRampSetting.SpeedRamp getCurrentValue() {
        return this.currentValue;
    }

    public void updateValues(float start, float middle, float end, float max) {
        this.setValues(start, middle, end, max, true);
    }

    public float[] getValues() {
        SpeedRamp ramp = this.getCurrentValue();
        return new float[]{ramp.startValue, ramp.middleValue, ramp.endValue, ramp.maxValue};
    }

    public void setValues(float start, float middle, float end, float max, boolean notify) {
        SpeedRamp newRamp = new SpeedRamp(start, middle, end, max);
        if (!this.currentValue.equals(newRamp)) {
            this.currentValue = newRamp;
            if (notify) {
                this.notifyObservers();
            }
        }
    }

    public static class SpeedRamp {
        public float startValue;
        public float middleValue;
        public float endValue;
        public float maxValue;

        public SpeedRamp(float start, float middle, float end, float max) {
            this.startValue = start;
            this.middleValue = middle;
            this.endValue = end;
            this.maxValue = max;
        }

        public SpeedRamp(JsonArray jsonArray) {
            this.startValue = Float.parseFloat(jsonArray.get(0).getAsString());
            this.middleValue = Float.parseFloat(jsonArray.get(1).getAsString());
            this.endValue = Float.parseFloat(jsonArray.get(2).getAsString());
            this.maxValue = Float.parseFloat(jsonArray.get(3).getAsString());
        }

        @Override
        public boolean equals(Object obj) {
            if (obj == this) {
                return true;
            } else if (obj instanceof SpeedRamp other) {
                return this.startValue == other.startValue
                        && this.middleValue == other.middleValue
                        && this.endValue == other.endValue
                        && this.maxValue == other.maxValue;
            } else {
                return false;
            }
        }

        @Override
        public int hashCode() {
            int result = Float.hashCode(this.startValue);
            result = 31 * result + Float.hashCode(this.middleValue);
            result = 31 * result + Float.hashCode(this.endValue);
            return 31 * result + Float.hashCode(this.maxValue);
        }
    }
}
