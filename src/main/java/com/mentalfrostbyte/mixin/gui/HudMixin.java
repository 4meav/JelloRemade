package com.mentalfrostbyte.mixin.gui;

import com.mentalfrostbyte.jello.managers.GuiManager;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the Sigma watermark with the HUD hidden (F1), as 1.16 {@code GuiManager.renderWatermark} did. TAIL skips the
 * early return on the level-loading screen.
 */
@Mixin(Hud.class)
public abstract class HudMixin {
    @Shadow
    public abstract boolean isHidden();

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V", at = @At("TAIL"))
    private void sigma$watermarkWhileHidden(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (this.isHidden()) {
            GuiManager.renderWatermark(graphics);
        }
    }
}
