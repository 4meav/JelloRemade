package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Port of upstream {@code misc/Unstuck} (P2): after "Flags" server teleports in mid-air, it stops moving and stops
 * sending positions for 60 ticks so the anticheat lets go. Further teleports past the limit are ignored.
 * <p>The teleport counter is shared with the netty thread, so it is atomic; the air check there reads the player as
 * upstream did.
 */
public class Unstuck extends Module {
    private final AtomicInteger flags = new AtomicInteger();
    private int holdTicks;

    public Unstuck() {
        super(ModuleCategory.MISC, "Unstuck", "Toggle this when an anticheat freeze you mid-air");
        this.registerSetting(new NumberSetting<>("Flags", "Maximum flag before trying to unstuck", 5.0F, 2.0F, 20.0F, 1.0F));
    }

    @Override
    public void onEnable() {
        this.flags.set(0);
        this.holdTicks = 0;
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (mc.player != null && this.flags.get() >= this.maxFlags()) {
            MovementUtil.setMotion(event, 0.0);
            event.setY(0.0);
            mc.player.setDeltaMovement(Vec3.ZERO);
        }
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.flags.set(0);
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        if (!event.isPre() || mc.player == null) {
            return;
        }

        if (mc.player.onGround() || BlockUtil.isAboveBounds(mc.player, 0.001F)) {
            this.flags.set(0);
            return;
        }

        if (this.flags.get() >= this.maxFlags() && this.holdTicks == 0) {
            this.holdTicks = 60;
            Client.getInstance().notificationManager.send("Unstuck", JelloText.t("modtext.unstuck.trying", "Trying to unstuck you.."));
        }

        if (this.holdTicks > 0) {
            this.holdTicks--;
            if (this.holdTicks == 0) {
                this.flags.set(0);
            }

            event.cancelled = true;
        }
    }

    /** Netty thread. */
    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        if (event.packet instanceof ClientboundPlayerPositionPacket && mc.player != null && mc.player.tickCount > 10
                && !BlockUtil.isAboveBounds(mc.player, 0.3F) && this.flags.incrementAndGet() > this.maxFlags()) {
            event.cancelled = true;
        }
    }

    private float maxFlags() {
        return this.getNumberValueBySettingName("Flags");
    }
}
