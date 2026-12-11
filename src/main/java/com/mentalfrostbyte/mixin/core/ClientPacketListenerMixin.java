package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import team.sdhq.eventBus.EventBus;

/**
 * E02 for the packets inside a {@code ClientboundBundlePacket} (spawn bundles carry entity motion, for example). The
 * bundle itself already fired on the Netty thread; each sub-packet fires here, on the main thread, before it is
 * handled. Cancel skips it, {@code setPacket} replaces it.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {

    @WrapOperation(method = "handleBundlePacket", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/Packet;handle(Lnet/minecraft/network/PacketListener;)V"))
    private void sigma$receiveBundled(Packet<?> packet, PacketListener listener, Operation<Void> original) {
        if (EventBus.hasListeners(EventReceivePacket.class)) {
            EventReceivePacket event = new EventReceivePacket(packet);
            EventBus.call(event);
            if (event.isCancelled() || event.getPacket() == null) {
                return;
            }
            packet = event.getPacket();
        }

        original.call(packet, listener);
    }
}
