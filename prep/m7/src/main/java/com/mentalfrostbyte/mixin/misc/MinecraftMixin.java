package com.mentalfrostbyte.mixin.misc;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.world.Nuker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Nuker: while it is mining a block in survival, vanilla's "attack key not held" branch of {@code continueAttack}
 * must not abort it every tick (it sends ABORT_DESTROY_BLOCK and zeroes the progress, so non-instant blocks never
 * break; upstream had the same problem with {@code resetBlockRemoving}).
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@WrapOperation(
		method = "continueAttack",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;stopDestroyBlock()V")
	)
	private void sigmaMisc$keepNukerBreaking(MultiPlayerGameMode gameMode, Operation<Void> original) {
		if (!Nuker.isHoldingBreak()) {
			original.call(gameMode);
		}
	}
}
