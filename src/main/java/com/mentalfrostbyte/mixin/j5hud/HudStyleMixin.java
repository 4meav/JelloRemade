package com.mentalfrostbyte.mixin.j5hud;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;

/**
 * The whole in-game HUD (every Fabric HUD element, the Sigma HUD pass, the music spectrum, toasts and pills) draws in
 * the Jello 5 style whichever style is chosen (user, 2026-12-17). Both HUD draws are wrapped where they are defined,
 * not where they are called: 26.3 draws the deferred subtitles, which Fabric's last layer rides on
 * ({@code HudElementRegistry.addLast}, so the Sigma HUD pass), from {@code Gui}, but also from inside the open screen's
 * background ({@code Screen.extractBackground}, the pause screen, the loading overlay), where a container screen or the
 * inventory used to let the HUD slip into the Jello 6 style. The screen around it keeps the chosen style.
 * <p>
 * World labels, drawn at the start of this pass, choose their look per label ({@code WorldLabels.Look}): labels Jello 5
 * had keep this pin's look, labels for features new since Jello 6 draw in the Jello 6 look (user, 2026-12-18).
 */
@Mixin(Hud.class)
public abstract class HudStyleMixin {
    @WrapMethod(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V")
    private void sigma$jello5Hud(GuiGraphicsExtractor graphics, Operation<Void> original) {
        JelloUi.jello5(() -> original.call(graphics));
    }

    @WrapMethod(method = "extractDeferredSubtitles()V")
    private void sigma$jello5HudLast(Operation<Void> original) {
        JelloUi.jello5(() -> original.call());
    }
}
