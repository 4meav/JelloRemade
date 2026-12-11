package com.mentalfrostbyte.mixin.capture;

import com.mentalfrostbyte.jello.debug.capture.CaptureRunner;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lane V capture mode (development only): the backdrop photo is drawn where the old fork drew it
 * ({@code CaptureMode.beforeBlurPass}, after {@code renderWorld}): after the level, Sigma's world pass and its
 * after-world-pass tasks (HQ blur's capture of the world), before the GUI.
 */
@Mixin(GameRenderer.class)
public class GameRendererCaptureMixin {
    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void sigma$captureBackdrop(CallbackInfo ci) {
        CaptureRunner.drawBackdropAfterWorld();
    }
}
