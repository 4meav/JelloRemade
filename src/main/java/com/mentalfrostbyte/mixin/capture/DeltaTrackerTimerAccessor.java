package com.mentalfrostbyte.mixin.capture;

import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lane V capture mode (development only): {@code tick-clock true} restarts the game-tick timer at partial tick 0. */
@Mixin(DeltaTracker.Timer.class)
public interface DeltaTrackerTimerAccessor {
    @Accessor("lastMs")
    void sigma$setLastMs(long lastMs);

    @Accessor("deltaTickResidual")
    void sigma$setDeltaTickResidual(float residual);
}
