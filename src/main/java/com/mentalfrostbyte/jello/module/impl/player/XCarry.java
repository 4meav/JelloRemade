package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Keeps items in the 2x2 crafting grid as extra storage: closing your inventory is not sent to the server, so it does
 * not move the grid back into your inventory. Upstream dropped every close packet, chests included (the server then
 * kept the chest open); this drops only your own inventory's.
 */
public class XCarry extends Module {
    public XCarry() {
        super(ModuleCategory.PLAYER, "XCarry", "Allows you to carry more items in your inventory");
    }

    @EventTarget
    public void onSendPacket(EventSendPacket event) {
        if (this.isEnabled() && mc.player != null && event.getPacket() instanceof ServerboundContainerClosePacket close
                && close.getContainerId() == mc.player.inventoryMenu.containerId) {
            event.setCancelled(true);
        }
    }
}
