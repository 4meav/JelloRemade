package com.mentalfrostbyte.mixin.commands;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lane D: the last position sent to the server (upstream {@code lastReportedPosX/Y/Z}), for BlockUtil's rays. */
@Mixin(LocalPlayer.class)
public interface LocalPlayerAccessor {
	@Accessor("xLast")
	double sigmaD$getXLast();

	@Accessor("yLast")
	double sigmaD$getYLast();

	@Accessor("zLast")
	double sigmaD$getZLast();
}
