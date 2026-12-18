package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderFire;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.sdhq.eventBus.EventBus;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * E20 {@link EventRenderFire}, both old sites, on the render thread:
 * <ul>
 *   <li>Each frame, before the first-person screen overlays ({@code submit}). Cancel hides the in-wall, water and fire
 *   overlays; the totem animation still plays.</li>
 *   <li>When the fire overlay is drawn ({@code submitFire}), with {@code fireHeight} 0.9: the value becomes the fire
 *   quads' alpha.</li>
 * </ul>
 */
@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectRendererMixin {
    @Unique
    private static final float SIGMA$DEFAULT_FIRE_ALPHA = 0.9F;
    @Unique
    private static float sigma$fireAlpha = SIGMA$DEFAULT_FIRE_ALPHA;
    @Unique
    private boolean sigma$hideOverlays;

    @Inject(method = "submit", at = @At("HEAD"))
    private void sigma$renderFire(float partialTicks, SubmitNodeCollector collector, PlayerRenderState playerState, CameraRenderState cameraState,
                                  boolean hideGui, CallbackInfo ci) {
        this.sigma$hideOverlays = false;
        if (EventBus.hasListeners(EventRenderFire.class)) {
            EventRenderFire event = new EventRenderFire();
            EventBus.call(event);
            this.sigma$hideOverlays = event.isCancelled();
        }
    }

    @WrapWithCondition(method = "submit", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;submitBlockSprite(Lnet/minecraft/resources/Identifier;FFFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V"))
    private boolean sigma$inWallOverlay(Identifier atlas, float u0, float v0, float u1, float v1, PoseStack poseStack, SubmitNodeCollector collector, int color) {
        return !this.sigma$hideOverlays;
    }

    @WrapWithCondition(method = "submit", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;submitWater(Lnet/minecraft/client/renderer/state/level/PlayerRenderState$WaterOverlay;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;)V"))
    private boolean sigma$waterOverlay(PlayerRenderState.WaterOverlay overlay, PoseStack poseStack, SubmitNodeCollector collector) {
        return !this.sigma$hideOverlays;
    }

    @WrapWithCondition(method = "submit", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;submitFire(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;)V"))
    private boolean sigma$fireOverlay(PoseStack poseStack, SubmitNodeCollector collector, TextureAtlasSprite sprite) {
        return !this.sigma$hideOverlays;
    }

    @Inject(method = "submitFire", at = @At("HEAD"))
    private static void sigma$fireHeight(PoseStack poseStack, SubmitNodeCollector collector, TextureAtlasSprite sprite, CallbackInfo ci) {
        sigma$fireAlpha = SIGMA$DEFAULT_FIRE_ALPHA;
        if (EventBus.hasListeners(EventRenderFire.class)) {
            EventRenderFire event = new EventRenderFire(SIGMA$DEFAULT_FIRE_ALPHA);
            EventBus.call(event);
            sigma$fireAlpha = event.getFireHeight();
        }
    }

    /** The fire quads are built later in the frame, from the value {@link #sigma$fireHeight} stored. */
    @ModifyArg(method = "buildFireQuad", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;buildSpriteQuad(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Matrix4f;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;FFFFFI)V"), index = 8)
    private static int sigma$fireAlpha(int color) {
        if (sigma$fireAlpha == SIGMA$DEFAULT_FIRE_ALPHA) {
            return color;
        }

        int alpha = Math.round(MthCompat.clamp(sigma$fireAlpha, 0.0F, 1.0F) * 255.0F);
        return alpha << 24 | color & 0xFFFFFF;
    }
}
