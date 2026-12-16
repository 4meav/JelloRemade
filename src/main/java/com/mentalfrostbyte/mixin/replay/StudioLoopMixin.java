package com.mentalfrostbyte.mixin.replay;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.studio.export.Exporter;
import com.mentalfrostbyte.jello.studio.play.PlaneCapture;
import com.mentalfrostbyte.jello.studio.play.StudioRender;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The video export's clock (game ticks follow video frames, not real time) and its per-frame step. */
@Mixin(Minecraft.class)
abstract class StudioLoopMixin {
    @WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/DeltaTracker$Timer;advanceGameTime(J)I"))
    private int sigma$studioTime(DeltaTracker.Timer timer, long millis, Operation<Integer> original) {
        return original.call(timer, Exporter.gameMillis(millis));
    }

    @Inject(method = "renderFrame", at = @At("HEAD"))
    private void sigma$studioFrame(boolean advanceGameTime, CallbackInfo ci) {
        Exporter.beforeFrame((Minecraft) (Object) this);
        StudioRender.beforeFrame((Minecraft) (Object) this);
    }

    /** The finished frame, GUI included: the picture of a screen for a UI plane. */
    @Inject(method = "renderFrame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render()V", shift = At.Shift.AFTER))
    private void sigma$studioRendered(boolean advanceGameTime, CallbackInfo ci) {
        PlaneCapture.afterRender((Minecraft) (Object) this);
    }
}
