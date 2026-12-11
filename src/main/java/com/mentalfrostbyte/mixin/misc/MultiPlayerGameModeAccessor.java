package com.mentalfrostbyte.mixin.misc;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * SpeedMine and Nuker: break progress of the block being mined (upstream {@code PlayerController.curBlockDamageMP})
 * and the 5-tick cooldown between blocks.
 */
@Mixin(MultiPlayerGameMode.class)
public interface MultiPlayerGameModeAccessor {
	@Accessor("destroyProgress")
	float sigmaMisc$getDestroyProgress();

	@Accessor("destroyProgress")
	void sigmaMisc$setDestroyProgress(float progress);

	@Accessor("destroyDelay")
	int sigmaMisc$getDestroyDelay();

	@Accessor("destroyDelay")
	void sigmaMisc$setDestroyDelay(int ticks);

	@Accessor("destroyBlockPos")
	BlockPos sigmaMisc$getDestroyBlockPos();
}
