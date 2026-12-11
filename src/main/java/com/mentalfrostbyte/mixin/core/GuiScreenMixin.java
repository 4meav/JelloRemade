package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderShulker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import team.sdhq.eventBus.EventBus;

/**
 * E33 {@link EventRenderShulker}: right after a vanilla container screen draws (tooltip included), inside a Sigma
 * screen frame ({@code SigmaFrame.begin(graphics, false)}) so listeners draw with the compat RenderUtil.
 */
@Mixin(Gui.class)
public abstract class GuiScreenMixin {

    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"))
    private void sigma$renderShulker(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks, Operation<Void> original) {
        original.call(screen, graphics, mouseX, mouseY, partialTicks);
        if (screen instanceof AbstractContainerScreen<?> && EventBus.hasListeners(EventRenderShulker.class)) {
            SigmaFrame.begin(graphics, false);
            try {
                EventBus.call(new EventRenderShulker());
            } finally {
                SigmaFrame.end();
            }
        }
    }
}
