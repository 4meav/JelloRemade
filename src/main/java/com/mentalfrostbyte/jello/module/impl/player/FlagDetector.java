package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Counts server position resets (teleport packets: anticheat setbacks, but also /tp and respawns) and shows a
 * "Detected Flag xN" notification for each. The count starts again when the module is turned on.
 */
public class FlagDetector extends Module {
    private volatile int flagCount;

    public FlagDetector() {
        super(ModuleCategory.PLAYER, "FlagDetector", "Detects flags");
    }

    @Override
    public void onEnable() {
        this.flagCount = 0;
    }

    public int getFlagCount() {
        return this.flagCount;
    }

    /** Fires on the network thread; the notification is shown from the main thread. */
    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        if (this.isEnabled() && mc.player != null && event.getPacket() instanceof ClientboundPlayerPositionPacket) {
            int count = ++this.flagCount;
            mc.execute(() -> {
                if (Client.getInstance().notificationManager != null) {
                    Client.getInstance().notificationManager.send("FlagDetector", JelloText.t("modtext.flagdetector.detected", "Detected Flag x{0}", count));
                }
            });
        }
    }
}
