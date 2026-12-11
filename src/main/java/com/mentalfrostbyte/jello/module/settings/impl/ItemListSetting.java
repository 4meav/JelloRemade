package com.mentalfrostbyte.jello.module.settings.impl;

import com.mentalfrostbyte.jello.module.settings.SettingType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

import java.util.List;

/**
 * A list of {@code Item} entries, saved by registry id.
 */
public class ItemListSetting extends RegistryListSetting<Item> {
    public ItemListSetting(String name, String description, Item... defaults) {
        super(name, description, SettingType.ITEM_LIST, BuiltInRegistries.ITEM, List.of(defaults));
    }
}
