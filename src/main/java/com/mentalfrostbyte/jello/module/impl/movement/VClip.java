package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.action.EventClick;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code movement/VClip}: sneak + right-click teleports to the next gap below (looking down) or above
 * (looking up), within 10 blocks. "/hclip N" moves N blocks forward; on 26.x a slash command leaves as
 * {@link ServerboundChatCommandPacket} (text without the slash), so that is the packet intercepted.
 */
public class VClip extends Module {
    private static final String HCLIP = "hclip";

    public VClip() {
        super(ModuleCategory.MOVEMENT, "VClip", "Climp Walls like spiders!");
    }

    @EventTarget
    public void onClick(EventClick event) {
        if (event.getButton() == EventClick.Button.RIGHT && mc.options.keyShift.isDown()) {
            this.clip(mc.player.getXRot() >= 0.0F ? this.findGapBelow() : this.findGapAbove());
        }
    }

    /** Runs on the client thread: command packets are sent from the chat screen. */
    @EventTarget
    public void onSendPacket(EventSendPacket event) {
        if (!(event.packet instanceof ServerboundChatCommandPacket packet) || !packet.command().startsWith(HCLIP)) {
            return;
        }

        event.cancelled = true;
        String arg = packet.command().substring(HCLIP.length()).replaceAll("\\s", "");
        int distance = arg.matches("-?\\d+") ? Integer.parseInt(arg) : 0;
        float yaw = (float) Math.toRadians(mc.player.getYRot() + 90.0F);
        mc.player.setPos(mc.player.getX() + Mth.cos(yaw) * distance, mc.player.getY(), mc.player.getZ() + Mth.sin(yaw) * distance);
    }

    /** The first solid block under a solid block, scanning down 10: the player lands on top of the gap's floor. */
    private int findGapBelow() {
        boolean previousSolid = false;
        for (int i = 0; i < 10; i++) {
            boolean solid = this.isSolid(BlockPos.containing(mc.player.getX(), mc.player.getY() - i, mc.player.getZ()));
            if (solid && previousSolid) {
                return -i;
            }

            previousSolid = solid;
        }

        return 0;
    }

    private int findGapAbove() {
        boolean previousSolid = false;
        for (int i = 10; i > 0; i--) {
            BlockPos pos = BlockPos.containing(mc.player.getX(), mc.player.getY() + i, mc.player.getZ());
            boolean solid = this.isSolid(pos);
            if (solid && previousSolid && !this.isSolid(pos.below())) {
                return i;
            }

            previousSolid = solid;
        }

        return 0;
    }

    private boolean isSolid(BlockPos pos) {
        return mc.level.getBlockState(pos).isSolid();
    }

    private void clip(int blocks) {
        if (blocks == 0) {
            MinecraftUtil.addChatMessage("§c" + JelloText.t("modtext.vclip.failed", "Couldn't VClip"));
            return;
        }

        double y = mc.player.getY() + blocks;
        mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(mc.player.getX(), y, mc.player.getZ(), false, mc.player.horizontalCollision));
        // 26.x servers take one position per tick and kick on a second: each extra position ends its own tick.
        mc.getConnection().send(ServerboundClientTickEndPacket.INSTANCE);
        mc.player.setPos(mc.player.getX(), y, mc.player.getZ());
        Client.getInstance().notificationManager.send(JelloText.t("modtext.vclip.success", "Successfuly VCliped"), JelloText.t("modtext.vclip.blocks", "{0} Blocks", blocks), Resources.directionIconPNG, 2000);
    }
}
