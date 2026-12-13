package com.mentalfrostbyte.mixin.player;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** {@code Minecraft.rightClickDelay} (private in 26.3), for FastPlace and FastEat's "Fast Place" (upstream {@code mc.rightClickDelayTimer}). */
@Mixin(Minecraft.class)
public interface MinecraftRightClickDelayAccessor {
    @Accessor("rightClickDelay")
    int sigmaPlayer$getRightClickDelay();

    @Accessor("rightClickDelay")
    void sigmaPlayer$setRightClickDelay(int delay);
}
