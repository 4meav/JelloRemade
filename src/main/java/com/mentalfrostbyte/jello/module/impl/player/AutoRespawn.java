package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Respawns as soon as the player dies.
 * <p>Port notes: {@code respawnPlayer()} → {@code LocalPlayer.respawn()} (PERFORM_RESPAWN, same as the death screen's
 * button; in hardcore it means "spectate", as vanilla). Upstream re-sent the request every tick until the server
 * answered; now once, then again every second while still dead. {@code ClientPacketListener.handleRespawn} closes
 * the death screen.
 */
public class AutoRespawn extends Module {
    private static final int RETRY_TICKS = 20;
    private int retryCooldown;

    public AutoRespawn() {
        super(ModuleCategory.PLAYER, "AutoRespawn", "Respawns for you");
    }

    @Override
    public void onEnable() {
        this.retryCooldown = 0;
    }

    @EventTarget
    public void TickEvent(EventUpdate event) {
        if (!this.isEnabled() || mc.player == null) {
            return;
        }

        if (mc.player.isAlive()) {
            this.retryCooldown = 0;
        } else if (this.retryCooldown-- <= 0) {
            mc.player.respawn();
            this.retryCooldown = RETRY_TICKS;
        }
    }
}
