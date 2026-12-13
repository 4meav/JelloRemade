package com.mentalfrostbyte.mixin.replay;

import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayPlayback;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replay viewer: the camera is a spectator in every sense (noclip, flying, no interaction), whatever the tab list says.
 * {@code isSpectator} is declared on {@link Player} in 26.3 (LocalPlayer and AbstractClientPlayer inherit it), so the
 * hook sits there and only answers for the local player while a replay plays.
 */
@Mixin(Player.class)
abstract class PlayerReplayMixin {
	@Inject(method = "isSpectator", at = @At("HEAD"), cancellable = true)
	private void sigmaReplay$camera(CallbackInfoReturnable<Boolean> cir) {
		if ((Object) this instanceof LocalPlayer player && ReplayPlayback.isCameraPlayer(player)) {
			cir.setReturnValue(true);
		}
	}
}
