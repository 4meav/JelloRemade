package com.mentalfrostbyte.mixin.visuals;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.visuals.TooltipPreviews;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

/**
 * BetterTooltips: items without a vanilla tooltip image (shulker boxes, ender chests, maps, food) get a preview.
 */
@Mixin(ItemStack.class)
public abstract class ItemStackMixin {
    @ModifyReturnValue(method = "getTooltipImage", at = @At("RETURN"))
    private Optional<TooltipComponent> sigma$preview(Optional<TooltipComponent> original) {
        if (original.isPresent() || VisualsHooks.tooltips == null) {
            return original;
        }

        return TooltipPreviews.preview((ItemStack) (Object) this);
    }
}
