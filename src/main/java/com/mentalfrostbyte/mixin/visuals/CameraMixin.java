package com.mentalfrostbyte.mixin.visuals;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.visuals.CameraController;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Freecam, FreeLook, Zoom, CameraTweaks (old CameraNoClip), and the camera-state parts of NoRender (NoHurtCam,
 * blindness/darkness sky). 26.3 computes position, rotation and FOV in {@code Camera.update} (game side) and copies
 * them into {@link CameraRenderState} in {@code extractRenderState}; the renderer only reads that state, so every
 * override here happens before or during extraction.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private @Nullable Entity entity;
    @Shadow
    private boolean detached;
    @Shadow
    private boolean isPanoramicMode;

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    protected abstract void setPosition(Vec3 position);

    /** FreeLook/Freecam: the camera looks where the controller looks, not where the player looks. */
    @ModifyExpressionValue(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
    private float sigma$cameraYaw(float original) {
        CameraController camera = VisualsHooks.camera;
        return camera != null ? camera.yaw() : original;
    }

    @ModifyExpressionValue(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
    private float sigma$cameraPitch(float original) {
        CameraController camera = VisualsHooks.camera;
        return camera != null ? camera.pitch() : original;
    }

    /** Freecam: own position; detached, so the local player is extracted and rendered where it really is. */
    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void sigma$freecam(float partialTicks, CallbackInfo ci) {
        CameraController camera = VisualsHooks.camera;
        if (camera != null && camera.ownsPosition()) {
            this.setRotation(camera.yaw(), camera.pitch());
            this.setPosition(camera.position(partialTicks));
            this.detached = true;
        }
    }

    /** CameraTweaks: third-person distance. */
    @ModifyArg(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getMaxZoom(F)F"))
    private float sigma$cameraDistance(float original) {
        return VisualsHooks.cameraDistance > 0.0F ? VisualsHooks.cameraDistance : original;
    }

    /** CameraTweaks (old CameraNoClip): the third-person camera is not pulled in front of blocks. */
    @Inject(method = "getMaxZoom", at = @At("HEAD"), cancellable = true)
    private void sigma$noClip(float cameraDist, CallbackInfoReturnable<Float> cir) {
        if (VisualsHooks.cameraNoClip) {
            cir.setReturnValue(cameraDist);
        }
    }

    /**
     * Base FOV, then Zoom, on the world FOV (the hand keeps its own HUD FOV). Vanilla multiplies the FOV option by the
     * sprint/speed modifier and then by the fluid and death factors, so rescaling the result by base/option is the same
     * as replacing the option and keeps those effects.
     */
    @ModifyReturnValue(method = "calculateFov", at = @At("RETURN"))
    private float sigma$fov(float fov) {
        if (this.isPanoramicMode) {
            return fov;
        }

        float base = VisualsHooks.baseFov;
        if (base > 0.0F) {
            fov *= base / this.minecraft.options.fov().get();
        }

        float divisor = VisualsHooks.advanceZoom();
        return divisor > 1.0001F ? fov / divisor : fov;
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void sigma$extract(CameraRenderState cameraState, DeltaTracker deltaTracker, CallbackInfo ci) {
        // NoRender "Hurt camera": a negative hurt time makes GameRenderer.bobHurt return before the tilt (the death roll stays).
        if (VisualsHooks.noHurtCam && cameraState.entityRenderState.isLiving) {
            cameraState.entityRenderState.hurtTime = -1.0F;
        }

        if ((VisualsHooks.noBlindness || VisualsHooks.noDarkness)
            && cameraState.entityRenderState.doesMobEffectBlockSky
            && this.entity instanceof LivingEntity living) {
            cameraState.entityRenderState.doesMobEffectBlockSky = living.hasEffect(MobEffects.BLINDNESS) && !VisualsHooks.noBlindness
                || living.hasEffect(MobEffects.DARKNESS) && !VisualsHooks.noDarkness;
        }

        // Freecam: no first-person screen effects (fire, water) from the player's head; the hand is skipped too.
        CameraController camera = VisualsHooks.camera;
        if (camera != null && camera.ownsPosition()) {
            cameraState.isFirstPerson = false;
        }
    }
}
