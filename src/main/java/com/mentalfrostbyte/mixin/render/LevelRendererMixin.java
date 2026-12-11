package com.mentalfrostbyte.mixin.render;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands the entity silhouettes vanilla draws into its entity outline target to the compat world mode (R4, Jello
 * Shadow ESP's mask), before the outline post effect turns them into edges.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Shadow
    @Final
    private RenderTarget entityOutlineTarget;

    @Shadow
    private boolean currentFrameRendersEntityOutline;

    @Inject(method = "executeOutline", at = @At("TAIL"))
    private void sigma$captureEntitySilhouettes(CallbackInfo ci) {
        if (this.currentFrameRendersEntityOutline && this.entityOutlineTarget.getColorTexture() != null) {
            SigmaFrame.onEntityOutlineDrawn(this.entityOutlineTarget.getColorTexture());
        }
    }
}
