package com.mentalfrostbyte.jello.module.impl.player.nofall;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code nofall/VanillaLegitNoFall} (P1). Upstream had no {@code isPre} check, so the landing
 * sequence could fire from the post dispatch too; pre only here. The landing sequence (+3.01 up, back down, grounded)
 * is kept as-is, each position followed by a tick end (26.x takes one position per tick). Checked in game: a 20-block
 * fall does no damage on a 26.x server.
 */
public class VanillaLegitNoFall extends Module {
    private boolean falling;

    public VanillaLegitNoFall() {
        super(ModuleCategory.PLAYER, "VanillaLegit", "Legit version of Vanilla NoFall");
    }

    @Override
    public void onEnable() {
        this.falling = false;
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        if (!event.isPre() || mc.player == null || mc.level == null || mc.player.getY() < mc.level.getMinY() + 2.0) {
            return;
        }

        if (mc.player.getDeltaMovement().y < -0.1) {
            event.setOnGround(true);
        }

        if (mc.player.fallDistance > 3.0) {
            this.falling = true;
        }

        if (this.falling && mc.player.onGround() && !mc.player.isInWater()) {
            double x = mc.player.getX();
            double y = mc.player.getY();
            double z = mc.player.getZ();
            boolean collision = mc.player.horizontalCollision;
            // 26.x servers take one position per tick and kick on a second: each extra position ends its own tick.
            mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(x, y + 3.01, z, false, collision));
            mc.getConnection().send(ServerboundClientTickEndPacket.INSTANCE);
            mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(x, y, z, false, collision));
            mc.getConnection().send(ServerboundClientTickEndPacket.INSTANCE);
            mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(x, y, z, true, collision));
            mc.getConnection().send(ServerboundClientTickEndPacket.INSTANCE);
            this.falling = false;
        }
    }
}
