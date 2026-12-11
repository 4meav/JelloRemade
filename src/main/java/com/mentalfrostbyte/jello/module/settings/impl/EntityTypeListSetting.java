package com.mentalfrostbyte.jello.module.settings.impl;

import com.mentalfrostbyte.jello.module.settings.SettingType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;

import java.util.List;

/**
 * A list of {@code EntityType} entries, saved by registry id.
 */
public class EntityTypeListSetting extends RegistryListSetting<EntityType<?>> {
    public EntityTypeListSetting(String name, String description, EntityType<?>... defaults) {
        super(name, description, SettingType.ENTITY_TYPE_LIST, BuiltInRegistries.ENTITY_TYPE, List.of(defaults));
    }
}
