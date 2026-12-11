package com.mentalfrostbyte.jello.module.settings.impl;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.SettingType;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * A list of registry entries (blocks, items, entity types). Saved as {@code "value": ["minecraft:stone", ...]};
 * unknown ids are dropped on load.
 */
public abstract class RegistryListSetting<T> extends Setting<List<T>> {
    private final Registry<T> registry;

    protected RegistryListSetting(String name, String description, SettingType type, Registry<T> registry, List<T> defaults) {
        super(name, description, type, List.copyOf(defaults));
        this.registry = registry;
        this.currentValue = new ArrayList<>(this.defaultValue);
    }

    public Registry<T> getRegistry() {
        return this.registry;
    }

    public boolean contains(T entry) {
        return this.currentValue.contains(entry);
    }

    @Override
    public JsonObject buildUpSettingData(JsonObject jsonObject) {
        jsonObject.addProperty("name", this.getName());
        JsonArray array = new JsonArray();
        for (T entry : this.currentValue) {
            Identifier id = this.registry.getKey(entry);
            if (id != null) {
                array.add(id.toString());
            }
        }
        jsonObject.add("value", array);
        return jsonObject;
    }

    @Override
    public JsonObject loadCurrentValueFromJSONObject(JsonObject jsonObject) {
        List<String> ids = getStringList(jsonObject, "value");
        if (ids == null) {
            return jsonObject;
        }

        List<T> entries = new ArrayList<>(ids.size());
        for (String id : ids) {
            Identifier identifier = Identifier.tryParse(id);
            if (identifier != null) {
                this.registry.getOptional(identifier).filter(entry -> !entries.contains(entry)).ifPresent(entries::add);
            }
        }
        this.currentValue = entries;
        return jsonObject;
    }

    @Override
    public void resetToDefault() {
        this.currentValue = new ArrayList<>(this.defaultValue);
    }
}
