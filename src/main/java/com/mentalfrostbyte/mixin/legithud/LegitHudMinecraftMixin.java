package com.mentalfrostbyte.mixin.legithud;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mentalfrostbyte.jello.module.impl.gui.legit.F3Customizer;
import com.mentalfrostbyte.jello.module.impl.gui.legit.SystemResources;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Runs the GPU timer for System Resources and F3 Customizer too: vanilla only measures the load for its own F3 line. */
@Mixin(Minecraft.class)
public abstract class LegitHudMinecraftMixin {
    @ModifyExpressionValue(method = "renderFrame", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/debug/DebugScreenEntryList;isCurrentlyEnabled(Lnet/minecraft/resources/ResourceKey;)Z"))
    private boolean sigmaLegitHud$gpuTimer(boolean enabled) {
        return enabled || SystemResources.wantsGpuTimer() || F3Customizer.wantsGpuTimer();
    }
}
