package com.mentalfrostbyte.mixin.preview.dev;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** TODO(release-remove): lane PREVIEW's dev harness finds slot positions on screen (SIGMA_PREVIEW_TEST). */
@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenPreviewAccessor {
    @Accessor("leftPos")
    int sigmaPreview$getLeftPos();

    @Accessor("topPos")
    int sigmaPreview$getTopPos();
}
