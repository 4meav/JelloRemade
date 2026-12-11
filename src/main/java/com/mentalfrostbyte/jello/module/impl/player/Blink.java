package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.event.impl.game.network.PacketSender;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.entity.Entity;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Port of upstream {@code player/Blink}: holds movement, action and use packets while enabled and sends them all on
 * disable; a copy of the player stays where the server still sees it.
 * <ul>
 *   <li>26.x sends sneaking in {@link ServerboundPlayerInputPacket}, so that is held too. Attacks are {@link ServerboundAttackPacket}
 *       and {@link ServerboundPunchPacket} (attacking air); there is no swing packet to hold.</li>
 *   <li>The copy shares the player's items through {@code Inventory.replaceWith} (upstream assigned the inventory).</li>
 *   <li>{@link ServerboundClientTickEndPacket}s are held in order with the rest: a 26.x server drops the connection
 *       when two position packets arrive without a tick end between them, so a release without them is a kick.</li>
 *   <li>The copy gets its own UUID (sharing the player's clashed in the client level).</li>
 *   <li>Upstream's {@code handleEatingBlink} served NoSlow "Hypixel", which is not ported.</li>
 *   <li>On older servers ViaFabricPlus sends some packets itself, past {@code Connection.send}, so Blink cannot hold
 *       them: swings (up to 26.2), sneaking (up to 1.21.5), opening the inventory (up to 1.11.1), the 1.21.2 teleport
 *       confirm and pre-1.6 movement (docs/VIA_ADAPTATIONS.md, A4).</li>
 * </ul>
 */
public class Blink extends Module {
    /** Entity id of the copy, as upstream. */
    private static final int COPY_ID = -1;

    public static RemotePlayer clientPlayerEntity;

    private final List<Packet<?>> packets = new ArrayList<>();
    private boolean flushing;

    public Blink() {
        super(ModuleCategory.PLAYER, "Blink", "Stops your packets to blink");
    }

    @Override
    public void onEnable() {
        if (mc.player == null || mc.level == null) {
            return; // ClickGUI on the main menu: nothing to hold yet
        }

        GameProfile profile = mc.player.getGameProfile();
        RemotePlayer copy = new RemotePlayer(mc.level, new GameProfile(UUID.randomUUID(), profile.name(), profile.properties()));
        copy.getInventory().replaceWith(mc.player.getInventory());
        copy.snapTo(mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.getYRot(), mc.player.getXRot());
        copy.setYHeadRot(mc.player.getYHeadRot());
        copy.setId(COPY_ID);
        mc.level.addEntity(copy);
        clientPlayerEntity = copy;
    }

    @Override
    public void onDisable() {
        List<Packet<?>> held = new ArrayList<>(this.packets);
        this.packets.clear();
        this.flushing = true;
        try {
            held.forEach(PacketSender::sendNoEventPacket);
        } finally {
            this.flushing = false;
        }

        if (mc.level != null) {
            mc.level.removeEntity(COPY_ID, Entity.RemovalReason.DISCARDED);
        }

        clientPlayerEntity = null;
    }

    @EventTarget
    public void onSendPacket(EventSendPacket event) {
        if (this.flushing || mc.player == null) {
            return;
        }

        Packet<?> packet = event.packet;
        if (packet instanceof ServerboundPlayerCommandPacket || packet instanceof ServerboundMovePlayerPacket
                || packet instanceof ServerboundInteractPacket || packet instanceof ServerboundAttackPacket || packet instanceof ServerboundPunchPacket
                || packet instanceof ServerboundUseItemPacket || packet instanceof ServerboundPlayerInputPacket
                || packet instanceof ServerboundClientTickEndPacket) {
            this.packets.add(packet);
            event.cancelled = true;
        }
    }
}
