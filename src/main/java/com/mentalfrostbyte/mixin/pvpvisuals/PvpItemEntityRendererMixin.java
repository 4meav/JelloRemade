package com.mentalfrostbyte.mixin.pvpvisuals;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.render.pvp.FlatItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 2D Items: instead of spinning about Y the item faces the camera and is squashed along the view axis, so the GUI
 * model (resolved by {@link PvpItemClusterRenderStateMixin}) shows as its flat inventory icon.
 */
@Mixin(ItemEntityRenderer.class)
public abstract class PvpItemEntityRendererMixin {
    @WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;rotate(Lcom/mojang/math/Axis;F)V"))
    private void sigma$pvpBillboard(PoseStack poseStack, Axis axis, float degrees, Operation<Void> original,
                                    ItemEntityRenderState state, PoseStack poseArg, SubmitNodeCollector collector, CameraRenderState camera) {
        FlatItems module = FlatItems.enabledModule();
        if (module == null) {
            original.call(poseStack, axis, degrees);
            return;
        }

        float size = module.size();
        poseStack.translate(0.0F, -0.35F, 0.0F);
        poseStack.rotate(camera.orientation);
        poseStack.scale(size, size, size * 0.01F);
    }
}
