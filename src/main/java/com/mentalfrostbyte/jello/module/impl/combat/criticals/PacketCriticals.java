package com.mentalfrostbyte.jello.module.impl.combat.criticals;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.EventRayTraceResult;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.KillAura;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowestPriority;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Makes ground hits critical with position packets: the server sees the player rise and fall a fraction of a block,
 * so it has a fall distance and is airborne when the attack arrives. Settings as upstream.
 * <p>
 * 26.x changes:
 * <ul>
 *     <li>A 26.x server accepts one position packet per client tick (it clears the flag on
 *     {@code ServerboundClientTickEndPacket}) and disconnects with "Invalid move player packet" on a second one.
 *     Upstream sent its offsets back to back before the attack, which gets the player kicked. The port spreads them
 *     over two ticks: while a living target is under the crosshair (or KillAura has a target) and the player stands
 *     still on the ground, it sends the rise as that tick's position packet ("armed"). The next hit sends the fall as
 *     its tick's position packet, then lands with a position-less status packet, so the server resets the fall
 *     distance and it never adds up to fall damage. While armed, vanilla's own movement packets are sent as airborne,
 *     and a second position packet in a tick becomes rotation-only or is dropped. Upstream's "drop the next movement
 *     packet" is replaced by that rule.</li>
 *     <li>"HurtTime" compares with the target's hurt resistance, which 26.x no longer syncs to the client. It is
 *     derived from the synced {@code hurtTime} (resistance = hurtTime + 10 during the hurt animation, else 0), which
 *     matches upstream for the first 10 ticks after a hit.</li>
 *     <li>Upstream skipped the crit for a tick after a step-up through Step's counter; the port requires the player
 *     to be standing (no vertical movement last tick), with no dependency on Step.</li>
 * </ul>
 */
public class PacketCriticals extends Module {
    /** The server holds the player at {@code armedY + rise}, airborne, since the rise packet. */
    private boolean armed;
    private double armedY;
    /** A crit's fall was sent this tick; the landing follows the attack. */
    private boolean critPending;
    /** A position packet already went out since the last client tick end (mirrors the server's rule). */
    private boolean positionThisTick;
    /** Our own packets pass {@link #onSendPacket} unchanged. */
    private boolean sendingOwn;
    private long lastCritMs;

    public PacketCriticals() {
        super(ModuleCategory.COMBAT, "Packet", "Packet criticals");
        this.registerSetting(new NumberSetting<Integer>("HurtTime", "The hurtTime to crit at", 15.0F, 0.0F, 20.0F, 1.0F));
        this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Basic", "Hypixel"));
    }

    @Override
    public void onEnable() {
        this.armed = false;
        this.critPending = false;
        this.positionThisTick = false;
        this.lastCritMs = 0L;
    }

    /**
     * Lands with a status packet only: once disabled, this module no longer guards vanilla's next position packet, so a
     * position sent here could be the tick's second one. Vanilla's next position packet (at least every 20 ticks)
     * brings the server back to the real height.
     */
    @Override
    public void onDisable() {
        LocalPlayer player = mc.player;
        if ((this.armed || this.critPending) && player != null) {
            this.sendOwn(new ServerboundMovePlayerPacket.StatusOnly(player.onGround(), player.horizontalCollision));
        }
        this.armed = false;
        this.critPending = false;
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.armed = false;
        this.critPending = false;
        this.positionThisTick = false;
    }

    /** Right before vanilla's movement packet: arms on a standing tick with a target in sight, disarms otherwise. */
    @EventTarget
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        if (!event.isPre() || player == null || mc.getConnection() == null) {
            return;
        }

