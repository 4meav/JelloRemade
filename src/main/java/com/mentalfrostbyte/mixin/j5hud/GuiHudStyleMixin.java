package com.mentalfrostbyte.mixin.j5hud;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The whole in-game HUD (every Fabric HUD element, the Sigma HUD pass, the music spectrum, toasts and pills) draws in
 * the Jello 5 style whichever style is chosen (user, 2026-12-17). Two HUD calls are wrapped: the HUD itself, and its
 * deferred subtitles, which Fabric's last layer rides on ({@code HudElementRegistry.addLast}, so the Sigma HUD pass) and
 * which 26.3 draws after the screen when no screen or an in-game one is open. The screen keeps the chosen style.
 */
@Mixin(Gui.class)
public abstract class GuiHudStyleMixin {
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Hud;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V"))
    private void sigma$jello5Hud(Hud hud, GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, Operation<Void> original) {
        JelloUi.jello5(() -> original.call(hud, graphics, deltaTracker));
    }

    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Hud;extractDeferredSubtitles()V"))
    private void sigma$jello5HudLast(Hud hud, Operation<Void> original) {
        JelloUi.jello5(() -> original.call(hud));
    }
}
