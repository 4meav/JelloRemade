package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.game.player.combat.CombatUtil;
import net.minecraft.world.entity.player.Player;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Flags players whose entity has a custom name (nick plugins).
 * <p>Upstream bug fixed: it posted the chat line for every such player on every tick. Now each player is reported once
 * per world. TODO(merge): skip bots with {@code Client.getInstance().botManager.isBot(player)} once D wires BotManager
 * into {@code Client} (upstream did).
 */
@InDevelopment
public class NickNameDetector extends Module {
	private final Set<UUID> reported = new HashSet<>();

	public NickNameDetector() {
		super(ModuleCategory.MISC, "NickNameDetector", "Detect if a player has a custom name");
	}

	@Override
	public void onDisable() {
		this.reported.clear();
	}

	@EventTarget
	public void onLoadWorld(EventLoadWorld event) {
		this.reported.clear();
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		for (Player player : CombatUtil.getPlayers()) {
			if (player.tickCount > 30 && player.hasCustomName() && this.reported.add(player.getUUID())) {
				MinecraftUtil.addChatMessage(player.getName().getString() + " might have a custom nametag");
			}
		}
	}
}
