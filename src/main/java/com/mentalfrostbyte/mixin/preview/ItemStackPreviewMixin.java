package com.mentalfrostbyte.mixin.preview;

import com.mentalfrostbyte.jello.preview.PreviewHooks;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/** InventoryPreview: previewed items (shulker, ender chest, map) carry a Jello tooltip image. */
@Mixin(ItemStack.class)
abstract class ItemStackPreviewMixin {
    @Inject(method = "getTooltipImage", at = @At("RETURN"), cancellable = true)
    private void sigmaPreview$jelloImage(CallbackInfoReturnable<Optional<TooltipComponent>> cir) {
        TooltipComponent preview = PreviewHooks.tooltipImage((ItemStack) (Object) this);
        if (preview != null) {
            cir.setReturnValue(Optional.of(preview));
        }
    }
}
