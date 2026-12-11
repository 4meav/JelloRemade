package com.mentalfrostbyte.mixin.visuals;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.ClientClockManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Weather "Custom time" (TimeChanger). 26.x replaced the level day time with world clocks; the client copies of the
 * clocks report the chosen time of day, keeping the day count (moon phase). Only the client instances are touched, so
 * the integrated server is unaffected. Verify in game that every sky/attribute timeline reads these instances.
 */
@Mixin(ClientClockManager.ClientClockInstance.class)
public abstract class ClientClockInstanceMixin {
    @ModifyReturnValue(method = "totalTicks", at = @At("RETURN"))
    private long sigma$customTime(long original) {
        long time = VisualsHooks.customTime;
        return time < 0L ? original : Math.floorDiv(original, 24000L) * 24000L + time;
    }

    @ModifyReturnValue(method = "partialTick", at = @At("RETURN"))
    private float sigma$customTimePartial(float original) {
        return VisualsHooks.customTime < 0L ? original : 0.0F;
    }
}
