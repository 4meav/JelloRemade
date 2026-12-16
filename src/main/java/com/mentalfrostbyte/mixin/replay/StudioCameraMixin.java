package com.mentalfrostbyte.mixin.replay;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.studio.model.CameraPath;
import com.mentalfrostbyte.jello.studio.play.Director;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Studio's camera path and free view. Applied after the Freecam/FreeLook overrides, so the path wins. */
@Mixin(value = Camera.class, priority = 1500)
abstract class StudioCameraMixin {
    @Shadow
    @Final
    private Quaternionf rotation;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void sigma$studioCamera(float partialTicks, CallbackInfo ci) {
        CameraPath.Pose pose = sigma$pose((Object) this);
        if (pose == null) {
            return;
        }
        this.setRotation(pose.yaw(), pose.pitch());
        this.setPosition(pose.x(), pose.y(), pose.z());
        if (pose.roll() != 0.0F) {
            this.rotation.rotateZ((float) Math.toRadians(pose.roll()));
        }
    }

    @ModifyReturnValue(method = "calculateFov", at = @At("RETURN"))
    private float sigma$studioFov(float original) {
        CameraPath.Pose pose = sigma$pose((Object) this);
        return pose == null ? original : pose.fov();
    }

    private static CameraPath.Pose sigma$pose(Object camera) {
        return camera == Minecraft.getInstance().gameRenderer.mainCamera() ? Director.cameraOverride() : null;
    }
}
