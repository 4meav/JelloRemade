package com.mentalfrostbyte.mixin.visuals;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SkyRenderer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * RearView: the sky renderer draws into the render target it was built with, not into the frame graph's main target,
 * so the rear pass swaps in its own for the length of the pass ({@code jello.visuals.RearViewRenderer}).
 */
@Mixin(LevelRenderer.class)
public interface LevelRendererAccessor {
    @Accessor("skyRenderer")
    @Nullable SkyRenderer sigma$getSkyRenderer();

    @Accessor("skyRenderer")
    void sigma$setSkyRenderer(@Nullable SkyRenderer skyRenderer);
}
