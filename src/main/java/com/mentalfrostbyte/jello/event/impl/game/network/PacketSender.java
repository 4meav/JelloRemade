package com.mentalfrostbyte.jello.event.impl.game.network;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;

/**
 * Sends packets without firing {@link EventSendPacket} (the old {@code NetworkManager#sendNoEventPacket}). Use it for
 * packets a module queued or built itself (Blink's flush, NoFall, AntiVoid, step packets), so its own send handler
 * does not see them again.
 * <p>
 * The bypass is per thread and covers only the {@code Connection#send} call made here.
 */
public final class PacketSender {
    private static final ThreadLocal<int[]> BYPASS_DEPTH = ThreadLocal.withInitial(() -> new int[1]);

    private PacketSender() {
    }

    /** Sends through the client's connection; does nothing when not connected. */
    public static void sendNoEventPacket(Packet<?> packet) {
        ClientPacketListener listener = Minecraft.getInstance().getConnection();
        if (listener != null) {
            sendNoEventPacket(listener.getConnection(), packet);
        }
    }

    public static void sendNoEventPacket(Connection connection, Packet<?> packet) {
        int[] depth = BYPASS_DEPTH.get();
        depth[0]++;
        try {
            connection.send(packet);
        } finally {
            depth[0]--;
        }
    }

    /** True while {@link #sendNoEventPacket} runs on this thread; read by the send hook. */
    public static boolean isBypassing() {
        return BYPASS_DEPTH.get()[0] > 0;
    }
}
