package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Moving costs no hunger. New module (no upstream).
 * <p>A 26.3 server charges exhaustion for sprinting while it thinks you are on the ground (0.1 per metre) and for a
 * jump, which it detects as "on ground last packet, in the air now, moving up" (0.05, or 0.2 sprinting). Walking is
 * free. So:
 * <ul>
 *   <li>Sprint: the START_SPRINTING command is not sent, so the server never thinks you sprint. Side effect: no
 *       sprint-hit knockback bonus.</li>
 *   <li>Ground: while you stand or walk, move packets say "in the air". The landing packet still says "on ground", so
 *       the server applies exactly vanilla fall damage and resets its fall distance, and the flag then stays "on
 *       ground" while you move up, so the server never sees a jump. While you break a block the real flag is sent,
 *       because the server checks mining speed with it.</li>
 * </ul>
 * Only the flag in the packets the client sends anyway changes; no extra position packets (CR-M1-8).
 */
public class AntiHunger extends Module {
    private boolean wasOnGround;
    private boolean lastSentOnGround;
    private double lastY;

    public AntiHunger() {
        super(ModuleCategory.PLAYER, "AntiHunger", "Makes sprinting and jumping cost no hunger");
        this.registerSetting(new BooleanSetting("Sprint", "Don't tell the server you sprint (also drops the sprint-hit knockback)", true));
        this.registerSetting(new BooleanSetting("Ground", "Tell the server you are in the air while you walk, and hide jumps", true));
    }

    @Override
    public void onEnable() {
        LocalPlayer player = mc.player;
        if (player != null) {
            this.wasOnGround = player.onGround();
            this.lastSentOnGround = player.onGround();
            this.lastY = player.getY();
            if (player.isSprinting() && this.getBooleanValueFromSettingName("Sprint") && mc.getConnection() != null) {
                mc.getConnection().send(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
            }
        }
    }

    @Override
    public void onDisable() {
        LocalPlayer player = mc.player;
        if (player != null && player.isSprinting() && this.getBooleanValueFromSettingName("Sprint") && mc.getConnection() != null) {
            mc.getConnection().send(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
        }
    }

    @EventTarget
    public void onSendPacket(EventSendPacket event) {
        if (this.isEnabled() && this.getBooleanValueFromSettingName("Sprint")
                && event.getPacket() instanceof ServerboundPlayerCommandPacket command
                && command.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING) {
            event.setCancelled(true);
        }
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        if (!this.isEnabled() || !event.isPre() || mc.player == null || mc.gameMode == null) {
            return;
        }

        boolean real = event.isOnGround();
        boolean send = real;
        if (this.getBooleanValueFromSettingName("Ground") && !mc.player.isPassenger()) {
            if (real && this.wasOnGround && !mc.gameMode.isDestroying()) {
                send = false;
            }
            if (this.lastSentOnGround && !send && event.getY() > this.lastY) {
                send = true; // "on ground, then in the air and moving up" is how the server spots a jump
            }
        }

        event.setOnGround(send);
        this.wasOnGround = real;
        this.lastSentOnGround = send;
        this.lastY = event.getY();
    }
}
