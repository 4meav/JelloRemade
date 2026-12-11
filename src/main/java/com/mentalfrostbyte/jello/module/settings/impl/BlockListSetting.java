package com.mentalfrostbyte.jello.module.settings.impl;

import com.mentalfrostbyte.jello.module.settings.SettingType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;

import java.util.List;

/**
 * A list of {@code Block} entries, saved by registry id.
 */
public class BlockListSetting extends RegistryListSetting<Block> {
    public BlockListSetting(String name, String description, Block... defaults) {
        super(name, description, SettingType.BLOCK_LIST, BuiltInRegistries.BLOCK, List.of(defaults));
    }
}
