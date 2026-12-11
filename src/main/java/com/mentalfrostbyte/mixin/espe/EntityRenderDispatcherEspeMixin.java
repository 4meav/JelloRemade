package com.mentalfrostbyte.mixin.espe;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.render.entityesp.EspeRender;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Chams / SkeletonESP: makes the submitting entity's flags current while its renderer submits (body, layers), so the
 * {@code SubmitNodeCollection} hook knows which model and item submits belong to a flagged entity.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherEspeMixin {
    @WrapOperation(
            method = "submit",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;submit(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V")
    )
    private void sigma$espeSubmit(EntityRenderer<?, ?> renderer, EntityRenderState state, PoseStack poseStack,
                                  SubmitNodeCollector collector, CameraRenderState camera, Operation<Void> original) {
        EspeRender.begin(renderer, state);
        try {
            original.call(renderer, state, poseStack, collector, camera);
        } finally {
            EspeRender.end();
        }
    }
}
