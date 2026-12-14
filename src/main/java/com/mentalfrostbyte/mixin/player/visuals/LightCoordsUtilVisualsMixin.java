package com.mentalfrostbyte.mixin.player.visuals;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.optivisuals.DynamicLights;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Visuals, Dynamic lights: a block's light, as block and fluid meshes, block entities and smooth lighting ask for it,
 * is raised to the dynamic light there. Runs on the chunk builder's threads.
 */
@Mixin(LightCoordsUtil.class)
public abstract class LightCoordsUtilVisualsMixin {
    @ModifyReturnValue(method = "getLightCoords(Lnet/minecraft/util/LightCoordsUtil$BrightnessGetter;Lnet/minecraft/world/level/BlockAndLightGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
            at = @At("RETURN"))
    private static int sigmaVisuals$dynamicLight(int packed, LightCoordsUtil.BrightnessGetter getter, BlockAndLightGetter level,
                                                 BlockState state, BlockPos pos) {
        return DynamicLights.raise(packed, pos);
    }
}
