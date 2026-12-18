package com.mentalfrostbyte.mixin.b5splash;

import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LevelLoadingScreen.class)
public interface LevelLoadingScreenAccessor {
    @Accessor("loadTracker")
    LevelLoadTracker b5splash$loadTracker();

    @Accessor("reason")
    LevelLoadingScreen.Reason b5splash$reason();

    @Accessor("smoothedProgress")
    float b5splash$smoothedProgress();
}
