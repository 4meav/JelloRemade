package com.mentalfrostbyte.mixin.visuals;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.module.impl.render.XRay;
import com.mentalfrostbyte.jello.visuals.CameraController;
import com.mentalfrostbyte.jello.visuals.RearViewRenderer;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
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
 * Freecam, FreeLook, Zoom, CameraNoClip, RearView's camera, and the camera-state parts of NoRender (NoHurtCam,
 * blindness/darkness sky). 26.3 computes position, rotation and FOV in {@code Camera.update} (game side) and copies
 * them into {@link CameraRenderState} in {@code extractRenderState}; the renderer only reads that state, so every
 * override here happens before or during extraction.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
    /** Squared distance from the eyes within which Freecam's camera is in the player's head: the player isn't drawn. */
    private static final double sigma$IN_HEAD = 0.36;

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

    /** RearView's second camera ({@link RearViewRenderer}), which ignores Freecam, FreeLook, Zoom and custom FOV. */
    private boolean sigma$isRearView() {
        return (Object) this == RearViewRenderer.camera();
    }

    /**
     * Freecam below the ground: solid blocks hide nothing from a camera that can be inside them, so the game must draw
     * every chunk section there. (Vanilla does this only for a spectator inside a solid block.) Going by the ground
     * level rather than the block the camera is in keeps it steady while the camera flies in and out of caves. Set per
     * frame in the camera state, which vanilla, Sodium and EntityCulling read, so XRay and Freecam can't undo each other.
     */
    private boolean sigma$isUnderground() {
        CameraController camera = VisualsHooks.camera;
        Camera self = (Camera) (Object) this;
        if (camera == null || !camera.ownsPosition() || this.minecraft.level == null || this.sigma$isRearView()) {
            return false;
        }

        BlockPos at = self.blockPosition();
        return at.getY() < this.minecraft.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
    }

    /** FreeLook/Freecam: the camera looks where the controller looks, not where the player looks. */
    @ModifyExpressionValue(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
    private float sigma$cameraYaw(float original) {
        CameraController camera = VisualsHooks.camera;
        return camera != null && camera.capturesLook() && !this.sigma$isRearView() ? camera.yaw() : original;
    }

    @ModifyExpressionValue(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
    private float sigma$cameraPitch(float original) {
        CameraController camera = VisualsHooks.camera;
        return camera != null && camera.capturesLook() && !this.sigma$isRearView() ? camera.pitch() : original;
    }

    /**
     * Freecam: own position; detached, so the local player is extracted and rendered where it really is. While a
     * Freecam glides back, the view blends from where it left off to the view vanilla just computed (first or third
     * person), and the camera is dropped once it arrives.
     * <p>
     * RearView: the player's eyes, turned round (1.16 added 180 to the player's yaw for its render), never detached,
     * so the player itself is not drawn, whatever the camera type.
     */
    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void sigma$freecam(float partialTicks, CallbackInfo ci) {
        if (this.sigma$isRearView()) {
            if (this.entity != null) {
                this.setPosition(this.entity.getEyePosition(partialTicks));
                this.setRotation(this.entity.getViewYRot(partialTicks) + 180.0F, this.entity.getViewXRot(partialTicks));
            }
            this.detached = false;
            return;
        }

        CameraController camera = VisualsHooks.camera;
        if (camera == null || !camera.ownsPosition()) {
            return;
        }

        if (!camera.isReturning()) {
            Vec3 at = camera.position(partialTicks);
            this.setRotation(camera.yaw(), camera.pitch());
            this.setPosition(at);
            // Freecam starts in the player's head: the player shows once the camera is out of it.
            this.detached = this.entity == null || at.distanceToSqr(this.entity.getEyePosition(partialTicks)) > sigma$IN_HEAD;
            return;
        }

        Camera self = (Camera) (Object) this;
        Vec3 to = self.position();
        float toYaw = self.yRot();
        float toPitch = self.xRot();
        float t = camera.returnProgress();
        Vec3 from = camera.returnFrom();
        Vec3 at = from.lerp(to, t);
        this.setPosition(at);
        this.setRotation(camera.returnYaw() + Mth.wrapDegrees(toYaw - camera.returnYaw()) * t, Mth.lerp(t, camera.returnPitch(), toPitch));
        // The player shows until the camera is nearly back in its head (in third person it shows anyway).
        this.detached = this.detached || at.distanceToSqr(to) > sigma$IN_HEAD;
        if (t >= 1.0F && VisualsHooks.camera == camera) {
            VisualsHooks.camera = null;
        }
    }

    /** CameraNoClip: third-person distance. */
    @ModifyArg(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getMaxZoom(F)F"))
    private float sigma$cameraDistance(float original) {
        return VisualsHooks.cameraDistance > 0.0F ? VisualsHooks.cameraDistance : original;
    }

    /** CameraNoClip: the third-person camera is not pulled in front of blocks. */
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

        if (this.sigma$isRearView()) {
            return fov * RearViewRenderer.fov / this.minecraft.options.fov().get();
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

        if (XRay.active != null || this.sigma$isUnderground()) {
            cameraState.smartCull = false;
        }

        if (this.sigma$isRearView()) {
            cameraState.isFirstPerson = true;
            return;
        }

        // Freecam: no first-person screen effects (fire, water) from the player's head; the hand is skipped too.
        CameraController camera = VisualsHooks.camera;
        if (camera != null && camera.ownsPosition() && (this.detached || !camera.isReturning())) {
            cameraState.isFirstPerson = false;
        }
    }
}
