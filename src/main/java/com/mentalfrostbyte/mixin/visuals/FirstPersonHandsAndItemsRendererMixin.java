package com.mentalfrostbyte.mixin.visuals;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.mentalfrostbyte.jello.visuals.HandAnimations;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * OldHitting. The old hook (EventHandAnimation) fired only in the default "not using an item" branch of the
 * first-person item renderer: the X/Y/Z offset is applied there, and while "blocking" with a sword the vanilla equip
 * and swing transforms are replaced by the selected 1.7-style animation. Ordinals: {@code applyItemArmTransform} #4
 * and {@code applyItemSwingAnimation} #1 are the default branch in 26.4.1's {@code submitArmWithItem} (26.3 called
 * {@code swingArm} #2 there; 26.4.1 moved the swing into {@code applyItemSwingAnimation}).
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonHandsAndItemsRendererMixin {
    @WrapOperation(
        method = "submitArmWithItem",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;applyItemArmTransform(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/HumanoidArm;F)V",
            ordinal = 4
        )
    )
    private void sigma$oldHitting(
        FirstPersonHandsAndItemsRenderer renderer,
        PoseStack poseStack,
        HumanoidArm arm,
        float inverseArmHeight,
        Operation<Void> original,
        @Local(argsOnly = true, ordinal = 2) float attack,
        @Local(argsOnly = true) ItemStack itemStack,
        @Share("sigmaSkipSwing") LocalBooleanRef skipSwing
    ) {
        skipSwing.set(false);
        HandAnimations.Settings settings = VisualsHooks.handAnimation;
        if (settings == null) {
            original.call(renderer, poseStack, arm, inverseArmHeight);
            return;
        }

        poseStack.translate(settings.x, settings.y, settings.z);
        if (arm != HumanoidArm.LEFT && itemStack.is(ItemTags.SWORDS) && settings.blocking.getAsBoolean()) {
            HandAnimations.apply(settings.mode, attack, poseStack);
            skipSwing.set(true);
            return;
        }

        original.call(renderer, poseStack, arm, inverseArmHeight);
    }

    @WrapWithCondition(
        method = "submitArmWithItem",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;applyItemSwingAnimation(Lnet/minecraft/world/InteractionHand;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/LivingEntity$SwingDescription;ILnet/minecraft/world/entity/HumanoidArm;)V",
            ordinal = 1
        )
    )
    private boolean sigma$skipVanillaSwing(
        FirstPersonHandsAndItemsRenderer renderer,
        InteractionHand hand,
        float animation,
        PoseStack poseStack,
        LivingEntity.@Nullable SwingDescription swing,
        int invert,
        HumanoidArm arm,
        @Share("sigmaSkipSwing") LocalBooleanRef skipSwing
    ) {
        return !skipSwing.get();
    }
}
