package com.mentalfrostbyte.mixin.world;

import com.mentalfrostbyte.jello.module.impl.world.survival.NoGhostBlocks;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * NoGhostBlocks (lane j6-world): skips the client-side removal of a block the player broke, so the block stays until
 * the server's block update removes it. The break packets and their prediction sequence numbers are unchanged.
 */
@Mixin(MultiPlayerGameMode.class)
abstract class MultiPlayerGameModeWorldMixin {
	@Inject(method = "destroyBlock", at = @At("HEAD"), cancellable = true)
	private void sigmaWorld$waitForServer(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
		NoGhostBlocks module = NoGhostBlocks.active();
		if (module != null && module.waitsForServer()) {
			cir.setReturnValue(false);
		}
	}
}
