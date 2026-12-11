package com.mentalfrostbyte.mixin.menus;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Development screenshots ({@code DevShot}): pins the cursor so parallax matches lane V's "mouse 0 0" captures. */
@Mixin(MouseHandler.class)
public interface MouseHandlerAccessor {
    @Accessor("xpos")
    void sigma$setXpos(double xpos);

    @Accessor("ypos")
    void sigma$setYpos(double ypos);
}
