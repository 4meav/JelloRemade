package com.mentalfrostbyte.mixin.visuals;

import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * ShulkerInfo' Jello panel: the hovered slot widget (protected; 26.4.1 replaced the {@code hoveredSlot} field with
 * {@code getHoveredSlot()}, upstream read {@code ContainerScreen.hoveredSlot}).
 */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
    @Invoker("getHoveredSlot")
    @Nullable SlotWidget sigmaVisuals$getHoveredSlot();
}
