package com.mentalfrostbyte.mixin.replay;

import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayRecorder;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.PacketDecoder;
import net.minecraft.network.ProtocolInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Replay recorder: copies the frame the decoder is about to read (HEAD) and, once vanilla decoded it without error
 * (RETURN), hands the copy over. Read-only: the buffer's indices and the decoded packet are untouched.
 */
@Mixin(PacketDecoder.class)
abstract class PacketDecoderMixin {
	private static final String DECODE = "decode(Lio/netty/channel/ChannelHandlerContext;Lio/netty/buffer/ByteBuf;Ljava/util/List;)V";

	@Shadow
	@Final
	private ProtocolInfo<?> protocolInfo;

	@Unique
	private byte[] sigmaReplay$frame;

	@Inject(method = DECODE, at = @At("HEAD"))
	private void sigmaReplay$capture(ChannelHandlerContext ctx, ByteBuf in, List<Object> out, CallbackInfo ci) {
		this.sigmaReplay$frame = null;
		try {
			if (ReplayRecorder.wants(ctx.channel(), this.protocolInfo)) {
				byte[] frame = new byte[in.readableBytes()];
				in.getBytes(in.readerIndex(), frame);
				this.sigmaReplay$frame = frame;
			}
		} catch (Throwable t) {
			// Recording must never affect the connection.
			this.sigmaReplay$frame = null;
		}
	}

	@Inject(method = DECODE, at = @At("RETURN"))
	private void sigmaReplay$commit(ChannelHandlerContext ctx, ByteBuf in, List<Object> out, CallbackInfo ci) {
		byte[] frame = this.sigmaReplay$frame;
		if (frame == null) {
			return;
		}
		this.sigmaReplay$frame = null;
		try {
			if (!out.isEmpty()) {
				ReplayRecorder.record(ctx.channel(), this.protocolInfo, frame);
			}
		} catch (Throwable t) {
			// see above
		}
	}
}
