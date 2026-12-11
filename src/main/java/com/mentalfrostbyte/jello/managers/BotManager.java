package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.managers.data.Manager;
import com.mentalfrostbyte.jello.managers.util.combat.AntiBotBase;
import com.mentalfrostbyte.jello.util.game.world.EntityUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HighestPriority;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Maintains the bot list with the technique the AntiBot module selected ({@link #antiBot}).
 * The local fork called this {@code CombatManager}; target state now lives in {@link CombatManager}.
 */
public class BotManager extends Manager {
	public AntiBotBase antiBot;
	public List<Entity> bots = new CopyOnWriteArrayList<>();

	public boolean isBot(Entity entity) {
		return this.bots.contains(entity);
	}

	public void clear() {
		this.bots.clear();
	}

	@EventTarget
	@HighestPriority
	public void onLoadWorld(EventLoadWorld event) {
		this.clear();
	}

	@EventTarget
	@HighestPriority
	public void onPlayerTick(EventUpdate event) {
		this.tick();
	}

	/** Re-classifies every player with {@link #antiBot}; no-op when AntiBot is off. Upstream: {@code onPlayerTick}. */
	public void tick() {
		if (this.antiBot == null) {
			return;
		}
		for (Player player : EntityUtil.getPlayerEntities()) {
			if (this.antiBot.isBot(player)) {
				if (!this.bots.contains(player)) {
					this.bots.add(player);
				}
			} else if (this.antiBot.isNotBot(player)) {
				this.bots.remove(player);
			}
		}
	}
}
