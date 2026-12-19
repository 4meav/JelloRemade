package com.mentalfrostbyte.mixin.b5ai;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.ai.jobs.JelloAiStartup;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Overlay;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lane b5-ai-engine: while a Jello AI job plans or works, no screen pauses singleplayer: the map, Jello AI's screens,
 * the inventory, chat, the game menu. A loading overlay still does.
 */
@Mixin(Gui.class)
public abstract class GuiAiRunMixin {
    @Shadow
    public abstract @Nullable Overlay overlay();

    @ModifyReturnValue(method = "isPausing", at = @At("RETURN"))
    private boolean b5ai$keepRunning(boolean pausing) {
        Overlay overlay = this.overlay();
        return pausing && (overlay != null && overlay.isPausing() || !JelloAiStartup.keepsWorldRunning());
    }
}
