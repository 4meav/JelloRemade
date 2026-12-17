package com.mentalfrostbyte.mixin.legitmods;

import com.mentalfrostbyte.jello.module.impl.render.legit.UhcItemState;
import com.mentalfrostbyte.jello.module.impl.render.legit.UhcOverlay;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * UHC Overlay: {@code extractRenderState} records how big to draw the item, and {@code submit} scales the pose just
 * before it lifts the item by its bob, so the bigger model still rests on the ground and spins and bobs as before. Only
 * the drawing changes; the item and its pickup box stay the same.
 */
@Mixin(ItemEntityRenderer.class)
public abstract class LegitItemEntityRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V",
            at = @At("TAIL"))
    private void sigmaLegit$uhcExtract(ItemEntity entity, ItemEntityRenderState state, float partialTicks, CallbackInfo ci) {
        UhcOverlay module = UhcOverlay.active;
        ((UhcItemState) state).sigmaLegit$setUhcScale(module != null && module.isEnabled() ? module.scaleFor(entity.getItem()) : 1.0F);
    }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V", ordinal = 0))
    private void sigmaLegit$uhcScale(ItemEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera,
                                     CallbackInfo ci) {
        float scale = ((UhcItemState) state).sigmaLegit$uhcScale();
        if (scale != 1.0F) {
            poseStack.scale(scale, scale, scale);
        }
    }
}
