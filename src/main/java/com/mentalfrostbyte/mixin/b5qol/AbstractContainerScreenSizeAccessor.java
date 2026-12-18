package com.mentalfrostbyte.mixin.b5qol;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** GUI Scale: a container panel's size, so a larger inventory scale still fits the window. */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenSizeAccessor {
    @Accessor("imageWidth")
    int jello$imageWidth();

    @Accessor("imageHeight")
    int jello$imageHeight();
}
