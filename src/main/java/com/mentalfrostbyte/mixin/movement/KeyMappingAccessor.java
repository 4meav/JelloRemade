package com.mentalfrostbyte.mixin.movement;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Raw key-down state for lane M2. {@code ToggleKeyMapping#setDown} flips the state when toggle sprint or toggle sneak
 * is on, so modules that hold a key every tick (Sprint, AutoWalk, GUIMove, flies) write the field directly.
 */
@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
    @Accessor("isDown")
    void sigma$setDownRaw(boolean down);
}
