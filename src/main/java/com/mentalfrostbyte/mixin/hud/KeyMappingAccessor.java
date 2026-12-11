package com.mentalfrostbyte.mixin.hud;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * KeyStrokes reads the bound key of a mapping (1.16 {@code KeyBinding.keyCode}, public then; {@code KeyMapping.key}
 * is protected on 26.3).
 */
@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
    @Accessor("key")
    InputConstants.Key sigma$getKey();
}
