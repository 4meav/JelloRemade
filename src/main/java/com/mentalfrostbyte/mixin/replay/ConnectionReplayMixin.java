package com.mentalfrostbyte.mixin.replay;

import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayPlayback;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayRecorder;
import com.mentalfrostbyte.jello.studio.buffer.InstantReplay;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replay: drops the packets of the recorded session that would act on the viewer (only on the playback connection),
 * and ends a recording when its connection closes.
 */
@Mixin(Connection.class)
abstract class ConnectionReplayMixin {
	@Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
	private void sigmaReplay$filter(ChannelHandlerContext ctx, Packet<?> packet, CallbackInfo ci) {
		if (ReplayPlayback.shouldDrop((Connection) (Object) this, packet)) {
			ci.cancel();
		}
	}

	@Inject(method = "channelInactive", at = @At("HEAD"))
	private void sigmaReplay$closed(ChannelHandlerContext ctx, CallbackInfo ci) {
		ReplayRecorder.channelClosed(ctx.channel());
		InstantReplay.channelClosed(ctx.channel());
	}
}
