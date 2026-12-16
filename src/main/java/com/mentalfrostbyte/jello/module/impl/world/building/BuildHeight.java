package com.mentalfrostbyte.jello.module.impl.world.building;

import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.event.impl.game.network.PacketSender;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.phys.BlockHitResult;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Lets you use blocks at the top of the world (Jello 6, lane j6-world). Older servers (and some plugins) refuse any
 * click on the top face of a block at the build limit, which also blocks opening a chest or pressing a button there.
 * Such clicks are sent as clicks on the bottom face, which those servers accept; nothing else changes.
 */
public class BuildHeight extends Module {
	public BuildHeight() {
		super(ModuleCategory.WORLD, "BuildHeight", "Lets you use blocks at the top of the world");
	}

	@EventTarget
	public void onSend(EventSendPacket event) {
		ClientLevel level = mc.level;
		if (level == null || !(event.getPacket() instanceof ServerboundUseItemOnPacket packet)) {
			return;
		}
		BlockHitResult hit = packet.hitResult();
		if (hit.getDirection() != Direction.UP || hit.getBlockPos().getY() < level.getMaxY()) {
			return;
		}
		event.cancelled = true;
		PacketSender.sendNoEventPacket(new ServerboundUseItemOnPacket(packet.hand(), hit.withDirection(Direction.DOWN), packet.sequence()));
	}
}
