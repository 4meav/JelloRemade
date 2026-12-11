package com.mentalfrostbyte.jello.gui.impl.jello.ux.pill;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Game events lane UX turns into pill popups: totem pops (entity event 35). Module toggles are polled by the pill. */
public final class PillEvents {
    public static final PillEvents INSTANCE = new PillEvents();
    private static final byte TOTEM_POP = 35;
    private final Map<UUID, Integer> pops = new HashMap<>();

    private PillEvents() {
    }

    @EventTarget
    public void onPacket(EventReceivePacket event) {
        if (event.getPacket() instanceof ClientboundEntityEventPacket packet && packet.getEventId() == TOTEM_POP) {
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> this.onTotem(mc, packet));
        }
    }

    private void onTotem(Minecraft mc, ClientboundEntityEventPacket packet) {
        if (mc.level == null || !UxRender.jello()) {
            return;
        }
        Entity entity = packet.getEntity(mc.level);
        if (!(entity instanceof Player player)) {
            return;
        }
        int count = this.pops.merge(player.getUUID(), 1, Integer::sum);
        boolean self = player == mc.player;
        String name = self ? "You" : player.getName().getString();
        StatusPill.post(UxIcons.SHIELD, name + (self ? " popped a totem" : " popped a totem"),
                count == 1 ? "First pop" : count + " pops", self ? UxRender.RED : UxRender.ORANGE, 2600L);
    }

    /** Pop counts reset on a new world. */
    public void reset() {
        this.pops.clear();
    }
}
