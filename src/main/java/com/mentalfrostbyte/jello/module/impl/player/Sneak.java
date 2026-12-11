package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.event.impl.game.network.PacketSender;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.entity.player.Input;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code player/Sneak}: the server (and other players) see the player sneaking, while the client
 * walks at full speed. Upstream toggled the shift action around every position packet; 26.x sends the shift key in
 * {@link ServerboundPlayerInputPacket}, so every input packet leaves with shift held instead.
 */
@InDevelopment
public class Sneak extends Module {
    public Sneak() {
        super(ModuleCategory.PLAYER, "Sneak", "Always sneaks");
    }

    @Override
    public void onEnable() {
        if (mc.player != null) {
            PacketSender.sendNoEventPacket(new ServerboundPlayerInputPacket(withShift(mc.player.input.keyPresses, true)));
        }
    }

    @Override
    public void onDisable() {
        if (mc.player != null && mc.getConnection() != null) {
            PacketSender.sendNoEventPacket(new ServerboundPlayerInputPacket(mc.player.input.keyPresses));
        }
    }

    @EventTarget
    public void onSendPacket(EventSendPacket event) {
        if (event.packet instanceof ServerboundPlayerInputPacket packet && !packet.input().shift()) {
            event.cancelled = true;
            PacketSender.sendNoEventPacket(new ServerboundPlayerInputPacket(withShift(packet.input(), true)));
        }
    }

    private static Input withShift(Input input, boolean shift) {
        return new Input(input.forward(), input.backward(), input.left(), input.right(), input.jump(), shift, input.sprint());
    }
}
