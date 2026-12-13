package com.mentalfrostbyte.mixin.pvpqol;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.player.qol.MinimalBobbing;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * MinimalBobbing: scales the bob applied to the world projection in {@code renderLevel}. The hand's own call in
 * {@code renderItemInHand} is untouched, so the hand keeps bobbing.
 */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;bobView(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void sigmaPvpQol$minimalBob(GameRenderer self, CameraRenderState camera, PoseStack poseStack, Operation<Void> original) {
        MinimalBobbing module = MinimalBobbing.active();
        if (module == null) {
            original.call(self, camera, poseStack);
            return;
        }

        float bob = camera.entityRenderState.bob;
        camera.entityRenderState.bob = bob * module.strength();
        try {
            original.call(self, camera, poseStack);
        } finally {
            camera.entityRenderState.bob = bob;
        }
    }
}
