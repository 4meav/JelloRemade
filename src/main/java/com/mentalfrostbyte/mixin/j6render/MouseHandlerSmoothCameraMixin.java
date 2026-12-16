package com.mentalfrostbyte.mixin.j6render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.render.j6.SmoothCamera;
import net.minecraft.client.MouseHandler;
import net.minecraft.util.SmoothDouble;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** SmoothCamera: the cinematic camera without touching the option, at the module's speed. */
@Mixin(MouseHandler.class)
abstract class MouseHandlerSmoothCameraMixin {
    @ModifyExpressionValue(method = "turnPlayer", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Options;smoothCamera:Z"))
    private boolean sigmaJ6$smoothCamera(boolean original) {
        return original || SmoothCamera.on();
    }

    @WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/SmoothDouble;getNewDeltaValue(DD)D"))
    private double sigmaJ6$smoothSpeed(SmoothDouble smooth, double targetDelta, double time, Operation<Double> original) {
        return original.call(smooth, targetDelta, time * SmoothCamera.speed());
    }
}
