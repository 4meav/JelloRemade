package com.mentalfrostbyte.mixin.core;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 26.4 (CR-B5-MC): the cursor position fields lost their public getters. Read through {@code compat.MouseCompat}. */
@Mixin(MouseHandler.class)
public interface MouseHandlerPosAccessor {
    @Accessor("xpos")
    double sigma$xpos();

    @Accessor("ypos")
    double sigma$ypos();
}
