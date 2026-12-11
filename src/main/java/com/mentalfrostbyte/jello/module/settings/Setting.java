package com.mentalfrostbyte.jello.module.settings;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * A module option. Saved in configs as {@code {"name": <name>, "value": <value>}}; matched by exact name on load.
 */
public abstract class Setting<T> {
    private static final Gson GSON = new Gson();

    public final SettingType settingType;
    public final String name;
    public final String description;
    private final List<SettingObserver> observers = new ArrayList<>();
    private BooleanSupplier hidden = () -> false;
    @NotNull
    public T currentValue;
    @NotNull
    public T defaultValue;

    public Setting(String name, String description, SettingType settingType, @NotNull T defaultValue) {
        this.settingType = settingType;
        this.currentValue = this.defaultValue = defaultValue;
        this.name = name;
        this.description = description;
    }

    /**
     * Reads this setting's value from its config object. A missing or malformed value leaves the default.
     */
    public abstract JsonObject loadCurrentValueFromJSONObject(JsonObject jsonObject) throws JsonParseException;

    public JsonObject buildUpSettingData(JsonObject jsonObject) {
        jsonObject.addProperty("name", this.getName());
        JsonElement valueElement = GSON.toJsonTree(this.currentValue);
        jsonObject.add("value", valueElement);
        return jsonObject;
    }

    public boolean isHidden() {
        return this.hidden.getAsBoolean();
    }

    /**
     * Hides this setting in the UI while {@code hidden} returns true.
     */
    public Setting<T> setHidden(BooleanSupplier hidden) {
        this.hidden = hidden;
        return this;
    }

    public void resetToDefault() {
        this.currentValue = this.defaultValue;
    }

    public final Setting<T> addObserver(SettingObserver observer) {
        this.observers.add(observer);
        return this;
    }

    public final void notifyObservers() {
        for (SettingObserver observer : this.observers) {
            observer.observe(this);
        }
    }

    public SettingType getSettingType() {
        return this.settingType;
    }

    public @NotNull T getCurrentValue() {
        return this.currentValue;
    }

    public void setCurrentValue(T value) {
        this.updateCurrentValue(value, true);
    }

    public void updateCurrentValue(T value, boolean notify) {
        if (!Objects.equals(this.currentValue, value)) {
            this.currentValue = value;
            if (notify) {
                this.notifyObservers();
            }
        }
    }

    public @NotNull T getDefaultValue() {
        return this.defaultValue;
    }

    public String getName() {
        return this.name;
    }

    public String getDescription() {
        return this.description;
    }

    @Override
    public String toString() {
        return this.getCurrentValue().toString();
    }

    /* Lenient JSON readers shared by the setting types. */

    protected static JsonElement get(JsonObject object, String key) {
        if (object == null) {
            return null;
        }
        JsonElement element = object.get(key);
        return element == null || element.isJsonNull() ? null : element;
    }

    /** Reads a boolean; accepts the strings "true"/"false", which old profiles contain. */
    protected static boolean getBoolean(JsonObject object, String key, boolean fallback) {
        JsonElement element = get(object, key);
        if (element == null || !element.isJsonPrimitive()) {
            return fallback;
        }
        if (element.getAsJsonPrimitive().isBoolean()) {
            return element.getAsBoolean();
        }
        String text = element.getAsString().trim();
        if (text.equalsIgnoreCase("true")) {
            return true;
        }
        if (text.equalsIgnoreCase("false")) {
            return false;
        }
        return fallback;
    }

    /** Reads a number as float; accepts numeric strings. */
    protected static float getFloat(JsonObject object, String key, float fallback) {
        JsonElement element = get(object, key);
        if (element == null || !element.isJsonPrimitive()) {
            return fallback;
        }
        try {
            return element.getAsFloat();
        } catch (NumberFormatException | UnsupportedOperationException exception) {
            return fallback;
        }
    }

    /** Reads an int; accepts floats ("4.0") and numeric strings. */
    protected static int getInt(JsonObject object, String key, int fallback) {
        JsonElement element = get(object, key);
        if (element == null || !element.isJsonPrimitive()) {
            return fallback;
        }
        try {
            return element.getAsInt();
        } catch (NumberFormatException | UnsupportedOperationException exception) {
            try {
                return (int) Double.parseDouble(element.getAsString());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
    }

    protected static String getString(JsonObject object, String key, String fallback) {
        JsonElement element = get(object, key);
        if (element == null || !element.isJsonPrimitive()) {
            return fallback;
        }
        return element.getAsString();
    }

    protected static JsonArray getArray(JsonObject object, String key) {
        JsonElement element = get(object, key);
        return element != null && element.isJsonArray() ? element.getAsJsonArray() : null;
    }

    protected static JsonObject getObject(JsonObject object, String key) {
        JsonElement element = get(object, key);
        return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
    }

    /** Reads a JSON array of strings; non-string entries are skipped. Null when the key is missing. */
    protected static List<String> getStringList(JsonObject object, String key) {
        JsonArray array = getArray(object, key);
        if (array == null) {
            return null;
        }
        List<String> values = new ArrayList<>(array.size());
        for (JsonElement element : array) {
            if (element != null && element.isJsonPrimitive()) {
                values.add(element.getAsString());
            }
        }
        return values;
    }

    protected static JsonArray toJsonArray(Iterable<String> values) {
        JsonArray array = new JsonArray();
        for (String value : values) {
            array.add(value);
        }
        return array;
    }
}
