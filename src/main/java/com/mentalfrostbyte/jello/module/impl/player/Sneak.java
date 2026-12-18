package com.mentalfrostbyte.jello.module.impl.player;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.gui.info.ToggleSneak;
import com.mentalfrostbyte.jello.event.impl.game.network.PacketSender;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.entity.player.Input;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code player/Sneak}: the server (and other players) see the player sneaking, while the client
 * walks at full speed. Upstream toggled the shift action around every position packet; 26.x sends the shift key in
 * {@link ServerboundPlayerInputPacket}, so every input packet leaves with shift held instead.
 */
public class Sneak extends Module {
    /** True while a profile loads into this module (see {@link ToggleSprint}). */
    private boolean loading;

    public Sneak() {
        super(ModuleCategory.PLAYER, "Sneak", "Always sneaks");
    }

    /** A profile with Toggle Sneak on too loads with Toggle Sneak (beta 5: the two turn each other off). */
    @Override
    public JsonObject initialize(JsonObject config) {
        this.loading = true;
        try {
            config = super.initialize(config);
        } finally {
            this.loading = false;
        }
        if (this.isEnabled() && ToggleSprint.on(ToggleSneak.class)) {
            this.setState(false);
        }
        return config;
    }

    @Override
    public void onEnable() {
        if (!this.loading) {
            ToggleSprint.turnOff(ToggleSneak.class);
        }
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
