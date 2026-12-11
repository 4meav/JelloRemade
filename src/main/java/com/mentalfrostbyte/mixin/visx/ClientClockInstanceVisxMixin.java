package com.mentalfrostbyte.mixin.visx;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.module.impl.render.visx.VisxHooks;
import net.minecraft.client.ClientClockManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * TimeChanger "Lock moon phase" (lane VISX). The overworld moon timeline steps one phase per 24000 clock ticks from
 * full moon at 0, so the client clocks report day {@code phase} with the same time of day. Works in either order with
 * lane M5's ClientClockInstanceMixin (which keeps the day and replaces the time of day).
 */
@Mixin(ClientClockManager.ClientClockInstance.class)
abstract class ClientClockInstanceVisxMixin {
    @ModifyReturnValue(method = "totalTicks", at = @At("RETURN"))
    private long sigmaVisx$moonPhase(long original) {
        int phase = VisxHooks.moonPhase;
        return phase < 0 ? original : phase * 24000L + Math.floorMod(original, 24000L);
    }
}
