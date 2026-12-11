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
	float sigma$getDestroyProgress();

	@Accessor("destroyProgress")
	void sigma$setDestroyProgress(float progress);

	@Accessor("destroyDelay")
	int sigma$getDestroyDelay();

	@Accessor("destroyDelay")
	void sigma$setDestroyDelay(int ticks);

	@Accessor("destroyBlockPos")
	BlockPos sigma$getDestroyBlockPos();
}
