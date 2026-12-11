package com.mentalfrostbyte.mixin.espe;

import com.mentalfrostbyte.jello.module.impl.render.entityesp.EspeRender;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** SkeletonESP / Chams: a frame's entity submission starts; per-frame data is reset ({@link EspeRender#beginFrame}). */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererEspeMixin {
    @Inject(method = "submitFeatures", at = @At("HEAD"))
    private void sigma$espeBeginFrame(CallbackInfo ci) {
        EspeRender.beginFrame();
    }
}
