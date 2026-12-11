package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderEntity;
import com.mentalfrostbyte.jello.hooks.RenderEntityHolder;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.sdhq.eventBus.EventBus;

/**
 * E19 {@link EventRenderEntity} for living entities, render thread. 26.3 splits rendering into extraction (rotations
 * computed into the render state) and submission (model and layers queued), so:
 * <ul>
 *   <li>PRE fires once the rotations are extracted: yawOffset = body yaw, headYaw = body + head yaw, yaw = head yaw
 *   relative to the body, pitch. yawOffset/yaw/pitch are written back. The event travels on the render state.</li>
 *   <li>Cancelled at PRE: the entity, name tag included, is not submitted.</li>
 *   <li>{@code setRenderLayers(false)}: no layers (armor, held items, cape...).</li>
 *   <li>MID once the body pose is set, before the model is queued; POST after model and layers, before the name
 *   tag.</li>
 * </ul>
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    @Inject(
            method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;isEntityUpsideDown(Lnet/minecraft/world/entity/LivingEntity;)Z")
    )
    private void sigma$renderEntityPre(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
        RenderEntityHolder holder = (RenderEntityHolder) state;
        if (!EventBus.hasListeners(EventRenderEntity.class)) {
            holder.sigma$setRenderEntity(null);
            return;
        }

        EventRenderEntity event = new EventRenderEntity(state.bodyRot, state.bodyRot + state.yRot, state.yRot, state.xRot, partialTicks, entity);
        EventBus.call(event);
        state.bodyRot = event.getYawOffset();
        state.yRot = event.getYaw();
        state.xRot = event.getPitch();
        holder.sigma$setRenderEntity(event);
    }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"), cancellable = true)
    private void sigma$renderEntitySkip(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
        EventRenderEntity event = ((RenderEntityHolder) state).sigma$getRenderEntity();
        if (event != null && event.isCancelled()) {
            ci.cancel();
        }
    }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;isBodyVisible(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)Z"))
    private void sigma$renderEntityMid(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
        sigma$dispatch(state, EventRenderEntity.RenderState.MID);
    }

    @ModifyExpressionValue(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;shouldRenderLayers(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)Z"))
    private boolean sigma$renderEntityLayers(boolean render, LivingEntityRenderState state) {
        EventRenderEntity event = ((RenderEntityHolder) state).sigma$getRenderEntity();
        return render && (event == null || event.shouldRenderLayers());
    }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"))
    private void sigma$renderEntityPost(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
        sigma$dispatch(state, EventRenderEntity.RenderState.POST);
    }

    private static void sigma$dispatch(LivingEntityRenderState state, EventRenderEntity.RenderState stage) {
        EventRenderEntity event = ((RenderEntityHolder) state).sigma$getRenderEntity();
        if (event != null) {
            event.setState(stage);
            EventBus.call(event);
        }
    }
}
