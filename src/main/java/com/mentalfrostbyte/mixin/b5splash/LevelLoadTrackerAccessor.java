package com.mentalfrostbyte.mixin.b5splash;

import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.server.level.progress.LevelLoadListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The integrated server's load stage, for the singleplayer screen's step name (board L3). */
@Mixin(LevelLoadTracker.class)
public interface LevelLoadTrackerAccessor {
    @Accessor("serverStage")
    LevelLoadListener.Stage b5splash$serverStage();
}
