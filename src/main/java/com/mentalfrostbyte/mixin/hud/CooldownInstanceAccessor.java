package com.mentalfrostbyte.mixin.hud;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** When one item cooldown started and ends, on the clock of {@link ItemCooldownsAccessor#sigma$tickCount()}. */
@Mixin(targets = "net.minecraft.world.item.ItemCooldowns$CooldownInstance")
public interface CooldownInstanceAccessor {
    @Accessor("startTime")
    int sigma$startTime();

    @Accessor("endTime")
    int sigma$endTime();
}
