package com.mentalfrostbyte.jello.module.impl.movement.phase;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventPushBlock;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.util.game.player.PlayerUtil;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.EnumSet;
import java.util.Set;

/**
 * Port of upstream {@code phase/NCPPhase}. Against a wall: a 0.0626 hop packet (on the ground), a tiny step into the
 * wall, then pushes through, slowly (0.03, or 0.0031 with "Hypixel" off) until the server's first setback, then at
 * 0.617. While inside after a setback, the reported rotation wobbles. Sneaking with no movement key drops one block
 * (or 0.3 when standing on a whole Y).
 * <p>26.x: the extra position packet is followed by a tick end (servers take one position per tick), and a setback
 * keeps your rotation by replacing the packet (now a record) with one that carries it, as NoViewReset does.
 */
public class NCPPhase extends Module {
    /** A setback arrived (netty thread writes it). */
    private volatile boolean setBack;
    /** -1: idle (no wall when enabled); 0: step into the wall next; above 0: pushing through. */
    private int ticks;
    private int wobble;

    public NCPPhase() {
        super(ModuleCategory.MOVEMENT, "NCP", "Phase for NCP anticheat");
        this.registerSetting(new BooleanSetting("Hypixel", "Hypixel bypass", true));
    }

    @Override
    public void onEnable() {
        this.setBack = false;
        if (mc.player == null || !mc.player.horizontalCollision) {
            this.ticks = -1;
            return;
        }

        this.ticks = 0;
        if (mc.player.onGround()) {
            this.hop();
        }
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        if (!event.isPre() || mc.player == null) {
            return;
        }

        LocalPlayer player = mc.player;
        if (mc.options.keyShift.isDown() && !MovementUtil.isMoving()) {
            double x = player.getX();
            double y = player.getY();
            double z = player.getZ();
            if (BlockUtil.isAboveBounds(player, 0.001F) && !PlayerUtil.isCollidingWithSurroundingBlocks()) {
                player.setPos(x, y - 1.0, z);
                event.setY(y - 1.0);
                event.setMoving(true);
                event.setYaw(event.getYaw() + 10.0F);
                player.setDeltaMovement(player.getDeltaMovement().x, 0.0, player.getDeltaMovement().z);
            } else if (y == Math.floor(y)) {
                player.setPos(x, y - 0.3, z);
            }
        }

        if (this.ticks > 0 && this.setBack && PlayerUtil.isCollidingWithSurroundingBlocks()) {
            this.wobble++;
            event.setYaw(event.getYaw() + (float) Math.sin(this.wobble) * 5.0F);
            event.setPitch(event.getPitch() + (float) Math.cos(this.wobble) * 5.0F);
        } else if (this.ticks < 0) {
            return;
        }

        event.setMoving(true);
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (mc.player == null) {
            return;
        }

        if (mc.player.horizontalCollision && this.ticks != 0) {
            this.ticks = 0;
            if (mc.player.onGround()) {
                this.hop();
            }
        }

        if (this.ticks < 0) {
            return;
        }

        if (this.ticks == 0) {
            MovementUtil.setMotion(event, 0.0);
            MovementUtil.movePlayerInDirection(6.000000238415E-4);
        } else if (!PlayerUtil.isCollidingWithSurroundingBlocks()) {
            this.setBack = false;
            MovementUtil.setMotion(event, 0.0);
            return;
        } else if (!this.setBack) {
            MovementUtil.setMotion(event, this.getBooleanValueFromSettingName("Hypixel") ? 0.03 : 0.0031);
        } else {
            MovementUtil.setMotion(event, 0.617);
        }

        this.ticks++;
    }

    @EventTarget
    public void onPushBlock(EventPushBlock event) {
        event.cancelled = true;
    }

    /** Netty thread, as upstream: reads the player's rotation. */
    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        LocalPlayer player = mc.player;
        if (player == null || !(event.getPacket() instanceof ClientboundPlayerPositionPacket packet)) {
            return;
        }

        PositionMoveRotation change = packet.change();
        Set<Relative> relatives = EnumSet.noneOf(Relative.class);
        relatives.addAll(packet.relatives());
        relatives.remove(Relative.Y_ROT);
        relatives.remove(Relative.X_ROT);
        event.setPacket(new ClientboundPlayerPositionPacket(packet.id(),
                new PositionMoveRotation(change.position(), change.deltaMovement(), player.getYRot(), player.getXRot()), relatives));
        this.setBack = true;
    }

    private void hop() {
        if (mc.getConnection() == null) {
            return;
        }

        mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(mc.player.getX(), mc.player.getY() + 0.0626, mc.player.getZ(),
                false, false));
        mc.getConnection().send(ServerboundClientTickEndPacket.INSTANCE);
    }
}
