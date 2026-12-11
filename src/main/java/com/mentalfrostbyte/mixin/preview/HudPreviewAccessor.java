package com.mentalfrostbyte.mixin.preview;

import net.minecraft.client.gui.Hud;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** InventoryPreview's held-item preview follows vanilla's held-item name timer. */
@Mixin(Hud.class)
public interface HudPreviewAccessor {
    @Accessor("toolHighlightTimer")
    int sigmaPreview$getToolHighlightTimer();

    @Accessor("lastToolHighlight")
    ItemStack sigmaPreview$getLastToolHighlight();
}
