package com.mentalfrostbyte.jello.event.impl.game.network;

import com.mentalfrostbyte.jello.event.CancellableEvent;
import net.minecraft.network.protocol.Packet;

/**
 * A clientbound packet, before it is handled. Cancel drops it; replacing {@link #packet} swaps what gets handled.
 * Fires on the Netty IO thread, like the old client: marshal world access to the main thread.
 */
public class EventReceivePacket extends CancellableEvent {
    public Packet<?> packet;

    public EventReceivePacket(Packet<?> packet) {
        this.packet = packet;
    }

    public Packet<?> getPacket() {
        return this.packet;
    }

    public void setPacket(Packet<?> packet) {
        this.packet = packet;
    }
}
