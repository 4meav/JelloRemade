package com.mentalfrostbyte.mixin.preview;

import com.mentalfrostbyte.jello.preview.ItemHighlightRenderer;
import com.mentalfrostbyte.jello.preview.PreviewHooks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** InventoryPreview's middle-click peek, and ItemHighlight's marks under the slots of every container screen. */
@Mixin(AbstractContainerScreen.class)
abstract class AbstractContainerScreenPreviewMixin {
    @Shadow
    protected Slot hoveredSlot;

    @Inject(method = "extractSlots", at = @At("HEAD"))
    private void sigmaPreview$highlight(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo ci) {
        ItemHighlightRenderer.containerSlots(((AbstractContainerScreen<?>) (Object) this).getMenu(), graphics);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void sigmaPreview$peek(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (PreviewHooks.middleClickPeek(this.hoveredSlot, event)) {
            cir.setReturnValue(true);
        }
    }
}
