package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.event.impl.game.network.PacketSender;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.sdhq.eventBus.EventBus;

import java.util.ArrayList;
import java.util.List;

/**
 * E02 {@link EventReceivePacket} and E05 {@link EventSendPacket}, on the client's connection only (the old hooks also
 * fired for the integrated server's side of a singleplayer connection).
 * <p>
 * Receive runs on the read path only (Netty thread), before the packet is handled or queued for the main thread, as
 * before: cancel drops it, {@code setPacket} replaces it. A module that replays a packet later through
 * {@code Packet#handle} (DelayAntiKB) does not see it again. A bundle fires first as a whole, then once per packet inside
 * it, also on the read path; dropped or replaced sub-packets rebuild the bundle.
 * <p>
 * Send hooks the 3-argument {@code send}, which the shorter overloads call. Cancel drops the packet.
 * {@link PacketSender#sendNoEventPacket} skips the event.
 */
@Mixin(Connection.class)
public abstract class ConnectionMixin {

    @WrapMethod(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V")
    private void sigma$receivePacket(ChannelHandlerContext context, Packet<?> packet, Operation<Void> original) {
        if (((Connection) (Object) this).getReceiving() == PacketFlow.CLIENTBOUND && EventBus.hasListeners(EventReceivePacket.class)) {
            EventReceivePacket event = new EventReceivePacket(packet);
            EventBus.call(event);
            if (event.isCancelled() || event.getPacket() == null) {
                return;
            }
            packet = event.getPacket();
            if (packet instanceof ClientboundBundlePacket bundle) {
                packet = sigma$receiveBundled(bundle);
            }
        }

        original.call(context, packet);
    }

    @Unique
    private static ClientboundBundlePacket sigma$receiveBundled(ClientboundBundlePacket bundle) {
        List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
        boolean changed = false;
        for (Packet<? super ClientGamePacketListener> subPacket : bundle.subPackets()) {
            EventReceivePacket event = new EventReceivePacket(subPacket);
            EventBus.call(event);
            if (event.isCancelled() || event.getPacket() == null) {
                changed = true;
                continue;
            }

            @SuppressWarnings("unchecked")
            Packet<? super ClientGamePacketListener> received = (Packet<? super ClientGamePacketListener>) event.getPacket();
            changed |= received != subPacket;
            packets.add(received);
        }
        return changed ? new ClientboundBundlePacket(packets) : bundle;
    }

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V", at = @At("HEAD"), cancellable = true)
    private void sigma$sendPacket(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        if (((Connection) (Object) this).getReceiving() == PacketFlow.CLIENTBOUND
                && !PacketSender.isBypassing()
                && EventBus.hasListeners(EventSendPacket.class)) {
            EventSendPacket event = new EventSendPacket(packet);
            EventBus.call(event);
            if (event.isCancelled()) {
                ci.cancel();
            }
        }
    }
}
