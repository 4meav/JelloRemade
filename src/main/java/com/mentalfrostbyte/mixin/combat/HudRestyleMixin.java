package com.mentalfrostbyte.mixin.combat;

import com.mentalfrostbyte.jello.module.impl.gui.info.InfoHooks;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.scores.Objective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Scoreboard Restyle and Titles Restyle (M1): while one is on, vanilla's sidebar or title is skipped and the module's
 * HUD element draws it instead. With both off nothing changes.
 * <ul>
 *   <li>The sidebar is skipped inside {@code displayScoreboardSidebar}, so the {@code EventRenderGUI} pre/post pair
 *   (core {@code HudMixin}) still fires around it, NoRender's skip (visuals {@code HudMixin}) still wins, and the
 *   Scoreboard tweak's wrap (pvptweaks {@code HudTweaksMixin}) just has nothing to place.</li>
 *   <li>The title is skipped at the head of {@code extractTitle}; the action bar stays vanilla.</li>
 * </ul>
 */
@Mixin(Hud.class)
public abstract class HudRestyleMixin {
    @Inject(method = "displayScoreboardSidebar", at = @At("HEAD"), cancellable = true)
    private void sigmaInfo$sidebar(GuiGraphicsExtractor graphics, Objective objective, CallbackInfo ci) {
        if (InfoHooks.restylesScoreboard()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractTitle", at = @At("HEAD"), cancellable = true)
    private void sigmaInfo$title(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (InfoHooks.restylesTitles()) {
            ci.cancel();
        }
    }
}
