package com.mentalfrostbyte.jello.module.impl.misc.protect;

import com.mentalfrostbyte.jello.module.settings.SettingType;
import com.mentalfrostbyte.jello.module.settings.impl.RegistryListSetting;
import net.minecraft.network.protocol.PacketType;

import java.util.List;

/** A list of packet types ({@link PacketTypeRegistry}), saved as {@code ["minecraft:in/set_entity_motion", ...]}. */
public class PacketTypeListSetting extends RegistryListSetting<PacketType<?>> {
    public PacketTypeListSetting(String name, String description) {
        super(name, description, SettingType.REGISTRY_LIST, PacketTypeRegistry.get(), List.of());
    }
}
