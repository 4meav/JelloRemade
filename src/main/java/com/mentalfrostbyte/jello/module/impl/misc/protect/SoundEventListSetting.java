package com.mentalfrostbyte.jello.module.impl.misc.protect;

import com.mentalfrostbyte.jello.module.settings.SettingType;
import com.mentalfrostbyte.jello.module.settings.impl.RegistryListSetting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

import java.util.List;

/** A list of vanilla sound events, saved by id ({@code ["minecraft:entity.generic.explode", ...]}). */
public class SoundEventListSetting extends RegistryListSetting<SoundEvent> {
    public SoundEventListSetting(String name, String description) {
        super(name, description, SettingType.REGISTRY_LIST, BuiltInRegistries.SOUND_EVENT, List.of());
    }
}
