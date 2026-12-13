package com.mentalfrostbyte.mixin.pvptweaks;

import com.llamalad7.mixinextras.sugar.Local;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.ItemCustomizer;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.TweakHooks;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ItemCustomizer: runs right after {@code submitArmWithItem} opens its pose, before any vanilla equip, swing or use
 * transform, so the offset, rotation and scale apply on top of whatever animation plays (OldHitting's included).
 * Empty hands and maps are left alone.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonItemTweaksMixin {
    @Inject(
        method = "submitArmWithItem",
        at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER)
    )
    private void sigmaTweaks$customize(
        CallbackInfo ci,
        @Local(argsOnly = true) InteractionHand hand,
        @Local(argsOnly = true) ItemStack itemStack,
        @Local(argsOnly = true) PoseStack poseStack,
        @Local HumanoidArm arm
    ) {
        ItemCustomizer module = TweakHooks.itemCustomizer();
        if (module != null && !itemStack.isEmpty() && !itemStack.has(DataComponents.MAP_ID)) {
            module.apply(poseStack, hand, arm);
        }
    }
}
