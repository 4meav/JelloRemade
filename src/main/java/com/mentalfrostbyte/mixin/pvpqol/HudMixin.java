package com.mentalfrostbyte.mixin.pvpqol;

import com.mentalfrostbyte.jello.module.impl.player.qol.LockSlots;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** LockSlots: the padlock on locked hotbar slots. */
@Mixin(Hud.class)
abstract class HudMixin {
    @Inject(method = "extractSlot", at = @At("TAIL"))
    private void sigmaPvpQol$lockIcon(GuiGraphicsExtractor graphics, int x, int y, DeltaTracker deltaTracker, Player player,
                                      ItemStack stack, int seed, CallbackInfo ci) {
        if (LockSlots.isLockedStack(LockSlots.active(), player.getInventory(), stack)) {
            graphics.nextStratum();
            LockSlots.drawLock(graphics, x, y);
        }
    }
}
