package com.mentalfrostbyte.mixin.render;

import com.llamalad7.mixinextras.sugar.Local;
import com.mentalfrostbyte.compat.gl.Blur116;
import com.mentalfrostbyte.compat.gl.GuiItemPip;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.compat.pipeline.SigmaPipelines;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    /**
     * Registers the Sigma GUI renderers with Fabric before the GuiRenderer exists (Fabric closes its registry at the end
     * of this constructor).
     */
    @Inject(method = "<init>", at = @At(value = "NEW", target = "net/minecraft/client/gui/render/GuiRenderer"))
    private void sigma$registerGuiRenderers(CallbackInfo ci) {
        GuiItemPip.register();
    }

    /** Adds the Sigma pipelines to the startup pipeline cache, so Sigma can draw during the startup reload. */
    @Inject(method = "preloadUiShader", at = @At("TAIL"))
    private static void sigma$preloadSigmaPipelines(ResourceManager resourceManager, CallbackInfo ci) {
        SigmaPipelines.preloadForStartup(resourceManager, RenderSystemAccessor.sigma$getFallbackPipelineCache());
    }

    /**
     * The 1.16 {@code EventRender3D} point: after the level is drawn (main pass, translucents, particles, weather),
     * before the hand, with the level projection still current.
     */
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render3dHud(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V"))
    private void sigma$worldPass(CallbackInfo ci, @Local Matrix4f projectionMatrix, @Local CameraRenderState cameraState) {
        SigmaFrame.runWorldPass(projectionMatrix, cameraState.viewRotationMatrix, cameraState.depthFar);
    }

    /** The finished frame (world and GUI) is copied back for {@code glReadPixels} when one is due. */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V", shift = At.Shift.AFTER))
    private void sigma$readbackAfterGui(CallbackInfo ci) {
        SigmaFrame.afterGuiRendered();
    }

    /**
     * 1.16's GUI screen blur ({@code RenderUtil2.blur}) was the game renderer's post shader: applied to the level
     * (hand included) after the other post effects, before the HUD and screens.
     */
    @Inject(method = "applyPostEffects", at = @At("TAIL"))
    private void sigma$screenBlur(CallbackInfo ci) {
        if (RenderUtil2.blurActive) {
            Blur116.applyScreenBlur(((GameRenderer) (Object) this).mainRenderTarget(), RenderUtil2.blurRadius);
        }
    }
}
