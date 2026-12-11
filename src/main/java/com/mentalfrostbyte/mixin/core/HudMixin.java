package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderGUI;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.scores.Objective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import team.sdhq.eventBus.EventBus;

/**
 * {@link EventRenderGUI} pre/post around the scoreboard sidebar (the {@code VanillaHudElements.SCOREBOARD} element),
 * only when an objective is shown, as the old hook in {@code IngameGui#renderIngameGui}. Cancel (pre) skips the sidebar
 * and the post event.
 */
@Mixin(Hud.class)
public abstract class HudMixin {

    @WrapOperation(method = "extractScoreboardSidebar", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;displayScoreboardSidebar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/world/scores/Objective;)V"))
    private void sigma$renderGui(Hud hud, GuiGraphicsExtractor graphics, Objective objective, Operation<Void> original) {
        EventRenderGUI pre = new EventRenderGUI(true, graphics);
        EventBus.call(pre);
        if (pre.isCancelled()) {
            return;
        }

        original.call(hud, graphics, objective);
        EventBus.call(new EventRenderGUI(false, graphics));
    }
}
