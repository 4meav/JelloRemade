package com.mentalfrostbyte.mixin.combat;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Lane M1: the bound key of a {@link KeyMapping}, so LegitWTap can read the physical key state
 * ({@code InputConstants.isKeyDown}) after it has overridden the mapping's pressed state.
 */
@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
    @Accessor("key")
    InputConstants.Key sigmaCombat$getKey();
}
