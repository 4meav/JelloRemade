package com.mentalfrostbyte.mixin.j6render;

import com.mentalfrostbyte.jello.module.impl.render.j6.Ambience;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ambience: grass, leaf and water tints. Every block tint source asks these, chunk meshes and held items alike. */
@Mixin(BiomeColors.class)
abstract class BiomeColorsAmbienceMixin {
    @Inject(method = "getAverageGrassColor", at = @At("HEAD"), cancellable = true)
    private static void sigmaJ6$grass(BlockAndTintGetter level, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        int color = Ambience.grass();
        if (color >= 0) {
            cir.setReturnValue(color);
        }
    }

    @Inject(method = "getAverageFoliageColor", at = @At("HEAD"), cancellable = true)
    private static void sigmaJ6$foliage(BlockAndTintGetter level, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        int color = Ambience.foliage();
        if (color >= 0) {
            cir.setReturnValue(color);
        }
    }

    @Inject(method = "getAverageWaterColor", at = @At("HEAD"), cancellable = true)
    private static void sigmaJ6$water(BlockAndTintGetter level, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        int color = Ambience.water();
        if (color >= 0) {
            cir.setReturnValue(color);
        }
    }
}
