package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.EnumSet;
import java.util.Set;

/**
 * NoViewReset: a server teleport keeps your current yaw and pitch. It keeps its 1.16 name and ClickGUI row (parity
 * decision); "NoRotate", its name in earlier builds of this client, is a config alias.
 * <p>The teleport packet is replaced with one that carries your rotation as absolute values, so the client also
 * confirms the teleport with your rotation, as upstream (which rewrote the packet's yaw/pitch). Skipped for the first
 * 10 ticks of a player, so joining and respawning still take the server's rotation.
 * <p>Not ported: upstream also set {@code prevRotationYaw/Pitch} to the server's values, which only made the view
 * jitter for a frame.
 */
public class NoViewReset extends Module {
    private static final int GRACE_TICKS = 10;

    public NoViewReset() {
        super(ModuleCategory.PLAYER, "NoViewReset", "Prevents the server from resetting your client yaw/pitch");
        this.addLegacyName("NoRotate");
    }

    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null || player.tickCount < GRACE_TICKS
                || !(event.getPacket() instanceof ClientboundPlayerPositionPacket packet)) {
            return;
        }

        PositionMoveRotation change = packet.change();
        Set<Relative> relatives = EnumSet.noneOf(Relative.class);
        relatives.addAll(packet.relatives());
        relatives.remove(Relative.Y_ROT);
        relatives.remove(Relative.X_ROT);
        event.setPacket(new ClientboundPlayerPositionPacket(packet.id(),
                new PositionMoveRotation(change.position(), change.deltaMovement(), player.getYRot(), player.getXRot()), relatives));
    }
}
