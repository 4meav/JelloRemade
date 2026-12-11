package com.mentalfrostbyte.mixin.capture;

import com.mentalfrostbyte.jello.debug.capture.CaptureRunner;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lane V capture mode (development only): scenario steps between frames, frame readback before the swapchain blit. */
@Mixin(Minecraft.class)
abstract class MinecraftCaptureMixin {
    @Inject(method = "renderFrame", at = @At("HEAD"))
    private void sigma$captureStep(boolean advanceGameTime, CallbackInfo ci) {
        CaptureRunner.beforeFrame((Minecraft) (Object) this);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void sigma$captureTick(CallbackInfo ci) {
        CaptureRunner.onTick();
    }

    @Inject(method = "renderFrame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render()V", shift = At.Shift.AFTER))
    private void sigma$captureFrame(boolean advanceGameTime, CallbackInfo ci) {
        CaptureRunner.afterRender((Minecraft) (Object) this);
    }
}
