package com.mentalfrostbyte.mixin.render;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read access to the startup pipeline cache, so Sigma pipelines can be preloaded into it. */
@Mixin(RenderSystem.class)
public interface RenderSystemAccessor {
    @Accessor("fallbackPipelineCache")
    static PipelineCache sigma$getFallbackPipelineCache() {
        throw new AssertionError();
    }
}
