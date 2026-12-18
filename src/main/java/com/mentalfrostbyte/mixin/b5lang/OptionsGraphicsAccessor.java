package com.mentalfrostbyte.mixin.b5lang;

import net.minecraft.client.Options;
import net.minecraft.client.PreferredGraphicsApi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lane b5-settings (board S05b): the graphics choice this start was made with, to tell when a new one waits. */
@Mixin(Options.class)
public interface OptionsGraphicsAccessor {
    @Accessor("preferredGraphicsBackendFromStartup")
    PreferredGraphicsApi jello$graphicsAtStartup();
}
