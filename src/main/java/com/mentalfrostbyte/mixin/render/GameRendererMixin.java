package com.mentalfrostbyte.mixin.render;

import com.mentalfrostbyte.compat.pipeline.SigmaPipelines;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds the Sigma pipelines to the startup pipeline cache, so Sigma can draw during the startup reload. */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Inject(method = "preloadUiShader", at = @At("TAIL"))
    private static void sigma$preloadSigmaPipelines(ResourceManager resourceManager, CallbackInfo ci) {
        SigmaPipelines.preloadForStartup(resourceManager, RenderSystemAccessor.sigma$getFallbackPipelineCache());
    }
}
