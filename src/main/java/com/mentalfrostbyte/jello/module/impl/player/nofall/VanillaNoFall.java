package com.mentalfrostbyte.jello.module.impl.player.nofall;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code nofall/VanillaNoFall}. "Modify" spoofs onGround in the move packet (the server resets its
 * fall distance on a grounded move); "Packet" sends an extra grounded status packet.
 * <ul>
 *   <li>Upstream ran on pre and post (no {@code isPre} check), so "Packet" sent twice per tick. Pre only here.</li>
 *   <li>The void guard {@code posY < 2.0} becomes {@code minY + 2} (26.x worlds go down to -64).</li>
 * </ul>
 */
@InDevelopment
public class VanillaNoFall extends Module {
    public final ModeSetting mode;
    private final BooleanSetting resetFallDistance;

    public VanillaNoFall() {
        super(ModuleCategory.PLAYER, "Vanilla", "Vanilla NoFall");
        this.registerSetting(this.mode = new ModeSetting("Method", "How to stop fall damage?", "Modify", "Packet", "Modify"));
        this.registerSetting(this.resetFallDistance = new BooleanSetting("Reset fall distance", "Reset fall distance?", false));
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        if (!event.isPre() || mc.player == null || mc.level == null) {
            return;
        }

        if (mc.player.getY() < mc.level.getMinY() + 2.0) {
            return;
        }

        if (mc.player.getDeltaMovement().y < -0.1 && mc.player.fallDistance >= 2.21) {
            switch (this.mode.getCurrentValue()) {
                case "Packet" -> mc.getConnection().send(new ServerboundMovePlayerPacket.StatusOnly(true, mc.player.horizontalCollision));
                case "Modify" -> event.setOnGround(true);
                default -> {
                }
            }

            if (this.resetFallDistance.getCurrentValue()) {
                mc.player.resetFallDistance();
            }
        }
    }
}
