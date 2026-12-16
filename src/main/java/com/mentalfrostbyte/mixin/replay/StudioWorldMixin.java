package com.mentalfrostbyte.mixin.replay;

import com.llamalad7.mixinextras.sugar.Local;
import com.mentalfrostbyte.jello.studio.play.StudioRender;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The world is drawn, the hand is not: depth of field and the Studio preview. Before Sigma's own world overlays. */
@Mixin(value = GameRenderer.class, priority = 900)
abstract class StudioWorldMixin {
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render3dHud(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V"))
    private void sigma$studioWorld(CallbackInfo ci, @Local CameraRenderState cameraState) {
        StudioRender.afterWorld(((GameRenderer) (Object) this).mainRenderTarget(), cameraState);
    }
}
