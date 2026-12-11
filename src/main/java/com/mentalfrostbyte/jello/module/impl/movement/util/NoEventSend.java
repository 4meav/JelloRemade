package com.mentalfrostbyte.jello.module.impl.movement.util;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;

/**
 * Sends a packet without firing {@code EventSendPacket} (upstream {@code NetworkManager.sendNoEventPacket}). Used by
 * Blink's flush, NoFall Cancel and NCP Step so their own packets are not re-captured.
 * <p>TODO(A): forward to lane A's no-event send once it lands (NEEDS.md, CR-M2-2). Until then this falls back to a
 * normal send, which re-fires the event.
 */
public final class NoEventSend {
    private NoEventSend() {
    }

    public static void send(Packet<?> packet) {
        if (Minecraft.getInstance().getConnection() != null) {
            Minecraft.getInstance().getConnection().send(packet);
        }
    }
}
