package com.mentalfrostbyte.mixin.pvpvisuals;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.module.impl.render.pvp.ShinyPots;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Shiny Pots: potions report the enchantment glint. */
@Mixin(ItemStack.class)
public abstract class PvpItemStackMixin {
    @ModifyReturnValue(method = "hasFoil", at = @At("RETURN"))
    private boolean sigma$pvpShinyPots(boolean foil) {
        return foil || ShinyPots.shines((ItemStack) (Object) this);
    }
}
