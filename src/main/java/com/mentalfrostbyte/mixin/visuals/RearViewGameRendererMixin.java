package com.mentalfrostbyte.mixin.visuals;

import com.mentalfrostbyte.jello.visuals.RearViewRenderer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * RearView's second camera. The rear pass runs once the frame's level and post effects are drawn and before the GUI,
 * so the HUD shows this frame's rear view; during it, {@code mainRenderTarget()} answers with the rear target, which is
 * where {@code LevelRenderer} (the only level code that asks) imports its "main" target from.
 */
@Mixin(GameRenderer.class)
public abstract class RearViewGameRendererMixin {
    @Shadow
    @Final
    private CrossFrameResourcePool resourcePool;

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/fog/FogRenderer;endFrame()V"))
    private void sigma$rearView(CallbackInfo ci) {
        RearViewRenderer.renderIfRequested((GameRenderer) (Object) this, this.resourcePool);
    }

    @Inject(method = "mainRenderTarget", at = @At("HEAD"), cancellable = true)
    private void sigma$rearViewTarget(CallbackInfoReturnable<RenderTarget> cir) {
        RenderTarget target = RearViewRenderer.redirectedTarget();
        if (target != null) {
            cir.setReturnValue(target);
        }
    }
}
