package com.mentalfrostbyte.mixin.hud;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemCooldowns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/** The running cooldowns and their clock: the game only tells a percentage, the Cooldowns HUD shows seconds. */
@Mixin(ItemCooldowns.class)
public interface ItemCooldownsAccessor {
    /** Cooldown group to its instance ({@link CooldownInstanceAccessor}). */
    @Accessor("cooldowns")
    Map<Identifier, ?> sigma$cooldowns();

    @Accessor("tickCount")
    int sigma$tickCount();
}
