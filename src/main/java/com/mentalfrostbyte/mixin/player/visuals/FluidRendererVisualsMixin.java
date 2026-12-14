package com.mentalfrostbyte.mixin.player.visuals;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mentalfrostbyte.jello.optivisuals.ClearWater;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Visuals, Clear water: water's tint gets a lower alpha before it is shaded onto every vertex of the face, so the
 * surface lets more of what is under it through. Runs on the chunk builder's threads.
 */
@Mixin(FluidRenderer.class)
public abstract class FluidRendererVisualsMixin {
    @ModifyExpressionValue(method = "tesselate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/color/block/BlockTintSource;colorInWorld(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I"))
    private int sigmaVisuals$clearWater(int tint, @Local(argsOnly = true) FluidState fluid) {
        return ClearWater.tint(tint, fluid);
    }
}
