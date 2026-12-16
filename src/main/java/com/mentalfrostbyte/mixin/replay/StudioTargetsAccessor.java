package com.mentalfrostbyte.mixin.replay;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Studio's export draws the world into targets of the video's size, swapped in for one offscreen render. */
@Mixin(GameRenderer.class)
public interface StudioTargetsAccessor {
    @Mutable
    @Accessor("mainRenderTarget")
    void sigma$setMainRenderTarget(RenderTarget target);

    @Accessor("hud3DTarget")
    RenderTarget sigma$hud3DTarget();

    @Mutable
    @Accessor("hud3DTarget")
    void sigma$setHud3DTarget(RenderTarget target);
}
