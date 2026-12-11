package com.mentalfrostbyte.jello.module.impl.player.nofall;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code nofall/CancelNoFall} (P1). Move packets are dropped while falling more than 3 blocks, so the
 * server sees one grounded move on landing and never accumulates fall distance.
 * <p>On a setback teleport, upstream sent its own grounded PosRot before vanilla accepted the teleport. On 26.x the
 * server ignores moves until {@code ServerboundAcceptTeleportationPacket} (which now carries the position), so the
 * first move packet after the accept is spoofed grounded instead. Verify on a 26.3 server, then drop the WIP mark.
 * <p>Cannot work on a 26.x server, so it stays {@code @InDevelopment}: 26.x {@code Entity.checkFallDamage} adds the
 * move's own drop to the fall distance before its on-ground check (1.16 checked on-ground first), so the single
 * grounded packet sent on landing still takes the whole fall. With the mark lifted, a 20-block fall did 17 damage, the
 * same as without NoFall. The M2 harness checks that the mode stays locked.
 */
@InDevelopment
public class CancelNoFall extends Module {
    private volatile boolean falling;
    private volatile boolean teleported;
    private boolean letNextThrough;

    public CancelNoFall() {
        super(ModuleCategory.PLAYER, "Cancel", "Cancel NoFall");
    }

    @Override
    public void onEnable() {
        this.falling = false;
        this.teleported = false;
        this.letNextThrough = false;
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        if (event.isPre() && this.teleported) {
            this.teleported = false;
            this.falling = false;
            this.letNextThrough = true;
            event.setOnGround(true);
        }
    }

    @EventTarget
    public void onSendPacket(EventSendPacket event) {
        if (event.cancelled || mc.player == null || !(event.getPacket() instanceof ServerboundMovePlayerPacket)) {
            return;
        }

        if (this.letNextThrough) {
            this.letNextThrough = false;
            return;
        }

        if (mc.player.fallDistance > 3.0) {
            this.falling = true;
            event.cancelled = true;
        } else {
            this.falling = false;
        }
    }

    /** Netty thread: only flips a flag. */
    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        if (event.getPacket() instanceof ClientboundPlayerPositionPacket && this.falling) {
            this.teleported = true;
        }
    }
}
