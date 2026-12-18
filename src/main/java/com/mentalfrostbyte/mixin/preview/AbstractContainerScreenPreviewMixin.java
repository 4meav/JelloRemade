package com.mentalfrostbyte.mixin.preview;

import com.mentalfrostbyte.jello.preview.ItemHighlightRenderer;
import com.mentalfrostbyte.jello.preview.PreviewHooks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import org.jspecify.annotations.Nullable;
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
    protected int leftPos;
    @Shadow
    protected int topPos;

    @Shadow
    protected abstract @Nullable SlotWidget getHoveredSlot();

    @Inject(method = "extractSlots", at = @At("HEAD"))
    private void sigmaPreview$highlight(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        // 26.4.1 draws the slots outside the panel's translation; the marks use panel coordinates.
        graphics.pose().pushMatrix();
        graphics.pose().translate(this.leftPos, this.topPos);
        try {
            ItemHighlightRenderer.containerSlots(((AbstractContainerScreen<?>) (Object) this).getMenu(), graphics);
        } finally {
            graphics.pose().popMatrix();
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void sigmaPreview$peek(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        SlotWidget hovered = this.getHoveredSlot();
        if (PreviewHooks.middleClickPeek(hovered == null ? null : hovered.slot(), event)) {
            cir.setReturnValue(true);
        }
    }
}
