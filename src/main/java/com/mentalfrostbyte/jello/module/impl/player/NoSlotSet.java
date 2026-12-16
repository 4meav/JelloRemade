package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Ignores the server changing your selected hotbar slot. New module (module wave, player lane).
 * <p>The server's "set held slot" packet is dropped. With "Resync" (default) the slot you actually hold is sent back
 * right away, so the server agrees with what you see; without it the server keeps its slot until you scroll, and
 * actions use the slot the server thinks you hold.
 */
public class NoSlotSet extends Module {
    private final BooleanSetting resync;

    public NoSlotSet() {
        super(ModuleCategory.PLAYER, "NoSlotSet", "Ignore hotbar slot changes forced by the server");
        this.registerSetting(this.resync = new BooleanSetting("Resync", "Tell the server which slot you really hold", true));
    }

    /** Netty thread: drop the packet; the resync runs on the main thread. */
    @EventTarget
    public void onReceive(EventReceivePacket event) {
        if (!this.isEnabled() || !(event.getPacket() instanceof ClientboundSetHeldSlotPacket)) {
            return;
        }
        event.setCancelled(true);
        if (this.resync.getCurrentValue()) {
            mc.execute(() -> {
                LocalPlayer player = mc.player;
                if (player != null && mc.getConnection() != null) {
                    mc.getConnection().send(new ServerboundSetCarriedItemPacket(player.getInventory().getSelectedSlot()));
                }
            });
        }
    }
}