        boolean wanted = this.standing(player) && this.targetInSight();
        if (this.armed && (!wanted || player.getY() != this.armedY)) {
            this.land(player);
        } else if (!this.armed && wanted && !this.positionThisTick) {
            this.armedY = player.getY();
            this.sendOwn(new ServerboundMovePlayerPacket.Pos(player.getX(), this.armedY + this.rise(), player.getZ(),
                    false, player.horizontalCollision));
            this.armed = true;
        }
    }

    @EventTarget
    public void onAttack(EventRayTraceResult event) {
        LocalPlayer player = mc.player;
        if (player == null || mc.getConnection() == null) {
            return;
        }

        if (!event.isHovering()) {
            if (this.critPending) {
                this.critPending = false;
                this.sendOwn(new ServerboundMovePlayerPacket.StatusOnly(true, player.horizontalCollision));
            }
            return;
        }

        if (!this.armed || this.positionThisTick || !(event.getEntity() instanceof LivingEntity target)) {
            return;
        }

        int resistance = target.hurtTime > 0 ? target.hurtTime + 10 : 0;
        boolean ready = System.currentTimeMillis() - this.lastCritMs > 200L || resistance > 0;
        if (resistance > (int) this.getNumberValueBySettingName("HurtTime") || !ready || !this.standing(player)) {
            return;
        }

        this.sendOwn(new ServerboundMovePlayerPacket.Pos(player.getX(), this.armedY + this.fall(), player.getZ(),
                false, player.horizontalCollision));
        this.armed = false;
        this.critPending = true;
        this.lastCritMs = System.currentTimeMillis();
    }

    /** Keeps the one-position-per-tick rule and, while armed, the airborne state for vanilla's movement packets. */
    @EventTarget
    @LowestPriority
    public void onSendPacket(EventSendPacket event) {
        Packet<?> packet = event.getPacket();
        if (event.cancelled) {
            return;
        }
        if (packet instanceof ServerboundClientTickEndPacket) {
            this.positionThisTick = false;
            return;
        }
        if (!(packet instanceof ServerboundMovePlayerPacket move)) {
            return;
        }
        if (this.sendingOwn) {
            this.positionThisTick |= move.hasPosition();
            return;
        }

        LocalPlayer player = mc.player;
        if (move.hasPosition() && this.positionThisTick) {
            // A second position this tick would get the player kicked: keep only the rotation, if any.
            event.cancelled = true;
            if (move.hasRotation() && player != null) {
                this.sendOwn(new ServerboundMovePlayerPacket.Rot(move.getYRot(0.0F), move.getXRot(0.0F),
                        !this.armed && move.isOnGround(), move.horizontalCollision()));
            }
            return;
        }
        if (move.hasPosition()) {
            this.positionThisTick = true;
            // Vanilla moved the player on the server, so it is no longer held up there.
            this.armed = false;
            return;
        }
        if (this.armed && move.isOnGround()) {
            event.cancelled = true;
            this.sendOwn(move.hasRotation()
                    ? new ServerboundMovePlayerPacket.Rot(move.getYRot(0.0F), move.getXRot(0.0F), false, move.horizontalCollision())
                    : new ServerboundMovePlayerPacket.StatusOnly(false, move.horizontalCollision()));
        }
    }

    /** Brings the server back to the player's real position, on the ground. */
    private void land(LocalPlayer player) {
        this.armed = false;
        if (this.positionThisTick) {
            this.sendOwn(new ServerboundMovePlayerPacket.StatusOnly(player.onGround(), player.horizontalCollision));
        } else {
            this.sendOwn(new ServerboundMovePlayerPacket.Pos(player.getX(), player.getY(), player.getZ(),
                    player.onGround(), player.horizontalCollision));
        }
    }

    private void sendOwn(Packet<?> packet) {
        ClientPacketListener connection = mc.getConnection();
        if (connection == null) {
            return;
        }
        this.sendingOwn = true;
        try {
            connection.send(packet);
        } finally {
            this.sendingOwn = false;
        }
    }

    /** On the ground with no vertical movement last tick, and nothing that stops a critical on the server. */
    private boolean standing(LocalPlayer player) {
        return player.onGround() && player.verticalCollision && player.getY() == player.yo && mc.gui.screen() == null
                && !player.isInWater() && !player.isInLava() && !player.onClimbable() && !player.isPassenger();
    }

    /** A hit is likely soon: a living entity under the crosshair, or a KillAura target. */
    private boolean targetInSight() {
        if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity) {
            return true;
        }
        Entity auraTarget = KillAura.targetEntity;
        return Client.getInstance().isModuleEnabled(KillAura.class) && auraTarget instanceof LivingEntity && auraTarget.isAlive();
    }

    private boolean hypixel() {
        return "Hypixel".equals(this.getStringSettingValueByName("Mode"));
    }

    /** Upstream's first offset: 0.2 (Basic) or 0.0624 plus noise (Hypixel). */
    private double rise() {
        return this.hypixel() ? 0.0624 + tiny() : 0.2;
    }

    /** Upstream's second offset: 0 (Basic) or 1e-14 plus noise (Hypixel). */
    private double fall() {
        return this.hypixel() ? 1.0E-14 + tiny() : 0.0;
    }

    /** Upstream's {@code MathHelper.getRandomValue()}. */
    private static double tiny() {
        return ThreadLocalRandom.current().nextDouble() * 1.0E-8;
    }
}
