package com.mentalfrostbyte.mixin.compat.sodium;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mentalfrostbyte.jello.optivisuals.ClearWater;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Visuals, Clear water, on Sodium's fluid meshing, which never calls vanilla's {@code FluidRenderer}: each corner's
 * colour gets water's lower alpha before Sodium packs it. Applied only when Sodium is loaded ({@code CompatMixinPlugin}, plus {@code @Pseudo}); checked
 * against Sodium 0.9.4+mc26.3. Runs on the chunk builder's threads.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.DefaultFluidRenderer")
public abstract class SodiumFluidVisualsMixin {
    @WrapOperation(method = "updateQuad", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/api/util/ColorARGB;toABGR(I)I"))
    private int sigmaVisuals$clearWater(int argb, Operation<Integer> original, @Local(argsOnly = true) FluidState fluid) {
        return original.call(ClearWater.tint(argb, fluid));
    }
}
