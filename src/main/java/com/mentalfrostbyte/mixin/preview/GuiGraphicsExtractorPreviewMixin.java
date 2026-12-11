package com.mentalfrostbyte.mixin.preview;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.preview.PreviewHooks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/**
 * InventoryPreview: a tooltip holding a Jello preview is only that panel (it draws its own title), without the
 * vanilla text lines and frame.
 */
@Mixin(GuiGraphicsExtractor.class)
abstract class GuiGraphicsExtractorPreviewMixin {
    @Unique
    private boolean sigmaPreview$jelloTooltip;

    @ModifyVariable(method = "tooltip", at = @At("HEAD"), argsOnly = true)
    private List<ClientTooltipComponent> sigmaPreview$onlyPanel(List<ClientTooltipComponent> components) {
        ClientTooltipComponent jello = PreviewHooks.findJello(components);
        this.sigmaPreview$jelloTooltip = jello != null;
        return jello != null ? List.of(jello) : components;
    }

    @WrapOperation(method = "tooltip", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/inventory/tooltip/TooltipRenderUtil;extractTooltipBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIIILnet/minecraft/resources/Identifier;)V"))
    private void sigmaPreview$noVanillaFrame(GuiGraphicsExtractor graphics, int x, int y, int width, int height, Identifier style,
                                             Operation<Void> original) {
        if (!this.sigmaPreview$jelloTooltip) {
            original.call(graphics, x, y, width, height, style);
        }
    }
}
