package com.mentalfrostbyte.mixin.j6render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.render.j6.AspectRatio;
import net.minecraft.client.Camera;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * AspectRatio: the level's perspective is built for the chosen screen shape (the window stretches it), and the culling
 * frustum is at least as wide as that view.
 */
@Mixin(Camera.class)
abstract class CameraAspectRatioMixin {
    @WrapOperation(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setupPerspective(FFFFF)V"))
    private void sigmaJ6$aspect(Camera camera, float zNear, float zFar, float fov, float width, float height, Operation<Void> original) {
        float ratio = AspectRatio.ratio();
        original.call(camera, zNear, zFar, fov, ratio > 0.0F && height > 0.0F ? height * ratio : width, height);
    }

    @WrapOperation(method = "createProjectionMatrixForCulling", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4f;perspective(FFFFZ)Lorg/joml/Matrix4f;"))
    private Matrix4f sigmaJ6$cullAspect(Matrix4f matrix, float fovy, float aspect, float zNear, float zFar, boolean zZeroToOne, Operation<Matrix4f> original) {
        return original.call(matrix, fovy, Math.max(aspect, AspectRatio.ratio()), zNear, zFar, zZeroToOne);
    }
}
