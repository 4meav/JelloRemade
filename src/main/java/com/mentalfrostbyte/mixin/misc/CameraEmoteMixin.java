package com.mentalfrostbyte.mixin.misc;

import com.mentalfrostbyte.jello.cosmetics.EmotePlayer;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Emotes: while an emote starts or ends, the camera swings round the player between the view it had (first person or
 * from behind) and the front view, instead of cutting. Vanilla's front view applies the rest of the time. Skipped for
 * Freecam and FreeLook (lane M5's camera owns the view) and for RearView's second camera.
 */
@Mixin(Camera.class)
public abstract class CameraEmoteMixin {
    @Shadow
    private @Nullable Entity entity;
    @Shadow
    private boolean detached;
    @Shadow
    private float eyeHeight;
    @Shadow
    private float eyeHeightOld;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Shadow
    protected abstract void move(float forwards, float up, float right);

    @Shadow
    protected abstract float getMaxZoom(float distance);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void sigma$emoteSwing(float partialTicks, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        Entity entity = this.entity;
        if (entity == null || entity != mc.player || (Object) this != mc.gameRenderer.mainCamera() || VisualsHooks.camera != null
                || entity.isPassenger()) {
            return;
        }
        float swing = EmotePlayer.cameraSwing();
        CameraType from = EmotePlayer.swingFrom();
        if (swing < 0.0F || from == null) {
            return;
        }

        float yaw = entity.getViewYRot(partialTicks);
        float pitch = entity.getViewXRot(partialTicks);
        float full = 4.0F * (entity instanceof LivingEntity living ? living.getScale() : 1.0F);
        // From first person the camera backs out of the head quickly, then circles.
        float distance = from.isFirstPerson() ? full * (1.0F - (1.0F - swing) * (1.0F - swing)) : full;
        this.setRotation(yaw + 180.0F * swing, Mth.lerp(swing, pitch, -pitch));
        this.setPosition(new Vec3(Mth.lerp(partialTicks, entity.xo, entity.getX()),
                Mth.lerp(partialTicks, entity.yo, entity.getY()) + Mth.lerp(partialTicks, this.eyeHeightOld, this.eyeHeight),
                Mth.lerp(partialTicks, entity.zo, entity.getZ())));
        if (distance > 0.0F) {
            this.move(-this.getMaxZoom(distance), 0.0F, 0.0F);
        }
        // Too close and the inside of the head would show.
        this.detached = distance > 0.5F;
    }
}
