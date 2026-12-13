package com.mentalfrostbyte.mixin.visuals;

import com.mentalfrostbyte.jello.visuals.ItemPhysicsState;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.render.ItemPhysics;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ItemPhysics (upstream's patched {@code ItemRenderer.render}). 26.3 splits the renderer: {@code extractRenderState}
 * records whether the item is on the ground ({@link ItemPhysicsState}), {@code submit} poses it. "Disable Floating"
 * pins the bob's sine at -1 (bob 0); the spin about Y is replaced by upstream's pose. With the module off nothing
 * changes.
 */
@Mixin(ItemEntityRenderer.class)
public abstract class ItemEntityRendererMixin {
    /** Vanilla's FLAT_ITEM_DEPTH_THRESHOLD: thicker models are 3D. */
    private static final double SIGMA$FLAT_DEPTH = 0.0625;

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V",
            at = @At("TAIL"))
    private void sigma$extractOnGround(ItemEntity entity, ItemEntityRenderState state, float partialTick, CallbackInfo ci) {
        ((ItemPhysicsState) state).sigma$setOnGround(entity.onGround());
    }

    @WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;sin(D)F"))
    private float sigma$disableFloating(double angle, Operation<Float> original) {
        ItemPhysics physics = ItemPhysics.active;
        if (physics != null && physics.getBooleanValueFromSettingName("Disable Floating")) {
            return -1.0F;
        }
        return original.call(angle);
    }

    @WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;rotate(Lcom/mojang/math/Axis;F)V"))
    private void sigma$pose(PoseStack poseStack, Axis axis, float degrees, Operation<Void> original,
                            ItemEntityRenderState state, PoseStack poseArg, SubmitNodeCollector collector, CameraRenderState camera) {
        ItemPhysics physics = ItemPhysics.active;
        if (physics == null) {
            original.call(poseStack, axis, degrees);
            return;
        }

        boolean onGround = ((ItemPhysicsState) state).sigma$isOnGround();
        if (!onGround && physics.getBooleanValueFromSettingName("Enable Gravity")) {
            float speed = 5.0F * physics.getNumberValueBySettingName("Gravity Value");
            poseStack.rotate(Axis.ZP, Mth.wrapDegrees(state.ageInTicks * speed));
            poseStack.rotate(Axis.YP, Mth.wrapDegrees(-state.ageInTicks * speed));
        }

        if (onGround || physics.getBooleanValueFromSettingName("Loaf Always")) {
            poseStack.rotate(Axis.XP, 90.0F);
            poseStack.translate(0.0F, -0.1F, 0.0F);
        }

        if (state.item.getModelBoundingBox().getZsize() > SIGMA$FLAT_DEPTH) {
            poseStack.scale(0.8F, 0.8F, 0.8F);
        }
    }
}
