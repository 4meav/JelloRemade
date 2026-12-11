package com.mentalfrostbyte.jello.module.impl.combat.criticals;

import com.mentalfrostbyte.jello.event.impl.game.EventRayTraceResult;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.LivingEntity;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HigherPriority;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Before a hit on the ground, sends small airborne position offsets so the server counts the hit as a critical,
 * then drops the next movement packet. Settings as upstream.
 * <p>
 * 26.x changes:
 * <ul>
 *     <li>"HurtTime" compares with the target's hurt resistance, which 26.x no longer syncs to the client. It is
 *     derived from the synced {@code hurtTime} (resistance = hurtTime + 10 during the hurt animation, else 0), which
 *     matches upstream for the first 10 ticks after a hit.</li>
 *     <li>Upstream skipped the crit for a tick after a step-up through Step's counter; the port requires the player
 *     to be standing (no vertical movement last tick), with no dependency on Step.</li>
 * </ul>
 */
// Ported; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class PacketCriticals extends Module {
    private long lastCritMs;
    private boolean dropNextMove;

    public PacketCriticals() {
        super(ModuleCategory.COMBAT, "Packet", "Packet criticals");
        this.registerSetting(new NumberSetting<Integer>("HurtTime", "The hurtTime to crit at", 15.0F, 0.0F, 20.0F, 1.0F));
        this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Basic", "Hypixel"));
    }

    @Override
    public void onEnable() {
        this.lastCritMs = 0L;
        this.dropNextMove = false;
    }

    @EventTarget
    public void onAttack(EventRayTraceResult event) {
        LocalPlayer player = mc.player;
        if (!event.isHovering() || player == null || mc.getConnection() == null
                || !(event.getEntity() instanceof LivingEntity target)) {
            return;
        }

        int resistance = target.hurtTime > 0 ? target.hurtTime + 10 : 0;
        boolean standing = player.onGround() && player.verticalCollision && player.getY() == player.yo;
        boolean ready = System.currentTimeMillis() - this.lastCritMs > 200L || resistance > 0;
        if (resistance > (int) this.getNumberValueBySettingName("HurtTime") || !standing || !ready) {
            return;
        }

        double[] offsets = {0.2, 0.0};
        if ("Hypixel".equals(this.getStringSettingValueByName("Mode"))) {
            offsets = new double[]{0.0624 + tiny(), 1.0E-14 + tiny(), 0.0624 + tiny(), 1.0E-14 + tiny()};
        }
        for (double offset : offsets) {
            mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(
                    player.getX(), player.getY() + offset, player.getZ(), false, player.horizontalCollision));
        }
        this.dropNextMove = true;
        this.lastCritMs = System.currentTimeMillis();
    }

    @EventTarget
    @HigherPriority
    public void onSendPacket(EventSendPacket event) {
        if (event.getPacket() instanceof ServerboundMovePlayerPacket && this.dropNextMove
                && mc.player != null && mc.player.onGround()) {
            event.cancelled = true;
            this.dropNextMove = false;
        }
    }

    /** Upstream's {@code MathHelper.getRandomValue()}. */
    private static double tiny() {
        return ThreadLocalRandom.current().nextDouble() * 1.0E-8;
    }
}
