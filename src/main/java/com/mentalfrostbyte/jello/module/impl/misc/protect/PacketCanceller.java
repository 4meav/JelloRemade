package com.mentalfrostbyte.jello.module.impl.misc.protect;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketType;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;
import java.util.Set;

/**
 * New (Meteor parity): drops the chosen packet types. One list holds both directions, picked with the ClickGUI's
 * search: {@code in/...} are received (clientbound) and {@code out/...} sent (serverbound) packets.
 * <p>Received packets are dropped on the Netty thread before vanilla handles them, sub-packets of a bundle one by one
 * (E02); sent packets before they are written (E05). Dropping keep-alives or teleport confirmations gets you kicked;
 * that is the user's call.
 */
public class PacketCanceller extends Module {
    private final PacketTypeListSetting packets;
    private final BooleanSetting notify;
    private volatile Set<PacketType<?>> cancelled = Set.of();
    /** The list {@link #cancelled} was built from: a config load replaces it without notifying observers. */
    private volatile List<PacketType<?>> builtFrom;

    public PacketCanceller() {
        super(ModuleCategory.MISC, "PacketCanceller", "Cancels chosen incoming and outgoing packets");
        this.registerSetting(this.packets = new PacketTypeListSetting("Packets", "in/ = received, out/ = sent"));
        this.registerSetting(this.notify = new BooleanSetting("Notify", "Show a notification when a packet is cancelled", false));
        this.refresh();
    }

    @Override
    public void onEnable() {
        this.refresh();
    }

    private void refresh() {
        List<PacketType<?>> list = this.packets.getCurrentValue();
        this.cancelled = Set.copyOf(list);
        this.builtFrom = list;
    }

    @EventTarget
    public void onReceive(EventReceivePacket event) {
        if (this.matches(event.getPacket())) {
            event.cancelled = true;
        }
    }

    @EventTarget
    public void onSend(EventSendPacket event) {
        if (this.matches(event.getPacket())) {
            event.cancelled = true;
        }
    }

    private boolean matches(Packet<?> packet) {
        if (this.builtFrom != this.packets.getCurrentValue()) {
            this.refresh();
        }
        if (packet == null || !this.cancelled.contains(packet.type())) {
            return false;
        }
        if (this.notify.getCurrentValue()) {
            String key = PacketTypeRegistry.keyOf(packet).getPath();
            ProtectNotify.send("cancel:" + key, "PacketCanceller", "Cancelled " + key);
        }
        return true;
    }
}
