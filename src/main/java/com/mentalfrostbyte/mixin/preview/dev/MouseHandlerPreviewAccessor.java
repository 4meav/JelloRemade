package com.mentalfrostbyte.mixin.preview.dev;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** TODO(release-remove): lane PREVIEW's dev harness puts the cursor over slots (SIGMA_PREVIEW_TEST). */
@Mixin(MouseHandler.class)
public interface MouseHandlerPreviewAccessor {
    @Accessor("xpos")
    void sigmaPreview$setXpos(double xpos);

    @Accessor("ypos")
    void sigmaPreview$setYpos(double ypos);
}
