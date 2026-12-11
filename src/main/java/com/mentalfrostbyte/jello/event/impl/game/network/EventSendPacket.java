package com.mentalfrostbyte.jello.event.impl.game.network;

import com.mentalfrostbyte.jello.event.CancellableEvent;
import net.minecraft.network.protocol.Packet;

/**
 * A serverbound packet about to be sent. Cancel drops it.
 */
public class EventSendPacket extends CancellableEvent {
    public final Packet<?> packet;

    public EventSendPacket(Packet<?> packet) {
        this.packet = packet;
    }

    public Packet<?> getPacket() {
        return this.packet;
    }
}
