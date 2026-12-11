package com.mentalfrostbyte.mixin.preview;

import com.mentalfrostbyte.jello.preview.ItemHighlightRenderer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ItemHighlight's mark under hotbar (and offhand) slots. */
@Mixin(Hud.class)
abstract class HudPreviewMixin {
    @Inject(method = "extractSlot", at = @At("HEAD"))
    private void sigmaPreview$hotbarHighlight(GuiGraphicsExtractor graphics, int x, int y, DeltaTracker deltaTracker, Player player,
                                              ItemStack stack, int seed, CallbackInfo ci) {
        ItemHighlightRenderer.hotbarSlot(graphics, x, y, stack);
    }
}
