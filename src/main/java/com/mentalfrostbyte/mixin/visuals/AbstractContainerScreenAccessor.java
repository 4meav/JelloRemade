package com.mentalfrostbyte.mixin.visuals;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** BetterTooltips' Jello panel: the hovered slot (protected in 26.3, upstream read {@code ContainerScreen.hoveredSlot}). */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
    @Accessor("hoveredSlot")
    Slot sigmaVisuals$getHoveredSlot();
}
