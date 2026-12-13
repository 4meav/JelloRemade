package com.mentalfrostbyte.mixin.pvptweaks;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.NameTagTweaks;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.TweakHooks;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * NameTag Tweaks: scale, text and background opacity and text shadow of the vanilla name tag drawing. Only tags that
 * reached {@code submitNameTag} (so vanilla chose to show them) are touched.
 */
@Mixin(SubmitNodeCollection.class)
public abstract class SubmitNodeCollectionMixin {
    @WrapOperation(
        method = "submitNameTag",
        at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V")
    )
    private void sigmaTweaks$tagScale(PoseStack poseStack, float x, float y, float z, Operation<Void> original) {
        NameTagTweaks module = TweakHooks.nameTag();
        float scale = module == null ? 1.0F : module.scale();
        original.call(poseStack, x * scale, y * scale, z * scale);
    }

    @WrapOperation(
        method = "submitNameTag",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;color(FI)I", ordinal = 0)
    )
    private int sigmaTweaks$tagBackground(float alpha, int rgb, Operation<Integer> original) {
        NameTagTweaks module = TweakHooks.nameTag();
        return original.call(module == null ? alpha : alpha * module.backgroundOpacity(), rgb);
    }

    @WrapOperation(
        method = "submitNameTag",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;color(FI)I", ordinal = 1)
    )
    private int sigmaTweaks$tagText(float alpha, int rgb, Operation<Integer> original) {
        NameTagTweaks module = TweakHooks.nameTag();
        return original.call(module == null ? alpha : alpha * module.textOpacity(), rgb);
    }

    @ModifyArg(
        method = "nameTag",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/feature/TextFeatureRenderer$Content$Text;<init>(FFLnet/minecraft/util/FormattedCharSequence;ZIII)V"),
        index = 3
    )
    private static boolean sigmaTweaks$tagShadow(boolean shadow) {
        NameTagTweaks module = TweakHooks.nameTag();
        return module == null ? shadow : module.textShadow(shadow);
    }
}
