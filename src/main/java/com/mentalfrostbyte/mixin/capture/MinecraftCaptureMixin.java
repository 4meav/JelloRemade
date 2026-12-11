package com.mentalfrostbyte.mixin.capture;

import com.mentalfrostbyte.jello.debug.capture.CaptureRunner;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lane V capture mode (development only): scenario steps between frames, frame readback before the swapchain blit. */
@Mixin(Minecraft.class)
abstract class MinecraftCaptureMixin {
    @Inject(method = "renderFrame", at = @At("HEAD"))
    private void sigma$captureStep(boolean advanceGameTime, CallbackInfo ci) {
        CaptureRunner.beforeFrame((Minecraft) (Object) this);
    }

    /** A fixed rate (one 16 ms capture frame), as in the old fork: TabGUI's slide speed depends on it. */
    @Inject(method = "getFps", at = @At("HEAD"), cancellable = true)
    private void sigma$captureFps(CallbackInfoReturnable<Integer> cir) {
        if (CaptureRunner.ENABLED) {
            cir.setReturnValue(62);
        }
    }

    /** {@code tick-clock true}: game ticks advance by the capture clock instead of real time. */
    @Redirect(method = "renderFrame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/DeltaTracker$Timer;advanceGameTime(J)I"))
    private int sigma$captureGameTime(DeltaTracker.Timer timer, long realMillis) {
        return timer.advanceGameTime(CaptureRunner.gameTimeMillis(realMillis));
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
