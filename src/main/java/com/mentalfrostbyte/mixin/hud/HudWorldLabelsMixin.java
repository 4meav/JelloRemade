package com.mentalfrostbyte.mixin.hud;

import com.mentalfrostbyte.jello.gui.ui6.world.WorldLabels;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** World labels go under every HUD layer, and stay when F1 hides them, as the world-space labels did. */
@Mixin(Hud.class)
public abstract class HudWorldLabelsMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void sigma$worldLabels(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        WorldLabels.render(graphics, deltaTracker);
    }
}
